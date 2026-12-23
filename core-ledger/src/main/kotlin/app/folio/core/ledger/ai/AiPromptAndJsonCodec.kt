package app.folio.core.ledger.ai

import app.folio.core.ledger.Money
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.net.URI
import java.time.LocalDate

object AiPromptAndJsonCodec {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val codeFenceRegex = Regex("""```(?:json)?\s*([\s\S]*?)\s*```""", RegexOption.IGNORE_CASE)

    fun buildSystemPrompt(context: AiLedgerContext): String = AiPromptTemplate.buildSystemPrompt(context)

    fun isOfficialDeepSeekHost(config: AiConfig): Boolean {
        val host = runCatching { URI(config.normalizedBaseUrl()).host?.lowercase() }.getOrNull().orEmpty()
        return host == "deepseek.com" || host.endsWith(".deepseek.com")
    }

    fun buildChatRequestBody(
        input: String,
        context: AiLedgerContext,
        config: AiConfig,
        includeThinkingParams: Boolean = isOfficialDeepSeekHost(config),
    ): String {
        val obj = buildJsonObject {
            put("model", config.model.trim())
            put("response_format", buildJsonObject { put("type", "json_object") })
            if (includeThinkingParams) {
                put("thinking", buildJsonObject { put("type", "enabled") })
                put("reasoning_effort", "low")
                put("max_tokens", 4096)
            } else {
                put("temperature", 0.0)
                put("max_tokens", 2048)
            }
            put(
                "messages",
                buildJsonArray {
                    add(buildJsonObject { put("role", "system"); put("content", buildSystemPrompt(context)) })
                    add(buildJsonObject { put("role", "user"); put("content", AiPromptTemplate.wrapUserInput(input)) })
                },
            )
        }
        return obj.toString()
    }

    fun buildPingRequestBody(
        config: AiConfig,
        includeThinkingParams: Boolean = isOfficialDeepSeekHost(config),
    ): String = buildJsonObject {
        put("model", config.model.trim())
        put("temperature", 0.0)
        put("max_tokens", 256)
        put("response_format", buildJsonObject { put("type", "json_object") })
        if (includeThinkingParams) {
            put("thinking", buildJsonObject { put("type", "disabled") })
        }
        put(
            "messages",
            buildJsonArray {
                add(buildJsonObject { put("role", "system"); put("content", "Output a minimal JSON object: {\"ok\":true}.") })
                add(buildJsonObject { put("role", "user"); put("content", "ping") })
            },
        )
    }.toString()

    fun extractAssistantContent(envelopeJson: String): String {
        val root = runCatching { json.parseToJsonElement(envelopeJson).jsonObject }.getOrNull()
            ?: throw AiParserException("AI 响应格式无法解析")
        root["error"]?.let { errEl ->
            val msg = (errEl as? JsonObject)?.get("message")?.stringOrNull() ?: errEl.toString()
            throw AiParserException("AI 服务返回错误：$msg")
        }
        val firstChoice = root["choices"]?.jsonArrayOrNull()?.firstOrNull() as? JsonObject
            ?: throw AiParserException("AI 响应缺少 choices 字段")
        val finishReason = firstChoice["finish_reason"]?.stringOrNull()?.lowercase()
        if (finishReason == "length") {
            throw AiParserException("输入过长导致 AI 输出被截断，请缩短文本或分批解析")
        }
        val message = firstChoice["message"] as? JsonObject
            ?: throw AiParserException("AI 响应缺少 message 字段")
        val rawContent = message["content"]?.stringOrNull()
        val content = rawContent?.trim().orEmpty()
        if (content.isEmpty()) {
            val reasonHint = if (rawContent != null && rawContent.isNotEmpty()) {
                "AI 仅返回空白字符，请重试或换用本地记账"
            } else {
                "AI 未返回有效内容（content 为空）"
            }
            throw AiParserException(reasonHint)
        }
        return content
    }

    fun stripMarkdownCodeFence(rawContent: String): String {
        val trimmed = rawContent.trim()
        val match = codeFenceRegex.find(trimmed)
        val inner = (match?.groupValues?.getOrNull(1) ?: trimmed).trim()
        if (inner.startsWith("{") && inner.endsWith("}")) return inner
        val start = inner.indexOf('{')
        val end = inner.lastIndexOf('}')
        return if (start >= 0 && end > start) inner.substring(start, end + 1) else inner
    }

    fun parseDraftItems(rawContent: String, context: AiLedgerContext): AiParseResult {
        val cleaned = stripMarkdownCodeFence(rawContent)
        val root = runCatching { json.parseToJsonElement(cleaned).jsonObject }.getOrNull()
            ?: throw AiParserException("AI 返回的 JSON 结构无效，请重试或改用本地记账")

        val globalWarning = root["warning"]?.stringOrNull()?.takeIf { it.isNotBlank() }
        val itemsEl = root["items"]?.jsonArrayOrNull()
        val singleFallback = if (itemsEl == null && (root.containsKey("amount") || root.containsKey("amountExpr"))) {
            JsonArray(listOf(root))
        } else {
            JsonArray(emptyList())
        }
        val rawItems = itemsEl ?: singleFallback

        val warnings = ArrayList<String>()
        globalWarning?.let { warnings.add(it) }
        val result = ArrayList<AiDraftItem>(rawItems.size)

        for (el in rawItems) {
            val obj = el as? JsonObject ?: continue
            val parsed = validateAndMapItem(obj, context)
            if (parsed != null) {
                result.add(parsed)
            } else {
                warnings.add("已忽略一条金额无效或无法识别的草稿项")
            }
        }

        if (result.isEmpty() && warnings.isEmpty()) {
            warnings.add("AI 未识别出可入账的账单条目，请换个说法或改用本地记账")
        }

        return AiParseResult(
            items = result,
            globalWarning = warnings.distinct().joinToString("；").ifBlank { null },
        )
    }

    private fun validateAndMapItem(obj: JsonObject, context: AiLedgerContext): AiDraftItem? {
        val rawExpr = obj["amountExpr"]?.stringOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        val exprMoney = SafeMathEvaluator.evaluateToMoney(rawExpr)
        val fallbackMoney = parseMoney(obj["amount"])?.takeIf { it.isPositive }
        val amount = exprMoney ?: fallbackMoney ?: return null
        val itemWarnings = ArrayList<String>()
        obj["warning"]?.stringOrNull()?.takeIf { it.isNotBlank() }?.let { itemWarnings.add(it) }

        val rawAction = obj["action"]?.stringOrNull()?.trim()?.uppercase().orEmpty()
        val action = when (rawAction) {
            "EXPENSE" -> AiActionType.EXPENSE
            "INCOME" -> AiActionType.INCOME
            "TRANSFER", "REPAYMENT" -> AiActionType.TRANSFER
            "REFUND" -> AiActionType.REFUND
            "REIMBURSEMENT", "REIMBURSE" -> AiActionType.REIMBURSEMENT
            "LEND", "BORROW", "DEBT", "LOAN", "INSTALLMENT" -> {
                itemWarnings.add("暂不支持复杂借贷/分期类型「$rawAction」，已降级为支出草稿，请核对")
                AiActionType.EXPENSE
            }
            "" -> AiActionType.EXPENSE
            else -> {
                itemWarnings.add("未知动作类型「$rawAction」，已按支出处理，请核对")
                AiActionType.EXPENSE
            }
        }
        val finalAction = if (action in context.supportedActions) action else {
            itemWarnings.add("当前账本未启用「${action.label}」，已按支出处理")
            AiActionType.EXPENSE
        }

        val dateStr = obj["date"]?.stringOrNull()?.trim()
        val date = dateStr?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: context.today

        val isIncome = finalAction == AiActionType.INCOME
        val catPool = if (isIncome) context.incomeCategories else context.expenseCategories
        val rawCatId = obj["categoryId"]?.stringOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        val rawCatName = obj["categoryName"]?.stringOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        val resolvedCat = when (finalAction) {
            AiActionType.TRANSFER, AiActionType.REIMBURSEMENT -> null
            else -> {
                val exact = catPool.firstOrNull { rawCatId != null && it.id == rawCatId }
                    ?: catPool.firstOrNull { rawCatName != null && it.name == rawCatName }
                if (exact != null) {
                    exact
                } else {
                    val fallback = catPool.firstOrNull { it.name == "其他" || it.name == "其他收入" }
                        ?: catPool.firstOrNull { it.name.contains("其他") }
                        ?: catPool.firstOrNull()
                    if (rawCatId != null || rawCatName != null) {
                        val badLabel = rawCatName ?: "未知分类"
                        itemWarnings.add("分类「$badLabel」不在账本中，已回退为「${fallback?.name ?: "未分类"}」")
                    }
                    fallback
                }
            }
        }

        val rawAccId = obj["accountId"]?.stringOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        val rawAccName = obj["accountName"]?.stringOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        val resolvedAcc = context.accounts.firstOrNull { rawAccId != null && it.id == rawAccId }
            ?: context.accounts.firstOrNull { rawAccName != null && it.name == rawAccName }
            ?: context.defaultAccountId?.let { defId -> context.accounts.firstOrNull { it.id == defId } }
            ?: context.accounts.firstOrNull()

        val rawToAccId = obj["toAccountId"]?.stringOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        val rawToAccName = obj["toAccountName"]?.stringOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        var resolvedToAcc: AiAccountOption? = null
        if (finalAction == AiActionType.TRANSFER) {
            resolvedToAcc = context.accounts.firstOrNull { rawToAccId != null && it.id == rawToAccId && it.id != resolvedAcc?.id }
                ?: context.accounts.firstOrNull { rawToAccName != null && it.name == rawToAccName && it.id != resolvedAcc?.id }
            if (resolvedToAcc == null) {
                resolvedToAcc = context.accounts.firstOrNull { it.id != resolvedAcc?.id }
                itemWarnings.add("转账缺少有效转入账户，请确认")
            }
        }

        val rawNote = obj["note"]?.stringOrNull()?.trim().orEmpty()
        val note = MarkdownReviewSummaryGenerator.sanitizeSensitiveText(rawNote)
            .ifBlank { resolvedCat?.name ?: finalAction.label }
        val refundKw = if (finalAction == AiActionType.REFUND) {
            obj["refundKeyword"]?.stringOrNull()?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { MarkdownReviewSummaryGenerator.sanitizeSensitiveText(it) }
                ?.takeIf { it.isNotEmpty() }
        } else null

        return AiDraftItem(
            action = finalAction,
            amount = amount,
            date = date,
            categoryId = resolvedCat?.id,
            categoryName = resolvedCat?.name,
            accountId = resolvedAcc?.id,
            accountName = resolvedAcc?.name,
            toAccountId = resolvedToAcc?.id,
            toAccountName = resolvedToAcc?.name,
            note = note,
            warning = itemWarnings.distinct().joinToString("；").ifBlank { null },
            amountExpr = if (exprMoney != null) rawExpr else null,
            refundKeyword = refundKw,
        )
    }

    private fun parseMoney(element: JsonElement?): Money? {
        val raw = when (element) {
            is JsonPrimitive -> element.contentOrNull
            else -> null
        }?.trim() ?: return null
        val cleaned = raw.replace("¥", "").replace("￥", "").replace(",", "").replace("元", "").trim()
        return Money.parse(cleaned)?.absolute
    }

    private fun JsonElement.stringOrNull(): String? = when (this) {
        is JsonNull -> null
        is JsonPrimitive -> this.contentOrNull
        else -> null
    }

    private fun JsonElement.jsonArrayOrNull(): JsonArray? = this as? JsonArray
}

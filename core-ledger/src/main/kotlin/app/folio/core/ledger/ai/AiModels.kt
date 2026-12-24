package app.folio.core.ledger.ai

import app.folio.core.ledger.Money
import app.folio.core.ledger.UuidV7
import java.net.URI
import java.time.LocalDate

enum class AiActionType(val label: String, val description: String) {
    EXPENSE("支出", "日常消费支出"),
    INCOME("收入", "工资/奖金/副业等收入"),
    TRANSFER("转账", "本人账户间互转，不计收支"),
    REFUND("退款", "退款回冲原支出分类，不虚增收入"),
    REIMBURSEMENT("报销", "待报销垫付挂账，不计个人日常支出"),
}

enum class AiRoutingTier {
    LOCAL_ONLY,
    SOFT_REVIEW,
    TAKEOVER,
}

data class RefundCandidate(
    val txId: String,
    val title: String,
    val date: LocalDate,
    val amount: Money,
    val categoryId: String?,
    val categoryName: String?,
    val accountName: String?,
)

data class AiConfig(
    val baseUrl: String = DEFAULT_BASE_URL,
    val model: String = DEFAULT_MODEL,
    val apiKey: String = "",
    val enabled: Boolean = true,
) {
    val isConfigured: Boolean
        get() = apiKey.isNotBlank() && baseUrl.isNotBlank() && model.isNotBlank()

    val isActive: Boolean
        get() = isConfigured && enabled

    fun normalizedBaseUrl(): String = baseUrl.trim().trimEnd('/')

    fun chatCompletionsUrl(): String {
        val raw = normalizedBaseUrl()
        if (raw.isEmpty()) return "$DEFAULT_BASE_URL/chat/completions"
        if (raw.endsWith("/chat/completions")) return raw
        if (VERSION_SUFFIX_REGEX.containsMatchIn(raw)) return "$raw/chat/completions"
        val host = runCatching { URI(raw).host?.lowercase() }.getOrNull().orEmpty()
        return if (host.endsWith("deepseek.com") || host == "127.0.0.1" || host == "localhost") {
            "$raw/chat/completions"
        } else {
            "$raw/v1/chat/completions"
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://api.deepseek.com"
        const val DEFAULT_MODEL = "deepseek-flash"
        private val VERSION_SUFFIX_REGEX = Regex("/v\\d+$", RegexOption.IGNORE_CASE)
    }
}

data class AiCategoryOption(
    val id: String,
    val name: String,
    val isIncome: Boolean,
    val parentId: String? = null,
)

data class AiAccountOption(
    val id: String,
    val name: String,
    val isLiability: Boolean = false,
)

data class AiLedgerContext(
    val today: LocalDate,
    val expenseCategories: List<AiCategoryOption>,
    val incomeCategories: List<AiCategoryOption>,
    val accounts: List<AiAccountOption>,
    val defaultAccountId: String?,
    val supportedActions: List<AiActionType> = AiActionType.entries,
)

data class AiDraftItem(
    val id: String = UuidV7.next(),
    val action: AiActionType,
    val amount: Money,
    val date: LocalDate,
    val categoryId: String? = null,
    val categoryName: String? = null,
    val accountId: String? = null,
    val accountName: String? = null,
    val toAccountId: String? = null,
    val toAccountName: String? = null,
    val note: String = "",
    val warning: String? = null,
    val amountExpr: String? = null,
    val refundKeyword: String? = null,
    val linkedTxId: String? = null,
)

data class AiParseResult(
    val items: List<AiDraftItem>,
    val globalWarning: String? = null,
)

data class AiConnectionResult(
    val ok: Boolean,
    val message: String,
    val latencyMs: Long,
)

data class AiHttpResponse(
    val statusCode: Int,
    val body: String,
)

class AiParserException(
    message: String,
    val statusCode: Int? = null,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

interface AiTransport {
    fun postJson(
        url: String,
        bearerToken: String,
        bodyJson: String,
        connectTimeoutMs: Int = 12_000,
        readTimeoutMs: Int = 30_000,
    ): AiHttpResponse
}

interface AiBillParser {
    fun parse(input: String, context: AiLedgerContext, config: AiConfig): AiParseResult
    fun testConnection(config: AiConfig): AiConnectionResult
}

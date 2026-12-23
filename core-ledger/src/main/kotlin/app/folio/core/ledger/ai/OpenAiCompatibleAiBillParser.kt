package app.folio.core.ledger.ai

import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

class HttpUrlConnectionAiTransport : AiTransport {
    override fun postJson(
        url: String,
        bearerToken: String,
        bodyJson: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
    ): AiHttpResponse {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer $bearerToken")
        }
        return try {
            val payload = bodyJson.toByteArray(StandardCharsets.UTF_8)
            conn.setFixedLengthStreamingMode(payload.size)
            conn.outputStream.use { it.write(payload) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val body = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            AiHttpResponse(statusCode = code, body = body)
        } finally {
            conn.disconnect()
        }
    }
}

class OpenAiCompatibleAiBillParser(
    private val transport: AiTransport = HttpUrlConnectionAiTransport(),
) : AiBillParser {

    override fun parse(input: String, context: AiLedgerContext, config: AiConfig): AiParseResult {
        if (!config.isConfigured) {
            throw AiParserException("尚未配置 AI API Key")
        }
        val trimmedInput = input.trim()
        if (trimmedInput.isEmpty()) {
            return AiParseResult(emptyList(), "输入内容为空")
        }
        val url = config.chatCompletionsUrl()
        val useThinking = AiPromptAndJsonCodec.isOfficialDeepSeekHost(config)
        val body = AiPromptAndJsonCodec.buildChatRequestBody(trimmedInput, context, config, includeThinkingParams = useThinking)
        var response = executePost(url, config.apiKey.trim(), body)

        // Automatic downgrade retry when HTTP 400 rejects DeepSeek-specific extension fields.
        if (response.statusCode == 400 && useThinking) {
            val fallbackBody = AiPromptAndJsonCodec.buildChatRequestBody(
                trimmedInput, context, config, includeThinkingParams = false,
            )
            response = executePost(url, config.apiKey.trim(), fallbackBody)
        }

        ensureSuccess(response, config.apiKey)
        val content = AiPromptAndJsonCodec.extractAssistantContent(response.body)
        return AiPromptAndJsonCodec.parseDraftItems(content, context)
    }

    override fun testConnection(config: AiConfig): AiConnectionResult {
        if (!config.isConfigured) {
            return AiConnectionResult(false, "请先填写 Base URL、模型名称与 API Key", 0L)
        }
        val started = System.currentTimeMillis()
        val url = config.chatCompletionsUrl()
        val useThinking = AiPromptAndJsonCodec.isOfficialDeepSeekHost(config)
        val body = AiPromptAndJsonCodec.buildPingRequestBody(config, includeThinkingParams = useThinking)
        return try {
            var response = transport.postJson(url, config.apiKey.trim(), body, connectTimeoutMs = 10_000, readTimeoutMs = 15_000)
            if (response.statusCode == 400 && useThinking) {
                val fallbackBody = AiPromptAndJsonCodec.buildPingRequestBody(config, includeThinkingParams = false)
                response = transport.postJson(url, config.apiKey.trim(), fallbackBody, connectTimeoutMs = 10_000, readTimeoutMs = 15_000)
            }
            val latency = (System.currentTimeMillis() - started).coerceAtLeast(1L)
            if (response.statusCode in 200..299) {
                AiPromptAndJsonCodec.extractAssistantContent(response.body)
                AiConnectionResult(true, "连接成功（${config.model.trim()} · ${latency}ms）", latency)
            } else {
                AiConnectionResult(false, formatHttpError(response.statusCode), latency)
            }
        } catch (e: AiParserException) {
            AiConnectionResult(false, redactKey(e.message ?: "响应异常", config.apiKey), System.currentTimeMillis() - started)
        } catch (_: Exception) {
            AiConnectionResult(false, "无法连接服务，请检查 Base URL 与网络", System.currentTimeMillis() - started)
        }
    }

    private fun executePost(url: String, token: String, body: String): AiHttpResponse = try {
        transport.postJson(url, token, body)
    } catch (e: Exception) {
        throw AiParserException("网络未连接，已为你切换为直接记账", cause = e)
    }

    private fun ensureSuccess(response: AiHttpResponse, apiKey: String) {
        if (response.statusCode in 200..299) return
        val hint = try {
            AiPromptAndJsonCodec.extractAssistantContent(response.body)
            formatHttpError(response.statusCode)
        } catch (e: AiParserException) {
            val safeMsg = redactKey(e.message.orEmpty(), apiKey)
            if (safeMsg.startsWith("AI 服务返回错误")) safeMsg else formatHttpError(response.statusCode)
        }
        throw AiParserException(hint, statusCode = response.statusCode)
    }

    private fun formatHttpError(code: Int): String = when (code) {
        401, 403 -> "API Key 无效或无权限（HTTP $code）"
        404 -> "接口地址或模型名称不存在（HTTP 404）"
        429 -> "请求过于频繁或余额不足（HTTP 429）"
        in 500..599 -> "AI 服务暂时异常（HTTP $code）"
        else -> "请求失败（HTTP $code）"
    }

    private fun redactKey(text: String, apiKey: String): String {
        val key = apiKey.trim()
        return if (key.length >= 6) text.replace(key, "[已脱敏]") else text
    }
}

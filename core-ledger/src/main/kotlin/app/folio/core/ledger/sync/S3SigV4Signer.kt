package app.folio.core.ledger.sync

import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.TreeMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class S3EndpointSpec(
    val scheme: String,
    val host: String,
    val hostHeader: String,
    val basePathPrefix: String,
    val objectUrlPrefix: String,
)

data class S3SignedRequest(
    val url: String,
    val method: String,
    val headers: Map<String, String>,
    val payloadHashHex: String,
)

object S3SigV4Signer {
    private const val ALGORITHM = "AWS4-HMAC-SHA256"
    private const val SERVICE = "s3"
    private const val TERMINATOR = "aws4_request"
    private val AMZ_DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)
    private val DATE_STAMP_FMT = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC)

    fun parseEndpoint(rawEndpoint: String, bucket: String, pathStyle: Boolean): S3EndpointSpec {
        val cleanBucket = bucket.trim().trim('/')
        require(cleanBucket.isNotEmpty()) { "Bucket 名称不能为空" }
        val trimmed = rawEndpoint.trim().trimEnd('/')
        require(trimmed.isNotEmpty()) { "Endpoint 不能为空" }
        val withScheme = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val uri = URI(withScheme)
        val scheme = uri.scheme?.lowercase() ?: "https"
        val rawHost = uri.host ?: throw IllegalArgumentException("无法解析 Endpoint 主机名")
        val port = uri.port
        val rawPath = (uri.rawPath ?: "").trim('/')
        val portSuffix = if (port > 0 && !((scheme == "https" && port == 443) || (scheme == "http" && port == 80))) {
            ":$port"
        } else {
            ""
        }
        val alreadyVirtualHosted = rawHost.startsWith("$cleanBucket.", ignoreCase = true)
        return if (pathStyle) {
            val prefix = listOf(rawPath, cleanBucket).filter { it.isNotEmpty() }.joinToString("/")
            val hostHeader = "$rawHost$portSuffix"
            S3EndpointSpec(
                scheme = scheme,
                host = rawHost,
                hostHeader = hostHeader,
                basePathPrefix = "/$prefix",
                objectUrlPrefix = "$scheme://$hostHeader/$prefix",
            )
        } else {
            val virtualHost = if (alreadyVirtualHosted) rawHost else "$cleanBucket.$rawHost"
            val hostHeader = "$virtualHost$portSuffix"
            val basePrefix = if (rawPath.isEmpty()) "" else "/$rawPath"
            S3EndpointSpec(
                scheme = scheme,
                host = virtualHost,
                hostHeader = hostHeader,
                basePathPrefix = basePrefix,
                objectUrlPrefix = "$scheme://$hostHeader$basePrefix",
            )
        }
    }

    fun signRequest(
        method: String,
        endpointSpec: S3EndpointSpec,
        objectKey: String?,
        queryParams: Map<String, String> = emptyMap(),
        extraHeaders: Map<String, String> = emptyMap(),
        payload: ByteArray = ByteArray(0),
        accessKeyId: String,
        secretAccessKey: String,
        region: String,
        now: Instant = Instant.now(),
    ): S3SignedRequest {
        val cleanRegion = region.trim().ifEmpty { "us-east-1" }
        val amzDate = AMZ_DATE_FMT.format(now)
        val dateStamp = DATE_STAMP_FMT.format(now)
        val payloadHash = sha256Hex(payload)

        val encodedKey = objectKey?.trim('/')?.takeIf { it.isNotEmpty() }?.let(::encodePathSegments)
        val canonicalUri = when {
            encodedKey != null -> "${endpointSpec.basePathPrefix}/$encodedKey"
            endpointSpec.basePathPrefix.isEmpty() -> "/"
            else -> "${endpointSpec.basePathPrefix}/"
        }.replace(Regex("/+"), "/")

        val canonicalQuery = queryParams.entries
            .sortedWith(compareBy({ encodeRfc3986(it.key) }, { encodeRfc3986(it.value) }))
            .joinToString("&") { "${encodeRfc3986(it.key)}=${encodeRfc3986(it.value)}" }

        val headersToSign = TreeMap<String, String>(String.CASE_INSENSITIVE_ORDER)
        headersToSign["host"] = endpointSpec.hostHeader
        headersToSign["x-amz-content-sha256"] = payloadHash
        headersToSign["x-amz-date"] = amzDate
        extraHeaders.forEach { (k, v) ->
            headersToSign[k.lowercase()] = v.trim().replace(Regex("\\s+"), " ")
        }

        val sortedHeaderKeys = headersToSign.keys.map { it.lowercase() }.sorted()
        val canonicalHeaders = sortedHeaderKeys.joinToString("\n", postfix = "\n") { "$it:${headersToSign[it]}" }
        val signedHeaders = sortedHeaderKeys.joinToString(";")

        val canonicalRequest = buildString {
            append(method.uppercase()).append('\n')
            append(canonicalUri).append('\n')
            append(canonicalQuery).append('\n')
            append(canonicalHeaders).append('\n')
            append(signedHeaders).append('\n')
            append(payloadHash)
        }

        val credentialScope = "$dateStamp/$cleanRegion/$SERVICE/$TERMINATOR"
        val stringToSign = buildString {
            append(ALGORITHM).append('\n')
            append(amzDate).append('\n')
            append(credentialScope).append('\n')
            append(sha256Hex(canonicalRequest.toByteArray(StandardCharsets.UTF_8)))
        }

        val signingKey = deriveSigningKey(secretAccessKey, dateStamp, cleanRegion, SERVICE)
        val signature = hmacSha256(signingKey, stringToSign).toHex()
        val authorization = "$ALGORITHM Credential=${accessKeyId.trim()}/$credentialScope, SignedHeaders=$signedHeaders, Signature=$signature"

        val finalHeaders = LinkedHashMap<String, String>()
        finalHeaders["Host"] = endpointSpec.hostHeader
        finalHeaders["x-amz-date"] = amzDate
        finalHeaders["x-amz-content-sha256"] = payloadHash
        finalHeaders["Authorization"] = authorization
        extraHeaders.forEach { (k, v) -> finalHeaders[k] = v }

        val url = buildString {
            append(endpointSpec.scheme).append("://").append(endpointSpec.hostHeader).append(canonicalUri)
            if (canonicalQuery.isNotEmpty()) append('?').append(canonicalQuery)
        }
        return S3SignedRequest(url, method.uppercase(), finalHeaders, payloadHash)
    }

    fun deriveSigningKey(secretKey: String, dateStamp: String, region: String, service: String): ByteArray {
        val kSecret = "AWS4$secretKey".toByteArray(StandardCharsets.UTF_8)
        val kDate = hmacSha256(kSecret, dateStamp)
        val kRegion = hmacSha256(kDate, region)
        val kService = hmacSha256(kRegion, service)
        return hmacSha256(kService, TERMINATOR)
    }

    fun sha256Hex(data: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(data).toHex()

    fun encodePathSegments(path: String): String =
        path.split('/').joinToString("/") { encodeRfc3986(it) }

    fun encodeRfc3986(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())
            .replace("+", "%20")
            .replace("*", "%2A")
            .replace("%7E", "~")

    private fun hmacSha256(key: ByteArray, data: String): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            doFinal(data.toByteArray(StandardCharsets.UTF_8))
        }

    private fun ByteArray.toHex(): String {
        val chars = CharArray(size * 2)
        val digits = "0123456789abcdef"
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            chars[i * 2] = digits[v ushr 4]
            chars[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(chars)
    }
}

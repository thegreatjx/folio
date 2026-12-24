package app.folio.core.ledger.sync

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.Base64
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

class WebDavBackupProvider(
    private val baseUrl: String,
    private val username: String,
    private val password: String,
    private val connectTimeoutMs: Int = 12_000,
    private val readTimeoutMs: Int = 25_000,
    private val maxDownloadBytes: Long = BoundedIo.MAX_BACKUP_BYTES,
) : CloudBackupProvider {
    override val protocol: CloudProtocol = CloudProtocol.WEBDAV

    private val normalizedBase: String = normalizeBaseUrl(baseUrl)
    private val authHeader: String = "Basic " + Base64.getEncoder()
        .encodeToString("$username:$password".toByteArray(StandardCharsets.UTF_8))

    override fun testConnection(): CloudConnectionCheckResult {
        val started = System.currentTimeMillis()
        return try {
            val conn = openConn(normalizedBase, "OPTIONS")
            val code = conn.responseCode
            val latency = System.currentTimeMillis() - started
            conn.disconnect()
            when (code) {
                in 200..299, 207 -> CloudConnectionCheckResult(true, "WebDAV 连接正常", latency)
                401, 403 -> CloudConnectionCheckResult(false, "账号或应用密码校验失败（HTTP $code）", latency)
                405 -> testViaPropfind(started)
                else -> CloudConnectionCheckResult(false, "WebDAV 响应异常（HTTP $code）", latency)
            }
        } catch (e: Exception) {
            CloudConnectionCheckResult(false, "连接失败：${e.message ?: "请检查地址与网络"}", System.currentTimeMillis() - started)
        }
    }

    private fun testViaPropfind(started: Long): CloudConnectionCheckResult {
        val code = sendWebDavMethod(normalizedBase, "PROPFIND", mapOf("Depth" to "0"))
        val latency = System.currentTimeMillis() - started
        return when {
            code in 200..299 || code == 207 -> CloudConnectionCheckResult(true, "WebDAV 连接正常", latency)
            code == 401 || code == 403 -> CloudConnectionCheckResult(false, "账号或应用密码校验失败（HTTP $code）", latency)
            else -> CloudConnectionCheckResult(false, "WebDAV 响应异常（HTTP $code）", latency)
        }
    }

    override fun uploadObject(path: String, data: ByteArray, contentType: String) {
        ensureDirectories(CloudSyncPaths.parentDir(path))
        val targetUrl = buildUrl(path)
        val conn = openConn(targetUrl, "PUT")
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", contentType)
        conn.setFixedLengthStreamingMode(data.size)
        try {
            conn.outputStream.use { it.write(data) }
            val code = conn.responseCode
            if (code !in 200..299) {
                throw CloudSyncException(formatHttpError("上传失败", code), code)
            }
        } catch (e: CloudSyncException) {
            throw e
        } catch (e: Exception) {
            throw CloudSyncException("WebDAV 上传失败：${e.message ?: "网络异常"}", cause = e)
        } finally {
            conn.disconnect()
        }
    }

    override fun downloadObject(path: String): ByteArray? {
        val conn = openConn(buildUrl(path), "GET")
        return try {
            val code = conn.responseCode
            when (code) {
                in 200..299 -> {
                    val declaredLen = conn.contentLengthLong.takeIf { it >= 0L }
                    conn.inputStream.use {
                        BoundedIo.readBytesLimited(it, maxDownloadBytes, declaredLength = declaredLen, label = "云端快照")
                    }
                }
                404 -> null
                else -> throw CloudSyncException(formatHttpError("下载失败", code), code)
            }
        } catch (e: CloudSyncException) {
            throw e
        } catch (e: PayloadTooLargeException) {
            throw CloudSyncException(e.message ?: BoundedIo.limitExceededMessage(maxDownloadBytes, "云端快照"), cause = e)
        } catch (e: Exception) {
            throw CloudSyncException("WebDAV 下载失败：${e.message ?: "网络异常"}", cause = e)
        } finally {
            conn.disconnect()
        }
    }

    override fun headObject(path: String): RemoteObjectMeta? {
        val url = buildUrl(path)
        val conn = openConn(url, "HEAD")
        val fallbackToPropfind: Boolean
        try {
            val code = conn.responseCode
            when (code) {
                in 200..299 -> return RemoteObjectMeta(
                    path = path,
                    contentLength = conn.contentLengthLong.takeIf { it >= 0L },
                    lastModified = conn.getHeaderField("Last-Modified"),
                    etag = conn.getHeaderField("ETag"),
                )
                404 -> return null
                405 -> fallbackToPropfind = true
                else -> throw CloudSyncException(formatHttpError("检查远端快照失败", code), code)
            }
        } catch (e: CloudSyncException) {
            throw e
        } catch (e: Exception) {
            throw CloudSyncException("WebDAV 检查远端快照失败：${e.message ?: "网络异常"}", cause = e)
        } finally {
            conn.disconnect()
        }
        if (fallbackToPropfind) {
            return probeViaPropfind(path, url)
        }
        return null
    }

    private fun probeViaPropfind(path: String, url: String): RemoteObjectMeta? = try {
        val resp = sendWebDavRequest(url, "PROPFIND", mapOf("Depth" to "0"), readBody = true)
        when {
            resp.statusCode == 404 -> null
            resp.statusCode in 200..299 || resp.statusCode == 207 -> {
                val body = resp.bodyText
                if (resp.statusCode == 207 && body.contains(" 404 ") && !body.contains(" 200 ")) {
                    null
                } else {
                    val etag = resp.headers["etag"] ?: extractXmlTagValue(body, "getetag")
                    val lastModified = resp.headers["last-modified"] ?: extractXmlTagValue(body, "getlastmodified")
                    val contentLength = extractXmlTagValue(body, "getcontentlength")?.toLongOrNull()
                        ?: resp.headers["content-length"]?.toLongOrNull()
                    RemoteObjectMeta(
                        path = path,
                        contentLength = contentLength,
                        lastModified = lastModified,
                        etag = etag,
                    )
                }
            }
            else -> throw CloudSyncException(formatHttpError("检查远端快照失败", resp.statusCode), resp.statusCode)
        }
    } catch (e: CloudSyncException) {
        throw e
    } catch (e: Exception) {
        throw CloudSyncException("WebDAV 检查远端快照失败：${e.message ?: "网络异常"}", cause = e)
    }

    private fun ensureDirectories(dirPath: String?) {
        if (dirPath.isNullOrBlank()) return
        val segments = dirPath.trim('/').split('/').filter { it.isNotEmpty() }
        var current = ""
        for (segment in segments) {
            current = if (current.isEmpty()) segment else "$current/$segment"
            val code = try {
                sendWebDavMethod(buildUrl(current) + "/", "MKCOL")
            } catch (_: Exception) {
                // Ignore transient MKCOL quirk; subsequent PUT reports authoritative error
                continue
            }
            if (code == 401 || code == 403) {
                throw CloudSyncException(formatHttpError("创建目录无权限", code), code)
            }
        }
    }

    private data class RawWebDavResponse(
        val statusCode: Int,
        val headers: Map<String, String>,
        val bodyText: String,
    )

    private fun sendWebDavMethod(
        urlStr: String,
        method: String,
        extraHeaders: Map<String, String> = emptyMap(),
    ): Int = sendWebDavRequest(urlStr, method, extraHeaders, readBody = false).statusCode

    private fun sendWebDavRequest(
        urlStr: String,
        method: String,
        extraHeaders: Map<String, String> = emptyMap(),
        readBody: Boolean = false,
    ): RawWebDavResponse {
        val uri = URI(urlStr)
        val isHttps = uri.scheme.equals("https", ignoreCase = true)
        val host = uri.host ?: throw CloudSyncException("无效的 WebDAV 主机名")
        val port = if (uri.port > 0) uri.port else if (isHttps) 443 else 80
        val defaultPort = (isHttps && port == 443) || (!isHttps && port == 80)
        val hostHeader = if (defaultPort) host else "$host:$port"
        val rawPath = (uri.rawPath?.takeIf { it.isNotEmpty() } ?: "/") +
            (uri.rawQuery?.let { "?$it" } ?: "")

        val socket = createConfiguredSocket(host, port, isHttps)
        socket.use { sock ->
            val req = buildString {
                append("$method $rawPath HTTP/1.1\r\n")
                append("Host: $hostHeader\r\n")
                append("Authorization: $authHeader\r\n")
                append("User-Agent: ShiliLedger/1.0\r\n")
                extraHeaders.forEach { (k, v) -> append("$k: $v\r\n") }
                append("Content-Length: 0\r\n")
                append("Connection: close\r\n\r\n")
            }
            sock.getOutputStream().apply {
                write(req.toByteArray(StandardCharsets.ISO_8859_1))
                flush()
            }
            val input = BufferedInputStream(sock.getInputStream())
            val statusLine = readHeaderLine(input) ?: throw CloudSyncException("WebDAV 无响应")
            val match = Regex("^HTTP/\\d\\.\\d\\s+(\\d{3})").find(statusLine)
                ?: throw CloudSyncException("无法解析 WebDAV 响应：$statusLine")
            val statusCode = match.groupValues[1].toInt()
            val headers = LinkedHashMap<String, String>()
            while (true) {
                val line = readHeaderLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }
            }
            val bodyText = if (readBody) {
                val declared = headers["content-length"]?.toLongOrNull()
                val bytes = if (declared == 0L) {
                    ByteArray(0)
                } else if (declared != null && declared > 0L) {
                    readExactLimited(input, declared, BoundedIo.MAX_ERROR_BODY_BYTES)
                } else {
                    BoundedIo.readBytesLimited(input, BoundedIo.MAX_ERROR_BODY_BYTES, label = "WebDAV 响应")
                }
                String(bytes, StandardCharsets.UTF_8)
            } else {
                ""
            }
            return RawWebDavResponse(statusCode, headers, bodyText)
        }
    }

    private fun readHeaderLine(input: BufferedInputStream): String? {
        val out = ByteArrayOutputStream(128)
        var sawAny = false
        while (true) {
            val b = input.read()
            if (b == -1) return if (sawAny) out.toString(StandardCharsets.ISO_8859_1.name()).trimEnd('\r') else null
            sawAny = true
            if (b == '\n'.code) {
                return out.toString(StandardCharsets.ISO_8859_1.name()).trimEnd('\r')
            }
            if (out.size() >= 8192) throw CloudSyncException("WebDAV 响应头过长")
            out.write(b)
        }
    }

    private fun readExactLimited(input: BufferedInputStream, declared: Long, maxBytes: Long): ByteArray {
        if (declared > maxBytes) {
            throw PayloadTooLargeException(maxBytes, BoundedIo.limitExceededMessage(maxBytes, "WebDAV 响应"))
        }
        val expected = declared.toInt()
        val buf = ByteArray(expected)
        var offset = 0
        while (offset < expected) {
            val read = input.read(buf, offset, expected - offset)
            if (read == -1) break
            offset += read
        }
        return if (offset == expected) buf else buf.copyOf(offset)
    }

    private fun extractXmlTagValue(xml: String, localTag: String): String? {
        val regex = Regex("<(?:[A-Za-z0-9_.-]+:)?$localTag\\b[^>]*>([^<]+)</(?:[A-Za-z0-9_.-]+:)?$localTag>", RegexOption.IGNORE_CASE)
        return regex.find(xml)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun createConfiguredSocket(host: String, port: Int, isHttps: Boolean): Socket {
        val raw = Socket().apply {
            connect(InetSocketAddress(host, port), connectTimeoutMs)
            soTimeout = readTimeoutMs
        }
        if (!isHttps) return raw
        val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
        return (sslFactory.createSocket(raw, host, port, true) as SSLSocket).apply {
            soTimeout = readTimeoutMs
            sslParameters = sslParameters.apply {
                endpointIdentificationAlgorithm = "HTTPS"
            }
            startHandshake()
        }
    }

    private fun openConn(url: String, method: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            useCaches = false
            setRequestProperty("Authorization", authHeader)
            setRequestProperty("User-Agent", "ShiliLedger/1.0")
        }

    private fun buildUrl(path: String): String {
        val encoded = S3SigV4Signer.encodePathSegments(path.trim('/'))
        return "$normalizedBase$encoded"
    }

    private fun formatHttpError(prefix: String, code: Int): String = when (code) {
        401, 403 -> "$prefix：账号或密码错误，或无目录写入权限（HTTP $code）"
        404 -> "$prefix：远端目录不存在（HTTP 404）"
        409 -> "$prefix：远端父目录缺失或存在冲突（HTTP 409）"
        507 -> "$prefix：网盘空间不足（HTTP 507）"
        else -> "$prefix（HTTP $code）"
    }

    companion object {
        fun normalizeBaseUrl(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            require(trimmed.isNotEmpty()) { "WebDAV 地址不能为空" }
            val withScheme = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
                trimmed
            } else {
                "https://$trimmed"
            }
            return "$withScheme/"
        }
    }
}

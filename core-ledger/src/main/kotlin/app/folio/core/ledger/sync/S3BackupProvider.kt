package app.folio.core.ledger.sync

import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

class S3BackupProvider(
    endpoint: String,
    bucket: String,
    private val region: String,
    private val accessKeyId: String,
    private val secretAccessKey: String,
    pathStyle: Boolean,
    private val connectTimeoutMs: Int = 12_000,
    private val readTimeoutMs: Int = 25_000,
    private val maxDownloadBytes: Long = BoundedIo.MAX_BACKUP_BYTES,
) : CloudBackupProvider {
    override val protocol: CloudProtocol = CloudProtocol.S3

    private val endpointSpec: S3EndpointSpec = S3SigV4Signer.parseEndpoint(endpoint, bucket, pathStyle)

    override fun testConnection(): CloudConnectionCheckResult {
        val started = System.currentTimeMillis()
        return try {
            val signed = S3SigV4Signer.signRequest(
                method = "GET",
                endpointSpec = endpointSpec,
                objectKey = null,
                queryParams = mapOf("list-type" to "2", "max-keys" to "1"),
                accessKeyId = accessKeyId,
                secretAccessKey = secretAccessKey,
                region = region,
            )
            val conn = openConn(signed)
            try {
                val code = conn.responseCode
                val latency = System.currentTimeMillis() - started
                if (code in 200..299) {
                    CloudConnectionCheckResult(true, "对象存储连接正常", latency)
                } else {
                    val detail = extractS3Error(conn)
                    CloudConnectionCheckResult(false, formatS3Error("连接失败", code, detail), latency)
                }
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            CloudConnectionCheckResult(false, "连接失败：${e.message ?: "请检查 Endpoint 与网络"}", System.currentTimeMillis() - started)
        }
    }

    override fun uploadObject(path: String, data: ByteArray, contentType: String) {
        val signed = S3SigV4Signer.signRequest(
            method = "PUT",
            endpointSpec = endpointSpec,
            objectKey = path,
            extraHeaders = mapOf("Content-Type" to contentType),
            payload = data,
            accessKeyId = accessKeyId,
            secretAccessKey = secretAccessKey,
            region = region,
        )
        val conn = openConn(signed).apply {
            doOutput = true
            setFixedLengthStreamingMode(data.size)
        }
        try {
            conn.outputStream.use { it.write(data) }
            val code = conn.responseCode
            if (code !in 200..299) {
                throw CloudSyncException(formatS3Error("上传失败", code, extractS3Error(conn)), code)
            }
        } catch (e: CloudSyncException) {
            throw e
        } catch (e: Exception) {
            throw CloudSyncException("S3 上传失败：${e.message ?: "网络异常"}", cause = e)
        } finally {
            conn.disconnect()
        }
    }

    override fun downloadObject(path: String): ByteArray? {
        val signed = S3SigV4Signer.signRequest(
            method = "GET",
            endpointSpec = endpointSpec,
            objectKey = path,
            accessKeyId = accessKeyId,
            secretAccessKey = secretAccessKey,
            region = region,
        )
        val conn = openConn(signed)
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
                else -> throw CloudSyncException(formatS3Error("下载失败", code, extractS3Error(conn)), code)
            }
        } catch (e: CloudSyncException) {
            throw e
        } catch (e: PayloadTooLargeException) {
            throw CloudSyncException(e.message ?: BoundedIo.limitExceededMessage(maxDownloadBytes, "云端快照"), cause = e)
        } catch (e: Exception) {
            throw CloudSyncException("S3 下载失败：${e.message ?: "网络异常"}", cause = e)
        } finally {
            conn.disconnect()
        }
    }

    override fun headObject(path: String): RemoteObjectMeta? {
        val signed = S3SigV4Signer.signRequest(
            method = "HEAD",
            endpointSpec = endpointSpec,
            objectKey = path,
            accessKeyId = accessKeyId,
            secretAccessKey = secretAccessKey,
            region = region,
        )
        val conn = openConn(signed)
        return try {
            val code = conn.responseCode
            when (code) {
                in 200..299 -> RemoteObjectMeta(
                    path = path,
                    contentLength = conn.contentLengthLong.takeIf { it >= 0L },
                    lastModified = conn.getHeaderField("Last-Modified"),
                    etag = conn.getHeaderField("ETag"),
                )
                404 -> null
                else -> throw CloudSyncException(formatS3Error("检查远端快照失败", code, extractS3Error(conn)), code)
            }
        } catch (e: CloudSyncException) {
            throw e
        } catch (e: Exception) {
            throw CloudSyncException("S3 检查远端快照失败：${e.message ?: "网络异常"}", cause = e)
        } finally {
            conn.disconnect()
        }
    }

    private fun openConn(signed: S3SignedRequest): HttpURLConnection =
        (URL(signed.url).openConnection() as HttpURLConnection).apply {
            requestMethod = signed.method
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            useCaches = false
            signed.headers.forEach { (k, v) ->
                if (!k.equals("Host", ignoreCase = true)) {
                    setRequestProperty(k, v)
                }
            }
            setRequestProperty("User-Agent", "ShiliLedger/1.0")
        }

    private fun extractS3Error(conn: HttpURLConnection): String? {
        val text = runCatching {
            conn.errorStream?.use {
                String(BoundedIo.readBytesLimited(it, BoundedIo.MAX_ERROR_BODY_BYTES, label = "错误响应"), StandardCharsets.UTF_8)
            }
        }.getOrNull() ?: return null
        val code = Regex("<Code>([^<]+)</Code>").find(text)?.groupValues?.get(1)
        val msg = Regex("<Message>([^<]+)</Message>").find(text)?.groupValues?.get(1)
        return when {
            code != null && msg != null -> "$code: $msg"
            code != null -> code
            msg != null -> msg
            else -> null
        }
    }

    private fun formatS3Error(prefix: String, code: Int, detail: String?): String = when {
        detail?.contains("PathStyleDomainForbidden", ignoreCase = true) == true ->
            "$prefix：该 Bucket 不支持 Path-Style，请关闭「Path-Style 路径风格」"
        code == 403 -> "$prefix：签名或权限被拒（HTTP 403${detail?.let { " · $it" } ?: ""}）"
        code == 404 -> "$prefix：Bucket 或对象不存在（HTTP 404）"
        detail != null -> "$prefix（HTTP $code · $detail）"
        else -> "$prefix（HTTP $code）"
    }
}

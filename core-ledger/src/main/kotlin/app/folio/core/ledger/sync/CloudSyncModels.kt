package app.folio.core.ledger.sync

import java.security.SecureRandom
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

enum class CloudProtocol(val label: String) {
    WEBDAV("WebDAV"),
    S3("通用 S3 / COS"),
}

enum class S3Preset(
    val label: String,
    val defaultEndpointHint: String,
    val defaultRegionHint: String,
    val defaultPathStyle: Boolean,
) {
    TENCENT_COS("腾讯云 COS", "cos.ap-shanghai.myqcloud.com", "ap-shanghai", false),
    ALIYUN_OSS("阿里云 OSS", "oss-cn-hangzhou.aliyuncs.com", "cn-hangzhou", false),
    CLOUDFLARE_R2("Cloudflare R2", "<account>.r2.cloudflarestorage.com", "auto", false),
    CUSTOM("自定义 S3 / MinIO", "https://s3.example.com", "us-east-1", true),
}

data class CloudSyncConfig(
    val protocol: CloudProtocol = CloudProtocol.WEBDAV,
    val s3Preset: S3Preset = S3Preset.TENCENT_COS,
    val webDavUrl: String = "",
    val webDavUsername: String = "",
    val webDavPassword: String = "",
    val s3Endpoint: String = "",
    val s3Region: String = "ap-shanghai",
    val s3Bucket: String = "",
    val s3AccessKeyId: String = "",
    val s3SecretAccessKey: String = "",
    val s3PathStyle: Boolean = false,
    val remotePrefix: String = DEFAULT_PREFIX,
    val autoSyncEnabled: Boolean = false,
    val encryptionEnabled: Boolean = false,
    val encryptionPassphrase: String = "",
) {
    val normalizedPrefix: String
        get() = remotePrefix.trim().trim('/').ifEmpty { DEFAULT_PREFIX }

    val isConfigured: Boolean
        get() = when (protocol) {
            CloudProtocol.WEBDAV ->
                webDavUrl.isNotBlank() && webDavUsername.isNotBlank() && webDavPassword.isNotBlank()
            CloudProtocol.S3 ->
                s3Endpoint.isNotBlank() && s3Bucket.isNotBlank() &&
                    s3AccessKeyId.isNotBlank() && s3SecretAccessKey.isNotBlank()
        }

    val isEncryptionReady: Boolean
        get() = !encryptionEnabled || encryptionPassphrase.length >= MIN_PASSPHRASE_LEN

    val activeProtocolLabel: String
        get() = when (protocol) {
            CloudProtocol.WEBDAV -> "WebDAV"
            CloudProtocol.S3 -> s3Preset.label
        }

    val remoteHostSummary: String
        get() = when (protocol) {
            CloudProtocol.WEBDAV -> webDavUrl.trim().removePrefix("https://").removePrefix("http://")
                .substringBefore('/').ifEmpty { "未配置" }
            CloudProtocol.S3 -> if (s3Bucket.isNotBlank()) "$s3Bucket · ${s3Region.ifBlank { "default" }}" else "未配置"
        }

    override fun toString(): String =
        "CloudSyncConfig(protocol=$protocol, s3Preset=$s3Preset, host=$remoteHostSummary, " +
            "prefix=$normalizedPrefix, autoSync=$autoSyncEnabled, encrypted=$encryptionEnabled, " +
            "credentials=***)"

    companion object {
        const val DEFAULT_PREFIX = "shili"
        const val MIN_PASSPHRASE_LEN = 4
    }
}

object CloudSyncPaths {
    private val dateFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val dateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS")
    private val random = SecureRandom()

    fun latestPath(prefix: String, encrypted: Boolean): String {
        val base = prefix.trim().trim('/').ifEmpty { CloudSyncConfig.DEFAULT_PREFIX }
        val ext = if (encrypted) "enc" else "zip"
        return "$base/latest.$ext"
    }

    fun latestJsonFallbackPath(prefix: String): String {
        val base = prefix.trim().trim('/').ifEmpty { CloudSyncConfig.DEFAULT_PREFIX }
        return "$base/latest.json"
    }

    fun historyPath(prefix: String, date: LocalDate, encrypted: Boolean): String {
        val base = prefix.trim().trim('/').ifEmpty { CloudSyncConfig.DEFAULT_PREFIX }
        val ext = if (encrypted) "enc" else "zip"
        return "$base/history/${date.format(dateFormatter)}.$ext"
    }

    fun historyPath(
        prefix: String,
        dateTime: LocalDateTime,
        encrypted: Boolean,
        suffix: String = nextHistorySuffix(),
    ): String {
        val base = prefix.trim().trim('/').ifEmpty { CloudSyncConfig.DEFAULT_PREFIX }
        val ext = if (encrypted) "enc" else "zip"
        val cleanSuffix = suffix.trim().takeIf { it.isNotEmpty() }?.let { "_$it" }.orEmpty()
        return "$base/history/${dateTime.format(dateTimeFormatter)}$cleanSuffix.$ext"
    }

    private fun nextHistorySuffix(): String {
        val bytes = ByteArray(3)
        random.nextBytes(bytes)
        val hex = CharArray(6)
        val digits = "0123456789abcdef"
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            hex[i * 2] = digits[v ushr 4]
            hex[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(hex)
    }

    fun parentDir(path: String): String? {
        val normalized = path.trim('/')
        val idx = normalized.lastIndexOf('/')
        return if (idx > 0) normalized.substring(0, idx) else null
    }
}

data class RemoteObjectMeta(
    val path: String,
    val contentLength: Long? = null,
    val lastModified: String? = null,
    val etag: String? = null,
) {
    val fingerprint: String?
        get() = etag?.trim()?.takeIf { it.isNotEmpty() }
            ?: listOfNotNull(
                lastModified?.trim()?.takeIf { it.isNotEmpty() },
                contentLength?.toString(),
            ).joinToString("|").ifBlank { null }
}

data class CloudSnapshotUploadResult(
    val latestPath: String,
    val historyPath: String,
    val byteCount: Int,
    val encrypted: Boolean,
    val uploadedAt: Long,
)

data class CloudSnapshotDownloadResult(
    val path: String,
    val payload: ByteArray,
    val encrypted: Boolean,
    val meta: RemoteObjectMeta?,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CloudSnapshotDownloadResult) return false
        return path == other.path && encrypted == other.encrypted &&
            meta == other.meta && payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int =
        31 * (31 * path.hashCode() + encrypted.hashCode()) + payload.contentHashCode()
}

data class CloudConnectionCheckResult(
    val ok: Boolean,
    val message: String,
    val latencyMs: Long = 0L,
)

open class CloudSyncException(
    val userMessage: String,
    val httpStatus: Int? = null,
    cause: Throwable? = null,
) : RuntimeException(userMessage, cause)

enum class CloudSyncConflictReason { EMPTY_LOCAL_VS_REMOTE, REMOTE_CHANGED }

class CloudSyncConflictException(
    val reason: CloudSyncConflictReason,
    userMessage: String,
) : CloudSyncException(userMessage)

class CloudSyncModeMismatchException(
    val expectedEncrypted: Boolean,
    val conflictingRemotePath: String,
    userMessage: String,
) : CloudSyncException(userMessage)

interface CloudBackupProvider {
    val protocol: CloudProtocol

    fun testConnection(): CloudConnectionCheckResult

    fun uploadObject(path: String, data: ByteArray, contentType: String)

    fun downloadObject(path: String): ByteArray?

    fun headObject(path: String): RemoteObjectMeta?

    fun uploadSnapshot(
        prefix: String,
        date: LocalDate,
        encrypted: Boolean,
        payload: ByteArray,
    ): CloudSnapshotUploadResult =
        uploadSnapshotWithHistory(
            this,
            prefix,
            CloudSyncPaths.historyPath(prefix, date, encrypted),
            encrypted,
            payload,
        )

    fun uploadSnapshot(
        prefix: String,
        dateTime: LocalDateTime,
        encrypted: Boolean,
        payload: ByteArray,
    ): CloudSnapshotUploadResult =
        uploadSnapshotWithHistory(
            this,
            prefix,
            CloudSyncPaths.historyPath(prefix, dateTime, encrypted),
            encrypted,
            payload,
        )

    fun downloadLatest(prefix: String, encrypted: Boolean): CloudSnapshotDownloadResult? {
        val primaryPath = CloudSyncPaths.latestPath(prefix, encrypted)
        val primaryData = downloadObject(primaryPath)
        if (primaryData != null) {
            return CloudSnapshotDownloadResult(primaryPath, primaryData, encrypted, headObject(primaryPath))
        }
        if (!encrypted) {
            val fallbackPath = CloudSyncPaths.latestJsonFallbackPath(prefix)
            val fallbackData = downloadObject(fallbackPath)
            if (fallbackData != null) {
                return CloudSnapshotDownloadResult(fallbackPath, fallbackData, false, headObject(fallbackPath))
            }
        }
        return null
    }
}

private fun uploadSnapshotWithHistory(
    provider: CloudBackupProvider,
    prefix: String,
    history: String,
    encrypted: Boolean,
    payload: ByteArray,
): CloudSnapshotUploadResult {
    val latest = CloudSyncPaths.latestPath(prefix, encrypted)
    val mime = if (encrypted) "application/octet-stream" else "application/zip"
    provider.uploadObject(history, payload, mime)
    provider.uploadObject(latest, payload, mime)
    return CloudSnapshotUploadResult(
        latestPath = latest,
        historyPath = history,
        byteCount = payload.size,
        encrypted = encrypted,
        uploadedAt = System.currentTimeMillis(),
    )
}

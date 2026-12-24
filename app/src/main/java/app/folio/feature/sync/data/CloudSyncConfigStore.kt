@file:Suppress("DEPRECATION")

package app.folio.feature.sync.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import app.folio.core.ledger.sync.CloudProtocol
import app.folio.core.ledger.sync.CloudSyncConfig
import app.folio.core.ledger.sync.S3Preset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Immutable
data class CloudSyncStoredState(
    val config: CloudSyncConfig = CloudSyncConfig(),
    val lastSyncAt: Long? = null,
    val lastSyncMessage: String? = null,
    val lastSyncIsError: Boolean = false,
    val lastSyncPath: String? = null,
    val isSyncing: Boolean = false,
    val storageError: String? = null,
    val lastRemoteFingerprint: String? = null,
) {
    val isStorageAvailable: Boolean get() = storageError == null
}

class CloudSyncConfigStore internal constructor(
    prefsProvider: () -> SharedPreferences,
) {
    constructor(context: Context) : this({ createEncryptedPrefs(context.applicationContext) })

    private var storageError: String? = null
    private val prefs: SharedPreferences? = createEncryptedPrefsSafe(prefsProvider)
    private val _state = MutableStateFlow(readState())
    val state: StateFlow<CloudSyncStoredState> = _state.asStateFlow()
    val isStorageAvailable: Boolean get() = prefs != null && storageError == null

    fun currentConfig(): CloudSyncConfig = _state.value.config

    fun saveConfig(config: CloudSyncConfig): Result<Unit> {
        val target = prefs
        if (target == null) {
            val errMsg = storageError ?: STORAGE_UNAVAILABLE
            storageError = errMsg
            _state.value = _state.value.copy(storageError = errMsg)
            return Result.failure(IllegalStateException(errMsg))
        }
        val normalized = config.copy(
            webDavUrl = config.webDavUrl.trim(),
            webDavUsername = config.webDavUsername.trim(),
            s3Endpoint = config.s3Endpoint.trim(),
            s3Region = config.s3Region.trim(),
            s3Bucket = config.s3Bucket.trim(),
            s3AccessKeyId = config.s3AccessKeyId.trim(),
            s3SecretAccessKey = config.s3SecretAccessKey.trim(),
            remotePrefix = config.normalizedPrefix,
        )
        return try {
            val committed = target.edit()
                .putString(KEY_PROTOCOL, normalized.protocol.name)
                .putString(KEY_S3_PRESET, normalized.s3Preset.name)
                .putString(KEY_WEBDAV_URL, normalized.webDavUrl)
                .putString(KEY_WEBDAV_USER, normalized.webDavUsername)
                .putString(KEY_WEBDAV_PASS, normalized.webDavPassword)
                .putString(KEY_S3_ENDPOINT, normalized.s3Endpoint)
                .putString(KEY_S3_REGION, normalized.s3Region)
                .putString(KEY_S3_BUCKET, normalized.s3Bucket)
                .putString(KEY_S3_ACCESS_KEY, normalized.s3AccessKeyId)
                .putString(KEY_S3_SECRET_KEY, normalized.s3SecretAccessKey)
                .putBoolean(KEY_S3_PATH_STYLE, normalized.s3PathStyle)
                .putString(KEY_PREFIX, normalized.remotePrefix)
                .putBoolean(KEY_AUTO_SYNC, normalized.autoSyncEnabled)
                .putBoolean(KEY_ENCRYPT_ENABLED, normalized.encryptionEnabled)
                .putString(KEY_ENCRYPT_PASS, normalized.encryptionPassphrase)
                .commit()
            if (!committed) {
                storageError = STORAGE_WRITE_FAILED
                _state.value = _state.value.copy(storageError = STORAGE_WRITE_FAILED)
                Result.failure(IllegalStateException(STORAGE_WRITE_FAILED))
            } else {
                storageError = null
                _state.value = _state.value.copy(config = normalized, storageError = null)
                Result.success(Unit)
            }
        } catch (e: Exception) {
            val msg = formatStorageError(STORAGE_WRITE_FAILED, e)
            storageError = msg
            _state.value = _state.value.copy(storageError = msg)
            Result.failure(IllegalStateException(msg, e))
        }
    }

    fun setSyncing(syncing: Boolean) {
        _state.value = _state.value.copy(isSyncing = syncing)
    }

    fun recordSyncResult(
        message: String,
        isError: Boolean,
        path: String? = null,
        updateTimestamp: Boolean = !isError,
        remoteFingerprint: String? = null,
    ) {
        val ts = if (updateTimestamp) System.currentTimeMillis() else _state.value.lastSyncAt
        val fingerprint = remoteFingerprint ?: _state.value.lastRemoteFingerprint
        val target = prefs
        if (target == null) {
            storageError = storageError ?: STORAGE_UNAVAILABLE
        } else {
            runCatching {
                target.edit()
                    .apply { if (ts != null) putLong(KEY_LAST_SYNC_AT, ts) }
                    .putString(KEY_LAST_SYNC_MSG, message)
                    .putBoolean(KEY_LAST_SYNC_ERR, isError)
                    .apply { if (path != null) putString(KEY_LAST_SYNC_PATH, path) }
                    .apply { if (remoteFingerprint != null) putString(KEY_LAST_REMOTE_FINGERPRINT, remoteFingerprint) }
                    .apply()
            }.onFailure { err ->
                storageError = formatStorageError(STORAGE_WRITE_FAILED, err)
            }
        }
        _state.value = _state.value.copy(
            lastSyncAt = ts,
            lastSyncMessage = message,
            lastSyncIsError = isError,
            lastSyncPath = path ?: _state.value.lastSyncPath,
            isSyncing = false,
            storageError = storageError,
            lastRemoteFingerprint = fingerprint,
        )
    }

    private fun readState(): CloudSyncStoredState {
        val target = prefs
        if (target == null) {
            return CloudSyncStoredState(storageError = storageError ?: STORAGE_UNAVAILABLE)
        }
        return runCatching {
            val protocol = runCatching {
                CloudProtocol.valueOf(target.getString(KEY_PROTOCOL, CloudProtocol.WEBDAV.name)!!)
            }.getOrDefault(CloudProtocol.WEBDAV)
            val preset = runCatching {
                S3Preset.valueOf(target.getString(KEY_S3_PRESET, S3Preset.TENCENT_COS.name)!!)
            }.getOrDefault(S3Preset.TENCENT_COS)
            val config = CloudSyncConfig(
                protocol = protocol,
                s3Preset = preset,
                webDavUrl = target.getString(KEY_WEBDAV_URL, "").orEmpty(),
                webDavUsername = target.getString(KEY_WEBDAV_USER, "").orEmpty(),
                webDavPassword = target.getString(KEY_WEBDAV_PASS, "").orEmpty(),
                s3Endpoint = target.getString(KEY_S3_ENDPOINT, "").orEmpty(),
                s3Region = target.getString(KEY_S3_REGION, "ap-shanghai").orEmpty(),
                s3Bucket = target.getString(KEY_S3_BUCKET, "").orEmpty(),
                s3AccessKeyId = target.getString(KEY_S3_ACCESS_KEY, "").orEmpty(),
                s3SecretAccessKey = target.getString(KEY_S3_SECRET_KEY, "").orEmpty(),
                s3PathStyle = target.getBoolean(KEY_S3_PATH_STYLE, false),
                remotePrefix = target.getString(KEY_PREFIX, CloudSyncConfig.DEFAULT_PREFIX).orEmpty(),
                autoSyncEnabled = target.getBoolean(KEY_AUTO_SYNC, false),
                encryptionEnabled = target.getBoolean(KEY_ENCRYPT_ENABLED, false),
                encryptionPassphrase = target.getString(KEY_ENCRYPT_PASS, "").orEmpty(),
            )
            val lastAt = if (target.contains(KEY_LAST_SYNC_AT)) target.getLong(KEY_LAST_SYNC_AT, 0L) else null
            CloudSyncStoredState(
                config = config,
                lastSyncAt = lastAt,
                lastSyncMessage = target.getString(KEY_LAST_SYNC_MSG, null),
                lastSyncIsError = target.getBoolean(KEY_LAST_SYNC_ERR, false),
                lastSyncPath = target.getString(KEY_LAST_SYNC_PATH, null),
                storageError = storageError,
                lastRemoteFingerprint = target.getString(KEY_LAST_REMOTE_FINGERPRINT, null),
            )
        }.getOrElse { err ->
            val msg = formatStorageError(STORAGE_UNAVAILABLE, err)
            storageError = msg
            CloudSyncStoredState(storageError = msg)
        }
    }

    private fun createEncryptedPrefsSafe(prefsProvider: () -> SharedPreferences): SharedPreferences? {
        val result = runCatching(prefsProvider)
        if (result.isSuccess) return result.getOrNull()
        storageError = formatStorageError(STORAGE_UNAVAILABLE, result.exceptionOrNull())
        return null
    }

    private companion object {
        const val FILE_NAME = "shili_cloud_sync_secure"
        const val STORAGE_UNAVAILABLE = "本机安全存储暂时不可用，已保留原加密配置文件；请重启应用后重试"
        const val STORAGE_WRITE_FAILED = "写入本机安全存储失败，请检查设备解锁状态后重试"
        const val KEY_PROTOCOL = "protocol"
        const val KEY_S3_PRESET = "s3_preset"
        const val KEY_WEBDAV_URL = "webdav_url"
        const val KEY_WEBDAV_USER = "webdav_user"
        const val KEY_WEBDAV_PASS = "webdav_pass"
        const val KEY_S3_ENDPOINT = "s3_endpoint"
        const val KEY_S3_REGION = "s3_region"
        const val KEY_S3_BUCKET = "s3_bucket"
        const val KEY_S3_ACCESS_KEY = "s3_access_key"
        const val KEY_S3_SECRET_KEY = "s3_secret_key"
        const val KEY_S3_PATH_STYLE = "s3_path_style"
        const val KEY_PREFIX = "remote_prefix"
        const val KEY_AUTO_SYNC = "auto_sync_enabled"
        const val KEY_ENCRYPT_ENABLED = "encryption_enabled"
        const val KEY_ENCRYPT_PASS = "encryption_passphrase"
        const val KEY_LAST_SYNC_AT = "last_sync_at"
        const val KEY_LAST_SYNC_MSG = "last_sync_msg"
        const val KEY_LAST_SYNC_ERR = "last_sync_err"
        const val KEY_LAST_SYNC_PATH = "last_sync_path"
        const val KEY_LAST_REMOTE_FINGERPRINT = "last_remote_fingerprint"

        fun createEncryptedPrefs(context: Context): SharedPreferences {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                context,
                FILE_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }

        fun formatStorageError(prefix: String, error: Throwable?): String {
            val detail = error?.localizedMessage?.trim()?.takeIf { it.isNotEmpty() }
            return if (detail != null) "$prefix（$detail）" else prefix
        }
    }
}

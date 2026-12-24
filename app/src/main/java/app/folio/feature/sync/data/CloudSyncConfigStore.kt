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
import java.io.File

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
)

class CloudSyncConfigStore(context: Context) {
    private val appContext: Context = context.applicationContext
    private var storageError: String? = null
    private val prefs: SharedPreferences? = createEncryptedPrefsSafe(appContext)
    private val _state = MutableStateFlow(readState())
    val state: StateFlow<CloudSyncStoredState> = _state.asStateFlow()

    fun currentConfig(): CloudSyncConfig = _state.value.config

    fun saveConfig(config: CloudSyncConfig) {
        val target = prefs
        if (target == null) {
            storageError = STORAGE_UNAVAILABLE
            _state.value = _state.value.copy(storageError = STORAGE_UNAVAILABLE)
            return
        }
        target.edit()
            .putString(KEY_PROTOCOL, config.protocol.name)
            .putString(KEY_S3_PRESET, config.s3Preset.name)
            .putString(KEY_WEBDAV_URL, config.webDavUrl.trim())
            .putString(KEY_WEBDAV_USER, config.webDavUsername.trim())
            .putString(KEY_WEBDAV_PASS, config.webDavPassword)
            .putString(KEY_S3_ENDPOINT, config.s3Endpoint.trim())
            .putString(KEY_S3_REGION, config.s3Region.trim())
            .putString(KEY_S3_BUCKET, config.s3Bucket.trim())
            .putString(KEY_S3_ACCESS_KEY, config.s3AccessKeyId.trim())
            .putString(KEY_S3_SECRET_KEY, config.s3SecretAccessKey.trim())
            .putBoolean(KEY_S3_PATH_STYLE, config.s3PathStyle)
            .putString(KEY_PREFIX, config.normalizedPrefix)
            .putBoolean(KEY_AUTO_SYNC, config.autoSyncEnabled)
            .putBoolean(KEY_ENCRYPT_ENABLED, config.encryptionEnabled)
            .putString(KEY_ENCRYPT_PASS, config.encryptionPassphrase)
            .apply()
        _state.value = _state.value.copy(config = config.copy(remotePrefix = config.normalizedPrefix))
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
            storageError = STORAGE_UNAVAILABLE
        } else {
            target.edit()
                .apply { if (ts != null) putLong(KEY_LAST_SYNC_AT, ts) }
                .putString(KEY_LAST_SYNC_MSG, message)
                .putBoolean(KEY_LAST_SYNC_ERR, isError)
                .apply { if (path != null) putString(KEY_LAST_SYNC_PATH, path) }
                .apply { if (remoteFingerprint != null) putString(KEY_LAST_REMOTE_FINGERPRINT, remoteFingerprint) }
                .apply()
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
        return CloudSyncStoredState(
            config = config,
            lastSyncAt = lastAt,
            lastSyncMessage = target.getString(KEY_LAST_SYNC_MSG, null),
            lastSyncIsError = target.getBoolean(KEY_LAST_SYNC_ERR, false),
            lastSyncPath = target.getString(KEY_LAST_SYNC_PATH, null),
            storageError = storageError,
            lastRemoteFingerprint = target.getString(KEY_LAST_REMOTE_FINGERPRINT, null),
        )
    }

    private fun createEncryptedPrefsSafe(context: Context): SharedPreferences? {
        val first = runCatching { createEncryptedPrefs(context) }
        if (first.isSuccess) return first.getOrNull()
        runCatching { File(context.applicationInfo.dataDir, "shared_prefs/$FILE_NAME.xml").delete() }
        val retried = runCatching { createEncryptedPrefs(context) }.getOrNull()
        if (retried == null) storageError = STORAGE_UNAVAILABLE
        return retried
    }

    private fun createEncryptedPrefs(context: Context): SharedPreferences {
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

    private companion object {
        const val FILE_NAME = "shili_cloud_sync_secure"
        const val STORAGE_UNAVAILABLE = "本机安全存储不可用，请重启或重新配置"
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
    }
}

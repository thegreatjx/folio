@file:Suppress("DEPRECATION")

package app.folio.feature.ai.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import app.folio.core.ledger.ai.AiConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Immutable
data class AiStoredState(
    val config: AiConfig = AiConfig(),
    val lastCheckMessage: String? = null,
    val lastCheckOk: Boolean? = null,
    val isChecking: Boolean = false,
    val storageError: String? = null,
) {
    val isStorageAvailable: Boolean get() = storageError == null
}

class AiConfigStore internal constructor(
    prefsProvider: () -> SharedPreferences,
) {
    constructor(context: Context) : this({ createEncryptedPrefs(context.applicationContext) })

    private var storageError: String? = null
    private val prefs: SharedPreferences? = createEncryptedPrefsSafe(prefsProvider)
    private val _state = MutableStateFlow(readState())
    val state: StateFlow<AiStoredState> = _state.asStateFlow()
    val isStorageAvailable: Boolean get() = prefs != null && storageError == null

    fun currentConfig(): AiConfig = _state.value.config

    fun saveConfig(config: AiConfig): Result<Unit> {
        val cleaned = config.copy(
            baseUrl = config.baseUrl.trim().ifBlank { AiConfig.DEFAULT_BASE_URL },
            model = config.model.trim().ifBlank { AiConfig.DEFAULT_MODEL },
            apiKey = config.apiKey.trim(),
        )
        val target = prefs
        if (target == null) {
            val errMsg = storageError ?: STORAGE_UNAVAILABLE
            storageError = errMsg
            _state.value = _state.value.copy(storageError = errMsg)
            return Result.failure(IllegalStateException(errMsg))
        }
        return try {
            val committed = target.edit()
                .putString(KEY_BASE_URL, cleaned.baseUrl)
                .putString(KEY_MODEL, cleaned.model)
                .putString(KEY_API_KEY, cleaned.apiKey)
                .putBoolean(KEY_ENABLED, cleaned.enabled)
                .commit()
            if (!committed) {
                storageError = STORAGE_WRITE_FAILED
                _state.value = _state.value.copy(storageError = STORAGE_WRITE_FAILED)
                Result.failure(IllegalStateException(STORAGE_WRITE_FAILED))
            } else {
                storageError = null
                _state.value = _state.value.copy(config = cleaned, storageError = null)
                Result.success(Unit)
            }
        } catch (e: Exception) {
            val msg = formatStorageError(STORAGE_WRITE_FAILED, e)
            storageError = msg
            _state.value = _state.value.copy(storageError = msg)
            Result.failure(IllegalStateException(msg, e))
        }
    }

    fun setChecking(checking: Boolean) {
        _state.value = _state.value.copy(isChecking = checking)
    }

    fun recordCheckResult(ok: Boolean, message: String) {
        val target = prefs
        if (target == null) {
            storageError = storageError ?: STORAGE_UNAVAILABLE
            _state.value = _state.value.copy(
                lastCheckOk = ok,
                lastCheckMessage = message,
                isChecking = false,
                storageError = storageError,
            )
            return
        }
        runCatching {
            target.edit()
                .putBoolean(KEY_LAST_CHECK_OK, ok)
                .putString(KEY_LAST_CHECK_MSG, message)
                .apply()
        }.onFailure { err ->
            storageError = formatStorageError(STORAGE_WRITE_FAILED, err)
        }
        _state.value = _state.value.copy(
            lastCheckOk = ok,
            lastCheckMessage = message,
            isChecking = false,
            storageError = storageError,
        )
    }

    private fun readState(): AiStoredState {
        val target = prefs
        if (target == null) {
            return AiStoredState(storageError = storageError ?: STORAGE_UNAVAILABLE)
        }
        return runCatching {
            val baseUrl = target.getString(KEY_BASE_URL, AiConfig.DEFAULT_BASE_URL)
                ?.takeIf { it.isNotBlank() } ?: AiConfig.DEFAULT_BASE_URL
            val model = target.getString(KEY_MODEL, AiConfig.DEFAULT_MODEL)
                ?.takeIf { it.isNotBlank() && it != LEGACY_MODEL } ?: AiConfig.DEFAULT_MODEL
            val apiKey = target.getString(KEY_API_KEY, "").orEmpty()
            val enabled = target.getBoolean(KEY_ENABLED, true)
            val hasCheck = target.contains(KEY_LAST_CHECK_OK)
            AiStoredState(
                config = AiConfig(
                    baseUrl = baseUrl,
                    model = model,
                    apiKey = apiKey,
                    enabled = enabled,
                ),
                lastCheckOk = if (hasCheck) target.getBoolean(KEY_LAST_CHECK_OK, false) else null,
                lastCheckMessage = target.getString(KEY_LAST_CHECK_MSG, null),
                storageError = storageError,
            )
        }.getOrElse { err ->
            val msg = formatStorageError(STORAGE_UNAVAILABLE, err)
            storageError = msg
            AiStoredState(storageError = msg)
        }
    }

    private fun createEncryptedPrefsSafe(prefsProvider: () -> SharedPreferences): SharedPreferences? {
        val result = runCatching(prefsProvider)
        if (result.isSuccess) return result.getOrNull()
        storageError = formatStorageError(STORAGE_UNAVAILABLE, result.exceptionOrNull())
        return null
    }

    private companion object {
        const val FILE_NAME = "shili_ai_secure"
        const val STORAGE_UNAVAILABLE = "本机安全存储暂时不可用，已保留原加密配置文件；请重启应用后重试"
        const val STORAGE_WRITE_FAILED = "写入本机安全存储失败，请检查设备解锁状态后重试"
        const val LEGACY_MODEL = "deepseek-chat"
        const val KEY_BASE_URL = "ai_base_url"
        const val KEY_MODEL = "ai_model"
        const val KEY_API_KEY = "ai_api_key"
        const val KEY_ENABLED = "ai_enabled"
        const val KEY_LAST_CHECK_OK = "ai_last_check_ok"
        const val KEY_LAST_CHECK_MSG = "ai_last_check_msg"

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

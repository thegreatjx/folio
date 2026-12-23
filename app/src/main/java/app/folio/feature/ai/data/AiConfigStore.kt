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
)

class AiConfigStore(context: Context) {
    private val prefs: SharedPreferences = createEncryptedPrefs(context.applicationContext)
    private val _state = MutableStateFlow(readState())
    val state: StateFlow<AiStoredState> = _state.asStateFlow()

    fun currentConfig(): AiConfig = _state.value.config

    fun saveConfig(config: AiConfig) {
        val cleaned = config.copy(
            baseUrl = config.baseUrl.trim().ifBlank { AiConfig.DEFAULT_BASE_URL },
            model = config.model.trim().ifBlank { AiConfig.DEFAULT_MODEL },
            apiKey = config.apiKey.trim(),
        )
        prefs.edit()
            .putString(KEY_BASE_URL, cleaned.baseUrl)
            .putString(KEY_MODEL, cleaned.model)
            .putString(KEY_API_KEY, cleaned.apiKey)
            .putBoolean(KEY_ENABLED, cleaned.enabled)
            .apply()
        _state.value = _state.value.copy(config = cleaned)
    }

    fun setChecking(checking: Boolean) {
        _state.value = _state.value.copy(isChecking = checking)
    }

    fun recordCheckResult(ok: Boolean, message: String) {
        prefs.edit()
            .putBoolean(KEY_LAST_CHECK_OK, ok)
            .putString(KEY_LAST_CHECK_MSG, message)
            .apply()
        _state.value = _state.value.copy(
            lastCheckOk = ok,
            lastCheckMessage = message,
            isChecking = false,
        )
    }

    private fun readState(): AiStoredState {
        val baseUrl = prefs.getString(KEY_BASE_URL, AiConfig.DEFAULT_BASE_URL)
            ?.takeIf { it.isNotBlank() } ?: AiConfig.DEFAULT_BASE_URL
        val model = prefs.getString(KEY_MODEL, AiConfig.DEFAULT_MODEL)
            ?.takeIf { it.isNotBlank() && it != LEGACY_MODEL } ?: AiConfig.DEFAULT_MODEL
        val apiKey = prefs.getString(KEY_API_KEY, "").orEmpty()
        val enabled = prefs.getBoolean(KEY_ENABLED, true)
        val hasCheck = prefs.contains(KEY_LAST_CHECK_OK)
        return AiStoredState(
            config = AiConfig(
                baseUrl = baseUrl,
                model = model,
                apiKey = apiKey,
                enabled = enabled,
            ),
            lastCheckOk = if (hasCheck) prefs.getBoolean(KEY_LAST_CHECK_OK, false) else null,
            lastCheckMessage = prefs.getString(KEY_LAST_CHECK_MSG, null),
        )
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
        const val FILE_NAME = "shili_ai_secure"
        const val LEGACY_MODEL = "deepseek-chat"
        const val KEY_BASE_URL = "ai_base_url"
        const val KEY_MODEL = "ai_model"
        const val KEY_API_KEY = "ai_api_key"
        const val KEY_ENABLED = "ai_enabled"
        const val KEY_LAST_CHECK_OK = "ai_last_check_ok"
        const val KEY_LAST_CHECK_MSG = "ai_last_check_msg"
    }
}

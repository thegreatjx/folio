package app.folio.data.prefs

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.folio.core.ledger.PaymentChannel
import app.folio.data.db.SeedData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.folioDataStore by preferencesDataStore(name = "folio_prefs")

enum class ThemeMode(val label: String) {
    LIGHT("晴空浅色"),
    DARK("深海暗黑"),
    SYSTEM("跟随系统"),
}

enum class ComposerMode {
    TEXT,
    KEYPAD,
}

@Immutable
data class UserPrefs(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val hideAmounts: Boolean = false,
    val lastAccountId: String = SeedData.ACC_DEBIT_CARD,
    val lastChannel: PaymentChannel = PaymentChannel.NONE,
    val lastComposerMode: ComposerMode = ComposerMode.TEXT,
    val seenQuickSamples: Boolean = false,
    val assetsListView: Boolean = true,
    val analyticsCalendarTab: Boolean = false,
    val budgetWarnPercent: Int = 80,
    val activeLedgerId: String = SeedData.DEFAULT_LEDGER_ID,
)

class FolioPreferences(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val HIDE_AMOUNTS = booleanPreferencesKey("hide_amounts")
        val LAST_ACCOUNT_ID = stringPreferencesKey("last_account_id")
        val LAST_CHANNEL = stringPreferencesKey("last_channel")
        val LAST_COMPOSER_MODE = stringPreferencesKey("last_composer_mode")
        val SEEN_QUICK_SAMPLES = booleanPreferencesKey("seen_quick_samples")
        val ASSETS_LIST_VIEW = booleanPreferencesKey("assets_list_view")
        val ANALYTICS_CALENDAR_TAB = booleanPreferencesKey("analytics_calendar_tab")
        val BUDGET_WARN_PERCENT = intPreferencesKey("budget_warn_percent")
        val ACTIVE_LEDGER_ID = stringPreferencesKey("active_ledger_id")
    }

    val prefs: Flow<UserPrefs> = context.folioDataStore.data.map { p ->
        UserPrefs(
            themeMode = runCatching {
                ThemeMode.valueOf(p[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name)
            }.getOrDefault(ThemeMode.SYSTEM),
            hideAmounts = p[Keys.HIDE_AMOUNTS] ?: false,
            lastAccountId = p[Keys.LAST_ACCOUNT_ID] ?: SeedData.ACC_DEBIT_CARD,
            lastChannel = runCatching {
                PaymentChannel.valueOf(p[Keys.LAST_CHANNEL] ?: PaymentChannel.NONE.name)
            }.getOrDefault(PaymentChannel.NONE),
            lastComposerMode = runCatching {
                ComposerMode.valueOf(p[Keys.LAST_COMPOSER_MODE] ?: ComposerMode.TEXT.name)
            }.getOrDefault(ComposerMode.TEXT),
            seenQuickSamples = p[Keys.SEEN_QUICK_SAMPLES] ?: false,
            assetsListView = p[Keys.ASSETS_LIST_VIEW] ?: true,
            analyticsCalendarTab = p[Keys.ANALYTICS_CALENDAR_TAB] ?: false,
            budgetWarnPercent = p[Keys.BUDGET_WARN_PERCENT] ?: 80,
            activeLedgerId = p[Keys.ACTIVE_LEDGER_ID] ?: SeedData.DEFAULT_LEDGER_ID,
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.folioDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun toggleHideAmounts() {
        context.folioDataStore.edit { it[Keys.HIDE_AMOUNTS] = !(it[Keys.HIDE_AMOUNTS] ?: false) }
    }

    suspend fun rememberPaymentDefaults(accountId: String) {
        context.folioDataStore.edit {
            it[Keys.LAST_ACCOUNT_ID] = accountId
            it[Keys.LAST_CHANNEL] = PaymentChannel.NONE.name
        }
    }

    suspend fun setComposerMode(mode: ComposerMode) {
        context.folioDataStore.edit { it[Keys.LAST_COMPOSER_MODE] = mode.name }
    }

    suspend fun markQuickSamplesSeen() {
        context.folioDataStore.edit { it[Keys.SEEN_QUICK_SAMPLES] = true }
    }

    suspend fun setAssetsListView(listView: Boolean) {
        context.folioDataStore.edit { it[Keys.ASSETS_LIST_VIEW] = listView }
    }

    suspend fun setAnalyticsCalendarTab(showCalendar: Boolean) {
        context.folioDataStore.edit { it[Keys.ANALYTICS_CALENDAR_TAB] = showCalendar }
    }

    suspend fun setBudgetWarnPercent(percent: Int) {
        context.folioDataStore.edit { it[Keys.BUDGET_WARN_PERCENT] = percent.coerceIn(50, 95) }
    }

    suspend fun setActiveLedgerId(ledgerId: String) {
        context.folioDataStore.edit { it[Keys.ACTIVE_LEDGER_ID] = ledgerId }
    }
}

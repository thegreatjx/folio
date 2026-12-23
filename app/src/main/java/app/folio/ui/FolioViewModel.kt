package app.folio.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.folio.core.ledger.AnalyticsEngine
import app.folio.core.ledger.AnalyticsPeriodKind
import app.folio.core.ledger.AnalyticsReport
import app.folio.core.ledger.DailyLedgerIndex
import app.folio.core.ledger.DateRange
import app.folio.core.ledger.DraftTransaction
import app.folio.core.ledger.LedgerEngine
import app.folio.core.ledger.Money
import app.folio.core.ledger.NetWorthPoint
import app.folio.core.ledger.ParserCategoryRule
import app.folio.core.ledger.PaymentChannel
import app.folio.data.db.BudgetEntity
import app.folio.data.db.SeedData
import app.folio.data.prefs.ComposerMode
import app.folio.data.prefs.FolioPreferences
import app.folio.data.prefs.ThemeMode
import app.folio.data.prefs.UserPrefs
import app.folio.data.repo.AccountModel
import app.folio.data.repo.CreateAccountInput
import app.folio.data.repo.FolioRepository
import app.folio.data.repo.MonthlySummary
import app.folio.data.repo.NetWorthSummary
import app.folio.data.repo.ProfileStats
import app.folio.data.repo.TransactionItem
import app.folio.feature.quickentry.data.QuickEntryRepository
import app.folio.feature.quickentry.data.QuickTemplateModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

@Immutable
data class UndoEvent(
    val message: String,
    val undoTxIds: List<String> = emptyList(),
    val isDeleteUndo: Boolean = false,
)

@Immutable
data class FolioUiState(
    val selectedMonth: YearMonth = YearMonth.now(),
    val accounts: List<AccountModel> = emptyList(),
    val allTransactions: List<TransactionItem> = emptyList(),
    val netWorth: NetWorthSummary = NetWorthSummary(Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
    val monthly: MonthlySummary = MonthlySummary(
        YearMonth.now(), Money.ZERO, Money.ZERO, Money.ZERO, emptyList(), emptyMap(), List(7) { 0f },
    ),
    val profileStats: ProfileStats = ProfileStats(),
    val monthlyBudget: Money? = null,
    val analyticsPeriodKind: AnalyticsPeriodKind = AnalyticsPeriodKind.MONTH,
    val analyticsAnchorDate: LocalDate = LocalDate.now(),
    val analyticsReport: AnalyticsReport? = null,
    val netWorthSeries: List<NetWorthPoint> = emptyList(),
    val netWorthMonthsBack: Int = 6,
    val prefs: UserPrefs = UserPrefs(),
    val categoryRules: List<ParserCategoryRule> = emptyList(),
    val quickTemplates: List<QuickTemplateModel> = emptyList(),
    val searchQuery: String = "",
    val lastInsertedTxId: String? = null,
    val toastEvent: UndoEvent? = null,
)

private class BaseSnapshot(
    val accounts: List<AccountModel>,
    val accountMap: Map<String, AccountModel>,
    val allItems: List<TransactionItem>,
    val index: DailyLedgerIndex,
    val netWorth: NetWorthSummary,
    val budgets: List<BudgetEntity>,
)

private data class ReportBundle(
    val kind: AnalyticsPeriodKind,
    val anchor: LocalDate,
    val report: AnalyticsReport,
)

class FolioViewModel(
    private val repo: FolioRepository,
    private val quickEntryRepo: QuickEntryRepository,
    private val preferences: FolioPreferences,
) : ViewModel() {

    private val selectedMonth = MutableStateFlow(YearMonth.now())
    private val analyticsPeriodKind = MutableStateFlow(AnalyticsPeriodKind.MONTH)
    private val analyticsAnchorDate = MutableStateFlow(LocalDate.now())
    private val analyticsCustomRange = MutableStateFlow<DateRange?>(null)
    private val netWorthMonthsBack = MutableStateFlow(6)
    private val searchQuery = MutableStateFlow("")
    private val toastEvent = MutableStateFlow<UndoEvent?>(null)
    private val lastInsertedTxId = MutableStateFlow<String?>(null)

    private val baseDataFlow = combine(
        repo.observeAccounts(),
        repo.observeRawTransactions(),
        repo.observeBudgets(),
    ) { accounts, rawTx, budgets ->
        val allItems = repo.mapTransactions(rawTx, accounts)
        BaseSnapshot(
            accounts = accounts,
            accountMap = accounts.associateBy { it.id },
            allItems = allItems,
            index = DailyLedgerIndex.build(accounts, allItems, isSortedDesc = true),
            netWorth = repo.computeNetWorth(accounts),
            budgets = budgets,
        )
    }.flowOn(Dispatchers.Default)

    // Decoupled derived flows backed by compact per-day DailyLedgerIndex (~17 KB/year, zero tx copies)
    private val monthlyFlow = combine(selectedMonth, baseDataFlow) { ym, base ->
        val summary = repo.computeMonthlySummary(ym, base.allItems)
        val ymStr = ym.toString()
        val budget = (base.budgets.firstOrNull { it.accountId == null && it.yearMonth == ymStr }
            ?: base.budgets.firstOrNull { it.accountId == null && it.yearMonth == "DEFAULT" })
            ?.let { Money(it.limitMinor) }
        Triple(ym, summary, budget)
    }.flowOn(Dispatchers.Default)

    private val analyticsReportFlow = combine(
        analyticsPeriodKind, analyticsAnchorDate, analyticsCustomRange, selectedMonth, baseDataFlow,
    ) { kind, anchor, custom, ym, base ->
        val effectiveAnchor = if (kind == AnalyticsPeriodKind.MONTH) ym.atDay(1) else anchor
        val range = base.index.resolveRange(kind, effectiveAnchor, custom)
        val report = base.index.computeReport(kind, range, base.accountMap)
        ReportBundle(kind, effectiveAnchor, report)
    }.flowOn(Dispatchers.Default)

    private val netWorthSeriesFlow = combine(netWorthMonthsBack, baseDataFlow) { months, base ->
        months to base.index.computeNetWorthSeries(months)
    }.flowOn(Dispatchers.Default)

    private val quickEntryFlow = combine(
        quickEntryRepo.observeCategoryRules(),
        quickEntryRepo.observeTemplates(),
    ) { rules, templates -> rules to templates }

    private val transientUiFlow = combine(
        preferences.prefs, quickEntryFlow, searchQuery, toastEvent, lastInsertedTxId,
    ) { prefs, (rules, templates), query, toast, lastId -> TransientUi(prefs, rules, templates, query, toast, lastId) }

    val uiState: StateFlow<FolioUiState> = combine(
        baseDataFlow, monthlyFlow, analyticsReportFlow, netWorthSeriesFlow, transientUiFlow,
    ) { base, (ym, monthly, budget), reportBundle, (nwMonths, nwSeries), ui ->
        FolioUiState(
            selectedMonth = ym,
            accounts = base.accounts,
            allTransactions = base.allItems,
            netWorth = base.netWorth,
            monthly = monthly,
            profileStats = ProfileStats(base.index.dayCount, base.allItems.size, monthly.transactions.size),
            monthlyBudget = budget,
            analyticsPeriodKind = reportBundle.kind,
            analyticsAnchorDate = reportBundle.anchor,
            analyticsReport = reportBundle.report,
            netWorthSeries = nwSeries,
            netWorthMonthsBack = nwMonths,
            prefs = ui.prefs,
            categoryRules = ui.rules,
            quickTemplates = ui.templates,
            searchQuery = ui.query,
            lastInsertedTxId = ui.lastId,
            toastEvent = ui.toast,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FolioUiState())

    init {
        viewModelScope.launch {
            repo.ensureSeeded()
            quickEntryRepo.ensureDefaultTemplatesSeeded()
        }
    }

    fun prevMonth() { selectedMonth.value = selectedMonth.value.minusMonths(1) }
    fun nextMonth() { selectedMonth.value = selectedMonth.value.plusMonths(1) }
    fun setMonth(ym: YearMonth) { selectedMonth.value = ym; analyticsAnchorDate.value = ym.atDay(1) }

    fun setAnalyticsPeriodKind(kind: AnalyticsPeriodKind) {
        analyticsPeriodKind.value = kind
        if (kind == AnalyticsPeriodKind.MONTH) {
            analyticsAnchorDate.value = selectedMonth.value.atDay(1)
        } else if (kind == AnalyticsPeriodKind.CUSTOM && analyticsCustomRange.value == null) {
            val today = LocalDate.now()
            analyticsCustomRange.value = DateRange(today.minusDays(29), today)
        }
    }

    fun stepAnalyticsPeriod(delta: Int) {
        when (analyticsPeriodKind.value) {
            AnalyticsPeriodKind.WEEK -> analyticsAnchorDate.value = analyticsAnchorDate.value.plusWeeks(delta.toLong())
            AnalyticsPeriodKind.MONTH -> setMonth(selectedMonth.value.plusMonths(delta.toLong()))
            AnalyticsPeriodKind.YEAR -> analyticsAnchorDate.value = analyticsAnchorDate.value.plusYears(delta.toLong())
            AnalyticsPeriodKind.CUSTOM -> {
                val cur = analyticsCustomRange.value ?: DateRange(LocalDate.now().minusDays(29), LocalDate.now())
                val shift = cur.dayCount.toLong() * delta
                analyticsCustomRange.value = DateRange(cur.start.plusDays(shift), cur.endInclusive.plusDays(shift))
            }
            AnalyticsPeriodKind.ALL -> Unit
        }
    }

    fun setAnalyticsCustomRange(start: LocalDate, end: LocalDate) {
        analyticsCustomRange.value = DateRange(start, if (end.isBefore(start)) start else end)
        analyticsPeriodKind.value = AnalyticsPeriodKind.CUSTOM
    }

    fun setNetWorthMonthsBack(months: Int) { netWorthMonthsBack.value = months.coerceIn(3, 12) }
    fun setSearchQuery(q: String) { searchQuery.value = q }
    fun clearToast() { toastEvent.value = null }
    fun clearHighlight() { lastInsertedTxId.value = null }

    fun setThemeMode(mode: ThemeMode) = launch { preferences.setThemeMode(mode) }
    fun toggleHideAmounts() = launch { preferences.toggleHideAmounts() }
    fun setComposerMode(mode: ComposerMode) = launch { preferences.setComposerMode(mode) }
    fun markQuickSamplesSeen() = launch { preferences.markQuickSamplesSeen() }
    fun setAssetsListView(listView: Boolean) = launch { preferences.setAssetsListView(listView) }
    fun setAnalyticsCalendarTab(showCalendar: Boolean) = launch { preferences.setAnalyticsCalendarTab(showCalendar) }
    fun setBudgetWarnPercent(percent: Int) = launch { preferences.setBudgetWarnPercent(percent) }

    fun commitTransactions(
        drafts: List<DraftTransaction>,
        rememberAccountId: String?,
        rememberChannel: PaymentChannel?,
        summaryText: String? = null,
    ) {
        if (drafts.isEmpty()) return
        launchGuarded("记录保存失败") {
            val ids = drafts.map { repo.commitDraft(it) }
            if (rememberAccountId != null) {
                preferences.rememberPaymentDefaults(rememberAccountId, rememberChannel ?: uiState.value.prefs.lastChannel)
            }
            lastInsertedTxId.value = ids.lastOrNull()
            val msg = summaryText ?: if (ids.size == 1) "已记入 1 笔账单" else "已记入 ${ids.size} 笔账单"
            toastEvent.value = UndoEvent(msg, ids, isDeleteUndo = false)
        }
    }

    fun undoEvent(event: UndoEvent) {
        if (event.undoTxIds.isEmpty()) return
        launch {
            if (event.isDeleteUndo) {
                event.undoTxIds.forEach { repo.restoreTransaction(it) }
                toastEvent.value = UndoEvent("已撤销删除")
            } else {
                event.undoTxIds.forEach { repo.deleteTransaction(it) }
                toastEvent.value = UndoEvent("已撤销刚才的记账")
            }
        }
    }

    fun deleteTransaction(txId: String, title: String? = null) = launch {
        repo.deleteTransaction(txId)
        toastEvent.value = UndoEvent(if (!title.isNullOrBlank()) "已删除「$title」" else "已删除该笔记录", listOf(txId), true)
    }

    fun createRefund(original: TransactionItem, refundAmount: Money, targetAccountId: String) {
        val catId = original.primaryCategoryId ?: return
        launchGuarded("退款失败") {
            val draft = LedgerEngine.refund(
                SeedData.DEFAULT_LEDGER_ID, System.currentTimeMillis(), targetAccountId, catId,
                refundAmount, original.id, "退款：${original.title}",
            )
            repo.commitDraft(draft)
            toastEvent.value = UndoEvent("已记入退款，原分类支出已回冲")
        }
    }

    fun settleReimbursement(original: TransactionItem, settledAmount: Money, targetAssetId: String, shortfallCategoryId: String?) {
        val recPosting = original.postings.firstOrNull { it.amount.isPositive } ?: return
        launchGuarded("核销失败") {
            repo.settleReimbursement(
                original.id, recPosting.accountId, targetAssetId, recPosting.amount,
                settledAmount, shortfallCategoryId, "报销核销：${original.title}",
            )
            toastEvent.value = UndoEvent("报销已核销入账")
        }
    }

    fun reconcileAccount(accountId: String, actualBalance: Money, note: String) = launchGuarded("校准失败") {
        val adjusted = repo.reconcileAccount(accountId, actualBalance, note.ifBlank { "余额对账校准" })
        toastEvent.value = UndoEvent(if (adjusted) "已完成对账校准（不计入日常收支）" else "账面与实际余额已一致")
    }

    fun createAccount(input: CreateAccountInput) = launchGuarded("添加账户失败") {
        val id = repo.createAccount(input)
        if (input.setAsDefault) preferences.rememberPaymentDefaults(id, uiState.value.prefs.lastChannel)
        toastEvent.value = UndoEvent("已添加账户「${input.name}」")
    }

    fun saveMonthlyBudget(limit: Money) = launch {
        repo.saveMonthlyBudget(limit)
        toastEvent.value = UndoEvent("已更新月度预算")
    }

    fun learnCategoryRule(keyword: String, categoryId: String) = launch {
        quickEntryRepo.learnCategoryRule(keyword, categoryId)
    }

    fun saveQuickTemplate(label: String, amount: Money, categoryId: String, accountId: String?, existingId: String?) = launchGuarded("保存模板失败") {
        quickEntryRepo.saveTemplate(label, amount, categoryId, accountId, false, existingId)
        toastEvent.value = UndoEvent(if (existingId == null) "已新增常用模板「$label」" else "已更新模板「$label」")
    }

    fun deleteQuickTemplate(id: String) = launch {
        quickEntryRepo.deleteTemplate(id)
        toastEvent.value = UndoEvent("已删除常用模板")
    }

    suspend fun exportEncryptedBackup(passphrase: String): ByteArray = repo.exportEncryptedBackup(passphrase)
    suspend fun importEncryptedBackup(blob: ByteArray, passphrase: String) {
        repo.importEncryptedBackup(blob, passphrase)
        toastEvent.value = UndoEvent("加密备份已恢复")
    }

    private fun launch(block: suspend () -> Unit) { viewModelScope.launch { block() } }
    private fun launchGuarded(fallbackError: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            runCatching { block() }.onFailure { toastEvent.value = UndoEvent(it.message ?: fallbackError) }
        }
    }

    class Factory(
        private val repo: FolioRepository,
        private val quickEntryRepo: QuickEntryRepository,
        private val preferences: FolioPreferences,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = FolioViewModel(repo, quickEntryRepo, preferences) as T
    }
}

private data class TransientUi(
    val prefs: UserPrefs,
    val rules: List<ParserCategoryRule>,
    val templates: List<QuickTemplateModel>,
    val query: String,
    val toast: UndoEvent?,
    val lastId: String?,
)

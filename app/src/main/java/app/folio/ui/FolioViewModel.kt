package app.folio.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AnalyticsPeriodKind
import app.folio.core.ledger.AnalyticsReport
import app.folio.core.ledger.DateRange
import app.folio.core.ledger.DraftTransaction
import app.folio.core.ledger.LedgerEngine
import app.folio.core.ledger.Money
import app.folio.core.ledger.NetWorthPoint
import app.folio.core.ledger.PaymentChannel
import app.folio.data.db.SeedData
import app.folio.data.prefs.ComposerMode
import app.folio.data.prefs.FolioPreferences
import app.folio.data.prefs.ThemeMode
import app.folio.data.prefs.UserPrefs
import app.folio.data.repo.AccountModel
import app.folio.data.repo.FolioRepository
import app.folio.data.repo.MonthlySummary
import app.folio.data.repo.NetWorthSummary
import app.folio.data.repo.ProfileStats
import app.folio.data.repo.TransactionItem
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
        yearMonth = YearMonth.now(),
        expense = Money.ZERO,
        income = Money.ZERO,
        net = Money.ZERO,
        savedDiscount = Money.ZERO,
        transactions = emptyList(),
        dailyTotals = emptyMap(),
        categoryBreakdown = emptyList(),
        incomeCategoryBreakdown = emptyList(),
        last7DaysExpense = List(7) { 0f },
    ),
    val profileStats: ProfileStats = ProfileStats(),
    val monthlyBudget: Money? = null,
    val analyticsPeriodKind: AnalyticsPeriodKind = AnalyticsPeriodKind.MONTH,
    val analyticsAnchorDate: LocalDate = LocalDate.now(),
    val analyticsReport: AnalyticsReport? = null,
    val netWorthSeries: List<NetWorthPoint> = emptyList(),
    val netWorthMonthsBack: Int = 6,
    val prefs: UserPrefs = UserPrefs(),
    val searchQuery: String = "",
    val lastInsertedTxId: String? = null,
    val toastEvent: UndoEvent? = null,
)

class FolioViewModel(
    private val repo: FolioRepository,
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

    private val analyticsConfigFlow = combine(
        analyticsPeriodKind,
        analyticsAnchorDate,
        analyticsCustomRange,
        netWorthMonthsBack,
    ) { kind, anchor, custom, months -> Quad(kind, anchor, custom, months) }

    private val baseDataFlow = combine(
        repo.observeAccounts(),
        repo.observeRawTransactions(),
        repo.observeBudgets(),
    ) { accounts, rawTx, budgets ->
        val allItems = repo.mapTransactions(rawTx, accounts)
        val netWorth = repo.computeNetWorth(accounts)
        val activeDays = allItems.map { it.localDate }.distinct().size
        Triple(accounts, allItems, Triple(netWorth, activeDays, budgets))
    }.flowOn(Dispatchers.Default)

    val uiState: StateFlow<FolioUiState> = combine(
        selectedMonth,
        baseDataFlow,
        preferences.prefs,
        analyticsConfigFlow,
        combine(searchQuery, toastEvent, lastInsertedTxId) { q, t, id -> Triple(q, t, id) },
    ) { ym, (accounts, allItems, extras), prefs, analyticsCfg, (query, toast, lastId) ->
        val (netWorth, activeDays, budgets) = extras
        val (periodKind, anchorDate, customRange, nwMonths) = analyticsCfg
        val monthly = repo.computeMonthlySummary(ym, allItems, accounts)
        val effectiveAnchor = if (periodKind == AnalyticsPeriodKind.MONTH) ym.atDay(1) else anchorDate
        val report = repo.computeAnalyticsReport(periodKind, effectiveAnchor, customRange, allItems, accounts)
        val nwSeries = repo.computeNetWorthSeries(accounts, allItems, nwMonths)
        val ymStr = ym.toString()
        val budget = (budgets.firstOrNull { it.accountId == null && it.yearMonth == ymStr }
            ?: budgets.firstOrNull { it.accountId == null && it.yearMonth == "DEFAULT" })
            ?.let { Money(it.limitMinor) }

        FolioUiState(
            selectedMonth = ym,
            accounts = accounts,
            allTransactions = allItems,
            netWorth = netWorth,
            monthly = monthly,
            profileStats = ProfileStats(
                activeDays = activeDays,
                totalTxCount = allItems.size,
                monthTxCount = monthly.transactions.size,
            ),
            monthlyBudget = budget,
            analyticsPeriodKind = periodKind,
            analyticsAnchorDate = effectiveAnchor,
            analyticsReport = report,
            netWorthSeries = nwSeries,
            netWorthMonthsBack = nwMonths,
            prefs = prefs,
            searchQuery = query,
            lastInsertedTxId = lastId,
            toastEvent = toast,
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = FolioUiState(),
    )

    init {
        viewModelScope.launch {
            repo.ensureSeeded()
        }
    }

    fun prevMonth() {
        selectedMonth.value = selectedMonth.value.minusMonths(1)
    }

    fun nextMonth() {
        selectedMonth.value = selectedMonth.value.plusMonths(1)
    }

    fun setMonth(ym: YearMonth) {
        selectedMonth.value = ym
        analyticsAnchorDate.value = ym.atDay(1)
    }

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
            AnalyticsPeriodKind.WEEK -> {
                analyticsAnchorDate.value = analyticsAnchorDate.value.plusWeeks(delta.toLong())
            }
            AnalyticsPeriodKind.MONTH -> {
                val nextYm = selectedMonth.value.plusMonths(delta.toLong())
                selectedMonth.value = nextYm
                analyticsAnchorDate.value = nextYm.atDay(1)
            }
            AnalyticsPeriodKind.YEAR -> {
                analyticsAnchorDate.value = analyticsAnchorDate.value.plusYears(delta.toLong())
            }
            AnalyticsPeriodKind.CUSTOM -> {
                val cur = analyticsCustomRange.value ?: DateRange(LocalDate.now().minusDays(29), LocalDate.now())
                val shift = cur.dayCount.toLong() * delta
                analyticsCustomRange.value = DateRange(cur.start.plusDays(shift), cur.endInclusive.plusDays(shift))
            }
            AnalyticsPeriodKind.ALL -> Unit
        }
    }

    fun setAnalyticsCustomRange(start: LocalDate, end: LocalDate) {
        val safeEnd = if (end.isBefore(start)) start else end
        analyticsCustomRange.value = DateRange(start, safeEnd)
        analyticsPeriodKind.value = AnalyticsPeriodKind.CUSTOM
    }

    fun setNetWorthMonthsBack(months: Int) {
        netWorthMonthsBack.value = months.coerceIn(3, 12)
    }

    fun setSearchQuery(q: String) {
        searchQuery.value = q
    }

    fun clearToast() {
        toastEvent.value = null
    }

    fun clearHighlight() {
        lastInsertedTxId.value = null
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferences.setThemeMode(mode) }
    }

    fun toggleHideAmounts() {
        viewModelScope.launch { preferences.toggleHideAmounts() }
    }

    fun setComposerMode(mode: ComposerMode) {
        viewModelScope.launch { preferences.setComposerMode(mode) }
    }

    fun markQuickSamplesSeen() {
        viewModelScope.launch { preferences.markQuickSamplesSeen() }
    }

    fun setAssetsListView(listView: Boolean) {
        viewModelScope.launch { preferences.setAssetsListView(listView) }
    }

    fun setAnalyticsCalendarTab(showCalendar: Boolean) {
        viewModelScope.launch { preferences.setAnalyticsCalendarTab(showCalendar) }
    }

    fun setBudgetWarnPercent(percent: Int) {
        viewModelScope.launch { preferences.setBudgetWarnPercent(percent) }
    }

    fun commitTransactions(
        drafts: List<DraftTransaction>,
        rememberAccountId: String?,
        rememberChannel: PaymentChannel?,
        summaryText: String? = null,
    ) {
        if (drafts.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                val ids = drafts.map { repo.commitDraft(it) }
                if (rememberAccountId != null) {
                    preferences.rememberPaymentDefaults(
                        rememberAccountId,
                        rememberChannel ?: uiState.value.prefs.lastChannel,
                    )
                }
                lastInsertedTxId.value = ids.lastOrNull()
                val msg = summaryText ?: if (ids.size == 1) "已记入 1 笔账单" else "已记入 ${ids.size} 笔账单"
                toastEvent.value = UndoEvent(message = msg, undoTxIds = ids, isDeleteUndo = false)
            }.onFailure {
                toastEvent.value = UndoEvent(message = it.message ?: "记录保存失败")
            }
        }
    }

    fun commitTransaction(
        draft: DraftTransaction,
        rememberAccountId: String?,
        rememberChannel: PaymentChannel?,
        summaryText: String? = null,
    ) = commitTransactions(listOf(draft), rememberAccountId, rememberChannel, summaryText)

    fun undoEvent(event: UndoEvent) {
        if (event.undoTxIds.isEmpty()) return
        viewModelScope.launch {
            if (event.isDeleteUndo) {
                event.undoTxIds.forEach { repo.restoreTransaction(it) }
                toastEvent.value = UndoEvent(message = "已撤销删除")
            } else {
                event.undoTxIds.forEach { repo.deleteTransaction(it) }
                toastEvent.value = UndoEvent(message = "已撤销刚才的记账")
            }
        }
    }

    fun deleteTransaction(txId: String, title: String? = null) {
        viewModelScope.launch {
            repo.deleteTransaction(txId)
            val label = if (!title.isNullOrBlank()) "已删除「$title」" else "已删除该笔记录"
            toastEvent.value = UndoEvent(message = label, undoTxIds = listOf(txId), isDeleteUndo = true)
        }
    }

    fun createRefund(original: TransactionItem, refundAmount: Money, targetAccountId: String) {
        val catId = original.primaryCategoryId ?: return
        viewModelScope.launch {
            runCatching {
                val draft = LedgerEngine.refund(
                    ledgerId = SeedData.DEFAULT_LEDGER_ID,
                    occurredAt = System.currentTimeMillis(),
                    refundToAccountId = targetAccountId,
                    originalExpenseCategoryId = catId,
                    amount = refundAmount,
                    linkedTxId = original.id,
                    note = "退款：${original.title}",
                )
                repo.commitDraft(draft)
                toastEvent.value = UndoEvent("已记入退款，原分类支出已回冲")
            }.onFailure {
                toastEvent.value = UndoEvent(it.message ?: "退款失败")
            }
        }
    }

    fun settleReimbursement(
        original: TransactionItem,
        settledAmount: Money,
        targetAssetId: String,
        shortfallCategoryId: String?,
    ) {
        val recPosting = original.postings.firstOrNull { it.amount.isPositive } ?: return
        viewModelScope.launch {
            runCatching {
                repo.settleReimbursement(
                    originalTxId = original.id,
                    receivableAccountId = recPosting.accountId,
                    targetAssetId = targetAssetId,
                    advancedAmount = recPosting.amount,
                    settledAmount = settledAmount,
                    shortfallCategoryId = shortfallCategoryId,
                    note = "报销核销：${original.title}",
                )
                toastEvent.value = UndoEvent("报销已核销入账")
            }.onFailure {
                toastEvent.value = UndoEvent(it.message ?: "核销失败")
            }
        }
    }

    fun reconcileAccount(accountId: String, actualBalance: Money, note: String) {
        viewModelScope.launch {
            runCatching {
                val adjusted = repo.reconcileAccount(accountId, actualBalance, note.ifBlank { "余额对账校准" })
                toastEvent.value = UndoEvent(
                    if (adjusted) "已完成对账校准（不计入日常收支）" else "账面与实际余额已一致"
                )
            }.onFailure {
                toastEvent.value = UndoEvent(it.message ?: "校准失败")
            }
        }
    }

    fun createAccount(
        name: String,
        subType: AccountSubType,
        initialBalance: Money,
        cardLast4: String?,
        creditLimit: Money?,
        billingDay: Int?,
        repaymentDay: Int?,
        includeInNetWorth: Boolean,
        iconKey: String,
        bankCode: String? = null,
        bankName: String? = null,
        brandColorHex: String? = null,
        accountNote: String? = null,
        setAsDefault: Boolean = false,
    ) {
        viewModelScope.launch {
            runCatching {
                val id = repo.createAccount(
                    name = name,
                    subType = subType,
                    initialBalance = initialBalance,
                    cardLast4 = cardLast4,
                    creditLimit = creditLimit,
                    billingDay = billingDay,
                    repaymentDay = repaymentDay,
                    includeInNetWorth = includeInNetWorth,
                    iconKey = iconKey,
                    bankCode = bankCode,
                    bankName = bankName,
                    brandColorHex = brandColorHex,
                    accountNote = accountNote,
                )
                if (setAsDefault) {
                    preferences.rememberPaymentDefaults(id, uiState.value.prefs.lastChannel)
                }
                toastEvent.value = UndoEvent("已添加账户「$name」")
            }.onFailure {
                toastEvent.value = UndoEvent(it.message ?: "添加账户失败")
            }
        }
    }

    fun updateAccount(
        accountId: String,
        name: String,
        cardLast4: String?,
        creditLimit: Money?,
        billingDay: Int?,
        repaymentDay: Int?,
        includeInNetWorth: Boolean,
        bankCode: String?,
        bankName: String?,
        brandColorHex: String?,
        accountNote: String?,
    ) {
        viewModelScope.launch {
            runCatching {
                repo.updateAccount(
                    accountId = accountId,
                    name = name,
                    cardLast4 = cardLast4,
                    creditLimit = creditLimit,
                    billingDay = billingDay,
                    repaymentDay = repaymentDay,
                    includeInNetWorth = includeInNetWorth,
                    bankCode = bankCode,
                    bankName = bankName,
                    brandColorHex = brandColorHex,
                    accountNote = accountNote,
                )
                toastEvent.value = UndoEvent("已更新账户信息")
            }.onFailure {
                toastEvent.value = UndoEvent(it.message ?: "更新失败")
            }
        }
    }

    fun saveMonthlyBudget(limit: Money) {
        viewModelScope.launch {
            repo.saveMonthlyBudget(limit)
            toastEvent.value = UndoEvent("已更新月度预算")
        }
    }

    suspend fun exportEncryptedBackup(passphrase: String): ByteArray =
        repo.exportEncryptedBackup(passphrase)

    suspend fun importEncryptedBackup(blob: ByteArray, passphrase: String) {
        repo.importEncryptedBackup(blob, passphrase)
        toastEvent.value = UndoEvent("加密备份已恢复")
    }

    class Factory(
        private val repo: FolioRepository,
        private val preferences: FolioPreferences,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            FolioViewModel(repo, preferences) as T
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

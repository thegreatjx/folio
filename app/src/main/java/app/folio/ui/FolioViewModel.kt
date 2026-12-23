package app.folio.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.folio.core.ledger.AnalyticsPeriodKind
import app.folio.core.ledger.ClosedLoopEngine
import app.folio.core.ledger.DateRange
import app.folio.core.ledger.DraftTransaction
import app.folio.core.ledger.LedgerEngine
import app.folio.core.ledger.LedgerFilterState
import app.folio.core.ledger.Money
import app.folio.core.ledger.PaymentChannel
import app.folio.core.ledger.RecurringOccurrence
import app.folio.core.ledger.ReimburseStatus
import app.folio.data.db.SeedData
import app.folio.data.prefs.ComposerMode
import app.folio.data.prefs.FolioPreferences
import app.folio.data.prefs.ThemeMode
import app.folio.data.repo.CreateAccountInput
import app.folio.data.repo.FolioRepository
import app.folio.data.repo.TransactionItem
import app.folio.feature.budget.data.BudgetRecurringRepository
import app.folio.feature.budget.data.SaveRecurringRuleInput
import app.folio.feature.quickentry.data.QuickEntryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

class FolioViewModel(
    private val repo: FolioRepository,
    private val quickEntryRepo: QuickEntryRepository,
    private val budgetRepo: BudgetRecurringRepository,
    private val preferences: FolioPreferences,
) : ViewModel() {

    private val selectedMonth = MutableStateFlow(YearMonth.now())
    private val analyticsPeriodKind = MutableStateFlow(AnalyticsPeriodKind.MONTH)
    private val analyticsAnchorDate = MutableStateFlow(LocalDate.now())
    private val analyticsCustomRange = MutableStateFlow<DateRange?>(null)
    private val netWorthMonthsBack = MutableStateFlow(6)
    private val ledgerFilter = MutableStateFlow(LedgerFilterState())
    private val toastEvent = MutableStateFlow<UndoEvent?>(null)
    private val lastInsertedTxId = MutableStateFlow<String?>(null)

    val uiState: StateFlow<FolioUiState> = buildFolioUiStateFlow(
        repo = repo,
        quickEntryRepo = quickEntryRepo,
        budgetRepo = budgetRepo,
        preferences = preferences,
        selectedMonth = selectedMonth,
        analyticsPeriodKind = analyticsPeriodKind,
        analyticsAnchorDate = analyticsAnchorDate,
        analyticsCustomRange = analyticsCustomRange,
        netWorthMonthsBack = netWorthMonthsBack,
        ledgerFilter = ledgerFilter,
        toastEvent = toastEvent,
        lastInsertedTxId = lastInsertedTxId,
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FolioUiState())

    init {
        viewModelScope.launch {
            repo.ensureSeeded()
            quickEntryRepo.ensureDefaultTemplatesSeeded()
            val autoCount = runCatching { budgetRepo.autoPostDueRecurringRules() }.getOrDefault(0)
            if (autoCount > 0) {
                toastEvent.value = UndoEvent("已自动入账 $autoCount 笔到期固定支出")
            }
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
    fun setSearchQuery(q: String) { ledgerFilter.value = ledgerFilter.value.copy(query = q) }
    fun setLedgerFilter(filter: LedgerFilterState) { ledgerFilter.value = filter }
    fun resetLedgerFilter() { ledgerFilter.value = LedgerFilterState() }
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

    fun createRefund(original: TransactionItem, refundAmount: Money, targetAccountId: String, refundNote: String = "") {
        val catId = original.primaryCategoryId ?: return
        launchGuarded("退款失败") {
            val refState = uiState.value.refundStates[original.id]
            val origAmt = refState?.originalAmount ?: original.displayAmount.absolute
            val alreadyRefunded = refState?.refundedAmount ?: Money.ZERO
            val validAmt = ClosedLoopEngine.validateRefundAmount(origAmt, alreadyRefunded, refundAmount)
            val noteText = refundNote.ifBlank { "退款：${original.title}" }
            val draft = LedgerEngine.refund(
                SeedData.DEFAULT_LEDGER_ID, System.currentTimeMillis(), targetAccountId, catId,
                validAmt, original.id, noteText,
            )
            val id = repo.commitDraft(draft)
            toastEvent.value = UndoEvent("已记入退款 ${validAmt.format()}，原支出已冲抵", listOf(id))
        }
    }

    fun settleReimbursement(original: TransactionItem, settledAmount: Money, targetAssetId: String, shortfallCategoryId: String?) {
        val remState = uiState.value.reimburseStates[original.id]
        val recAccId = remState?.receivableAccountId ?: original.postings.firstOrNull { it.amount.isPositive }?.accountId ?: return
        val remaining = remState?.remainingReceivable ?: original.postings.firstOrNull { it.amount.isPositive }?.amount ?: return
        launchGuarded("核销失败") {
            repo.settleReimbursement(
                original.id, recAccId, targetAssetId, remaining,
                settledAmount, shortfallCategoryId, "报销核销：${original.title}",
            )
            toastEvent.value = UndoEvent("报销已核销入账")
        }
    }

    fun settleReimbursementPartial(original: TransactionItem, receivedAmount: Money, targetAssetId: String) {
        val remState = uiState.value.reimburseStates[original.id]
        val recAccId = remState?.receivableAccountId ?: original.postings.firstOrNull { it.amount.isPositive }?.accountId ?: return
        val remaining = remState?.remainingReceivable ?: original.postings.firstOrNull { it.amount.isPositive }?.amount ?: return
        launchGuarded("核销失败") {
            val status = repo.settleReimbursementPartial(
                original.id, recAccId, targetAssetId, remaining, receivedAmount, "部分报销：${original.title}",
            )
            val msg = if (status == ReimburseStatus.SETTLED) "已全部回款并结清" else "已记录部分报销 ${receivedAmount.format()}"
            toastEvent.value = UndoEvent(msg)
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

    fun saveTotalBudget(limit: Money, rolloverEnabled: Boolean) = launchGuarded("保存预算失败") {
        budgetRepo.saveTotalBudget(limit, rolloverEnabled)
        toastEvent.value = UndoEvent("已更新月度总预算")
    }

    fun saveCategoryBudget(categoryId: String, limit: Money, rolloverEnabled: Boolean) = launchGuarded("保存预算失败") {
        budgetRepo.saveCategoryBudget(categoryId, limit, rolloverEnabled)
        toastEvent.value = UndoEvent("已更新分类预算")
    }

    fun deleteCategoryBudget(categoryId: String) = launch {
        budgetRepo.deleteCategoryBudget(categoryId)
        toastEvent.value = UndoEvent("已移除分类预算")
    }

    fun saveRecurringRule(input: SaveRecurringRuleInput) = launchGuarded("保存规则失败") {
        budgetRepo.saveRecurringRule(input)
        toastEvent.value = UndoEvent(if (input.id == null) "已添加固定支出「${input.name}」" else "已更新固定支出「${input.name}」")
    }

    fun deleteRecurringRule(id: String) = launch {
        budgetRepo.deleteRecurringRule(id)
        toastEvent.value = UndoEvent("已删除固定支出规则")
    }

    fun confirmRecurring(occ: RecurringOccurrence) = launchGuarded("入账失败") {
        val txId = budgetRepo.confirmRecurringOccurrence(occ)
        if (txId != null) {
            toastEvent.value = UndoEvent("已入账「${occ.rule.name}」${occ.rule.amount.format()}", listOf(txId))
        } else {
            toastEvent.value = UndoEvent("本月该笔固定支出已入账")
        }
    }

    fun learnCategoryRule(keyword: String, categoryId: String) = launch { quickEntryRepo.learnCategoryRule(keyword, categoryId) }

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
        private val budgetRepo: BudgetRecurringRepository,
        private val preferences: FolioPreferences,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            FolioViewModel(repo, quickEntryRepo, budgetRepo, preferences) as T
    }
}

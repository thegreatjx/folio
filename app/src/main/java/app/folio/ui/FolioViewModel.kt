package app.folio.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.folio.core.ledger.AnalyticsPeriodKind
import app.folio.core.ledger.BudgetRebalanceAllocation
import app.folio.core.ledger.ClosedLoopEngine
import app.folio.core.ledger.DateRange
import app.folio.core.ledger.DraftTransaction
import app.folio.core.ledger.LedgerEngine
import app.folio.core.ledger.LedgerFilterState
import app.folio.core.ledger.Money
import app.folio.core.ledger.PaymentChannel
import app.folio.core.ledger.RecurringOccurrence
import app.folio.core.ledger.ReimburseStatus
import app.folio.core.ledger.ai.AiConfig
import app.folio.core.ledger.ai.AiConnectionResult
import app.folio.core.ledger.ai.AiDraftItem
import app.folio.core.ledger.ai.AiParseResult
import app.folio.core.ledger.ai.RefundCandidate
import app.folio.core.ledger.sync.CloudConnectionCheckResult
import app.folio.core.ledger.sync.CloudSyncConfig
import app.folio.core.ledger.sync.CloudSyncConflictException
import app.folio.core.ledger.transfer.BillColumnMapping
import app.folio.core.ledger.transfer.BillImportResult
import app.folio.core.ledger.transfer.ParsedImportRow
import app.folio.core.ledger.transfer.RawBillTable
import app.folio.data.backup.BackupPreviewInfo
import app.folio.data.backup.BackupSnapshot
import app.folio.data.db.SeedData
import app.folio.data.prefs.ComposerMode
import app.folio.data.prefs.FolioPreferences
import app.folio.data.prefs.ThemeMode
import app.folio.data.repo.CreateAccountInput
import app.folio.data.repo.FolioRepository
import app.folio.data.repo.TagModel
import app.folio.data.repo.TransactionItem
import app.folio.feature.ai.data.AiQuickEntryRepository
import app.folio.feature.ai.data.AiStoredState
import app.folio.feature.budget.data.BudgetRecurringRepository
import app.folio.feature.budget.data.SaveRecurringRuleInput
import app.folio.feature.quickentry.data.QuickEntryRepository
import app.folio.feature.sync.data.CloudSyncRepository
import app.folio.feature.sync.data.CloudSyncStoredState
import app.folio.feature.transfer.data.BillTransferRepository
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
    private val transferRepo: BillTransferRepository,
    private val cloudSyncRepo: CloudSyncRepository,
    private val aiRepo: AiQuickEntryRepository,
    private val preferences: FolioPreferences,
) : ViewModel() {

    val cloudSyncState: StateFlow<CloudSyncStoredState> = cloudSyncRepo.state
    val aiState: StateFlow<AiStoredState> = aiRepo.state

    private val selectedMonth = MutableStateFlow(YearMonth.now())
    private val analyticsActive = MutableStateFlow(false)
    private val analyticsPeriodKind = MutableStateFlow(AnalyticsPeriodKind.MONTH)
    private val analyticsAnchorDate = MutableStateFlow(LocalDate.now())
    private val analyticsCustomRange = MutableStateFlow<DateRange?>(null)
    private val netWorthMonthsBack = MutableStateFlow(6)
    private val ledgerFilter = MutableStateFlow(LedgerFilterState())
    private val _toastEvent = MutableStateFlow<UndoEvent?>(null)
    private val _lastInsertedTxId = MutableStateFlow<String?>(null)

    val toastEvent: StateFlow<UndoEvent?> = _toastEvent
    val lastInsertedTxId: StateFlow<String?> = _lastInsertedTxId

    private val pipeline = buildFolioStatePipeline(
        viewModelScope, repo, quickEntryRepo, budgetRepo, preferences,
        selectedMonth, analyticsActive, analyticsPeriodKind, analyticsAnchorDate, analyticsCustomRange,
        netWorthMonthsBack, ledgerFilter,
    )

    val uiState: StateFlow<FolioUiState> = pipeline.uiStateFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FolioUiState())

    val analyticsState: StateFlow<AnalyticsUiState> = pipeline.analyticsStateFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AnalyticsUiState())

    fun setAnalyticsActive(active: Boolean) { analyticsActive.value = active }

    init {
        viewModelScope.launch {
            repo.ensureSeeded()
            quickEntryRepo.ensureDefaultTemplatesSeeded()
            val autoCount = runCatching { budgetRepo.autoPostDueRecurringRules() }.getOrDefault(0)
            if (autoCount > 0) _toastEvent.value = UndoEvent("已自动入账 $autoCount 笔到期固定支出")
        }
    }

    fun prevMonth() { selectedMonth.value = selectedMonth.value.minusMonths(1) }
    fun nextMonth() { selectedMonth.value = selectedMonth.value.plusMonths(1) }
    fun setMonth(ym: YearMonth) { selectedMonth.value = ym; analyticsAnchorDate.value = ym.atDay(1) }

    fun setAnalyticsPeriodKind(kind: AnalyticsPeriodKind) {
        analyticsPeriodKind.value = kind
        if (kind == AnalyticsPeriodKind.MONTH) analyticsAnchorDate.value = selectedMonth.value.atDay(1)
        else if (kind == AnalyticsPeriodKind.CUSTOM && analyticsCustomRange.value == null) analyticsCustomRange.value = DateRange(LocalDate.now().minusDays(29), LocalDate.now())
    }

    fun stepAnalyticsPeriod(delta: Int) {
        when (analyticsPeriodKind.value) {
            AnalyticsPeriodKind.WEEK -> analyticsAnchorDate.value = analyticsAnchorDate.value.plusWeeks(delta.toLong())
            AnalyticsPeriodKind.MONTH -> setMonth(selectedMonth.value.plusMonths(delta.toLong()))
            AnalyticsPeriodKind.YEAR -> analyticsAnchorDate.value = analyticsAnchorDate.value.plusYears(delta.toLong())
            AnalyticsPeriodKind.CUSTOM -> {
                val cur = analyticsCustomRange.value ?: DateRange(LocalDate.now().minusDays(29), LocalDate.now())
                val shift = cur.dayCount.toLong() * delta; analyticsCustomRange.value = DateRange(cur.start.plusDays(shift), cur.endInclusive.plusDays(shift))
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
    fun clearToast() { _toastEvent.value = null }
    fun clearHighlight() { _lastInsertedTxId.value = null }
    fun showNotice(message: String) { _toastEvent.value = UndoEvent(message) }
    private val currentLedgerId: String get() = uiState.value.activeLedgerId

    fun switchLedger(ledgerId: String) = launch {
        preferences.setActiveLedgerId(ledgerId)
        val name = uiState.value.ledgers.firstOrNull { it.id == ledgerId }?.name
        if (name != null) _toastEvent.value = UndoEvent("已切换至「$name」")
    }

    fun createLedger(name: String) = launchGuarded("新建账本失败") {
        val created = repo.createLedger(name)
        preferences.setActiveLedgerId(created.id)
        cloudSyncRepo.scheduleAutoSync()
        _toastEvent.value = UndoEvent("已创建并切换至「${created.name}」")
    }

    fun renameLedger(ledgerId: String, newName: String) = launchGuarded("修改账本名称失败") {
        repo.renameLedger(ledgerId, newName)
        cloudSyncRepo.scheduleAutoSync()
        _toastEvent.value = UndoEvent("账本已更名为「${newName.trim()}」")
    }

    fun deleteLedger(ledgerId: String) = launchGuarded("删除账本失败") {
        val targetName = uiState.value.ledgers.firstOrNull { it.id == ledgerId }?.name
        val fallback = uiState.value.ledgers.firstOrNull { it.id != ledgerId }?.id
        repo.deleteLedger(ledgerId)
        if (currentLedgerId == ledgerId && fallback != null) preferences.setActiveLedgerId(fallback)
        cloudSyncRepo.scheduleAutoSync()
        _toastEvent.value = UndoEvent(if (targetName != null) "已删除账本「$targetName」" else "已删除账本")
    }

    fun setThemeMode(mode: ThemeMode) = launch { preferences.setThemeMode(mode) }
    fun toggleHideAmounts() = launch { preferences.toggleHideAmounts() }
    fun setComposerMode(mode: ComposerMode) = launch { preferences.setComposerMode(mode) }
    fun markQuickSamplesSeen() = launch { preferences.markQuickSamplesSeen() }
    fun setAssetsListView(listView: Boolean) = launch { preferences.setAssetsListView(listView) }
    fun setAnalyticsCalendarTab(showCalendar: Boolean) = launch { preferences.setAnalyticsCalendarTab(showCalendar) }
    fun setBudgetWarnPercent(percent: Int) = launch { preferences.setBudgetWarnPercent(percent) }

    suspend fun createTag(name: String, colorHex: String): Result<TagModel> = runCatching {
        val created = repo.createTag(name, colorHex)
        cloudSyncRepo.scheduleAutoSync()
        created
    }

    fun commitTransactions(drafts: List<DraftTransaction>, rememberAccountId: String?, summaryText: String? = null, tagIds: List<String> = emptyList()) {
        if (drafts.isEmpty()) return
        launchGuarded("记录保存失败") {
            val ledgerId = currentLedgerId
            val ids = drafts.map { repo.commitDraft(it.copy(ledgerId = ledgerId, paymentChannel = PaymentChannel.NONE), tagIds) }
            if (rememberAccountId != null) preferences.rememberPaymentDefaults(rememberAccountId)
            _lastInsertedTxId.value = ids.lastOrNull()
            cloudSyncRepo.scheduleAutoSync()
        }
    }

    fun undoEvent(event: UndoEvent) {
        if (event.undoTxIds.isEmpty()) return
        launch {
            if (event.isDeleteUndo) {
                repo.restoreTransactionsBatch(event.undoTxIds)
                _toastEvent.value = UndoEvent("已撤销删除")
            } else {
                event.undoTxIds.forEach { repo.deleteTransaction(it) }
                _toastEvent.value = UndoEvent("已撤销刚才的记账")
            }
            cloudSyncRepo.scheduleAutoSync()
        }
    }

    fun deleteTransaction(txId: String, title: String? = null) = launchGuarded("删除失败") {
        val ids = repo.deleteTransactionWithRefunds(txId)
        cloudSyncRepo.scheduleAutoSync()
        _toastEvent.value = UndoEvent(if (!title.isNullOrBlank()) "已删除「$title」" else "已删除该笔记录", ids, true)
    }

    fun updateTransaction(draft: DraftTransaction, tagIds: List<String>, onSuccess: () -> Unit = {}) {
        launchGuarded("修改保存失败") {
            repo.updateTransaction(draft, tagIds)
            cloudSyncRepo.scheduleAutoSync()
            _lastInsertedTxId.value = draft.id
            _toastEvent.value = UndoEvent("已保存修改")
            onSuccess()
        }
    }

    fun createRefund(original: TransactionItem, refundAmount: Money, targetAccountId: String, refundNote: String = "") {
        val catId = original.primaryCategoryId ?: return
        launchGuarded("退款失败") {
            val refState = uiState.value.refundStates[original.id]
            val validAmt = ClosedLoopEngine.validateRefundAmount(refState?.originalAmount ?: original.displayAmount.absolute, refState?.refundedAmount ?: Money.ZERO, refundAmount)
            val draft = LedgerEngine.refund(currentLedgerId, System.currentTimeMillis(), targetAccountId, catId, validAmt, original.id, refundNote.ifBlank { "退款：${original.title}" })
            val id = repo.commitDraft(draft)
            cloudSyncRepo.scheduleAutoSync()
            _toastEvent.value = UndoEvent("已记入退款 ${validAmt.format()}，已扣减原支出", listOf(id))
        }
    }

    fun settleReimbursement(original: TransactionItem, settledAmount: Money, targetAssetId: String, shortfallCategoryId: String?) {
        val remState = uiState.value.reimburseStates[original.id]
        val recAccId = remState?.receivableAccountId ?: original.postings.firstOrNull { it.amount.isPositive }?.accountId ?: return
        val remaining = remState?.remainingReceivable ?: original.postings.firstOrNull { it.amount.isPositive }?.amount ?: return
        launchGuarded("报销入账失败") {
            repo.settleReimbursement(original.id, recAccId, targetAssetId, remaining, settledAmount, shortfallCategoryId, "报销入账：${original.title}", currentLedgerId)
            _toastEvent.value = UndoEvent("已记录报销入账")
            cloudSyncRepo.scheduleAutoSync()
        }
    }

    fun settleReimbursementPartial(original: TransactionItem, receivedAmount: Money, targetAssetId: String) {
        val remState = uiState.value.reimburseStates[original.id]
        val recAccId = remState?.receivableAccountId ?: original.postings.firstOrNull { it.amount.isPositive }?.accountId ?: return
        val remaining = remState?.remainingReceivable ?: original.postings.firstOrNull { it.amount.isPositive }?.amount ?: return
        launchGuarded("报销入账失败") {
            val status = repo.settleReimbursementPartial(original.id, recAccId, targetAssetId, remaining, receivedAmount, "部分报销：${original.title}", currentLedgerId)
            cloudSyncRepo.scheduleAutoSync()
            _toastEvent.value = UndoEvent(if (status == ReimburseStatus.SETTLED) "已全部回款并结清" else "已记录部分报销 ${receivedAmount.format()}")
        }
    }

    fun reconcileAccount(accountId: String, actualBalance: Money, note: String) = launchGuarded("修改余额失败") {
        val adjusted = repo.reconcileAccount(accountId, actualBalance, note.ifBlank { "余额调整" }, currentLedgerId)
        if (adjusted) cloudSyncRepo.scheduleAutoSync()
        _toastEvent.value = UndoEvent(if (adjusted) "已更新余额（不计入本月收支）" else "当前余额没有变化")
    }

    fun archiveAccount(accountId: String, accountName: String) = launchGuarded("隐藏账户失败") {
        repo.setAccountArchived(accountId, true)
        cloudSyncRepo.scheduleAutoSync()
        _toastEvent.value = UndoEvent("已隐藏「$accountName」，历史流水不受影响")
    }

    fun unarchiveAccount(accountId: String, accountName: String) = launchGuarded("恢复账户失败") {
        repo.setAccountArchived(accountId, false)
        cloudSyncRepo.scheduleAutoSync()
        _toastEvent.value = UndoEvent("已恢复显示「$accountName」")
    }

    fun renameAccount(accountId: String, newName: String) = launchGuarded("修改名称失败") {
        repo.renameAccount(accountId, newName)
        cloudSyncRepo.scheduleAutoSync()
        _toastEvent.value = UndoEvent("已更名为「${newName.trim()}」")
    }

    fun createAccount(input: CreateAccountInput) = launchGuarded("添加账户失败") {
        val id = repo.createAccount(input, currentLedgerId)
        if (input.setAsDefault) preferences.rememberPaymentDefaults(id)
        cloudSyncRepo.scheduleAutoSync()
        _toastEvent.value = UndoEvent("已添加账户「${input.name}」")
    }

    fun saveTotalBudget(limit: Money, rolloverEnabled: Boolean) = launchGuarded("保存预算失败") { budgetRepo.saveTotalBudget(limit, rolloverEnabled, currentLedgerId); cloudSyncRepo.scheduleAutoSync(); _toastEvent.value = UndoEvent("已更新月度总预算") }
    fun deleteTotalBudget() = launch { budgetRepo.deleteTotalBudget(currentLedgerId); cloudSyncRepo.scheduleAutoSync(); _toastEvent.value = UndoEvent("已关闭月度总预算") }
    fun saveCategoryBudget(categoryId: String, limit: Money, rolloverEnabled: Boolean) = launchGuarded("保存预算失败") { budgetRepo.saveCategoryBudget(categoryId, limit, rolloverEnabled, currentLedgerId); cloudSyncRepo.scheduleAutoSync(); _toastEvent.value = UndoEvent("已更新分类预算") }
    fun deleteCategoryBudget(categoryId: String) = launch { budgetRepo.deleteCategoryBudget(categoryId, currentLedgerId); cloudSyncRepo.scheduleAutoSync(); _toastEvent.value = UndoEvent("已移除分类预算") }
    fun rebalanceBudget(allocation: BudgetRebalanceAllocation) = launchGuarded("调整预算分配失败") { budgetRepo.applyBudgetRebalance(allocation, currentLedgerId); cloudSyncRepo.scheduleAutoSync(); _toastEvent.value = UndoEvent("已调整 ${allocation.transferAmount.format()} 预算，本月总预算不变") }
    fun saveRecurringRule(input: SaveRecurringRuleInput) = launchGuarded("保存规则失败") { budgetRepo.saveRecurringRule(input, currentLedgerId); cloudSyncRepo.scheduleAutoSync(); _toastEvent.value = UndoEvent(if (input.id == null) "已添加固定支出「${input.name}」" else "已更新固定支出「${input.name}」") }
    fun deleteRecurringRule(id: String) = launch { budgetRepo.deleteRecurringRule(id); cloudSyncRepo.scheduleAutoSync(); _toastEvent.value = UndoEvent("已删除固定支出规则") }

    fun confirmRecurring(occ: RecurringOccurrence) = launchGuarded("入账失败") {
        val txId = budgetRepo.confirmRecurringOccurrence(occ, currentLedgerId)
        if (txId != null) { cloudSyncRepo.scheduleAutoSync(); _toastEvent.value = UndoEvent("已入账「${occ.rule.name}」${occ.rule.amount.format()}", listOf(txId)) }
        else _toastEvent.value = UndoEvent("本月该笔固定支出已入账")
    }

    fun learnCategoryRule(keyword: String, categoryId: String) = launch { quickEntryRepo.learnCategoryRule(keyword, categoryId) }

    fun saveQuickTemplate(label: String, amount: Money, categoryId: String, accountId: String?, existingId: String?) = launchGuarded("保存模板失败") {
        quickEntryRepo.saveTemplate(label, amount, categoryId, accountId, false, existingId)
        _toastEvent.value = UndoEvent(if (existingId == null) "已新增常用模板「$label」" else "已更新模板「$label」")
    }

    fun deleteQuickTemplate(id: String) = launch {
        quickEntryRepo.deleteTemplate(id)
        _toastEvent.value = UndoEvent("已删除常用模板")
    }

    suspend fun exportPlainCsv(): ByteArray = transferRepo.exportPlainCsv(currentLedgerId)
    suspend fun exportPlainJson(): ByteArray = transferRepo.exportPlainJson()
    suspend fun inspectImportFile(fileName: String, bytes: ByteArray, password: String?): BillImportResult =
        transferRepo.inspectImportFile(fileName, bytes, password, uiState.value.prefs.lastAccountId, currentLedgerId)
    suspend fun applyColumnMapping(fileName: String, table: RawBillTable, mapping: BillColumnMapping): BillImportResult =
        transferRepo.applyColumnMapping(fileName, table, mapping, uiState.value.prefs.lastAccountId, currentLedgerId)

    suspend fun commitImportedRows(rows: List<ParsedImportRow>, skipDuplicates: Boolean, autoZeroBalance: Boolean = false): Int {
        val count = transferRepo.commitImportedRows(rows, uiState.value.prefs.lastAccountId, skipDuplicates, autoZeroBalance, currentLedgerId)
        if (count > 0) cloudSyncRepo.scheduleAutoSync()
        val suffix = if (count > 0 && autoZeroBalance) "，涉及账户已自动归零" else ""
        _toastEvent.value = UndoEvent(if (count > 0) "已成功导入 $count 笔账单$suffix" else "没有可导入的新账单")
        return count
    }

    fun saveCloudSyncConfig(config: CloudSyncConfig) = cloudSyncRepo.saveConfig(config)
    suspend fun testCloudConnection(config: CloudSyncConfig): CloudConnectionCheckResult = cloudSyncRepo.testConnection(config)
    fun triggerCloudBackup(config: CloudSyncConfig = cloudSyncState.value.config) = launch { runCloudBackup(config) }
    suspend fun runCloudBackupWithResult(config: CloudSyncConfig, forceOverwrite: Boolean = false): Result<String> {
        val result = cloudSyncRepo.backupNow(config, forceOverwrite = forceOverwrite)
        result
            .onSuccess { _toastEvent.value = UndoEvent("云端备份成功") }
            .onFailure { err ->
                if (err !is CloudSyncConflictException) {
                    _toastEvent.value = UndoEvent(err.message ?: "云端备份失败")
                }
            }
        return result
    }
    suspend fun runCloudBackup(config: CloudSyncConfig) {
        runCloudBackupWithResult(config)
    }
    suspend fun restoreFromCloud(config: CloudSyncConfig) {
        cloudSyncRepo.restoreLatest(config)
            .onSuccess { _toastEvent.value = UndoEvent("已从云端恢复 ${it.txCount} 笔账单（已自动备份本地）") }
            .onFailure { _toastEvent.value = UndoEvent(it.message ?: "云端恢复失败") }
    }
    suspend fun exportEncryptedBackup(passphrase: String): ByteArray = repo.exportEncryptedBackup(passphrase)
    suspend fun importEncryptedBackup(blob: ByteArray, passphrase: String) {
        repo.importEncryptedBackup(blob, passphrase)
        _toastEvent.value = UndoEvent("加密备份已恢复")
    }
    suspend fun importPlainJsonBackup(bytes: ByteArray) {
        repo.importPlainJsonBackup(bytes)
        _toastEvent.value = UndoEvent("JSON 快照备份已恢复")
    }
    fun previewPlainJsonBackup(bytes: ByteArray): BackupPreviewInfo = repo.previewPlainJsonBackup(bytes)
    fun previewEncryptedBackup(blob: ByteArray, passphrase: String): BackupPreviewInfo =
        repo.previewEncryptedBackup(blob, passphrase)
    suspend fun applyBackupSnapshot(snapshot: BackupSnapshot, successMessage: String) {
        repo.applyVerifiedBackup(snapshot)
        _toastEvent.value = UndoEvent(successMessage)
    }

    fun saveAiConfig(config: AiConfig) = aiRepo.saveConfig(config)
    suspend fun testAiConnection(config: AiConfig): AiConnectionResult = aiRepo.testConnection(config)
    suspend fun parseLongTextWithAi(input: String): Result<AiParseResult> = runCatching {
        aiRepo.parseLongText(input, uiState.value.accounts, uiState.value.prefs.lastAccountId)
    }
    fun findRefundCandidates(item: AiDraftItem): List<RefundCandidate> =
        aiRepo.findRefundCandidates(item, uiState.value.allTransactions)

    fun commitAiDrafts(items: List<AiDraftItem>) {
        if (items.isEmpty()) return
        val state = uiState.value
        val drafts = aiRepo.buildDraftTransactions(items, state.accounts, state.prefs.lastAccountId, ledgerId = state.activeLedgerId)
        if (drafts.isEmpty()) { _toastEvent.value = UndoEvent("没有可入账的有效草稿"); return }
        val totalMinor = items.sumOf { it.amount.minor }
        val summary = if (drafts.size == 1) "AI 草稿已入账 ${Money(totalMinor).format()}" else "已批量入账 ${drafts.size} 笔 AI 草稿"
        commitTransactions(drafts, items.firstOrNull()?.accountId, summary)
    }

    fun buildMarkdownReviewSummary(isYear: Boolean): String {
        val s = uiState.value
        return aiRepo.buildMarkdownReviewSummary(isYear, s.selectedMonth, s.accounts, s.allTransactions, s.budgetSnapshot, s.recurringSummary)
    }

    private fun launch(block: suspend () -> Unit) { viewModelScope.launch { block() } }
    private fun launchGuarded(fallbackError: String, block: suspend () -> Unit) {
        viewModelScope.launch { runCatching { block() }.onFailure { _toastEvent.value = UndoEvent(it.message ?: fallbackError) } }
    }

    class Factory(
        private val repo: FolioRepository,
        private val quickEntryRepo: QuickEntryRepository,
        private val budgetRepo: BudgetRecurringRepository,
        private val transferRepo: BillTransferRepository,
        private val cloudSyncRepo: CloudSyncRepository,
        private val aiRepo: AiQuickEntryRepository,
        private val preferences: FolioPreferences,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            FolioViewModel(repo, quickEntryRepo, budgetRepo, transferRepo, cloudSyncRepo, aiRepo, preferences) as T
    }
}

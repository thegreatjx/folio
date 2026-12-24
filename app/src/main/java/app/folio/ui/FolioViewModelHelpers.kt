package app.folio.ui

import app.folio.core.ledger.AccountType
import app.folio.core.ledger.ClosedLoopEngine
import app.folio.core.ledger.DraftTransaction
import app.folio.core.ledger.LedgerEngine
import app.folio.core.ledger.Money
import app.folio.core.ledger.RecurringEngine
import app.folio.core.ledger.RecurringOccurrence
import app.folio.core.ledger.ReimburseStatus
import app.folio.core.ledger.ai.AiDraftItem
import app.folio.core.ledger.sync.CloudSyncConfig
import app.folio.core.ledger.sync.CloudSyncConflictException
import app.folio.core.ledger.transfer.BillColumnMapping
import app.folio.core.ledger.transfer.BillImportResult
import app.folio.core.ledger.transfer.ParsedImportRow
import app.folio.core.ledger.transfer.RawBillTable
import app.folio.data.backup.BackupPreviewInfo
import app.folio.data.backup.BackupSnapshot
import app.folio.data.backup.LocalSafetyBackupInfo
import app.folio.data.backup.LocalSafetyRestoreOutcome
import app.folio.data.repo.FolioRepository
import app.folio.data.repo.TransactionItem
import app.folio.feature.ai.data.AiQuickEntryRepository
import app.folio.feature.budget.data.AutoPostRecurringResult
import app.folio.feature.budget.data.BudgetRecurringRepository
import app.folio.feature.quickentry.data.QuickEntryRepository
import app.folio.feature.sync.data.CloudSyncRepository
import app.folio.feature.transfer.data.BillTransferRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal inline fun <T> runSuspendCatching(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (ce: CancellationException) {
    throw ce
} catch (err: Throwable) {
    Result.failure(err)
}

internal sealed interface AiDraftCommitPlan {
    data class Error(val message: String) : AiDraftCommitPlan
    data class Ready(
        val drafts: List<DraftTransaction>,
        val rememberAccountId: String?,
        val summaryText: String,
    ) : AiDraftCommitPlan
}

internal fun reconcileUiStateRecurringAmounts(state: FolioUiState): FolioUiState {
    val paid = state.recurringSummary.paid
    if (paid.isEmpty()) return state
    val paidTxIds = paid.mapNotNullTo(HashSet(paid.size * 2)) { it.paidTxId }
    if (paidTxIds.isEmpty()) return state
    val amountsById = HashMap<String, Money>(paidTxIds.size * 2)
    for (i in state.allTransactions.indices) {
        val tx = state.allTransactions[i]
        if (tx.id !in paidTxIds) continue
        var expMinor = 0L
        val postings = tx.postings
        for (j in postings.indices) {
            val p = postings[j]
            if (p.accountType == AccountType.EXPENSE && p.amount.isPositive) {
                expMinor += p.amount.minor
            }
        }
        val actual = if (expMinor > 0L) Money(expMinor) else tx.displayAmount.absolute.takeIf { it.isPositive }
        if (actual != null) amountsById[tx.id] = actual
    }
    val reconciled = RecurringEngine.reconcilePaidAmounts(state.recurringSummary, amountsById)
    return if (reconciled === state.recurringSummary) state else state.copy(recurringSummary = reconciled)
}

internal fun formatAutoPostRecurringNotice(result: AutoPostRecurringResult): String? = when {
    result.postedCount > 0 && result.failures.isEmpty() ->
        "已自动入账 ${result.postedCount} 笔到期固定支出"
    result.postedCount > 0 && result.failures.isNotEmpty() ->
        "已自动入账 ${result.postedCount} 笔固定支出，另有 ${result.failures.size} 笔失败：${result.failures.first().reason}"
    result.postedCount == 0 && result.failures.isNotEmpty() ->
        "自动入账固定支出失败（${result.failures.size} 笔）：${result.failures.first().reason}"
    else -> null
}

internal fun prepareAiDraftCommit(
    items: List<AiDraftItem>,
    state: FolioUiState,
): AiDraftCommitPlan {
    if (items.isEmpty()) return AiDraftCommitPlan.Error("没有可入账的有效草稿")
    val built = AiQuickEntryRepository.prepareDraftTransactions(
        items = items,
        accounts = state.accounts,
        defaultAccountId = state.prefs.lastAccountId,
        ledgerId = state.activeLedgerId,
        existingTransactions = state.allTransactions,
        refundStates = state.refundStates,
    )
    if (built.hasRejections) {
        val msg = if (built.rejections.size == 1) {
            "入账失败：${built.rejections.first().reason}"
        } else {
            "入账失败（${built.rejections.size} 笔草稿无效）：${built.rejections.first().reason}"
        }
        return AiDraftCommitPlan.Error(msg)
    }
    if (built.validItems.isEmpty()) {
        return AiDraftCommitPlan.Error("没有可入账的有效草稿")
    }
    val totalFormatted = Money(built.totalMinor).format()
    val summary = if (built.validItems.size == 1) {
        "AI 草稿已入账 $totalFormatted"
    } else {
        "已批量入账 ${built.validItems.size} 笔 AI 草稿（共 $totalFormatted）"
    }
    return AiDraftCommitPlan.Ready(
        drafts = built.drafts,
        rememberAccountId = built.validItems.firstOrNull()?.source?.accountId,
        summaryText = summary,
    )
}

internal class FolioStartupAndLoopDelegate(
    private val repo: FolioRepository,
    private val quickEntryRepo: QuickEntryRepository,
    private val budgetRepo: BudgetRecurringRepository,
    private val cloudSyncRepo: CloudSyncRepository,
    private val emitEvent: (UndoEvent) -> Unit,
) {
    suspend fun bootstrapAndAutoPost() {
        repo.ensureSeeded()
        for (ledgerId in repo.getActiveLedgerIds()) {
            quickEntryRepo.ensureDefaultTemplatesSeeded(ledgerId)
        }
        runSuspendCatching { budgetRepo.autoPostDueRecurringRules() }
            .onSuccess { res ->
                if (res.postedCount > 0) cloudSyncRepo.scheduleAutoSync()
                formatAutoPostRecurringNotice(res)?.let { emitEvent(UndoEvent(it)) }
            }
            .onFailure { err ->
                emitEvent(UndoEvent("自动入账固定支出失败：${err.message ?: "未知错误"}"))
            }
    }

    suspend fun createRefund(
        state: FolioUiState,
        original: TransactionItem,
        refundAmount: Money,
        targetAccountId: String,
        refundNote: String,
    ) {
        val catId = original.primaryCategoryId ?: return
        val refState = state.refundStates[original.id]
        val validAmt = ClosedLoopEngine.validateRefundAmount(
            refState?.originalAmount ?: original.displayAmount.absolute,
            refState?.refundedAmount ?: Money.ZERO,
            refundAmount,
        )
        val draft = LedgerEngine.refund(
            state.activeLedgerId,
            System.currentTimeMillis(),
            targetAccountId,
            catId,
            validAmt,
            original.id,
            refundNote.ifBlank { "退款：${original.title}" },
        )
        val id = repo.commitDraft(draft)
        cloudSyncRepo.scheduleAutoSync()
        emitEvent(UndoEvent("已记入退款 ${validAmt.format()}，已扣减原支出", listOf(id)))
    }

    suspend fun settleReimbursement(
        state: FolioUiState,
        original: TransactionItem,
        settledAmount: Money,
        targetAssetId: String,
        shortfallCategoryId: String?,
    ) {
        val remState = state.reimburseStates[original.id]
        val recAccId = remState?.receivableAccountId ?: original.postings.firstOrNull { it.amount.isPositive }?.accountId ?: return
        val remaining = remState?.remainingReceivable ?: original.postings.firstOrNull { it.amount.isPositive }?.amount ?: return
        repo.settleReimbursement(original.id, recAccId, targetAssetId, remaining, settledAmount, shortfallCategoryId, "报销入账：${original.title}", state.activeLedgerId)
        emitEvent(UndoEvent("已记录报销入账"))
        cloudSyncRepo.scheduleAutoSync()
    }

    suspend fun settleReimbursementPartial(
        state: FolioUiState,
        original: TransactionItem,
        receivedAmount: Money,
        targetAssetId: String,
    ) {
        val remState = state.reimburseStates[original.id]
        val recAccId = remState?.receivableAccountId ?: original.postings.firstOrNull { it.amount.isPositive }?.accountId ?: return
        val remaining = remState?.remainingReceivable ?: original.postings.firstOrNull { it.amount.isPositive }?.amount ?: return
        val status = repo.settleReimbursementPartial(original.id, recAccId, targetAssetId, remaining, receivedAmount, "部分报销：${original.title}", state.activeLedgerId)
        cloudSyncRepo.scheduleAutoSync()
        emitEvent(UndoEvent(if (status == ReimburseStatus.SETTLED) "已全部回款并结清" else "已记录部分报销 ${receivedAmount.format()}"))
    }

    suspend fun confirmRecurring(occ: RecurringOccurrence, ledgerId: String) {
        val txId = budgetRepo.confirmRecurringOccurrence(occ, ledgerId)
        if (txId != null) {
            cloudSyncRepo.scheduleAutoSync()
            emitEvent(UndoEvent("已入账「${occ.rule.name}」${occ.rule.amount.format()}", listOf(txId)))
        } else {
            emitEvent(UndoEvent("本月该笔固定支出已入账"))
        }
    }
}

internal class FolioSyncBackupDelegate(
    private val repo: FolioRepository,
    private val transferRepo: BillTransferRepository,
    private val cloudSyncRepo: CloudSyncRepository,
    private val emitNotice: (String) -> Unit,
) {
    suspend fun exportPlainCsv(ledgerId: String): ByteArray = transferRepo.exportPlainCsv(ledgerId)
    suspend fun exportPlainJson(): ByteArray = transferRepo.exportPlainJson()

    suspend fun inspectImportFile(
        fileName: String,
        bytes: ByteArray,
        password: String?,
        lastAccountId: String,
        ledgerId: String,
    ): BillImportResult = transferRepo.inspectImportFile(fileName, bytes, password, lastAccountId, ledgerId)

    suspend fun applyColumnMapping(
        fileName: String,
        table: RawBillTable,
        mapping: BillColumnMapping,
        lastAccountId: String,
        ledgerId: String,
    ): BillImportResult = transferRepo.applyColumnMapping(fileName, table, mapping, lastAccountId, ledgerId)

    suspend fun commitImportedRows(
        rows: List<ParsedImportRow>,
        lastAccountId: String,
        skipDuplicates: Boolean,
        autoZeroBalance: Boolean,
        ledgerId: String,
    ): Int {
        val count = transferRepo.commitImportedRows(rows, lastAccountId, skipDuplicates, autoZeroBalance, ledgerId)
        if (count > 0) cloudSyncRepo.scheduleAutoSync()
        val suffix = if (count > 0 && autoZeroBalance) "，涉及账户已自动归零" else ""
        emitNotice(if (count > 0) "已成功导入 $count 笔账单$suffix" else "没有可导入的新账单")
        return count
    }

    suspend fun runCloudBackupWithResult(config: CloudSyncConfig, forceOverwrite: Boolean): Result<String> {
        val result = cloudSyncRepo.backupNow(config, forceOverwrite = forceOverwrite)
        result
            .onSuccess { emitNotice("云端备份成功") }
            .onFailure { err ->
                if (err !is CloudSyncConflictException) {
                    emitNotice(err.message ?: "云端备份失败")
                }
            }
        return result
    }

    suspend fun restoreFromCloud(config: CloudSyncConfig) {
        cloudSyncRepo.restoreLatest(config)
            .onSuccess { emitNotice("已从云端恢复 ${it.txCount} 笔账单（已自动备份本地）") }
            .onFailure { emitNotice(it.message ?: "云端恢复失败") }
    }

    suspend fun exportEncryptedBackup(passphrase: String): ByteArray = repo.exportEncryptedBackup(passphrase)

    suspend fun importEncryptedBackup(blob: ByteArray, passphrase: String) {
        repo.importEncryptedBackup(blob, passphrase)
        emitNotice("加密备份已恢复")
    }

    suspend fun importPlainJsonBackup(bytes: ByteArray) {
        repo.importPlainJsonBackup(bytes)
        emitNotice("JSON 快照备份已恢复")
    }

    fun previewPlainJsonBackup(bytes: ByteArray): BackupPreviewInfo = repo.previewPlainJsonBackup(bytes)
    fun previewEncryptedBackup(blob: ByteArray, passphrase: String): BackupPreviewInfo =
        repo.previewEncryptedBackup(blob, passphrase)

    suspend fun applyBackupSnapshot(snapshot: BackupSnapshot, successMessage: String) {
        repo.applyVerifiedBackup(snapshot)
        emitNotice(successMessage)
    }

    suspend fun listLocalSafetyBackups(): List<LocalSafetyBackupInfo> = withContext(Dispatchers.IO) {
        repo.listLocalSafetyBackups()
    }

    suspend fun previewLocalSafetyBackup(fileName: String): BackupPreviewInfo = withContext(Dispatchers.IO) {
        repo.previewLocalSafetyBackup(fileName)
    }

    suspend fun restoreLocalSafetyBackup(fileName: String): Result<LocalSafetyRestoreOutcome> =
        withContext(Dispatchers.IO) {
            try {
                val outcome = repo.restoreLocalSafetyBackup(fileName)
                emitNotice("已从安全备份恢复 ${outcome.txCount} 笔账单（已自动备份当前数据）")
                Result.success(outcome)
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                emitNotice(err.message ?: "恢复本地安全备份失败")
                Result.failure(err)
            }
        }
}

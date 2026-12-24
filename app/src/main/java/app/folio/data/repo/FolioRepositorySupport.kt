package app.folio.data.repo

import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.ClosedLoopEngine
import app.folio.core.ledger.DraftTransaction
import app.folio.core.ledger.LedgerValidationException
import app.folio.core.ledger.Money
import app.folio.core.ledger.TransactionKind
import app.folio.core.ledger.sync.BoundedIo
import app.folio.core.ledger.sync.PayloadTooLargeException
import app.folio.data.backup.BackupPreviewInfo
import app.folio.data.backup.BackupSnapshot
import app.folio.data.backup.LocalSafetyBackupInfo
import app.folio.data.backup.LocalSafetyRestoreOutcome
import app.folio.data.backup.SnapshotRestoreHelper
import app.folio.data.db.FolioDao
import app.folio.data.db.FolioDatabase
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

internal object FolioRepositorySupport {
    private val plainBackupJson = Json { ignoreUnknownKeys = true }

    fun computeNetWorth(accounts: List<AccountModel>): NetWorthSummary {
        var assets = 0L
        var liabilities = 0L
        var receivables = 0L
        for (acc in accounts) {
            if (!acc.includeInNetWorth) continue
            when (acc.type) {
                AccountType.ASSET -> {
                    assets += acc.balance.minor
                    if (acc.subType == AccountSubType.RECEIVABLE) receivables += acc.balance.minor
                }
                AccountType.LIABILITY -> liabilities += acc.balance.minor
                else -> Unit
            }
        }
        return NetWorthSummary(Money(assets + liabilities), Money(assets), Money(-liabilities), Money(receivables))
    }

    fun computeMonthlySummary(yearMonth: YearMonth, allItems: List<TransactionItem>): MonthlySummary {
        val items = ArrayList<TransactionItem>()
        var totalExpense = 0L
        var totalIncome = 0L
        val dailyExp = HashMap<LocalDate, Long>()
        val dailyInc = HashMap<LocalDate, Long>()
        val startDay = yearMonth.atDay(1).toEpochDay()
        val endDay = yearMonth.atEndOfMonth().toEpochDay()

        var lo = 0
        var hi = allItems.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (allItems[mid].epochDay > endDay) lo = mid + 1 else hi = mid
        }
        for (i in lo until allItems.size) {
            val item = allItems[i]
            if (item.epochDay < startDay) break
            items.add(item)
            if (item.excludeFromStats) continue
            for (p in item.postings) {
                when (p.accountType) {
                    AccountType.EXPENSE -> {
                        totalExpense += p.amount.minor
                        dailyExp[item.localDate] = (dailyExp[item.localDate] ?: 0L) + p.amount.minor
                    }
                    AccountType.INCOME -> {
                        val inc = -p.amount.minor
                        totalIncome += inc
                        dailyInc[item.localDate] = (dailyInc[item.localDate] ?: 0L) + inc
                    }
                    else -> Unit
                }
            }
        }
        val dailyTotals = (dailyExp.keys + dailyInc.keys).associateWith { d ->
            Money(dailyExp[d] ?: 0L) to Money(dailyInc[d] ?: 0L)
        }
        val anchor = if (yearMonth == YearMonth.now()) LocalDate.now() else yearMonth.atEndOfMonth()
        val last7 = (6 downTo 0).map { offset ->
            ((dailyExp[anchor.minusDays(offset.toLong())] ?: 0L).toDouble() / Money.SCALE.toDouble())
                .toFloat().coerceAtLeast(0f)
        }
        return MonthlySummary(yearMonth, Money(totalExpense), Money(totalIncome), Money(totalIncome - totalExpense), items, dailyTotals, last7)
    }

    fun checkBackupPayloadSize(bytes: ByteArray, maxBytes: Long = BoundedIo.MAX_BACKUP_BYTES, label: String = "本地备份") {
        if (bytes.size.toLong() > maxBytes) {
            throw PayloadTooLargeException(maxBytes, BoundedIo.limitExceededMessage(maxBytes, label))
        }
    }

    fun decodePlainJsonBackup(bytes: ByteArray, maxBytes: Long = BoundedIo.MAX_BACKUP_BYTES): BackupSnapshot {
        checkBackupPayloadSize(bytes, maxBytes, "本地 JSON 备份")
        return plainBackupJson.decodeFromString(String(bytes, Charsets.UTF_8))
    }

    suspend fun applyBackupSnapshot(db: FolioDatabase, safetyBackupDir: File?, snapshot: BackupSnapshot) {
        if (safetyBackupDir != null) {
            SnapshotRestoreHelper.saveLocalSafetyBackup(safetyBackupDir, SnapshotRestoreHelper.captureSnapshot(db))
        }
        SnapshotRestoreHelper.replaceAllTablesAtomically(db, snapshot)
    }

    fun listLocalSafetyBackups(safetyBackupDir: File?): List<LocalSafetyBackupInfo> =
        safetyBackupDir?.let(SnapshotRestoreHelper::listLocalSafetyBackups).orEmpty()

    fun previewLocalSafetyBackup(safetyBackupDir: File?, fileName: String): BackupPreviewInfo {
        val dir = requireNotNull(safetyBackupDir) { "未配置本地安全备份目录" }
        return SnapshotRestoreHelper.previewLocalSafetyBackup(dir, fileName)
    }

    suspend fun restoreLocalSafetyBackup(
        db: FolioDatabase,
        safetyBackupDir: File?,
        fileName: String,
    ): LocalSafetyRestoreOutcome {
        val dir = requireNotNull(safetyBackupDir) { "未配置本地安全备份目录" }
        return SnapshotRestoreHelper.restoreLocalSafetyBackup(db, dir, fileName)
    }

    suspend fun validateLinkedRefundInDb(
        dao: FolioDao,
        draft: DraftTransaction,
        batchRefundedByOrig: MutableMap<String, Long>,
    ) {
        if (draft.kind != TransactionKind.REFUND) return
        val origId = draft.linkedTxId?.trim()?.ifEmpty { null } ?: return
        val orig = dao.getTransactionEntityById(origId)
            ?: throw LedgerValidationException("关联原支出不存在或不属于当前账本")
        if (orig.deletedAt != null || orig.ledgerId != draft.ledgerId) {
            throw LedgerValidationException("关联原支出不存在或不属于当前账本")
        }
        if (orig.txKind != TransactionKind.EXPENSE.name) {
            throw LedgerValidationException("关联原账单不是支出记录，无法退款")
        }
        val origMinor = dao.getExpensePostingMinor(origId)
        if (origMinor <= 0L) {
            throw LedgerValidationException("关联原支出金额异常，无法退款")
        }
        val refundMinor = draft.postings.filter { it.amount.isNegative }.sumOf { -it.amount.minor }
        val dbRefunded = dao.getActiveRefundedMinor(origId)
        val batchAccumulated = batchRefundedByOrig[origId] ?: 0L
        ClosedLoopEngine.validateRefundAmount(
            originalAmount = Money(origMinor),
            alreadyRefunded = Money(dbRefunded + batchAccumulated),
            requestedRefund = Money(refundMinor),
        )
        batchRefundedByOrig[origId] = batchAccumulated + refundMinor
    }
}

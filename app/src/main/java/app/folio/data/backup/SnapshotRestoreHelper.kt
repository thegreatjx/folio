package app.folio.data.backup

import androidx.room.withTransaction
import app.folio.data.db.FolioDatabase
import app.folio.data.db.SeedData
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

data class BackupPreviewInfo(
    val snapshot: BackupSnapshot,
    val ledgerCount: Int,
    val accountCount: Int,
    val txCount: Int,
    val exportedAt: Long,
)

object SnapshotRestoreHelper {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val stampFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")
    private const val MAX_SAFETY_BACKUPS = 5

    suspend fun captureSnapshot(db: FolioDatabase): BackupSnapshot {
        val dao = db.dao()
        val qeDao = db.quickEntryDao()
        val p2Dao = db.phase2Dao()
        return BackupSnapshot(
            exportedAt = System.currentTimeMillis(),
            ledgers = dao.dumpLedgers(),
            accounts = dao.dumpAccounts(),
            transactions = dao.dumpTransactions(),
            postings = dao.dumpPostings(),
            budgets = dao.dumpBudgets(),
            reconciliations = dao.dumpReconciliations(),
            categoryRules = qeDao.dumpCategoryRules(),
            quickTemplates = qeDao.dumpQuickTemplates(),
            recurringRules = p2Dao.dumpRecurringRules(),
            tags = dao.dumpTags(),
            transactionTags = dao.dumpTransactionTags(),
        )
    }

    suspend fun replaceAllTablesAtomically(db: FolioDatabase, s: BackupSnapshot) {
        require(s.ledgers.isNotEmpty() || s.accounts.isNotEmpty()) { "备份快照缺少账本和账户数据，已取消恢复" }
        val dao = db.dao()
        val qeDao = db.quickEntryDao()
        val p2Dao = db.phase2Dao()
        db.withTransaction {
            dao.replaceAllData(
                s.ledgers, s.accounts, s.transactions, s.postings,
                s.budgets, s.reconciliations, s.tags, s.transactionTags,
            )
            qeDao.clearCategoryRules()
            qeDao.clearQuickTemplates()
            if (s.categoryRules.isNotEmpty()) qeDao.insertAllCategoryRules(s.categoryRules)
            if (s.quickTemplates.isNotEmpty()) qeDao.upsertQuickTemplates(s.quickTemplates)
            p2Dao.clearRecurringRules()
            if (s.recurringRules.isNotEmpty()) p2Dao.upsertRecurringRules(s.recurringRules)
            for (ledgerId in dao.getActiveLedgerIds()) {
                val existingIds = dao.getActiveAccountIds(ledgerId).toHashSet()
                val missingSubs = SeedData.defaultSubcategoryAccounts(ledgerId).filter { sub ->
                    sub.id !in existingIds && (sub.parentId == null || sub.parentId in existingIds)
                }
                if (missingSubs.isNotEmpty()) dao.insertAccountsIgnore(missingSubs)
            }
        }
    }

    fun saveLocalSafetyBackup(safetyDir: File, snapshot: BackupSnapshot): String {
        if (!safetyDir.exists() && !safetyDir.mkdirs()) {
            throw IllegalStateException("无法创建本地安全备份目录：${safetyDir.absolutePath}")
        }
        val stamp = stampFormatter.format(LocalDateTime.now())
        val file = File(safetyDir, "pre_restore_$stamp.json")
        file.writeText(json.encodeToString(snapshot), Charsets.UTF_8)
        pruneSafetyBackups(safetyDir)
        return file.name
    }

    fun buildPreviewInfo(snapshot: BackupSnapshot): BackupPreviewInfo = BackupPreviewInfo(
        snapshot = snapshot,
        ledgerCount = snapshot.ledgers.count { it.deletedAt == null },
        accountCount = snapshot.accounts.count { it.deletedAt == null },
        txCount = snapshot.transactions.count { it.deletedAt == null },
        exportedAt = snapshot.exportedAt,
    )

    private fun pruneSafetyBackups(safetyDir: File) {
        val files = safetyDir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.sortedByDescending { it.lastModified() }
            ?: return
        files.drop(MAX_SAFETY_BACKUPS).forEach { runCatching { it.delete() } }
    }
}

package app.folio.data.backup

import androidx.room.withTransaction
import app.folio.core.ledger.sync.BoundedIo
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

data class LocalSafetyBackupInfo(
    val fileName: String,
    val lastModifiedAt: Long,
    val sizeBytes: Long,
)

data class LocalSafetyRestoreOutcome(
    val restoredFileName: String,
    val preRestoreBackupName: String,
    val ledgerCount: Int,
    val accountCount: Int,
    val txCount: Int,
)

object SnapshotRestoreHelper {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val stampFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS")
    private const val MAX_SAFETY_BACKUPS = 5

    suspend fun captureSnapshot(db: FolioDatabase): BackupSnapshot = db.withTransaction {
        val dao = db.dao()
        val qeDao = db.quickEntryDao()
        val p2Dao = db.phase2Dao()
        BackupSnapshot(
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
        var file = File(safetyDir, "pre_restore_$stamp.json")
        var seq = 1
        while (file.exists()) {
            file = File(safetyDir, "pre_restore_${stamp}_$seq.json")
            seq++
        }
        file.writeText(json.encodeToString(snapshot), Charsets.UTF_8)
        pruneSafetyBackups(safetyDir)
        return file.name
    }

    fun listLocalSafetyBackups(safetyDir: File): List<LocalSafetyBackupInfo> {
        if (!safetyDir.exists() || !safetyDir.isDirectory) return emptyList()
        val files = safetyDir.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return emptyList()
        return files
            .sortedWith(compareByDescending<File> { it.lastModified() }.thenByDescending { it.name })
            .map { f ->
                LocalSafetyBackupInfo(
                    fileName = f.name,
                    lastModifiedAt = f.lastModified(),
                    sizeBytes = f.length(),
                )
            }
    }

    fun resolveSafetyBackupFile(safetyDir: File, fileName: String): File {
        val trimmed = fileName.trim()
        require(trimmed.isNotEmpty()) { "安全备份文件名不能为空" }
        require(
            !trimmed.contains('/') &&
                !trimmed.contains('\\') &&
                !trimmed.contains("..") &&
                trimmed.endsWith(".json") &&
                File(trimmed).name == trimmed,
        ) { "非法的安全备份文件名：$fileName" }
        val baseCanonical = safetyDir.canonicalFile
        val resolved = File(baseCanonical, trimmed).canonicalFile
        require(resolved.parentFile == baseCanonical) { "安全备份路径超出允许目录范围" }
        require(resolved.exists() && resolved.isFile) { "未找到指定的本地安全备份：$trimmed" }
        return resolved
    }

    fun readLocalSafetyBackup(
        safetyDir: File,
        fileName: String,
        maxBytes: Long = BoundedIo.MAX_BACKUP_BYTES,
    ): BackupSnapshot {
        val file = resolveSafetyBackupFile(safetyDir, fileName)
        val bytes = BoundedIo.readFileBytesLimited(file, maxBytes, label = "本地安全备份")
        return json.decodeFromString(String(bytes, Charsets.UTF_8))
    }

    fun previewLocalSafetyBackup(
        safetyDir: File,
        fileName: String,
        maxBytes: Long = BoundedIo.MAX_BACKUP_BYTES,
    ): BackupPreviewInfo = buildPreviewInfo(readLocalSafetyBackup(safetyDir, fileName, maxBytes))

    suspend fun restoreLocalSafetyBackup(
        db: FolioDatabase,
        safetyDir: File,
        fileName: String,
        maxBytes: Long = BoundedIo.MAX_BACKUP_BYTES,
    ): LocalSafetyRestoreOutcome {
        val targetSnapshot = readLocalSafetyBackup(safetyDir, fileName, maxBytes)
        require(targetSnapshot.ledgers.isNotEmpty() || targetSnapshot.accounts.isNotEmpty()) {
            "备份快照缺少账本和账户数据，已取消恢复"
        }
        val preRestoreName = saveLocalSafetyBackup(safetyDir, captureSnapshot(db))
        replaceAllTablesAtomically(db, targetSnapshot)
        val preview = buildPreviewInfo(targetSnapshot)
        return LocalSafetyRestoreOutcome(
            restoredFileName = fileName.trim(),
            preRestoreBackupName = preRestoreName,
            ledgerCount = preview.ledgerCount,
            accountCount = preview.accountCount,
            txCount = preview.txCount,
        )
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
            ?.sortedWith(compareByDescending<File> { it.lastModified() }.thenByDescending { it.name })
            ?: return
        files.drop(MAX_SAFETY_BACKUPS).forEach { runCatching { it.delete() } }
    }
}

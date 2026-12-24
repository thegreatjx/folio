package app.folio.feature.sync.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import app.folio.core.ledger.sync.CloudBackupProvider
import app.folio.core.ledger.sync.CloudConnectionCheckResult
import app.folio.core.ledger.sync.CloudSyncConfig
import app.folio.core.ledger.sync.CloudSyncException
import app.folio.core.ledger.sync.SnapshotZipCodec
import app.folio.data.backup.BackupSnapshot
import app.folio.data.backup.EncryptedBackupCodec
import app.folio.data.db.FolioDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

data class CloudRestoreOutcome(
    val sourcePath: String,
    val txCount: Int,
    val accountCount: Int,
    val safetyBackupName: String,
    val encrypted: Boolean,
)

class CloudSyncRepository(
    private val context: Context,
    private val db: FolioDatabase,
    val store: CloudSyncConfigStore,
    private val providerFactory: (CloudSyncConfig) -> CloudBackupProvider = CloudSyncProviderFactory::create,
) {
    val state: StateFlow<CloudSyncStoredState> = store.state

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val autoSyncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var autoSyncJob: Job? = null
    private val safetyDir: File
        get() = File(context.filesDir, "safety_backups").apply { mkdirs() }

    fun saveConfig(config: CloudSyncConfig) = store.saveConfig(config)

    suspend fun testConnection(config: CloudSyncConfig = store.currentConfig()): CloudConnectionCheckResult =
        withContext(Dispatchers.IO) {
            if (!config.isConfigured) {
                return@withContext CloudConnectionCheckResult(false, "请先填写完整的连接参数与密钥")
            }
            if (!isNetworkAvailable()) {
                return@withContext CloudConnectionCheckResult(false, "当前无网络连接，请检查网络后重试")
            }
            runCatching { providerFactory(config).testConnection() }
                .getOrElse { CloudConnectionCheckResult(false, it.message ?: "连接检查失败") }
        }

    suspend fun backupNow(
        config: CloudSyncConfig = store.currentConfig(),
        silent: Boolean = false,
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(CloudSyncException("尚未配置云同步参数"))
        }
        if (!config.isEncryptionReady) {
            return@withContext Result.failure(CloudSyncException("端到端加密口令至少需要 ${CloudSyncConfig.MIN_PASSPHRASE_LEN} 位字符"))
        }
        if (!isNetworkAvailable()) {
            val msg = "当前无网络连接，稍后联网再试"
            if (!silent) store.recordSyncResult(msg, isError = true, updateTimestamp = false)
            return@withContext Result.failure(CloudSyncException(msg))
        }
        store.setSyncing(true)
        runCatching {
            val snapshot = captureSnapshot()
            val payload = encodeSnapshot(snapshot, config)
            val result = providerFactory(config).uploadSnapshot(
                prefix = config.normalizedPrefix,
                date = LocalDate.now(),
                encrypted = config.encryptionEnabled,
                payload = payload,
            )
            val sizeKb = "%.1f KB".format(result.byteCount / 1024.0)
            val modeLabel = if (result.encrypted) "加密密文" else "明文快照"
            val msg = "已上传 $modeLabel（$sizeKb）→ ${result.latestPath}"
            store.recordSyncResult(msg, isError = false, path = result.latestPath)
            msg
        }.onFailure { err ->
            val msg = (err as? CloudSyncException)?.userMessage ?: err.message ?: "云端备份失败"
            store.recordSyncResult(msg, isError = true, updateTimestamp = false)
        }
    }

    suspend fun restoreLatest(config: CloudSyncConfig = store.currentConfig()): Result<CloudRestoreOutcome> =
        withContext(Dispatchers.IO) {
            if (!config.isConfigured) {
                return@withContext Result.failure(CloudSyncException("尚未配置云同步参数"))
            }
            if (!config.isEncryptionReady) {
                return@withContext Result.failure(CloudSyncException("请先输入加密口令（至少 ${CloudSyncConfig.MIN_PASSPHRASE_LEN} 位字符）"))
            }
            if (!isNetworkAvailable()) {
                return@withContext Result.failure(CloudSyncException("当前无网络连接"))
            }
            store.setSyncing(true)
            runCatching {
                val downloaded = providerFactory(config).downloadLatest(
                    prefix = config.normalizedPrefix,
                    encrypted = config.encryptionEnabled,
                ) ?: throw CloudSyncException("云端未找到可恢复的快照文件")

                val snapshot = decodeSnapshot(downloaded.payload, config)
                val safetyName = saveLocalSafetyBackup(captureSnapshot())
                replaceLocalDatabase(snapshot)

                val activeTxCount = snapshot.transactions.count { it.deletedAt == null }
                val activeAccCount = snapshot.accounts.count { it.deletedAt == null }
                val msg = "已从 ${downloaded.path} 恢复 $activeTxCount 笔账单（恢复前已备份本地数据）"
                store.recordSyncResult(msg, isError = false, path = downloaded.path)
                CloudRestoreOutcome(
                    sourcePath = downloaded.path,
                    txCount = activeTxCount,
                    accountCount = activeAccCount,
                    safetyBackupName = safetyName,
                    encrypted = downloaded.encrypted,
                )
            }.onFailure { err ->
                val msg = (err as? CloudSyncException)?.userMessage ?: err.message ?: "云端恢复失败"
                store.recordSyncResult(msg, isError = true, updateTimestamp = false)
            }
        }

    fun scheduleAutoSync() {
        val cfg = store.currentConfig()
        if (!cfg.autoSyncEnabled || !cfg.isConfigured || !cfg.isEncryptionReady) return
        autoSyncJob?.cancel()
        autoSyncJob = autoSyncScope.launch {
            delay(AUTO_SYNC_DEBOUNCE_MS)
            if (isNetworkAvailable()) {
                backupNow(store.currentConfig(), silent = true)
            }
        }
    }

    fun safetyBackupCount(): Int =
        safetyDir.listFiles { f -> f.isFile && f.name.endsWith(".json") }?.size ?: 0

    private suspend fun captureSnapshot(): BackupSnapshot {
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

    private fun encodeSnapshot(snapshot: BackupSnapshot, config: CloudSyncConfig): ByteArray =
        if (config.encryptionEnabled) {
            EncryptedBackupCodec.encrypt(snapshot, config.encryptionPassphrase)
        } else {
            val jsonBytes = json.encodeToString(snapshot).toByteArray(Charsets.UTF_8)
            SnapshotZipCodec.packPlainZip(jsonBytes)
        }

    private fun decodeSnapshot(payload: ByteArray, config: CloudSyncConfig): BackupSnapshot =
        if (config.encryptionEnabled) {
            EncryptedBackupCodec.decrypt(payload, config.encryptionPassphrase)
        } else {
            val jsonBytes = SnapshotZipCodec.unpackToJsonBytes(payload)
            json.decodeFromString(String(jsonBytes, Charsets.UTF_8))
        }

    private suspend fun replaceLocalDatabase(s: BackupSnapshot) {
        val dao = db.dao()
        dao.replaceAllData(
            s.ledgers, s.accounts, s.transactions, s.postings,
            s.budgets, s.reconciliations, s.tags, s.transactionTags,
        )
        val qeDao = db.quickEntryDao()
        qeDao.clearCategoryRules()
        qeDao.clearQuickTemplates()
        if (s.categoryRules.isNotEmpty()) qeDao.insertAllCategoryRules(s.categoryRules)
        if (s.quickTemplates.isNotEmpty()) qeDao.upsertQuickTemplates(s.quickTemplates)
        val p2Dao = db.phase2Dao()
        p2Dao.clearRecurringRules()
        if (s.recurringRules.isNotEmpty()) p2Dao.upsertRecurringRules(s.recurringRules)
    }

    private fun saveLocalSafetyBackup(snapshot: BackupSnapshot): String {
        val stamp = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss").format(LocalDateTime.now())
        val file = File(safetyDir, "pre_restore_$stamp.json")
        file.writeText(json.encodeToString(snapshot), Charsets.UTF_8)
        pruneSafetyBackups()
        return file.name
    }

    private fun pruneSafetyBackups() {
        val files = safetyDir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.sortedByDescending { it.lastModified() }
            ?: return
        files.drop(MAX_SAFETY_BACKUPS).forEach { runCatching { it.delete() } }
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private companion object {
        const val AUTO_SYNC_DEBOUNCE_MS = 4_000L
        const val MAX_SAFETY_BACKUPS = 5
    }
}

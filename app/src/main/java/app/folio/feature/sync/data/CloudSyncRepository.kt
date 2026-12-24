package app.folio.feature.sync.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import app.folio.core.ledger.sync.CloudBackupProvider
import app.folio.core.ledger.sync.CloudConnectionCheckResult
import app.folio.core.ledger.sync.CloudSyncConfig
import app.folio.core.ledger.sync.CloudSyncConflictException
import app.folio.core.ledger.sync.CloudSyncConflictReason
import app.folio.core.ledger.sync.CloudSyncException
import app.folio.core.ledger.sync.CloudSyncModeMismatchException
import app.folio.core.ledger.sync.CloudSyncPaths
import app.folio.core.ledger.sync.RemoteObjectMeta
import app.folio.core.ledger.sync.SnapshotZipCodec
import app.folio.data.backup.BackupSnapshot
import app.folio.data.backup.EncryptedBackupCodec
import app.folio.data.backup.SnapshotRestoreHelper
import app.folio.data.db.FolioDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

data class CloudRestoreOutcome(
    val sourcePath: String,
    val txCount: Int,
    val accountCount: Int,
    val safetyBackupName: String,
    val encrypted: Boolean,
)

class CloudSyncRepository internal constructor(
    val store: CloudSyncConfigStore,
    private val providerFactory: (CloudSyncConfig) -> CloudBackupProvider,
    private val networkAvailable: () -> Boolean,
    private val safetyDirProvider: () -> File,
    private val snapshotCapturer: suspend () -> BackupSnapshot,
    private val snapshotRestorer: suspend (BackupSnapshot) -> String,
) {
    constructor(
        context: Context,
        db: FolioDatabase,
        store: CloudSyncConfigStore,
        providerFactory: (CloudSyncConfig) -> CloudBackupProvider = CloudSyncProviderFactory::create,
    ) : this(
        store = store,
        providerFactory = providerFactory,
        networkAvailable = { isNetworkAvailable(context) },
        safetyDirProvider = { File(context.filesDir, "safety_backups").apply { mkdirs() } },
        snapshotCapturer = { SnapshotRestoreHelper.captureSnapshot(db) },
        snapshotRestorer = { snapshot ->
            val dir = File(context.filesDir, "safety_backups").apply { mkdirs() }
            val safetyName = SnapshotRestoreHelper.saveLocalSafetyBackup(
                dir,
                SnapshotRestoreHelper.captureSnapshot(db),
            )
            SnapshotRestoreHelper.replaceAllTablesAtomically(db, snapshot)
            safetyName
        },
    )

    val state: StateFlow<CloudSyncStoredState> = store.state
    val isStorageAvailable: Boolean get() = store.isStorageAvailable

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val autoSyncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var autoSyncJob: Job? = null
    private val syncMutex = Mutex()

    fun saveConfig(config: CloudSyncConfig): Result<Unit> = store.saveConfig(config)

    suspend fun testConnection(config: CloudSyncConfig = store.currentConfig()): CloudConnectionCheckResult =
        withContext(Dispatchers.IO) {
            if (!config.isConfigured) {
                return@withContext CloudConnectionCheckResult(false, "请先填写完整的连接参数与密钥")
            }
            if (!networkAvailable()) {
                return@withContext CloudConnectionCheckResult(false, "当前无网络连接，请检查网络后重试")
            }
            try {
                providerFactory(config).testConnection()
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                CloudConnectionCheckResult(false, e.message ?: "连接检查失败")
            }
        }

    suspend fun backupNow(
        config: CloudSyncConfig = store.currentConfig(),
        silent: Boolean = false,
        forceOverwrite: Boolean = false,
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(CloudSyncException("尚未配置云同步参数"))
        }
        if (!config.isEncryptionReady) {
            return@withContext Result.failure(CloudSyncException("端到端加密口令至少需要 ${CloudSyncConfig.MIN_PASSPHRASE_LEN} 位字符"))
        }
        if (!networkAvailable()) {
            val msg = "当前无网络连接，稍后联网再试"
            if (!silent) store.recordSyncResult(msg, isError = true, updateTimestamp = false)
            return@withContext Result.failure(CloudSyncException(msg))
        }
        syncMutex.withLock {
            store.setSyncing(true)
            try {
                val snapshot = snapshotCapturer()
                val activeTxCount = snapshot.transactions.count { it.deletedAt == null }
                val provider = providerFactory(config)
                if (!forceOverwrite) {
                    verifyBackupPreconditions(provider, config, activeTxCount)
                }
                val payload = encodeSnapshot(snapshot, config)
                val result = provider.uploadSnapshot(
                    prefix = config.normalizedPrefix,
                    dateTime = LocalDateTime.now(),
                    encrypted = config.encryptionEnabled,
                    payload = payload,
                )
                val newFingerprint = runCatching { provider.headObject(result.latestPath)?.fingerprint }.getOrNull()
                val sizeKb = "%.1f KB".format(result.byteCount / 1024.0)
                val modeLabel = if (result.encrypted) "加密密文" else "明文快照"
                val msg = "已上传 $modeLabel（$sizeKb）→ ${result.latestPath}"
                store.recordSyncResult(msg, isError = false, path = result.latestPath, remoteFingerprint = newFingerprint)
                Result.success(msg)
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                val msg = (err as? CloudSyncException)?.userMessage ?: err.message ?: "云端备份失败"
                store.recordSyncResult(msg, isError = true, updateTimestamp = false)
                Result.failure(err)
            } finally {
                store.setSyncing(false)
            }
        }
    }

    suspend fun restoreLatest(
        config: CloudSyncConfig = store.currentConfig(),
        allowModeMismatch: Boolean = false,
    ): Result<CloudRestoreOutcome> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(CloudSyncException("尚未配置云同步参数"))
        }
        if (!config.isEncryptionReady) {
            return@withContext Result.failure(CloudSyncException("请先输入加密口令（至少 ${CloudSyncConfig.MIN_PASSPHRASE_LEN} 位字符）"))
        }
        if (!networkAvailable()) {
            return@withContext Result.failure(CloudSyncException("当前无网络连接"))
        }
        syncMutex.withLock {
            store.setSyncing(true)
            try {
                val provider = providerFactory(config)
                if (!allowModeMismatch) {
                    verifyRestoreModeConsistency(provider, config)
                }
                val downloaded = provider.downloadLatest(
                    prefix = config.normalizedPrefix,
                    encrypted = config.encryptionEnabled,
                ) ?: throw CloudSyncException("云端未找到可恢复的快照文件")

                val snapshot = decodeSnapshot(downloaded.payload, config)
                val safetyName = snapshotRestorer(snapshot)

                val activeTxCount = snapshot.transactions.count { it.deletedAt == null }
                val activeAccCount = snapshot.accounts.count { it.deletedAt == null }
                val msg = "已从 ${downloaded.path} 恢复 $activeTxCount 笔账单（恢复前已备份本地数据）"
                store.recordSyncResult(
                    msg,
                    isError = false,
                    path = downloaded.path,
                    remoteFingerprint = downloaded.meta?.fingerprint,
                )
                Result.success(
                    CloudRestoreOutcome(
                        sourcePath = downloaded.path,
                        txCount = activeTxCount,
                        accountCount = activeAccCount,
                        safetyBackupName = safetyName,
                        encrypted = downloaded.encrypted,
                    ),
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                val msg = (err as? CloudSyncException)?.userMessage ?: err.message ?: "云端恢复失败"
                store.recordSyncResult(msg, isError = true, updateTimestamp = false)
                Result.failure(err)
            } finally {
                store.setSyncing(false)
            }
        }
    }

    fun scheduleAutoSync() {
        val cfg = store.currentConfig()
        if (!cfg.autoSyncEnabled || !cfg.isConfigured || !cfg.isEncryptionReady) return
        autoSyncJob?.cancel()
        autoSyncJob = autoSyncScope.launch {
            delay(AUTO_SYNC_DEBOUNCE_MS)
            if (networkAvailable()) {
                backupNow(store.currentConfig(), silent = true, forceOverwrite = false)
            }
        }
    }

    fun safetyBackupCount(): Int =
        SnapshotRestoreHelper.listLocalSafetyBackups(safetyDirProvider()).size

    private fun verifyBackupPreconditions(
        provider: CloudBackupProvider,
        config: CloudSyncConfig,
        activeTxCount: Int,
    ) {
        val prefix = config.normalizedPrefix
        val currentPath = CloudSyncPaths.latestPath(prefix, config.encryptionEnabled)
        val currentMeta = headLatestForMode(provider, prefix, config.encryptionEnabled)
        val oppositeMeta = headLatestForMode(provider, prefix, !config.encryptionEnabled)

        if (oppositeMeta != null) {
            val syncedCurrentMode = currentMeta != null && store.state.value.lastSyncPath == currentPath
            val oppositeIsNewer = isStrictlyNewer(oppositeMeta, currentMeta)
            if (!syncedCurrentMode || oppositeIsNewer) {
                val msg = if (config.encryptionEnabled) {
                    "检测到云端已存在旧明文快照（${oppositeMeta.path}），当前已开启端到端加密。为避免混用模式导致切回后恢复陈旧版本，已阻止上传；请确认后再强制覆盖，或先关闭加密并清理远端明文快照。"
                } else {
                    "检测到云端已存在加密快照（${oppositeMeta.path}），当前未开启端到端加密。为避免无意识覆盖或切回后恢复陈旧明文版本，已阻止上传；请开启端到端加密后同步，或确认后再强制覆盖。"
                }
                throw CloudSyncModeMismatchException(
                    expectedEncrypted = config.encryptionEnabled,
                    conflictingRemotePath = oppositeMeta.path,
                    userMessage = msg,
                )
            }
        }

        if (currentMeta != null) {
            if (activeTxCount == 0) {
                throw CloudSyncConflictException(
                    CloudSyncConflictReason.EMPTY_LOCAL_VS_REMOTE,
                    "云端已有快照但本机暂无账单，为防止误覆盖已拦截上传。建议先从云端拉取恢复。",
                )
            }
            val remoteFingerprint = currentMeta.fingerprint
            if (remoteFingerprint != null && remoteFingerprint != store.state.value.lastRemoteFingerprint) {
                throw CloudSyncConflictException(
                    CloudSyncConflictReason.REMOTE_CHANGED,
                    "检测到云端快照已有更新版本，为防止覆盖已拦截上传。请先从云端拉取恢复，或手动确认覆盖。",
                )
            }
        }
    }

    private fun verifyRestoreModeConsistency(provider: CloudBackupProvider, config: CloudSyncConfig) {
        val prefix = config.normalizedPrefix
        val currentPath = CloudSyncPaths.latestPath(prefix, config.encryptionEnabled)
        val currentMeta = headLatestForMode(provider, prefix, config.encryptionEnabled)
        val oppositeMeta = headLatestForMode(provider, prefix, !config.encryptionEnabled) ?: return

        if (currentMeta == null) {
            val msg = if (config.encryptionEnabled) {
                "云端未找到加密快照（$currentPath），但检测到明文快照（${oppositeMeta.path}）。请关闭端到端加密后再恢复，或先上传加密快照。"
            } else {
                "云端仅存在加密快照（${oppositeMeta.path}），当前未开启端到端加密。请开启端到端加密并输入口令后再恢复。"
            }
            throw CloudSyncModeMismatchException(config.encryptionEnabled, oppositeMeta.path, msg)
        }

        if (!config.encryptionEnabled) {
            throw CloudSyncModeMismatchException(
                expectedEncrypted = false,
                conflictingRemotePath = oppositeMeta.path,
                userMessage = "检测到云端同时存在加密快照（${oppositeMeta.path}）与明文快照（${currentMeta.path}），为避免恢复陈旧明文版本已阻止恢复。请开启端到端加密后再恢复，或先清理远端不再使用的快照。",
            )
        }

        if (isStrictlyNewer(oppositeMeta, currentMeta)) {
            throw CloudSyncModeMismatchException(
                expectedEncrypted = true,
                conflictingRemotePath = oppositeMeta.path,
                userMessage = "检测到云端明文快照（${oppositeMeta.path}）比加密快照（${currentMeta.path}）更新，为避免恢复陈旧加密版本已阻止恢复。请核对云端快照或关闭加密后再恢复。",
            )
        }
    }

    private fun headLatestForMode(
        provider: CloudBackupProvider,
        prefix: String,
        encrypted: Boolean,
    ): RemoteObjectMeta? {
        val primary = provider.headObject(CloudSyncPaths.latestPath(prefix, encrypted))
        if (primary != null || encrypted) return primary
        return provider.headObject(CloudSyncPaths.latestJsonFallbackPath(prefix))
    }

    private fun isStrictlyNewer(candidate: RemoteObjectMeta, baseline: RemoteObjectMeta?): Boolean {
        val a = parseHttpDateMillis(candidate.lastModified) ?: return false
        val b = parseHttpDateMillis(baseline?.lastModified) ?: return false
        return a > b
    }

    private fun parseHttpDateMillis(value: String?): Long? {
        val raw = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { ZonedDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }
            .getOrNull()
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

    private companion object {
        const val AUTO_SYNC_DEBOUNCE_MS = 4_000L

        fun isNetworkAvailable(context: Context): Boolean {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
    }
}

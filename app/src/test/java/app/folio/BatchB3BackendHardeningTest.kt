package app.folio

import android.content.SharedPreferences
import app.folio.core.ledger.ai.AiBillParser
import app.folio.core.ledger.ai.AiConfig
import app.folio.core.ledger.ai.AiConnectionResult
import app.folio.core.ledger.ai.AiLedgerContext
import app.folio.core.ledger.ai.AiParseResult
import app.folio.core.ledger.sync.CloudBackupProvider
import app.folio.core.ledger.sync.CloudConnectionCheckResult
import app.folio.core.ledger.sync.CloudProtocol
import app.folio.core.ledger.sync.CloudSyncConfig
import app.folio.core.ledger.sync.CloudSyncException
import app.folio.core.ledger.sync.CloudSyncModeMismatchException
import app.folio.core.ledger.sync.CloudSyncPaths
import app.folio.core.ledger.sync.PayloadTooLargeException
import app.folio.core.ledger.sync.RemoteObjectMeta
import app.folio.core.ledger.sync.SnapshotZipCodec
import app.folio.data.backup.BackupSnapshot
import app.folio.data.backup.EncryptedBackupCodec
import app.folio.data.backup.SnapshotRestoreHelper
import app.folio.data.db.SeedData
import app.folio.data.db.TransactionEntity
import app.folio.data.repo.FolioRepositorySupport
import app.folio.feature.ai.data.AiConfigStore
import app.folio.feature.ai.data.AiQuickEntryRepository
import app.folio.feature.sync.data.CloudSyncConfigStore
import app.folio.feature.sync.data.CloudSyncRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.GeneralSecurityException

class BatchB3BackendHardeningTest {

    private class FakeSharedPreferences(
        private val commitResult: Boolean = true,
        private val throwOnCommit: Boolean = false,
    ) : SharedPreferences {
        private val values = LinkedHashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = LinkedHashMap(values)
        override fun getString(key: String?, defValue: String?): String? = values[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
        override fun getInt(key: String?, defValue: Int): Int = values[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = values[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = values[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = values[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = values.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val staged = LinkedHashMap<String, Any?>()
            private val removals = HashSet<String>()
            private var clearAll = false

            override fun putString(key: String?, value: String?) = apply { if (key != null) staged[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = this
            override fun putInt(key: String?, value: Int) = apply { if (key != null) staged[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) staged[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) staged[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) staged[key] = value }
            override fun remove(key: String?) = apply { if (key != null) removals.add(key) }
            override fun clear() = apply { clearAll = true }

            override fun commit(): Boolean {
                if (throwOnCommit) throw GeneralSecurityException("Keystore write failed")
                if (!commitResult) return false
                apply()
                return true
            }

            override fun apply() {
                if (clearAll) values.clear()
                removals.forEach { values.remove(it) }
                values.putAll(staged)
            }
        }
    }

    private fun sampleSnapshot(txCount: Int = 1): BackupSnapshot {
        val now = 1_766_400_000_000L
        val txs = (1..txCount).map { i ->
            TransactionEntity(
                id = "tx-$i",
                ledgerId = SeedData.DEFAULT_LEDGER_ID,
                txKind = "EXPENSE",
                occurredAt = now + i * 1000L,
                postedAt = now + i * 1000L,
                payee = null,
                note = "测试账单 $i",
                paymentChannel = "NONE",
                discountMinor = 0L,
                source = "MANUAL",
                externalId = null,
                linkedTxId = null,
                reimburseStatus = "NONE",
                excludeFromBudget = false,
                excludeFromStats = false,
                updatedHlc = "$now-0000-local",
                deletedAt = null,
            )
        }
        return BackupSnapshot(
            exportedAt = now,
            ledgers = listOf(SeedData.defaultLedger()),
            accounts = SeedData.defaultAccounts(),
            transactions = txs,
            postings = emptyList(),
            budgets = emptyList(),
            reconciliations = emptyList(),
        )
    }

    private fun configuredWebDav(encrypted: Boolean, passphrase: String = "pass-2026"): CloudSyncConfig =
        CloudSyncConfig(
            protocol = CloudProtocol.WEBDAV,
            webDavUrl = "https://dav.example.com/dav",
            webDavUsername = "alice",
            webDavPassword = "secret",
            remotePrefix = "shili",
            encryptionEnabled = encrypted,
            encryptionPassphrase = if (encrypted) passphrase else "",
        )

    @Test
    fun safetyBackupListResolveAndBoundedReadPreventTraversalAndOom() {
        val root = Files.createTempDirectory("folio_safety_test").toFile()
        val safetyDir = File(root, "safety_backups").apply { mkdirs() }
        val outsideFile = File(root, "outside.json").apply { writeText("{}", Charsets.UTF_8) }
        File(safetyDir, "ignore.txt").writeText("not-json", Charsets.UTF_8)
        try {
            val firstName = SnapshotRestoreHelper.saveLocalSafetyBackup(safetyDir, sampleSnapshot(txCount = 1))
            val secondName = SnapshotRestoreHelper.saveLocalSafetyBackup(safetyDir, sampleSnapshot(txCount = 2))
            assertNotEquals(firstName, secondName)

            val listed = SnapshotRestoreHelper.listLocalSafetyBackups(safetyDir)
            assertEquals(2, listed.size)
            assertTrue(listed.all { it.fileName.endsWith(".json") && it.sizeBytes > 0L })

            val preview = SnapshotRestoreHelper.previewLocalSafetyBackup(safetyDir, secondName)
            assertEquals(2, preview.txCount)

            for (badName in listOf("", "../outside.json", "..\\outside.json", "sub/a.json", "ignore.txt", "missing.json")) {
                try {
                    SnapshotRestoreHelper.resolveSafetyBackupFile(safetyDir, badName)
                    fail("Expected rejection for bad safety backup name: $badName")
                } catch (_: IllegalArgumentException) {
                }
            }
            assertTrue(outsideFile.exists())

            try {
                SnapshotRestoreHelper.readLocalSafetyBackup(safetyDir, secondName, maxBytes = 64L)
                fail("Expected PayloadTooLargeException for small maxBytes")
            } catch (_: PayloadTooLargeException) {
            }

            try {
                FolioRepositorySupport.decodePlainJsonBackup(ByteArray(128) { ' '.code.toByte() }, maxBytes = 64L)
                fail("Expected PayloadTooLargeException for oversized plain backup")
            } catch (_: PayloadTooLargeException) {
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun configStoresPreserveFilesOnInitFailureAndReturnExplicitSaveResults() {
        val tempFile = Files.createTempFile("secure_prefs_sentinel", ".xml").toFile()
        try {
            val brokenCloudStore = CloudSyncConfigStore {
                throw GeneralSecurityException("Keystore locked")
            }
            assertFalse(brokenCloudStore.isStorageAvailable)
            assertFalse(brokenCloudStore.state.value.isStorageAvailable)
            assertNotNull(brokenCloudStore.state.value.storageError)
            assertTrue(brokenCloudStore.saveConfig(configuredWebDav(encrypted = false)).isFailure)
            assertTrue(tempFile.exists())

            val brokenAiStore = AiConfigStore {
                throw GeneralSecurityException("Keystore locked")
            }
            assertFalse(brokenAiStore.isStorageAvailable)
            assertFalse(brokenAiStore.state.value.isStorageAvailable)
            assertNotNull(brokenAiStore.state.value.storageError)
            assertTrue(brokenAiStore.saveConfig(AiConfig(apiKey = "sk-test")).isFailure)

            val failingCommitCloud = CloudSyncConfigStore { FakeSharedPreferences(commitResult = false) }
            val failRes = failingCommitCloud.saveConfig(configuredWebDav(encrypted = false))
            assertTrue(failRes.isFailure)
            assertNotNull(failingCommitCloud.state.value.storageError)
            assertEquals("", failingCommitCloud.state.value.config.webDavUrl)

            val failingCommitAi = AiConfigStore { FakeSharedPreferences(throwOnCommit = true) }
            val aiFailRes = failingCommitAi.saveConfig(AiConfig(apiKey = "sk-fail"))
            assertTrue(aiFailRes.isFailure)
            assertNotNull(failingCommitAi.state.value.storageError)
            assertEquals("", failingCommitAi.state.value.config.apiKey)

            val okCloud = CloudSyncConfigStore { FakeSharedPreferences() }
            assertTrue(okCloud.saveConfig(configuredWebDav(encrypted = true)).isSuccess)
            assertTrue(okCloud.isStorageAvailable)
            assertNull(okCloud.state.value.storageError)
            assertEquals("https://dav.example.com/dav", okCloud.state.value.config.webDavUrl)

            val okAi = AiConfigStore { FakeSharedPreferences() }
            assertTrue(okAi.saveConfig(AiConfig(apiKey = " sk-live ")).isSuccess)
            assertTrue(okAi.isStorageAvailable)
            assertNull(okAi.state.value.storageError)
            assertEquals("sk-live", okAi.state.value.config.apiKey)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun cloudSyncRepositoryBlocksHeadErrorsAndModeMismatchOnBackupAndRestore() = runBlocking {
        val objects = LinkedHashMap<String, ByteArray>()
        val metas = LinkedHashMap<String, RemoteObjectMeta>()
        var headFailure: CloudSyncException? = null
        var uploads = 0

        val provider = object : CloudBackupProvider {
            override val protocol: CloudProtocol = CloudProtocol.WEBDAV
            override fun testConnection(): CloudConnectionCheckResult = CloudConnectionCheckResult(true, "ok")
            override fun uploadObject(path: String, data: ByteArray, contentType: String) {
                uploads++
                objects[path] = data
                metas[path] = RemoteObjectMeta(path, data.size.toLong(), etag = "etag-$uploads")
            }
            override fun downloadObject(path: String): ByteArray? = objects[path]
            override fun headObject(path: String): RemoteObjectMeta? {
                headFailure?.let { throw it }
                return metas[path]
            }
        }

        val store = CloudSyncConfigStore { FakeSharedPreferences() }
        val tempDir = Files.createTempDirectory("folio_cloud_repo_test").toFile()
        val repo = CloudSyncRepository(
            store = store,
            providerFactory = { provider },
            networkAvailable = { true },
            safetyDirProvider = { tempDir },
            snapshotCapturer = { sampleSnapshot(txCount = 1) },
            snapshotRestorer = { "pre_restore_test.json" },
        )
        try {
            // 1) HEAD auth/server failure must abort backup instead of bypassing overwrite protection
            headFailure = CloudSyncException("HTTP 403", httpStatus = 403)
            val errRes = repo.backupNow(configuredWebDav(encrypted = false), forceOverwrite = false)
            assertTrue(errRes.isFailure)
            assertEquals(0, uploads)
            assertFalse(repo.state.value.isSyncing)

            // 2) Remote has plaintext latest.zip, enabling encryption must block non-forced upload & restore
            headFailure = null
            val plainSnap = sampleSnapshot(txCount = 3)
            val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
            val plainZip = SnapshotZipCodec.packPlainZip(json.encodeToString(plainSnap).toByteArray(Charsets.UTF_8))
            val zipPath = CloudSyncPaths.latestPath("shili", encrypted = false)
            objects[zipPath] = plainZip
            metas[zipPath] = RemoteObjectMeta(zipPath, plainZip.size.toLong(), etag = "zip-1")

            val encConfig = configuredWebDav(encrypted = true)
            val encBackupBlocked = repo.backupNow(encConfig, forceOverwrite = false)
            assertTrue(encBackupBlocked.exceptionOrNull() is CloudSyncModeMismatchException)
            assertEquals(0, uploads)

            val encRestoreBlocked = repo.restoreLatest(encConfig)
            assertTrue(encRestoreBlocked.exceptionOrNull() is CloudSyncModeMismatchException)

            // 3) Forced upload in encrypted mode succeeds, leaving both latest.enc and old latest.zip on remote
            val encBackupForced = repo.backupNow(encConfig, forceOverwrite = true)
            assertTrue(encBackupForced.isSuccess)
            assertTrue(uploads > 0)

            // 4) Switching back to plaintext while latest.enc exists must block BOTH backup and restore
            val plainConfig = configuredWebDav(encrypted = false)
            val uploadsBefore = uploads
            val plainBackupBlocked = repo.backupNow(plainConfig, forceOverwrite = false)
            assertTrue(plainBackupBlocked.exceptionOrNull() is CloudSyncModeMismatchException)
            assertEquals(uploadsBefore, uploads)

            val plainRestoreBlocked = repo.restoreLatest(plainConfig)
            assertTrue(plainRestoreBlocked.exceptionOrNull() is CloudSyncModeMismatchException)
            assertFalse(repo.state.value.isSyncing)

            // 5) Encrypted restore succeeds with matching passphrase
            val encRestoreOk = repo.restoreLatest(encConfig)
            assertTrue(encRestoreOk.isSuccess)
            assertEquals(1, encRestoreOk.getOrThrow().txCount)
            assertFalse(repo.state.value.isSyncing)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun cloudSyncAndAiTestConnectionResetFlagsAndRethrowCancellation() = runBlocking {
        val syncStarted = CompletableDeferred<Unit>()
        val restoreStarted = CompletableDeferred<Unit>()
        val cloudStore = CloudSyncConfigStore { FakeSharedPreferences() }
        val tempDir = Files.createTempDirectory("folio_cancel_test").toFile()
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val zipBlob = SnapshotZipCodec.packPlainZip(json.encodeToString(sampleSnapshot()).toByteArray(Charsets.UTF_8))
        val cloudRepo = CloudSyncRepository(
            store = cloudStore,
            providerFactory = {
                object : CloudBackupProvider {
                    override val protocol: CloudProtocol = CloudProtocol.WEBDAV
                    override fun testConnection(): CloudConnectionCheckResult = CloudConnectionCheckResult(true, "ok")
                    override fun uploadObject(path: String, data: ByteArray, contentType: String) = Unit
                    override fun downloadObject(path: String): ByteArray? =
                        if (path == CloudSyncPaths.latestPath("shili", false)) zipBlob else null
                    override fun headObject(path: String): RemoteObjectMeta? = null
                }
            },
            networkAvailable = { true },
            safetyDirProvider = { tempDir },
            snapshotCapturer = {
                syncStarted.complete(Unit)
                delay(10_000L)
                sampleSnapshot()
            },
            snapshotRestorer = {
                restoreStarted.complete(Unit)
                delay(10_000L)
                "pre_restore.json"
            },
        )
        try {
            val backupJob = async(Dispatchers.Default) { cloudRepo.backupNow(configuredWebDav(encrypted = false)) }
            withTimeout(3_000L) { syncStarted.await() }
            assertTrue(cloudRepo.state.value.isSyncing)
            backupJob.cancel()
            try {
                backupJob.await()
                fail("Expected CancellationException from cancelled backupNow")
            } catch (_: CancellationException) {
            }
            assertFalse(cloudRepo.state.value.isSyncing)
            assertNull(cloudRepo.state.value.lastSyncMessage)

            val restoreJob = async(Dispatchers.Default) { cloudRepo.restoreLatest(configuredWebDav(encrypted = false)) }
            withTimeout(3_000L) { restoreStarted.await() }
            assertTrue(cloudRepo.state.value.isSyncing)
            restoreJob.cancel()
            try {
                restoreJob.await()
                fail("Expected CancellationException from cancelled restoreLatest")
            } catch (_: CancellationException) {
            }
            assertFalse(cloudRepo.state.value.isSyncing)
            assertNull(cloudRepo.state.value.lastSyncMessage)
        } finally {
            tempDir.deleteRecursively()
        }

        val aiStore = AiConfigStore { FakeSharedPreferences() }
        val aiStarted = CompletableDeferred<Unit>()
        val throwingRepo = AiQuickEntryRepository(
            configStore = aiStore,
            parser = object : AiBillParser {
                override fun parse(input: String, context: AiLedgerContext, config: AiConfig): AiParseResult =
                    AiParseResult(emptyList())
                override fun testConnection(config: AiConfig): AiConnectionResult {
                    throw IllegalStateException("boom")
                }
            },
        )
        try {
            throwingRepo.testConnection(AiConfig(apiKey = "sk-test"))
            fail("Expected IllegalStateException")
        } catch (_: IllegalStateException) {
        }
        assertFalse(aiStore.state.value.isChecking)

        val cancellingRepo = AiQuickEntryRepository(
            configStore = aiStore,
            parser = object : AiBillParser {
                override fun parse(input: String, context: AiLedgerContext, config: AiConfig): AiParseResult =
                    AiParseResult(emptyList())
                override fun testConnection(config: AiConfig): AiConnectionResult {
                    aiStarted.complete(Unit)
                    throw CancellationException("cancelled")
                }
            },
        )
        try {
            cancellingRepo.testConnection(AiConfig(apiKey = "sk-test"))
            fail("Expected CancellationException")
        } catch (_: CancellationException) {
        }
        assertTrue(aiStarted.isCompleted)
        assertFalse(aiStore.state.value.isChecking)
    }
}

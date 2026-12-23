package app.folio.data.backup

import app.folio.core.ledger.sync.SnapshotZipCodec
import app.folio.data.db.CategoryRuleEntity
import app.folio.data.db.QuickTemplateEntity
import app.folio.data.db.RecurringRuleEntity
import app.folio.data.db.SeedData
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

class EncryptedBackupCodecTest {

    private fun sampleSnapshot(exportedAt: Long = 1_766_400_000_000L) = BackupSnapshot(
        exportedAt = exportedAt,
        ledgers = listOf(SeedData.defaultLedger()),
        accounts = SeedData.defaultAccounts(),
        transactions = emptyList(),
        postings = emptyList(),
        budgets = emptyList(),
        reconciliations = emptyList(),
    )

    @Test
    fun encryptAndDecryptRoundTripPreservesSnapshot() {
        val snapshot = sampleSnapshot()
        val encrypted = EncryptedBackupCodec.encrypt(snapshot, "folio-pass-2026")
        val restored = EncryptedBackupCodec.decrypt(encrypted, "folio-pass-2026")
        assertEquals(snapshot.ledgers.size, restored.ledgers.size)
        assertEquals(snapshot.accounts.size, restored.accounts.size)
        assertEquals(snapshot.exportedAt, restored.exportedAt)
    }

    @Test
    fun plainZipAndEncryptedEncBothRoundTripFullSnapshot() {
        val snapshot = sampleSnapshot().copy(
            categoryRules = listOf(CategoryRuleEntity("瑞幸", "exp-food", 5, 1_766_400_000_000L)),
            quickTemplates = listOf(QuickTemplateEntity("tpl-1", "早饭", 1200L, "exp-food", SeedData.ACC_DEBIT_CARD, false, 1, 1_766_400_000_000L)),
            recurringRules = listOf(RecurringRuleEntity("rec-1", SeedData.DEFAULT_LEDGER_ID, "房租", 250000L, "exp-housing", SeedData.ACC_DEBIT_CARD, 5, true, false, "2026-01", null, "每月5号", 1_766_400_000_000L)),
        )
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val zipBlob = SnapshotZipCodec.packPlainZip(json.encodeToString(snapshot).toByteArray(Charsets.UTF_8))
        assertTrue(SnapshotZipCodec.looksLikeZip(zipBlob))
        val fromZip = json.decodeFromString<BackupSnapshot>(String(SnapshotZipCodec.unpackToJsonBytes(zipBlob), Charsets.UTF_8))
        assertEquals(1, fromZip.categoryRules.size)
        assertEquals("瑞幸", fromZip.categoryRules.first().keyword)
        assertEquals(1, fromZip.quickTemplates.size)
        assertEquals(1, fromZip.recurringRules.size)

        val encBlob = EncryptedBackupCodec.encrypt(snapshot, "sync-pass-2026")
        val fromEnc = EncryptedBackupCodec.decrypt(encBlob, "sync-pass-2026")
        assertEquals(1, fromEnc.categoryRules.size)
        assertEquals("早饭", fromEnc.quickTemplates.first().label)
        assertEquals("房租", fromEnc.recurringRules.first().name)
    }

    @Test(expected = IllegalArgumentException::class)
    fun wrongPassphraseThrowsExplicitError() {
        val encrypted = EncryptedBackupCodec.encrypt(sampleSnapshot(), "correct-pass")
        EncryptedBackupCodec.decrypt(encrypted, "wrong-pass")
    }

    @Test
    fun propertyTamperingAnyByteOrTruncatingAlwaysFailsAuthentication() {
        val rng = Random(202620)
        val pass = "prop-pass-2026"
        val blob = EncryptedBackupCodec.encrypt(sampleSnapshot(), pass)

        // Every region (magic, salt, iv, ciphertext, GCM auth tag) must reject any single-bit flip
        val probeOffsets = (0 until 36) + listOf(blob.size / 2, blob.size - 17, blob.size - 8, blob.size - 1)
        for (offset in probeOffsets) {
            val tampered = blob.copyOf()
            tampered[offset] = (tampered[offset].toInt() xor (1 shl rng.nextInt(8))).toByte()
            try {
                EncryptedBackupCodec.decrypt(tampered, pass)
                fail("Tampered byte at offset $offset was accepted!")
            } catch (_: IllegalArgumentException) {
                // Expected
            }
        }
        // Truncated blobs must always be rejected
        for (len in listOf(0, 4, 32, 48, blob.size - 1)) {
            try {
                EncryptedBackupCodec.decrypt(blob.copyOf(len), pass)
                fail("Truncated blob of length $len was accepted!")
            } catch (_: IllegalArgumentException) {
                // Expected
            }
        }
    }
}

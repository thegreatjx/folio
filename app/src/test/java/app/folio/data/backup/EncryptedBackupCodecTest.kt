package app.folio.data.backup

import app.folio.data.db.SeedData
import org.junit.Assert.assertEquals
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

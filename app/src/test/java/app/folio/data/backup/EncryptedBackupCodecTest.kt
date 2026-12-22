package app.folio.data.backup

import app.folio.data.db.SeedData
import org.junit.Assert.assertEquals
import org.junit.Test

class EncryptedBackupCodecTest {

    @Test
    fun encryptAndDecryptRoundTripPreservesSnapshot() {
        val snapshot = BackupSnapshot(
            exportedAt = 1_766_400_000_000L,
            ledgers = listOf(SeedData.defaultLedger()),
            accounts = SeedData.defaultAccounts(),
            transactions = emptyList(),
            postings = emptyList(),
            budgets = emptyList(),
            reconciliations = emptyList(),
        )
        val encrypted = EncryptedBackupCodec.encrypt(snapshot, "folio-pass-2026")
        val restored = EncryptedBackupCodec.decrypt(encrypted, "folio-pass-2026")
        assertEquals(snapshot.ledgers.size, restored.ledgers.size)
        assertEquals(snapshot.accounts.size, restored.accounts.size)
        assertEquals(snapshot.exportedAt, restored.exportedAt)
    }

    @Test(expected = IllegalArgumentException::class)
    fun wrongPassphraseThrowsExplicitError() {
        val snapshot = BackupSnapshot(
            exportedAt = 1_766_400_000_000L,
            ledgers = listOf(SeedData.defaultLedger()),
            accounts = emptyList(),
            transactions = emptyList(),
            postings = emptyList(),
            budgets = emptyList(),
            reconciliations = emptyList(),
        )
        val encrypted = EncryptedBackupCodec.encrypt(snapshot, "correct-pass")
        EncryptedBackupCodec.decrypt(encrypted, "wrong-pass")
    }
}

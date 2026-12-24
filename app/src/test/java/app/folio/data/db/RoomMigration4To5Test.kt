package app.folio.data.db

import androidx.sqlite.db.SupportSQLiteDatabase
import app.folio.data.backup.BackupSnapshot
import app.folio.data.backup.EncryptedBackupCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class RoomMigration4To5Test {

    @Test
    fun migration4To5CreatesTagsAndTransactionTagsTablesWithCascadeAndIndices() {
        val migration = FolioDatabase.MIGRATION_4_5
        assertEquals(4, migration.startVersion)
        assertEquals(5, migration.endVersion)

        val executedSql = mutableListOf<String>()
        val dbProxy = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedSql.add(args[0] as String)
            }
            null
        } as SupportSQLiteDatabase

        migration.migrate(dbProxy)

        assertEquals(4, executedSql.size)
        val createTags = executedSql[0]
        assertTrue(createTags.contains("CREATE TABLE IF NOT EXISTS `tags`"))
        assertTrue(createTags.contains("`color_hex` TEXT NOT NULL"))
        assertTrue(createTags.contains("`sort_order` INTEGER NOT NULL"))
        assertTrue(createTags.contains("`deleted_at` INTEGER"))

        val createJoin = executedSql[1]
        assertTrue(createJoin.contains("CREATE TABLE IF NOT EXISTS `transaction_tags`"))
        assertTrue(createJoin.contains("PRIMARY KEY(`transaction_id`, `tag_id`)"))
        assertTrue(createJoin.contains("REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE"))
        assertTrue(createJoin.contains("REFERENCES `tags`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE"))

        assertTrue(executedSql[2].contains("index_transaction_tags_transaction_id"))
        assertTrue(executedSql[3].contains("index_transaction_tags_tag_id"))
    }

    @Test
    fun backupSnapshotPreservesTagsAndTransactionTags() {
        val tag = TagEntity("tag-1", "出差", "#2E74F6", 0, 1_700_000_000_000L)
        val link = TransactionTagEntity("tx-1", "tag-1")
        val snapshot = BackupSnapshot(
            exportedAt = 1_700_000_000_000L,
            ledgers = emptyList(),
            accounts = emptyList(),
            transactions = emptyList(),
            postings = emptyList(),
            budgets = emptyList(),
            reconciliations = emptyList(),
            tags = listOf(tag),
            transactionTags = listOf(link),
        )
        val encrypted = EncryptedBackupCodec.encrypt(snapshot, "test-pass-1234")
        val restored = EncryptedBackupCodec.decrypt(encrypted, "test-pass-1234")
        assertEquals(listOf(tag), restored.tags)
        assertEquals(listOf(link), restored.transactionTags)
    }
}

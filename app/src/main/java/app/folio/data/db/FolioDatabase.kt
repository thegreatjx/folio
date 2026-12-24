package app.folio.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        LedgerEntity::class,
        AccountEntity::class,
        TransactionEntity::class,
        PostingEntity::class,
        BudgetEntity::class,
        ReconciliationEntity::class,
        CategoryRuleEntity::class,
        QuickTemplateEntity::class,
        RecurringRuleEntity::class,
        TagEntity::class,
        TransactionTagEntity::class,
    ],
    version = 6,
    exportSchema = false,
)
abstract class FolioDatabase : RoomDatabase() {
    abstract fun dao(): FolioDao
    abstract fun quickEntryDao(): QuickEntryDao
    abstract fun phase2Dao(): Phase2Dao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE accounts ADD COLUMN bank_code TEXT")
                db.execSQL("ALTER TABLE accounts ADD COLUMN bank_name TEXT")
                db.execSQL("ALTER TABLE accounts ADD COLUMN brand_color_hex TEXT")
                db.execSQL("ALTER TABLE accounts ADD COLUMN account_note TEXT")
                db.execSQL("UPDATE accounts SET name='招商银行储蓄卡', bank_code='CMB', bank_name='招商银行', brand_color_hex='#C8161D' WHERE id='acc-debit-main' AND name='储蓄卡'")
                db.execSQL("UPDATE accounts SET name='招商银行信用卡', bank_code='CMB', bank_name='招商银行', brand_color_hex='#C8161D' WHERE id='acc-credit-main' AND name='信用卡'")
                db.execSQL("UPDATE accounts SET bank_code='WECHAT', bank_name='微信支付', brand_color_hex='#07C160' WHERE id='acc-wechat-wallet'")
                db.execSQL("UPDATE accounts SET bank_code='ALIPAY', bank_name='支付宝', brand_color_hex='#1677FF' WHERE id='acc-alipay-balance'")
                db.execSQL("UPDATE accounts SET bank_code='YUEBAO', bank_name='支付宝余额宝', brand_color_hex='#E06A2B' WHERE id='acc-yuebao'")
                db.execSQL("UPDATE accounts SET bank_code='LINGQIANTONG', bank_name='微信零钱通', brand_color_hex='#0AA85B' WHERE id='acc-lingqiantong'")
                db.execSQL("UPDATE accounts SET bank_code='HUABEI', bank_name='蚂蚁花呗', brand_color_hex='#1890FF' WHERE id='acc-huabei'")
                db.execSQL("UPDATE accounts SET bank_code='CASH', bank_name='现金钱包', brand_color_hex='#2B9E78' WHERE id='acc-cash'")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `category_rules` (
                        `keyword` TEXT NOT NULL,
                        `category_id` TEXT NOT NULL,
                        `hit_count` INTEGER NOT NULL,
                        `updated_at` INTEGER NOT NULL,
                        PRIMARY KEY(`keyword`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `quick_templates` (
                        `id` TEXT NOT NULL,
                        `label` TEXT NOT NULL,
                        `amount_minor` INTEGER NOT NULL,
                        `category_id` TEXT NOT NULL,
                        `account_id` TEXT,
                        `is_income` INTEGER NOT NULL,
                        `sort_order` INTEGER NOT NULL,
                        `updated_at` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `budgets` ADD COLUMN `rollover_enabled` INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `recurring_rules` (
                        `id` TEXT NOT NULL,
                        `ledger_id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `amount_minor` INTEGER NOT NULL,
                        `category_id` TEXT NOT NULL,
                        `account_id` TEXT NOT NULL,
                        `day_of_month` INTEGER NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `auto_post` INTEGER NOT NULL,
                        `start_year_month` TEXT NOT NULL,
                        `end_year_month` TEXT,
                        `note` TEXT,
                        `updated_at` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_recurring_rules_ledger_id` ON `recurring_rules` (`ledger_id`)")
            }
        }

        internal val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `tags` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `color_hex` TEXT NOT NULL,
                        `sort_order` INTEGER NOT NULL,
                        `updated_at` INTEGER NOT NULL,
                        `deleted_at` INTEGER,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `transaction_tags` (
                        `transaction_id` TEXT NOT NULL,
                        `tag_id` TEXT NOT NULL,
                        PRIMARY KEY(`transaction_id`, `tag_id`),
                        FOREIGN KEY(`transaction_id`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`tag_id`) REFERENCES `tags`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transaction_tags_transaction_id` ON `transaction_tags` (`transaction_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transaction_tags_tag_id` ON `transaction_tags` (`tag_id`)")
            }
        }

        internal val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `budgets` ADD COLUMN `effective_from_ym` TEXT")
                db.execSQL("ALTER TABLE `quick_templates` ADD COLUMN `ledger_id` TEXT NOT NULL DEFAULT '${SeedData.DEFAULT_LEDGER_ID}'")
                db.execSQL(
                    """
                    UPDATE `quick_templates`
                    SET `ledger_id` = COALESCE(
                        (SELECT a.`ledger_id` FROM `accounts` a WHERE a.`id` = `quick_templates`.`category_id` LIMIT 1),
                        (SELECT a.`ledger_id` FROM `accounts` a WHERE a.`id` = `quick_templates`.`account_id` LIMIT 1),
                        '${SeedData.DEFAULT_LEDGER_ID}'
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_quick_templates_ledger_id` ON `quick_templates` (`ledger_id`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `category_rules_new` (
                        `keyword` TEXT NOT NULL,
                        `category_id` TEXT NOT NULL,
                        `hit_count` INTEGER NOT NULL,
                        `updated_at` INTEGER NOT NULL,
                        `ledger_id` TEXT NOT NULL,
                        PRIMARY KEY(`ledger_id`, `keyword`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR REPLACE INTO `category_rules_new` (`keyword`, `category_id`, `hit_count`, `updated_at`, `ledger_id`)
                    SELECT `keyword`, `category_id`, `hit_count`, `updated_at`,
                        COALESCE((SELECT a.`ledger_id` FROM `accounts` a WHERE a.`id` = `category_rules`.`category_id` LIMIT 1), '${SeedData.DEFAULT_LEDGER_ID}')
                    FROM `category_rules`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `category_rules`")
                db.execSQL("ALTER TABLE `category_rules_new` RENAME TO `category_rules`")
            }
        }

        fun build(context: Context): FolioDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                FolioDatabase::class.java,
                "folio_ledger.db",
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .build()
    }
}

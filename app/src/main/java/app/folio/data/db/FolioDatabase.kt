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
    ],
    version = 3,
    exportSchema = false,
)
abstract class FolioDatabase : RoomDatabase() {
    abstract fun dao(): FolioDao
    abstract fun quickEntryDao(): QuickEntryDao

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

        fun build(context: Context): FolioDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                FolioDatabase::class.java,
                "folio_ledger.db",
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .build()
    }
}

package app.folio.data.db

import androidx.sqlite.db.SupportSQLiteDatabase
import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.Money
import app.folio.data.backup.BackupSnapshot
import app.folio.data.repo.AccountModel
import app.folio.data.repo.SystemAccountResolver
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class RoomMigration5To6AndSystemAccountTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun migration5To6UpdatesBudgetsQuickTemplatesAndCategoryRulesSchema() {
        val migration = FolioDatabase.MIGRATION_5_6
        assertEquals(5, migration.startVersion)
        assertEquals(6, migration.endVersion)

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

        assertTrue(executedSql.any { it.contains("ALTER TABLE `budgets` ADD COLUMN `effective_from_ym` TEXT") })
        assertTrue(executedSql.any { it.contains("ALTER TABLE `quick_templates` ADD COLUMN `ledger_id` TEXT NOT NULL") })
        assertTrue(executedSql.any { it.contains("index_quick_templates_ledger_id") })
        assertTrue(executedSql.any { it.contains("CREATE TABLE IF NOT EXISTS `category_rules_new`") && it.contains("PRIMARY KEY(`ledger_id`, `keyword`)") })
        assertTrue(executedSql.any { it.contains("DROP TABLE `category_rules`") })
        assertTrue(executedSql.any { it.contains("ALTER TABLE `category_rules_new` RENAME TO `category_rules`") })
    }

    @Test
    fun legacyBackupJsonWithoutV6FieldsDeserializesWithDefaults() {
        val legacyJson = """
            {
              "formatVersion": 1,
              "exportedAt": 1766400000000,
              "ledgers": [],
              "accounts": [],
              "transactions": [],
              "postings": [],
              "budgets": [
                {
                  "id": "budget-total-default",
                  "ledgerId": "ledger-default",
                  "accountId": null,
                  "yearMonth": "DEFAULT",
                  "limitMinor": 30000000,
                  "updatedHlc": "1766400000000-0000-local",
                  "deletedAt": null,
                  "rolloverEnabled": true
                }
              ],
              "reconciliations": [],
              "categoryRules": [
                {
                  "keyword": "瑞幸",
                  "categoryId": "cat-exp-food-drink",
                  "hitCount": 3,
                  "updatedAt": 1766400000000
                }
              ],
              "quickTemplates": [
                {
                  "id": "tpl-coffee",
                  "label": "咖啡",
                  "amountMinor": 150000,
                  "categoryId": "cat-exp-food-drink",
                  "accountId": null,
                  "isIncome": false,
                  "sortOrder": 30,
                  "updatedAt": 1766400000000
                }
              ]
            }
        """.trimIndent()

        val snapshot = json.decodeFromString<BackupSnapshot>(legacyJson)
        assertNull(snapshot.budgets.single().effectiveFromYm)
        assertEquals(SeedData.DEFAULT_LEDGER_ID, snapshot.categoryRules.single().ledgerId)
        assertEquals(SeedData.DEFAULT_LEDGER_ID, snapshot.quickTemplates.single().ledgerId)
    }

    private fun seedModels(ledgerId: String): List<AccountModel> =
        SeedData.defaultAccounts(ledgerId).map { entity ->
            AccountModel(
                id = entity.id,
                name = entity.name,
                type = AccountType.valueOf(entity.accountType),
                subType = AccountSubType.valueOf(entity.subType),
                balance = Money.ZERO,
                iconKey = entity.iconKey,
                sortOrder = entity.sortOrder,
                parentId = entity.parentId,
            )
        }

    @Test
    fun systemAccountResolverResolvesDefaultAndPrefixedLedgerRolesAccurately() {
        val defaultAccs = seedModels(SeedData.DEFAULT_LEDGER_ID)
        assertEquals(SeedData.ACC_REIMBURSE, SystemAccountResolver.resolveReimburseAccountId(defaultAccs, SeedData.DEFAULT_LEDGER_ID))
        assertEquals(SeedData.ACC_LEND, SystemAccountResolver.resolveLendAccountId(defaultAccs, SeedData.DEFAULT_LEDGER_ID))
        assertEquals(SeedData.ACC_BORROW, SystemAccountResolver.resolveBorrowAccountId(defaultAccs, SeedData.DEFAULT_LEDGER_ID))
        assertEquals(SeedData.CAT_EXP_FEE, SystemAccountResolver.resolveFeeCategoryId(defaultAccs, SeedData.DEFAULT_LEDGER_ID))

        val workLedger = "ledger-work"
        val workAccs = seedModels(workLedger)
        assertEquals("$workLedger:${SeedData.ACC_REIMBURSE}", SystemAccountResolver.resolveReimburseAccountId(workAccs, workLedger))
        assertEquals("$workLedger:${SeedData.ACC_LEND}", SystemAccountResolver.resolveLendAccountId(workAccs, workLedger))
        assertEquals("$workLedger:${SeedData.ACC_BORROW}", SystemAccountResolver.resolveBorrowAccountId(workAccs, workLedger))
        assertEquals("$workLedger:${SeedData.CAT_EXP_FEE}", SystemAccountResolver.resolveFeeCategoryId(workAccs, workLedger))

        // Without explicit ledgerId, suffix matching still distinguishes lend vs reimburse and fee vs other.
        assertEquals("$workLedger:${SeedData.ACC_LEND}", SystemAccountResolver.resolveLendAccountId(workAccs))
        assertEquals("$workLedger:${SeedData.CAT_EXP_FEE}", SystemAccountResolver.resolveFeeCategoryId(workAccs))
    }

    @Test
    fun systemAccountResolverFallsBackBySubTypeAndNameWhenSeedIdsAbsent() {
        val customAccs = listOf(
            AccountModel("u-1", "公司报销款", AccountType.ASSET, AccountSubType.RECEIVABLE, Money.ZERO),
            AccountModel("u-2", "借出给朋友", AccountType.ASSET, AccountSubType.RECEIVABLE, Money.ZERO),
            AccountModel("u-3", "外债应付", AccountType.LIABILITY, AccountSubType.PAYABLE, Money.ZERO),
            AccountModel("u-4", "餐饮", AccountType.EXPENSE, AccountSubType.EXPENSE_CATEGORY, Money.ZERO),
            AccountModel("u-5", "转账手续费", AccountType.EXPENSE, AccountSubType.EXPENSE_CATEGORY, Money.ZERO),
            AccountModel("u-6", "其他", AccountType.EXPENSE, AccountSubType.EXPENSE_CATEGORY, Money.ZERO),
        )
        assertEquals("u-1", SystemAccountResolver.resolveReimburseAccountId(customAccs, "ledger-custom"))
        assertEquals("u-2", SystemAccountResolver.resolveLendAccountId(customAccs, "ledger-custom"))
        assertEquals("u-3", SystemAccountResolver.resolveBorrowAccountId(customAccs, "ledger-custom"))
        assertEquals("u-5", SystemAccountResolver.resolveFeeCategoryId(customAccs, "ledger-custom"))
    }
}

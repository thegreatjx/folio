package app.folio

import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.LedgerEngine
import app.folio.core.ledger.LedgerValidationException
import app.folio.core.ledger.Money
import app.folio.core.ledger.PaymentChannel
import app.folio.core.ledger.RecurringEngine
import app.folio.core.ledger.RecurringRuleSpec
import app.folio.core.ledger.ReimburseStatus
import app.folio.core.ledger.TransactionKind
import app.folio.core.ledger.ai.AiActionType
import app.folio.core.ledger.ai.AiDraftItem
import app.folio.data.db.AccountBalanceRow
import app.folio.data.db.AccountEntity
import app.folio.data.db.BudgetEntity
import app.folio.data.db.FolioDao
import app.folio.data.db.LedgerEntity
import app.folio.data.db.PostingEntity
import app.folio.data.db.ReconciliationEntity
import app.folio.data.db.SeedData
import app.folio.data.db.TagEntity
import app.folio.data.db.TransactionEntity
import app.folio.data.db.TransactionTagEntity
import app.folio.data.db.TransactionWithPostings
import app.folio.data.repo.AccountModel
import app.folio.data.repo.FolioRepositorySupport
import app.folio.data.repo.PostingItem
import app.folio.data.repo.TransactionItem
import app.folio.feature.ai.data.AiQuickEntryRepository
import app.folio.feature.budget.data.AutoPostRecurringFailure
import app.folio.feature.budget.data.AutoPostRecurringResult
import app.folio.ui.AiDraftCommitPlan
import app.folio.ui.FolioUiState
import app.folio.ui.formatAutoPostRecurringNotice
import app.folio.ui.prepareAiDraftCommit
import app.folio.ui.reconcileUiStateRecurringAmounts
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class BatchB2AppLogicTest {

    private class InMemoryFolioDao : FolioDao {
        val accounts = LinkedHashMap<String, AccountEntity>()
        val transactions = LinkedHashMap<String, TransactionEntity>()
        val postings = ArrayList<PostingEntity>()

        override suspend fun countActiveLedgers(): Int = 1
        override suspend fun getPrimaryLedger(): LedgerEntity? = null
        override fun observeLedgers(): Flow<List<LedgerEntity>> = emptyFlow()
        override suspend fun renameLedger(ledgerId: String, name: String, hlc: String) = Unit
        override suspend fun softDeleteLedger(ledgerId: String, deletedAt: Long, hlc: String) = Unit
        override suspend fun upsertLedgers(items: List<LedgerEntity>) = Unit
        override suspend fun getActiveLedgerIds(): List<String> = listOf(SeedData.DEFAULT_LEDGER_ID)
        override suspend fun getActiveAccountIds(ledgerId: String): List<String> = accounts.values.filter { it.ledgerId == ledgerId && it.deletedAt == null }.map { it.id }
        override suspend fun findAccountIdsInLedger(ledgerId: String, accountIds: List<String>): List<String> =
            accounts.values.filter { it.ledgerId == ledgerId && it.deletedAt == null && it.id in accountIds }.map { it.id }
        override suspend fun insertAccountsIgnore(items: List<AccountEntity>) { items.forEach { accounts.putIfAbsent(it.id, it) } }
        override suspend fun upsertAccounts(items: List<AccountEntity>) { items.forEach { accounts[it.id] = it } }
        override suspend fun upsertAccount(item: AccountEntity) { accounts[item.id] = item }
        override fun observeAccountsWithBalance(ledgerId: String): Flow<List<AccountBalanceRow>> = emptyFlow()
        override fun observeAllAccountsWithBalance(ledgerId: String): Flow<List<AccountBalanceRow>> = emptyFlow()
        override suspend fun setAccountArchived(accountId: String, archived: Boolean, hlc: String) = Unit
        override suspend fun renameAccount(accountId: String, name: String, hlc: String) = Unit
        override suspend fun getAccountBalanceMinor(accountId: String): Long = 0L
        override suspend fun findAccountBySubType(ledgerId: String, subType: String): AccountEntity? = null
        override fun observeAllTransactions(ledgerId: String): Flow<List<TransactionWithPostings>> = emptyFlow()
        override suspend fun insertTransaction(tx: TransactionEntity) { transactions[tx.id] = tx }
        override suspend fun insertPostings(postings: List<PostingEntity>) { this.postings.addAll(postings) }
        override suspend fun deletePostingsForTransaction(txId: String) { postings.removeAll { it.transactionId == txId } }
        override suspend fun getTransactionEntityById(txId: String): TransactionEntity? = transactions[txId]
        override suspend fun getAllExternalIds(ledgerId: String): List<String> =
            transactions.values.filter { it.ledgerId == ledgerId && it.deletedAt == null }.mapNotNull { it.externalId }
        override suspend fun softDeleteTransaction(txId: String, deletedAt: Long, hlc: String) {
            transactions[txId]?.let { transactions[txId] = it.copy(deletedAt = deletedAt, updatedHlc = hlc) }
        }
        override suspend fun restoreTransaction(txId: String, hlc: String) {
            transactions[txId]?.let { transactions[txId] = it.copy(deletedAt = null, updatedHlc = hlc) }
        }
        override suspend fun findActiveRefundIdsForOriginal(originalTxId: String): List<String> =
            transactions.values.filter { it.linkedTxId == originalTxId && it.txKind == "REFUND" && it.deletedAt == null }.map { it.id }
        override suspend fun findActiveLinkedChildIds(originalTxId: String): List<String> =
            transactions.values.filter { it.linkedTxId == originalTxId && (it.txKind == "REFUND" || it.txKind == "REIMBURSE_SETTLE") && it.deletedAt == null }.map { it.id }
        override suspend fun getTransactionsByIds(txIds: List<String>): List<TransactionEntity> =
            txIds.mapNotNull { transactions[it] }
        override suspend fun findActiveTxIdByExternalId(ledgerId: String, externalId: String): String? =
            transactions.values.firstOrNull { it.ledgerId == ledgerId && it.externalId == externalId && it.deletedAt == null }?.id
        override suspend fun getReimburseAdvanceAmountMinor(advanceTxId: String): Long =
            postings.filter { p -> p.transactionId == advanceTxId && accounts[p.accountId]?.accountType == "ASSET" && p.amountMinor > 0L }.sumOf { it.amountMinor }
        override suspend fun getActiveReimburseSettledMinor(advanceTxId: String): Long =
            postings.filter { p ->
                val t = transactions[p.transactionId]
                t != null && t.linkedTxId == advanceTxId && t.txKind == "REIMBURSE_SETTLE" && t.deletedAt == null &&
                    accounts[p.accountId]?.accountType == "ASSET" && p.amountMinor < 0L
            }.sumOf { -it.amountMinor }
        override suspend fun getExpensePostingMinor(txId: String): Long =
            postings.filter { p -> p.transactionId == txId && accounts[p.accountId]?.accountType == "EXPENSE" && p.amountMinor > 0L }.sumOf { it.amountMinor }
        override suspend fun getActiveRefundedMinor(originalTxId: String): Long =
            postings.filter { p ->
                val t = transactions[p.transactionId]
                t != null && t.linkedTxId == originalTxId && t.txKind == "REFUND" && t.deletedAt == null &&
                    accounts[p.accountId]?.accountType == "EXPENSE" && p.amountMinor < 0L
            }.sumOf { -it.amountMinor }
        override suspend fun restoreTransactionsByIds(txIds: List<String>, hlc: String) {
            for (id in txIds) transactions[id]?.let { transactions[id] = it.copy(deletedAt = null, updatedHlc = hlc) }
        }
        override suspend fun updateReimburseStatus(txId: String, status: String, hlc: String) {
            transactions[txId]?.let { transactions[txId] = it.copy(reimburseStatus = status, updatedHlc = hlc) }
        }
        override fun observeBudgets(ledgerId: String): Flow<List<BudgetEntity>> = emptyFlow()
        override suspend fun findBudgetById(id: String): BudgetEntity? = null
        override suspend fun upsertBudget(budget: BudgetEntity) = Unit
        override suspend fun insertReconciliation(item: ReconciliationEntity) = Unit
        override fun observeTags(): Flow<List<TagEntity>> = emptyFlow()
        override fun observeTransactionTags(): Flow<List<TransactionTagEntity>> = emptyFlow()
        override suspend fun countActiveTags(): Int = 0
        override suspend fun upsertTag(tag: TagEntity) = Unit
        override suspend fun upsertTags(tags: List<TagEntity>) = Unit
        override suspend fun softDeleteTag(tagId: String, deletedAt: Long) = Unit
        override suspend fun insertTransactionTags(items: List<TransactionTagEntity>) = Unit
        override suspend fun deleteTransactionTagsForTx(txId: String) = Unit
        override suspend fun dumpLedgers(): List<LedgerEntity> = emptyList()
        override suspend fun dumpAccounts(): List<AccountEntity> = emptyList()
        override suspend fun dumpTransactions(): List<TransactionEntity> = emptyList()
        override suspend fun dumpPostings(): List<PostingEntity> = emptyList()
        override suspend fun dumpBudgets(): List<BudgetEntity> = emptyList()
        override suspend fun dumpReconciliations(): List<ReconciliationEntity> = emptyList()
        override suspend fun dumpTags(): List<TagEntity> = emptyList()
        override suspend fun dumpTransactionTags(): List<TransactionTagEntity> = emptyList()
        override suspend fun clearTransactionTags() = Unit
        override suspend fun clearTags() = Unit
        override suspend fun clearPostings() = Unit
        override suspend fun clearTransactions() = Unit
        override suspend fun clearBudgets() = Unit
        override suspend fun clearReconciliations() = Unit
        override suspend fun clearAccounts() = Unit
        override suspend fun clearLedgers() = Unit
        override suspend fun insertAllTransactions(items: List<TransactionEntity>) = Unit
        override suspend fun insertAllBudgets(items: List<BudgetEntity>) = Unit
        override suspend fun insertAllReconciliations(items: List<ReconciliationEntity>) = Unit
    }

    private fun seedAccounts(): List<AccountModel> = listOf(
        AccountModel("acc-cash", "现金", AccountType.ASSET, AccountSubType.CASH, Money.ZERO),
        AccountModel("acc-card", "招行卡", AccountType.ASSET, AccountSubType.DEBIT_CARD, Money.ZERO),
        AccountModel(SeedData.ACC_REIMBURSE, "待报销", AccountType.ASSET, AccountSubType.RECEIVABLE, Money.ZERO),
        AccountModel("cat-food", "餐饮", AccountType.EXPENSE, AccountSubType.EXPENSE_CATEGORY, Money.ZERO),
        AccountModel("cat-other", "其他", AccountType.EXPENSE, AccountSubType.EXPENSE_CATEGORY, Money.ZERO),
        AccountModel("cat-sal", "工资", AccountType.INCOME, AccountSubType.INCOME_CATEGORY, Money.ZERO),
    )

    private fun expenseItem(id: String, amount: Money, catId: String = "cat-food"): TransactionItem = TransactionItem(
        id = id,
        kind = TransactionKind.EXPENSE,
        occurredAt = 1_766_000_000_000L,
        localDate = LocalDate.of(2026, 12, 10),
        title = "餐饮",
        subtitle = "现金",
        primaryCategoryId = catId,
        primaryCategoryName = "餐饮",
        primaryAccountId = "acc-cash",
        primaryAccountName = "现金",
        iconKey = "fork_knife",
        displayAmount = -amount,
        isExpenseDisplay = true,
        isIncomeDisplay = false,
        paymentChannel = PaymentChannel.NONE,
        discount = Money.ZERO,
        payee = null,
        note = "午饭",
        source = "MANUAL",
        linkedTxId = null,
        reimburseStatus = ReimburseStatus.NONE,
        excludeFromBudget = false,
        excludeFromStats = false,
        postings = listOf(
            PostingItem("acc-cash", "现金", AccountType.ASSET, "wallet", -amount, null),
            PostingItem(catId, "餐饮", AccountType.EXPENSE, "fork_knife", amount, null),
        ),
    )

    @Test
    fun reimburseDeleteCascadeAndRecomputeOnDeleteAndRestore() = runBlocking {
        val dao = InMemoryFolioDao()
        dao.upsertAccounts(
            listOf(
                AccountEntity("acc-cash", SeedData.DEFAULT_LEDGER_ID, null, "现金", "ASSET", "CASH", updatedHlc = "1"),
                AccountEntity("acc-rec", SeedData.DEFAULT_LEDGER_ID, null, "待报销", "ASSET", "RECEIVABLE", updatedHlc = "1"),
            ),
        )
        // Advance 300, partial settle 120 + partial settle 180 => SETTLED
        dao.saveTransaction(
            TransactionEntity("adv-1", SeedData.DEFAULT_LEDGER_ID, "REIMBURSE_ADVANCE", 1L, 1L, reimburseStatus = "SETTLED", updatedHlc = "1"),
            listOf(
                PostingEntity("p1", "adv-1", "acc-cash", -Money.ofYuan(300).minor, baseAmountMinor = -Money.ofYuan(300).minor),
                PostingEntity("p2", "adv-1", "acc-rec", Money.ofYuan(300).minor, baseAmountMinor = Money.ofYuan(300).minor),
            ),
        )
        dao.saveTransaction(
            TransactionEntity("set-1", SeedData.DEFAULT_LEDGER_ID, "REIMBURSE_SETTLE", 2L, 2L, linkedTxId = "adv-1", reimburseStatus = "PARTIAL", updatedHlc = "2"),
            listOf(
                PostingEntity("p3", "set-1", "acc-rec", -Money.ofYuan(120).minor, baseAmountMinor = -Money.ofYuan(120).minor),
                PostingEntity("p4", "set-1", "acc-cash", Money.ofYuan(120).minor, baseAmountMinor = Money.ofYuan(120).minor),
            ),
        )
        dao.saveTransaction(
            TransactionEntity("set-2", SeedData.DEFAULT_LEDGER_ID, "REIMBURSE_SETTLE", 3L, 3L, linkedTxId = "adv-1", reimburseStatus = "SETTLED", updatedHlc = "3"),
            listOf(
                PostingEntity("p5", "set-2", "acc-rec", -Money.ofYuan(180).minor, baseAmountMinor = -Money.ofYuan(180).minor),
                PostingEntity("p6", "set-2", "acc-cash", Money.ofYuan(180).minor, baseAmountMinor = Money.ofYuan(180).minor),
            ),
        )

        // 1. Delete settle-2 -> advance recomputes to PARTIAL
        dao.softDeleteWithRefunds("set-2", 10L, "10")
        assertEquals("PARTIAL", dao.getTransactionEntityById("adv-1")!!.reimburseStatus)

        // 2. Delete settle-1 -> advance recomputes to PENDING
        dao.softDeleteWithRefunds("set-1", 11L, "11")
        assertEquals("PENDING", dao.getTransactionEntityById("adv-1")!!.reimburseStatus)

        // 3. Restore settle-1 -> advance recomputes to PARTIAL
        dao.restoreTransactionsBatch(listOf("set-1"), "12")
        assertEquals("PARTIAL", dao.getTransactionEntityById("adv-1")!!.reimburseStatus)

        // 4. Restore settle-2 -> advance recomputes to SETTLED
        dao.restoreTransactionsBatch(listOf("set-2"), "13")
        assertEquals("SETTLED", dao.getTransactionEntityById("adv-1")!!.reimburseStatus)

        // 5. Delete REIMBURSE_ADVANCE cascades to both REIMBURSE_SETTLEs without leaving orphans
        val deletedIds = dao.softDeleteWithRefunds("adv-1", 14L, "14")
        assertEquals(setOf("adv-1", "set-1", "set-2"), deletedIds.toSet())
        assertNotNull(dao.getTransactionEntityById("adv-1")!!.deletedAt)
        assertNotNull(dao.getTransactionEntityById("set-1")!!.deletedAt)
        assertNotNull(dao.getTransactionEntityById("set-2")!!.deletedAt)

        // 6. Undo delete restores all 3 and keeps SETTLED
        dao.restoreTransactionsBatch(deletedIds, "15")
        assertNull(dao.getTransactionEntityById("adv-1")!!.deletedAt)
        assertNull(dao.getTransactionEntityById("set-1")!!.deletedAt)
        assertNull(dao.getTransactionEntityById("set-2")!!.deletedAt)
        assertEquals("SETTLED", dao.getTransactionEntityById("adv-1")!!.reimburseStatus)
    }

    @Test
    fun validateLinkedRefundInDbEnforcesLedgerOwnershipAndCumulativeCap() = runBlocking {
        val dao = InMemoryFolioDao()
        dao.upsertAccounts(
            listOf(
                AccountEntity("acc-cash", SeedData.DEFAULT_LEDGER_ID, null, "现金", "ASSET", "CASH", updatedHlc = "1"),
                AccountEntity("cat-food", SeedData.DEFAULT_LEDGER_ID, null, "餐饮", "EXPENSE", "EXPENSE_CATEGORY", updatedHlc = "1"),
            ),
        )
        dao.saveTransaction(
            TransactionEntity("exp-1", SeedData.DEFAULT_LEDGER_ID, "EXPENSE", 1L, 1L, updatedHlc = "1"),
            listOf(
                PostingEntity("p1", "exp-1", "acc-cash", -Money.ofYuan(100).minor, baseAmountMinor = -Money.ofYuan(100).minor),
                PostingEntity("p2", "exp-1", "cat-food", Money.ofYuan(100).minor, baseAmountMinor = Money.ofYuan(100).minor),
            ),
        )

        // Cross-ledger refund fails
        try {
            val crossLedger = LedgerEngine.refund("ledger-other", 2L, "acc-cash", "cat-food", Money.ofYuan(20), linkedTxId = "exp-1")
            FolioRepositorySupport.validateLinkedRefundInDb(dao, crossLedger, HashMap())
            fail("Expected cross-ledger refund to be rejected")
        } catch (e: LedgerValidationException) {
            assertTrue(e.message!!.contains("不属于当前账本"))
        }

        // Cumulative batch refunds: 60 + 40 succeeds, then +10 exceeds remaining 0
        val batchTracker = HashMap<String, Long>()
        val r1 = LedgerEngine.refund(SeedData.DEFAULT_LEDGER_ID, 2L, "acc-cash", "cat-food", Money.ofYuan(60), linkedTxId = "exp-1")
        val r2 = LedgerEngine.refund(SeedData.DEFAULT_LEDGER_ID, 3L, "acc-cash", "cat-food", Money.ofYuan(40), linkedTxId = "exp-1")
        val r3 = LedgerEngine.refund(SeedData.DEFAULT_LEDGER_ID, 4L, "acc-cash", "cat-food", Money.ofYuan(10), linkedTxId = "exp-1")
        FolioRepositorySupport.validateLinkedRefundInDb(dao, r1, batchTracker)
        FolioRepositorySupport.validateLinkedRefundInDb(dao, r2, batchTracker)
        try {
            FolioRepositorySupport.validateLinkedRefundInDb(dao, r3, batchTracker)
            fail("Expected cumulative over-refund to be rejected")
        } catch (e: LedgerValidationException) {
            assertTrue(e.message!!.contains("全额退款"))
        }
    }

    @Test
    fun aiDraftValidationRejectsCumulativeOverRefundAndInvalidDraftsInsteadOfSilentDrop() {
        val accounts = seedAccounts()
        val orig = expenseItem("tx-exp-1", Money.ofYuan(100))
        val today = LocalDate.of(2026, 12, 15)

        // 1. Two refunds in the same batch: 60 + 50 > 100 => second must be rejected
        val batchOverRefund = listOf(
            AiDraftItem(action = AiActionType.REFUND, amount = Money.ofYuan(60), categoryId = "cat-food", accountId = "acc-cash", date = today, note = "退款1", linkedTxId = "tx-exp-1"),
            AiDraftItem(action = AiActionType.REFUND, amount = Money.ofYuan(50), categoryId = "cat-food", accountId = "acc-cash", date = today, note = "退款2", linkedTxId = "tx-exp-1"),
        )
        val overRes = AiQuickEntryRepository.prepareDraftTransactions(
            items = batchOverRefund,
            accounts = accounts,
            defaultAccountId = "acc-cash",
            today = today,
            existingTransactions = listOf(orig),
        )
        assertEquals(1, overRes.validItems.size)
        assertEquals(1, overRes.rejections.size)
        assertTrue(overRes.rejections.single().reason.contains("剩余可退额度"))

        // buildDraftTransactions throws instead of silently dropping
        try {
            AiQuickEntryRepository.buildDraftTransactions(
                items = batchOverRefund,
                accounts = accounts,
                defaultAccountId = "acc-cash",
                today = today,
                existingTransactions = listOf(orig),
            )
            fail("Expected buildDraftTransactions to reject invalid batch")
        } catch (e: LedgerValidationException) {
            assertTrue(e.message!!.contains("剩余可退额度"))
        }

        // 2. prepareAiDraftCommit rejects whole batch with explicit error when any item is invalid (e.g., amount = 0)
        val state = FolioUiState(
            accounts = accounts,
            allTransactions = listOf(orig),
        )
        val withZero = listOf(
            AiDraftItem(action = AiActionType.EXPENSE, amount = Money.ofYuan(25), categoryId = "cat-food", accountId = "acc-cash", date = today, note = "有效"),
            AiDraftItem(action = AiActionType.EXPENSE, amount = Money.ZERO, categoryId = "cat-food", accountId = "acc-cash", date = today, note = "无效0元"),
        )
        val planErr = prepareAiDraftCommit(withZero, state)
        assertTrue(planErr is AiDraftCommitPlan.Error)
        assertTrue((planErr as AiDraftCommitPlan.Error).message.contains("金额必须大于 0"))

        // 3. Valid cumulative refunds (60 + 40 = 100) succeed with exact persisted total
        val validBatch = listOf(
            AiDraftItem(action = AiActionType.REFUND, amount = Money.ofYuan(60), categoryId = "cat-food", accountId = "acc-cash", date = today, note = "退款1", linkedTxId = "tx-exp-1"),
            AiDraftItem(action = AiActionType.REFUND, amount = Money.ofYuan(40), categoryId = "cat-food", accountId = "acc-cash", date = today, note = "退款2", linkedTxId = "tx-exp-1"),
        )
        val planOk = prepareAiDraftCommit(validBatch, state)
        assertTrue(planOk is AiDraftCommitPlan.Ready)
        val ready = planOk as AiDraftCommitPlan.Ready
        assertEquals(2, ready.drafts.size)
        assertTrue(ready.summaryText.contains("¥100.00"))
    }

    @Test
    fun reconcileUiStateRecurringAmountsAndAutoPostNotice() {
        val feb = YearMonth.of(2026, 2)
        val editedRule = RecurringRuleSpec("rent", "房租", Money.ofYuan(2800), "cat-food", "acc-cash", 5, true, true, YearMonth.of(2026, 1))
        val extId = RecurringEngine.externalIdFor("rent", feb)
        val baseSummary = RecurringEngine.resolveMonthOccurrences(
            rules = listOf(editedRule),
            yearMonth = feb,
            today = LocalDate.of(2026, 2, 15),
            postedExternalIdToTxId = mapOf(extId to "tx-rent-feb"),
        )
        val actualTx = expenseItem("tx-rent-feb", Money.ofYuan(2500))
        val reconciledState = reconcileUiStateRecurringAmounts(
            FolioUiState(
                allTransactions = listOf(actualTx),
                recurringSummary = baseSummary,
            ),
        )
        assertEquals(Money.ofYuan(2500), reconciledState.recurringSummary.paidTotal)

        assertNull(formatAutoPostRecurringNotice(AutoPostRecurringResult(0)))
        assertEquals(
            "已自动入账 2 笔到期固定支出",
            formatAutoPostRecurringNotice(AutoPostRecurringResult(2, listOf("a", "b"))),
        )
        val partialFail = formatAutoPostRecurringNotice(
            AutoPostRecurringResult(
                postedCount = 1,
                postedTxIds = listOf("a"),
                failures = listOf(AutoPostRecurringFailure("ledger-2", "r1", "房租", "账户不存在")),
            ),
        )
        assertNotNull(partialFail)
        assertTrue(partialFail!!.contains("1 笔固定支出") && partialFail.contains("1 笔失败") && partialFail.contains("账户不存在"))
    }
}

package app.folio.core.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class BudgetRebalanceEngineTest {

    private data class StubAcc(
        override val id: String,
        override val name: String,
        override val type: AccountType,
        override val subType: AccountSubType = AccountSubType.EXPENSE_CATEGORY,
        override val balance: Money = Money.ZERO,
        override val includeInNetWorth: Boolean = false,
        override val iconKey: String = "fork_knife",
    ) : LedgerAccountView

    private data class StubPosting(
        override val accountId: String,
        override val accountType: AccountType,
        override val amount: Money,
    ) : LedgerPostingView

    private data class StubTx(
        override val id: String,
        override val localDate: LocalDate,
        override val postings: List<LedgerPostingView>,
    ) : LedgerTxView {
        override val kind: TransactionKind = TransactionKind.EXPENSE
        override val epochDay: Long = localDate.toEpochDay()
        override val excludeFromStats: Boolean = false
        override val paymentChannel: PaymentChannel = PaymentChannel.NONE
        override val discount: Money = Money.ZERO
    }

    private fun buildSnapshot(): BudgetMonthSnapshot {
        val ym = YearMonth.of(2026, 12)
        val today = LocalDate.of(2026, 12, 15)
        val accounts = mapOf(
            "cat-food" to StubAcc("cat-food", "餐饮", AccountType.EXPENSE),
            "cat-shop" to StubAcc("cat-shop", "购物", AccountType.EXPENSE, iconKey = "shopping_bag"),
            "cat-travel" to StubAcc("cat-travel", "出行", AccountType.EXPENSE, iconKey = "train"),
        )
        val rules = listOf(
            BudgetRuleSpec("b-total", null, "DEFAULT", Money.ofYuan(3000L)),
            BudgetRuleSpec("b-food", "cat-food", "DEFAULT", Money.ofYuan(800L)),
            BudgetRuleSpec("b-shop", "cat-shop", "DEFAULT", Money.ofYuan(1000L)),
            BudgetRuleSpec("b-travel", "cat-travel", "DEFAULT", Money.ofYuan(500L)),
        )
        val txs = listOf(
            StubTx("t1", today, listOf(StubPosting("cat-food", AccountType.EXPENSE, Money.ofYuan(950L)))),
            StubTx("t2", today, listOf(StubPosting("cat-shop", AccountType.EXPENSE, Money.ofYuan(200L)))),
            StubTx("t3", today, listOf(StubPosting("cat-travel", AccountType.EXPENSE, Money.ofYuan(100L)))),
        )
        return BudgetPaceEngine.computeMonthSnapshot(ym, rules, accounts, txs, Money.ZERO, today)
    }

    @Test
    fun buildPlanFindsSurplusCandidatesSortedDescendingAndExactDeficit() {
        val snapshot = buildSnapshot()
        val plan = BudgetRebalanceEngine.buildPlan(snapshot, "cat-food")
        assertNotNull(plan)
        plan!!
        assertEquals(Money.ofYuan(150L), plan.deficitAmount)
        assertEquals(2, plan.candidates.size)
        assertEquals("cat-shop", plan.candidates[0].accountId)
        assertEquals(Money.ofYuan(800L), plan.candidates[0].availableSurplus)
        assertEquals("cat-travel", plan.candidates[1].accountId)
        assertEquals(Money.ofYuan(400L), plan.candidates[1].availableSurplus)
        assertTrue(plan.canRebalance)
    }

    @Test
    fun computeAllocationPreservesTotalMonthlyBudget() {
        val snapshot = buildSnapshot()
        val alloc = BudgetRebalanceEngine.computeAllocation(
            snapshot = snapshot,
            fromCategoryId = "cat-shop",
            toCategoryId = "cat-food",
            transferAmount = Money.ofYuan(150L),
        )
        assertTrue(alloc.totalPreserved)
        assertEquals(Money.ofYuan(850L), alloc.fromNewBaseLimit)
        assertEquals(Money.ofYuan(950L), alloc.toNewBaseLimit)
        assertEquals(
            alloc.fromOldBaseLimit + alloc.toOldBaseLimit,
            alloc.fromNewBaseLimit + alloc.toNewBaseLimit,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun computeAllocationRejectsTransferExceedingAvailableSurplus() {
        val snapshot = buildSnapshot()
        BudgetRebalanceEngine.computeAllocation(
            snapshot = snapshot,
            fromCategoryId = "cat-travel",
            toCategoryId = "cat-food",
            transferAmount = Money.ofYuan(450L),
        )
    }
}

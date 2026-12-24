package app.folio.core.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class MoneyParseAndBudgetRolloverTest {

    @Test
    fun `Money parse handles 5+ decimal digits with HALF_UP rounding without AIOOBE`() {
        assertEquals(Money(12346L), Money.parse("1.23456"))
        assertEquals(Money(12345L), Money.parse("1.23454"))
        assertEquals(Money(12346L), Money.parse("1.23455"))
        assertEquals(Money(-12346L), Money.parse("-1.23455"))
        assertEquals(Money(12345L), Money.parse("1.2345499999"))
        assertEquals(Money(20000L), Money.parse("1.99995"))
        assertEquals(Money(1L), Money.parse("0.00005"))
        assertEquals(Money(0L), Money.parse("0.00004999"))
        assertEquals(Money(12345679L), Money.parse("¥1,234.56789"))
    }

    @Test
    fun `Money parse handles critical Long boundary and overflows via parseFallback`() {
        assertEquals(Money(Long.MAX_VALUE), Money.parse("922337203685477.5807"))
        assertEquals(Money(Long.MAX_VALUE), Money.parse("922337203685477.58074"))
        assertNull(Money.parse("922337203685477.58075"))
        assertNull(Money.parse("922337203685477.5808"))
        assertNull(Money.parse("922337203685478"))

        assertEquals(Money(Long.MIN_VALUE), Money.parse("-922337203685477.5808"))
        assertEquals(Money(Long.MIN_VALUE), Money.parse("-922337203685477.58084"))
        assertNull(Money.parse("-922337203685477.58085"))
        assertNull(Money.parse("-922337203685478"))

        assertEquals(Money(9_223_372_036_854_770_000L), Money.parse("922337203685476.99995"))
        assertNull(Money.parse("999999999999999999999"))
        assertNull(Money.parse("1.2.3"))
        assertNull(Money.parse(""))
        assertNull(Money.parse("abc"))
    }

    private fun account(id: String, name: String, type: AccountType = AccountType.EXPENSE) =
        LedgerAccountMeta(id, name, type, AccountSubType.EXPENSE_CATEGORY, "dots_three", Money.ZERO, false)

    private fun tx(
        id: String,
        date: LocalDate,
        kind: TransactionKind,
        postings: List<LedgerPostingRecord>,
    ) = LedgerTxRecord(
        id = id,
        localDate = date,
        kind = kind,
        paymentChannel = PaymentChannel.NONE,
        discount = Money.ZERO,
        excludeFromStats = false,
        postings = postings,
    )

    @Test
    fun `earliestTxYm ignores non-expense transactions so rollover does not conjure surplus`() {
        val accounts = mapOf("cat-food" to account("cat-food", "餐饮"))
        val rules = listOf(
            BudgetRuleSpec("b-total", null, "DEFAULT", Money.ofYuan(2000), rolloverEnabled = true),
            BudgetRuleSpec("b-food", "cat-food", "DEFAULT", Money.ofYuan(1000), rolloverEnabled = true),
        )
        val txs = listOf(
            tx(
                "inc-jan",
                LocalDate.of(2026, 1, 10),
                TransactionKind.INCOME,
                listOf(
                    LedgerPostingRecord("cat-sal", AccountType.INCOME, -Money.ofYuan(8000)),
                    LedgerPostingRecord("acc-1", AccountType.ASSET, Money.ofYuan(8000)),
                ),
            ),
            tx(
                "tr-feb",
                LocalDate.of(2026, 2, 10),
                TransactionKind.TRANSFER,
                listOf(
                    LedgerPostingRecord("acc-1", AccountType.ASSET, -Money.ofYuan(500)),
                    LedgerPostingRecord("acc-2", AccountType.ASSET, Money.ofYuan(500)),
                ),
            ),
            tx(
                "exp-dec",
                LocalDate.of(2026, 12, 5),
                TransactionKind.EXPENSE,
                listOf(
                    LedgerPostingRecord("acc-1", AccountType.ASSET, -Money.ofYuan(100)),
                    LedgerPostingRecord("cat-food", AccountType.EXPENSE, Money.ofYuan(100)),
                ),
            ),
        )
        val snap = BudgetPaceEngine.computeMonthSnapshot(
            yearMonth = YearMonth.of(2026, 12),
            rules = rules,
            accounts = accounts,
            txs = txs,
            today = LocalDate.of(2026, 12, 15),
        )
        assertEquals(Money.ZERO, snap.totalBudget!!.rolloverCarryIn)
        assertEquals(Money.ZERO, snap.categoryBudgets.single().rolloverCarryIn)
    }

    @Test
    fun `rollover does not look back before effectiveFromYm`() {
        val accounts = mapOf("cat-food" to account("cat-food", "餐饮"))
        val rules = listOf(
            BudgetRuleSpec(
                id = "b-food",
                accountId = "cat-food",
                yearMonth = "DEFAULT",
                limit = Money.ofYuan(1000),
                rolloverEnabled = true,
                effectiveFromYm = "2026-12",
            ),
        )
        val txs = listOf(
            tx(
                "exp-oct",
                LocalDate.of(2026, 10, 5),
                TransactionKind.EXPENSE,
                listOf(
                    LedgerPostingRecord("acc-1", AccountType.ASSET, -Money.ofYuan(200)),
                    LedgerPostingRecord("cat-food", AccountType.EXPENSE, Money.ofYuan(200)),
                ),
            ),
            tx(
                "exp-nov",
                LocalDate.of(2026, 11, 5),
                TransactionKind.EXPENSE,
                listOf(
                    LedgerPostingRecord("acc-1", AccountType.ASSET, -Money.ofYuan(300)),
                    LedgerPostingRecord("cat-food", AccountType.EXPENSE, Money.ofYuan(300)),
                ),
            ),
            tx(
                "exp-dec",
                LocalDate.of(2026, 12, 5),
                TransactionKind.EXPENSE,
                listOf(
                    LedgerPostingRecord("acc-1", AccountType.ASSET, -Money.ofYuan(750)),
                    LedgerPostingRecord("cat-food", AccountType.EXPENSE, Money.ofYuan(750)),
                ),
            ),
        )

        val decSnap = BudgetPaceEngine.computeMonthSnapshot(
            yearMonth = YearMonth.of(2026, 12),
            rules = rules,
            accounts = accounts,
            txs = txs,
            today = LocalDate.of(2026, 12, 15),
        )
        assertEquals(Money.ZERO, decSnap.categoryBudgets.single().rolloverCarryIn)
        assertEquals(Money.ofYuan(1000), decSnap.categoryBudgets.single().effectiveLimit)

        val janSnap = BudgetPaceEngine.computeMonthSnapshot(
            yearMonth = YearMonth.of(2027, 1),
            rules = rules,
            accounts = accounts,
            txs = txs,
            today = LocalDate.of(2027, 1, 10),
        )
        assertEquals(Money.ofYuan(250), janSnap.categoryBudgets.single().rolloverCarryIn)
        assertEquals(Money.ofYuan(1250), janSnap.categoryBudgets.single().effectiveLimit)
    }

    @Test
    fun `legacy null effectiveFromYm does not accumulate empty historical months`() {
        val accounts = mapOf(
            "cat-food" to account("cat-food", "餐饮"),
            "cat-trans" to account("cat-trans", "交通"),
        )
        val rules = listOf(
            BudgetRuleSpec("b-food", "cat-food", "DEFAULT", Money.ofYuan(1000), rolloverEnabled = true, effectiveFromYm = null),
        )
        val txs = listOf(
            tx(
                "exp-jun",
                LocalDate.of(2026, 6, 5),
                TransactionKind.EXPENSE,
                listOf(
                    LedgerPostingRecord("acc-1", AccountType.ASSET, -Money.ofYuan(400)),
                    LedgerPostingRecord("cat-food", AccountType.EXPENSE, Money.ofYuan(400)),
                ),
            ),
            tx(
                "exp-dec",
                LocalDate.of(2026, 12, 5),
                TransactionKind.EXPENSE,
                listOf(
                    LedgerPostingRecord("acc-1", AccountType.ASSET, -Money.ofYuan(200)),
                    LedgerPostingRecord("cat-food", AccountType.EXPENSE, Money.ofYuan(200)),
                ),
            ),
        )
        val decSnap = BudgetPaceEngine.computeMonthSnapshot(
            yearMonth = YearMonth.of(2026, 12),
            rules = rules,
            accounts = accounts,
            txs = txs,
            today = LocalDate.of(2026, 12, 15),
        )
        assertEquals(Money.ZERO, decSnap.categoryBudgets.single().rolloverCarryIn)
    }
}

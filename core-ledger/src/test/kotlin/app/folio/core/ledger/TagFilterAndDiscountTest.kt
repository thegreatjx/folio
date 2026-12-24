package app.folio.core.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class TagFilterAndDiscountTest {

    private data class StubPosting(
        override val accountId: String,
        override val accountType: AccountType,
        override val amount: Money,
    ) : LedgerPostingView

    private data class StubFilterTx(
        override val id: String,
        override val kind: TransactionKind,
        override val localDate: LocalDate,
        override val titleText: String,
        override val postings: List<LedgerPostingView>,
        override val tagIds: Set<String>,
        override val tagNames: List<String>,
    ) : FilterableTxView {
        override val epochDay: Long = localDate.toEpochDay()
        override val excludeFromStats: Boolean = false
        override val paymentChannel: PaymentChannel = PaymentChannel.NONE
        override val discount: Money = Money.ZERO
        override val subtitleText: String = ""
        override val noteText: String? = null
        override val payeeText: String? = null
        override val primaryCategoryNameText: String? = null
        override val primaryAccountNameText: String? = null
        override val postingAccountNames: List<String> = emptyList()
    }

    @Test
    fun tagFilterAndRunningTotalsAggregateMatchingTransactions() {
        val ym = YearMonth.of(2026, 12)
        val day = LocalDate.of(2026, 12, 20)
        val txs = listOf(
            StubFilterTx(
                "tx-1", TransactionKind.EXPENSE, day, "高铁票",
                listOf(StubPosting("cat-travel", AccountType.EXPENSE, Money.ofYuan(220L))),
                setOf("tag-trip"), listOf("出差"),
            ),
            StubFilterTx(
                "tx-2", TransactionKind.EXPENSE, day, "客户晚餐",
                listOf(StubPosting("cat-food", AccountType.EXPENSE, Money.ofYuan(180L))),
                setOf("tag-trip", "tag-dinner"), listOf("出差", "聚餐"),
            ),
            StubFilterTx(
                "tx-3", TransactionKind.INCOME, day, "差旅补贴",
                listOf(StubPosting("cat-bonus", AccountType.INCOME, -Money.ofYuan(100L))),
                setOf("tag-trip"), listOf("出差"),
            ),
            StubFilterTx(
                "tx-4", TransactionKind.EXPENSE, day, "日常奶茶",
                listOf(StubPosting("cat-food", AccountType.EXPENSE, Money.ofYuan(18L))),
                emptySet(), emptyList(),
            ),
        )

        val filter = LedgerFilterState(tagIds = setOf("tag-trip"))
        assertTrue(filter.isActive)
        val filtered = TransactionFilterEngine.filter(txs, filter, ym, day)
        assertEquals(listOf("tx-1", "tx-2", "tx-3"), filtered.map { it.id })

        val totals = TransactionFilterEngine.computeRunningTotals(filtered)
        assertEquals(3, totals.count)
        assertEquals(Money.ofYuan(400L), totals.expense)
        assertEquals(Money.ofYuan(100L), totals.income)
        assertEquals(Money.ofYuan(-300L), totals.net)

        val byTagName = TransactionFilterEngine.filter(txs, LedgerFilterState(query = "聚餐"), ym, day)
        assertEquals(listOf("tx-2"), byTagName.map { it.id })
    }

    @Test
    fun expenseWithDiscountPreservesDoubleEntryBalanceAndDiscountMetadata() {
        val draft = LedgerEngine.expense(
            ledgerId = "ledger-1",
            occurredAt = 1_700_000_000_000L,
            paymentAccountId = "acc-wechat",
            expenseCategoryId = "cat-food",
            amount = Money.parse("25.50")!!,
            discount = Money.parse("4.50")!!,
            paymentChannel = PaymentChannel.WECHAT,
            note = "满30减4.5",
        )
        val validated = LedgerEngine.validate(draft)
        assertEquals(Money.parse("4.50")!!, validated.discount)
        assertEquals(0L, validated.postings.sumOf { it.baseAmount.minor })
        assertEquals(Money.parse("25.50")!!, validated.postings.first { it.accountId == "cat-food" }.amount)
        assertEquals(-Money.parse("25.50")!!, validated.postings.first { it.accountId == "acc-wechat" }.amount)
    }
}

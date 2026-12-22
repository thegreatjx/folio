package app.folio.core.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AnalyticsEngineTest {

    @Test
    fun `largest remainder allocates percentages summing to exactly 100`() {
        val thirds = AnalyticsEngine.allocateExactPercentages(listOf(100L, 100L, 100L))
        assertEquals(100, thirds.sum())
        assertEquals(listOf(34, 33, 33), thirds)

        val skewed = AnalyticsEngine.allocateExactPercentages(listOf(333L, 333L, 333L, 1L, 1L, 1L))
        assertEquals(100, skewed.sum())
    }

    @Test
    fun `long tail groups excess categories into merged other summing to 100`() {
        val accounts = (1..9).associate { i ->
            "cat-$i" to LedgerAccountMeta(
                id = "cat-$i",
                name = "分类$i",
                type = AccountType.EXPENSE,
                subType = AccountSubType.EXPENSE_CATEGORY,
                iconKey = "dots_three",
                currentBalance = Money.ZERO,
                includeInNetWorth = false,
            )
        }
        val txs = (1..9).map { i ->
            LedgerTxRecord(
                id = "tx-$i",
                localDate = LocalDate.of(2026, 5, i),
                kind = TransactionKind.EXPENSE,
                paymentChannel = PaymentChannel.WECHAT,
                discount = Money.ZERO,
                excludeFromStats = false,
                postings = listOf(
                    LedgerPostingRecord("acc-1", AccountType.ASSET, -Money.ofYuan((10 - i) * 100L)),
                    LedgerPostingRecord("cat-$i", AccountType.EXPENSE, Money.ofYuan((10 - i) * 100L)),
                ),
            )
        }

        val report = AnalyticsEngine.computeReport(
            periodKind = AnalyticsPeriodKind.MONTH,
            range = DateRange(LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 31)),
            allTxs = txs,
            accounts = accounts,
            today = LocalDate.of(2026, 5, 20),
            maxDonutSlices = 6,
        )

        assertEquals(9, report.expenseSlicesFull.size)
        assertEquals(7, report.expenseSlicesGrouped.size)
        assertTrue(report.expenseSlicesGrouped.last().isMergedOther)
        assertEquals(3, report.expenseSlicesGrouped.last().mergedCategoryIds.size)
        assertEquals(100, report.expenseSlicesGrouped.sumOf { it.percentInt })
        assertEquals(100, report.expenseSlicesFull.sumOf { it.percentInt })
    }

    @Test
    fun `double entry reverse net worth accurately reconstructs historical balances`() {
        val cash = LedgerAccountMeta(
            id = "acc-cash",
            name = "储蓄卡",
            type = AccountType.ASSET,
            subType = AccountSubType.DEBIT_CARD,
            iconKey = "bank",
            currentBalance = Money.ofYuan(12_000),
            includeInNetWorth = true,
        )
        val credit = LedgerAccountMeta(
            id = "acc-cc",
            name = "信用卡",
            type = AccountType.LIABILITY,
            subType = AccountSubType.CREDIT_CARD,
            iconKey = "credit_card",
            currentBalance = -Money.ofYuan(2_000),
            includeInNetWorth = true,
        )
        // Current net worth on 2026-06-15 = 12000 - 2000 = 10000
        // Transactions in June (after May 31):
        //   +5000 salary to cash on 2026-06-05
        //   -1000 expense on credit on 2026-06-10
        // Therefore on 2026-05-31: cash = 7000, credit = -1000 -> net worth = 6000
        val txs = listOf(
            LedgerTxRecord(
                id = "tx-sal",
                localDate = LocalDate.of(2026, 6, 5),
                kind = TransactionKind.INCOME,
                paymentChannel = PaymentChannel.BANK_CARD,
                discount = Money.ZERO,
                excludeFromStats = false,
                postings = listOf(
                    LedgerPostingRecord("cat-sal", AccountType.INCOME, -Money.ofYuan(5_000)),
                    LedgerPostingRecord("acc-cash", AccountType.ASSET, Money.ofYuan(5_000)),
                ),
            ),
            LedgerTxRecord(
                id = "tx-exp",
                localDate = LocalDate.of(2026, 6, 10),
                kind = TransactionKind.EXPENSE,
                paymentChannel = PaymentChannel.ALIPAY,
                discount = Money.ZERO,
                excludeFromStats = false,
                postings = listOf(
                    LedgerPostingRecord("acc-cc", AccountType.LIABILITY, -Money.ofYuan(1_000)),
                    LedgerPostingRecord("cat-food", AccountType.EXPENSE, Money.ofYuan(1_000)),
                ),
            ),
        )

        val series = AnalyticsEngine.computeNetWorthSeries(
            accounts = listOf(cash, credit),
            allTxs = txs,
            monthsBack = 3,
            today = LocalDate.of(2026, 6, 15),
        )

        assertEquals(3, series.size)
        val mayPoint = series[1]
        val junePoint = series[2]
        assertEquals(Money.ofYuan(7_000), mayPoint.totalAssets)
        assertEquals(Money.ofYuan(1_000), mayPoint.totalLiabilities)
        assertEquals(Money.ofYuan(6_000), mayPoint.netWorth)

        assertEquals(Money.ofYuan(12_000), junePoint.totalAssets)
        assertEquals(Money.ofYuan(2_000), junePoint.totalLiabilities)
        assertEquals(Money.ofYuan(10_000), junePoint.netWorth)
    }

    @Test
    fun `heatmap P90 log scaling preserves gradation despite single outlier`() {
        val daily = mutableMapOf<LocalDate, Pair<Money, Money>>()
        for (d in 1..10) {
            daily[LocalDate.of(2026, 5, d)] = Money.ofYuan(d * 20L) to Money.ZERO
        }
        // Huge rent outlier on day 11
        daily[LocalDate.of(2026, 5, 11)] = Money.ofYuan(8_000) to Money.ZERO

        val levels = AnalyticsEngine.computeHeatmapLevels(daily)
        assertNotNull(levels[LocalDate.of(2026, 5, 10)])
        assertTrue("200 yuan day should still reach level 3 or 4 despite 8000 yuan outlier", (levels[LocalDate.of(2026, 5, 10)] ?: 0) >= 3)
        assertEquals(4, levels[LocalDate.of(2026, 5, 11)])
    }
}

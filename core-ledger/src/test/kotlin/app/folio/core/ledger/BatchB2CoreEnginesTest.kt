package app.folio.core.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class BatchB2CoreEnginesTest {

    private fun cat(id: String, name: String, parentId: String? = null) =
        LedgerAccountMeta(id, name, AccountType.EXPENSE, AccountSubType.EXPENSE_CATEGORY, "dots_three", Money.ZERO, false, parentId)

    private fun expTx(id: String, date: LocalDate, catId: String, amount: Money) =
        LedgerTxRecord(
            id = id,
            localDate = date,
            kind = TransactionKind.EXPENSE,
            paymentChannel = PaymentChannel.WECHAT,
            discount = Money.ZERO,
            excludeFromStats = false,
            postings = listOf(
                LedgerPostingRecord("acc-1", AccountType.ASSET, -amount),
                LedgerPostingRecord(catId, AccountType.EXPENSE, amount),
            ),
        )

    private fun refTx(id: String, date: LocalDate, catId: String, amount: Money) =
        LedgerTxRecord(
            id = id,
            localDate = date,
            kind = TransactionKind.REFUND,
            paymentChannel = PaymentChannel.WECHAT,
            discount = Money.ZERO,
            excludeFromStats = false,
            postings = listOf(
                LedgerPostingRecord("acc-1", AccountType.ASSET, amount),
                LedgerPostingRecord(catId, AccountType.EXPENSE, -amount),
            ),
        )

    @Test
    fun `analytics rolls negative-net subcategory into parent and keeps it in childCategoryIds for drilldown`() {
        val dec = YearMonth.of(2026, 12)
        val food = cat("cat-food", "餐饮")
        val coffee = cat("cat-food-coffee", "咖啡", parentId = "cat-food")
        val delivery = cat("cat-food-delivery", "外卖", parentId = "cat-food")
        val shop = cat("cat-shop", "购物")
        val accounts = mapOf(
            food.id to food,
            coffee.id to coffee,
            delivery.id to delivery,
            shop.id to shop,
        )
        // Dec: coffee +100, delivery -30 (refund of prior month), shop -50 (net negative root)
        val txs = listOf(
            expTx("t1", dec.atDay(12), coffee.id, Money.ofYuan(100)),
            refTx("t2", dec.atDay(10), delivery.id, Money.ofYuan(30)),
            refTx("t3", dec.atDay(8), shop.id, Money.ofYuan(50)),
        )
        val range = DateRange(dec.atDay(1), dec.atEndOfMonth())
        val direct = AnalyticsEngine.computeReport(AnalyticsPeriodKind.MONTH, range, txs, accounts, dec.atDay(15), isSortedDesc = true)
        val indexed = DailyLedgerIndex.build(accounts.values.toList(), txs, isSortedDesc = true)
            .computeReport(AnalyticsPeriodKind.MONTH, range, accounts, dec.atDay(15))

        for (report in listOf(direct, indexed)) {
            // Root slice for shop (-50) is still omitted; food slice reflects net 100 - 30 = 70
            assertEquals(1, report.expenseSlicesFull.size)
            val foodSlice = report.expenseSlicesFull.single()
            assertEquals("cat-food", foodSlice.categoryId)
            assertEquals(Money.ofYuan(70), foodSlice.amount)
            assertEquals(setOf("cat-food-coffee", "cat-food-delivery"), foodSlice.childCategoryIds.toSet())
        }
    }

    @Test
    fun `legacy null effectiveFromYm does not roll back across months with only other-category spending`() {
        val accounts = mapOf(
            "cat-food" to cat("cat-food", "餐饮"),
            "cat-trans" to cat("cat-trans", "交通"),
        )
        val rules = listOf(
            BudgetRuleSpec("b-food", "cat-food", "DEFAULT", Money.ofYuan(1000), rolloverEnabled = true, effectiveFromYm = null),
        )
        val txs = mutableListOf<LedgerTxRecord>()
        // Every month Jan..Nov has transport spending, while food only has Jan + Dec
        for (m in 1..11) {
            txs.add(expTx("tr-$m", LocalDate.of(2026, m, 10), "cat-trans", Money.ofYuan(100)))
        }
        txs.add(expTx("food-jan", LocalDate.of(2026, 1, 5), "cat-food", Money.ofYuan(200)))
        txs.add(expTx("food-dec", LocalDate.of(2026, 12, 5), "cat-food", Money.ofYuan(300)))

        val decSnap = BudgetPaceEngine.computeMonthSnapshot(
            yearMonth = YearMonth.of(2026, 12),
            rules = rules,
            accounts = accounts,
            txs = txs,
            today = LocalDate.of(2026, 12, 15),
        )
        assertEquals(Money.ZERO, decSnap.categoryBudgets.single().rolloverCarryIn)
        assertEquals(Money.ofYuan(1000), decSnap.categoryBudgets.single().effectiveLimit)
    }

    @Test
    fun `legacy null effectiveFromYm caps lookback even with continuous monthly spending while explicit effectiveFromYm honors full range`() {
        val accounts = mapOf("cat-food" to cat("cat-food", "餐饮"))
        val txs = (1..12).map { m ->
            expTx("food-$m", LocalDate.of(2026, m, 10), "cat-food", Money.ofYuan(800))
        }
        // Each month surplus = 1000 - 800 = +200.
        // Legacy null effectiveFromYm caps at 2 prior months (Oct + Nov = +400), NOT 11 months (+2200).
        val legacyRules = listOf(
            BudgetRuleSpec("b-total", null, "DEFAULT", Money.ofYuan(1000), rolloverEnabled = true, effectiveFromYm = null),
            BudgetRuleSpec("b-food", "cat-food", "DEFAULT", Money.ofYuan(1000), rolloverEnabled = true, effectiveFromYm = null),
        )
        val legacySnap = BudgetPaceEngine.computeMonthSnapshot(
            yearMonth = YearMonth.of(2026, 12),
            rules = legacyRules,
            accounts = accounts,
            txs = txs,
            today = LocalDate.of(2026, 12, 15),
        )
        assertEquals(Money.ofYuan(400), legacySnap.totalBudget!!.rolloverCarryIn)
        assertEquals(Money.ofYuan(400), legacySnap.categoryBudgets.single().rolloverCarryIn)

        // Explicit effectiveFromYm = 2026-08 rolls over Aug, Sep, Oct, Nov = 4 * 200 = +800.
        val explicitRules = listOf(
            BudgetRuleSpec("b-food", "cat-food", "DEFAULT", Money.ofYuan(1000), rolloverEnabled = true, effectiveFromYm = "2026-08"),
        )
        val explicitSnap = BudgetPaceEngine.computeMonthSnapshot(
            yearMonth = YearMonth.of(2026, 12),
            rules = explicitRules,
            accounts = accounts,
            txs = txs,
            today = LocalDate.of(2026, 12, 15),
        )
        assertEquals(Money.ofYuan(800), explicitSnap.categoryBudgets.single().rolloverCarryIn)
    }

    @Test
    fun `recurring paidTotal uses actual posted transaction amount after rule amount is edited`() {
        val feb = YearMonth.of(2026, 2)
        // Rule was posted at 2500, later edited to 2800
        val editedRent = RecurringRuleSpec("rent", "房租", Money.ofYuan(2800), "cat-house", "acc-cmb", 5, true, true, YearMonth.of(2026, 1))
        val pendingWifi = RecurringRuleSpec("wifi", "宽带", Money.ofYuan(120), "cat-net", "acc-cmb", 25, true, false, YearMonth.of(2026, 1))
        val extId = RecurringEngine.externalIdFor("rent", feb)

        val directSummary = RecurringEngine.resolveMonthOccurrences(
            rules = listOf(editedRent, pendingWifi),
            yearMonth = feb,
            today = LocalDate.of(2026, 2, 15),
            postedExternalIdToTxId = mapOf(extId to "tx-rent-feb"),
            postedExternalIdToAmount = mapOf(extId to Money.ofYuan(2500)),
        )
        assertEquals(Money.ofYuan(2500), directSummary.paidTotal)
        assertEquals(Money.ofYuan(2500), directSummary.paid.single().effectiveAmount)
        assertEquals(Money.ofYuan(120), directSummary.pendingTotal)
        assertEquals(Money.ofYuan(2620), directSummary.totalAmount)

        // Also verify reconcilePaidAmounts corrects a summary resolved without amounts
        val baseSummary = RecurringEngine.resolveMonthOccurrences(
            rules = listOf(editedRent, pendingWifi),
            yearMonth = feb,
            today = LocalDate.of(2026, 2, 15),
            postedExternalIdToTxId = mapOf(extId to "tx-rent-feb"),
        )
        assertEquals(Money.ofYuan(2800), baseSummary.paidTotal)
        val reconciled = RecurringEngine.reconcilePaidAmounts(baseSummary, mapOf("tx-rent-feb" to Money.ofYuan(2500)))
        assertEquals(Money.ofYuan(2500), reconciled.paidTotal)
        assertEquals(Money.ofYuan(2500), reconciled.paid.single().paidAmount)
        assertTrue(reconciled.paid.single().effectiveAmount == Money.ofYuan(2500))
    }
}

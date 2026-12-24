package app.folio.core.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class Phase2EnginesTest {

    private data class TestTx(
        override val id: String,
        override val localDate: LocalDate,
        override val kind: TransactionKind,
        override val linkedTxId: String? = null,
        override val reimburseStatus: ReimburseStatus = ReimburseStatus.NONE,
        override val paymentChannel: PaymentChannel = PaymentChannel.WECHAT,
        override val discount: Money = Money.ZERO,
        override val excludeFromStats: Boolean = false,
        override val excludeFromBudget: Boolean = false,
        override val titleText: String = "",
        override val subtitleText: String = "",
        override val noteText: String? = null,
        override val payeeText: String? = null,
        override val primaryCategoryNameText: String? = null,
        override val primaryAccountNameText: String? = null,
        override val postingAccountNames: List<String> = emptyList(),
        override val postings: List<LedgerPostingView>,
    ) : BudgetTxView, LinkedFlowTxView, FilterableTxView {
        override val epochDay: Long = localDate.toEpochDay()
    }

    private fun account(id: String, name: String, type: AccountType, icon: String = "dots_three") =
        LedgerAccountMeta(id, name, type, AccountSubType.EXPENSE_CATEGORY, icon, Money.ZERO, false)

    private fun expenseTx(
        id: String,
        date: LocalDate,
        catId: String,
        catName: String,
        accId: String,
        accName: String,
        amount: Money,
        note: String? = null,
        excludeBudget: Boolean = false,
    ) = TestTx(
        id = id,
        localDate = date,
        kind = TransactionKind.EXPENSE,
        excludeFromBudget = excludeBudget,
        titleText = catName,
        subtitleText = listOfNotNull(note, accName).joinToString(" · "),
        noteText = note,
        primaryCategoryNameText = catName,
        primaryAccountNameText = accName,
        postingAccountNames = listOf(accName, catName),
        postings = listOf(
            LedgerPostingRecord(accId, AccountType.ASSET, -amount),
            LedgerPostingRecord(catId, AccountType.EXPENSE, amount),
        ),
    )

    private fun refundTx(
        id: String,
        date: LocalDate,
        catId: String,
        catName: String,
        accId: String,
        accName: String,
        amount: Money,
        linkedTxId: String,
        note: String? = null,
    ) = TestTx(
        id = id,
        localDate = date,
        kind = TransactionKind.REFUND,
        linkedTxId = linkedTxId,
        titleText = "退款 · $catName",
        subtitleText = listOfNotNull("退回 $accName", note).joinToString(" · "),
        noteText = note,
        primaryCategoryNameText = catName,
        primaryAccountNameText = accName,
        postingAccountNames = listOf(accName, catName),
        postings = listOf(
            LedgerPostingRecord(accId, AccountType.ASSET, amount),
            LedgerPostingRecord(catId, AccountType.EXPENSE, -amount),
        ),
    )

    @Test
    fun `partial and multi refunds net out expense without inflating income`() {
        val dec = YearMonth.of(2026, 12)
        val food = account("cat-food", "餐饮", AccountType.EXPENSE, "fork_knife")
        val orig = expenseTx("tx-1", dec.atDay(3), "cat-food", "餐饮", "acc-cmb", "招行卡", Money.ofYuan(200), "聚餐")
        val ref1 = refundTx("tx-2", dec.atDay(5), "cat-food", "餐饮", "acc-cmb", "招行卡", Money.ofYuan(60), "tx-1", "少上菜退款")
        val ref2 = refundTx("tx-3", dec.atDay(6), "cat-food", "餐饮", "acc-cmb", "招行卡", Money.ofYuan(40), "tx-1", "优惠券补差")

        val txs = listOf(orig, ref1, ref2)
        val refundStates = ClosedLoopEngine.computeRefundStates(txs)
        val state = refundStates["tx-1"]!!
        assertEquals(Money.ofYuan(200), state.originalAmount)
        assertEquals(Money.ofYuan(100), state.refundedAmount)
        assertEquals(Money.ofYuan(100), state.netAmount)
        assertEquals(Money.ofYuan(100), state.remainingRefundable)
        assertTrue(state.isPartiallyRefunded)
        assertFalse(state.isFullyRefunded)

        val report = AnalyticsEngine.computeReport(
            AnalyticsPeriodKind.MONTH,
            DateRange(dec.atDay(1), dec.atEndOfMonth()),
            txs,
            mapOf("cat-food" to food),
            today = dec.atDay(15),
        )
        assertEquals(Money.ofYuan(100), report.expense)
        assertEquals(Money.ZERO, report.income)
        assertEquals(1, report.expenseSlicesFull.size)
        assertEquals(Money.ofYuan(100), report.expenseSlicesFull[0].amount)
        assertEquals(1, report.expenseSlicesFull[0].txCount)

        val totals = TransactionFilterEngine.computeRunningTotals(txs)
        assertEquals(3, totals.count)
        assertEquals(Money.ofYuan(100), totals.expense)
        assertEquals(Money.ZERO, totals.income)
    }

    @Test(expected = LedgerValidationException::class)
    fun `validateRefundAmount rejects over refund beyond remaining refundable`() {
        ClosedLoopEngine.validateRefundAmount(
            originalAmount = Money.ofYuan(100),
            alreadyRefunded = Money.ofYuan(70),
            requestedRefund = Money.ofYuan(35),
        )
    }

    @Test
    fun `internal transfer and repayment do not affect income or expense`() {
        val dec = YearMonth.of(2026, 12)
        val transfer = TestTx(
            id = "tr-1",
            localDate = dec.atDay(4),
            kind = TransactionKind.TRANSFER,
            titleText = "招行卡 → 微信零钱",
            postingAccountNames = listOf("招行卡", "微信零钱"),
            postings = listOf(
                LedgerPostingRecord("acc-cmb", AccountType.ASSET, -Money.ofYuan(1000)),
                LedgerPostingRecord("acc-wx", AccountType.ASSET, Money.ofYuan(1000)),
            ),
        )
        val repay = TestTx(
            id = "rp-1",
            localDate = dec.atDay(10),
            kind = TransactionKind.REPAYMENT,
            titleText = "还款 · 招行信用卡",
            postingAccountNames = listOf("招行卡", "招行信用卡"),
            postings = listOf(
                LedgerPostingRecord("acc-cmb", AccountType.ASSET, -Money.ofYuan(2500)),
                LedgerPostingRecord("acc-cc", AccountType.LIABILITY, Money.ofYuan(2500)),
            ),
        )
        val totals = TransactionFilterEngine.computeRunningTotals(listOf(transfer, repay))
        assertEquals(2, totals.count)
        assertEquals(Money.ZERO, totals.expense)
        assertEquals(Money.ZERO, totals.income)
        assertEquals(Money.ZERO, totals.net)
    }

    @Test
    fun `partial reimbursement tracks open balance until final settlement`() {
        val advance = LedgerEngine.reimburseAdvance(
            "ledger-default", 1_766_000_000_000L, "acc-cmb", "acc-reimburse", Money.ofYuan(300),
        )
        val (part1, status1) = ClosedLoopEngine.reimbursePartialSettle(
            "ledger-default", 1_766_100_000_000L, "acc-reimburse", "acc-cmb",
            Money.ofYuan(300), Money.ofYuan(120), advance.id, "第一笔报销",
        )
        assertEquals(ReimburseStatus.PARTIAL, status1)
        val (part2, status2) = ClosedLoopEngine.reimbursePartialSettle(
            "ledger-default", 1_766_200_000_000L, "acc-reimburse", "acc-cmb",
            Money.ofYuan(180), Money.ofYuan(180), advance.id, "尾款报销",
        )
        assertEquals(ReimburseStatus.SETTLED, status2)

        val views = listOf(advance, part1, part2).map { d ->
            TestTx(
                id = d.id,
                localDate = LocalDate.of(2026, 12, 10),
                kind = d.kind,
                linkedTxId = d.linkedTxId,
                reimburseStatus = if (d.id == advance.id) ReimburseStatus.PARTIAL else d.reimburseStatus,
                postings = d.postings.map {
                    val t = if (it.accountId.startsWith("cat-")) AccountType.EXPENSE else AccountType.ASSET
                    LedgerPostingRecord(it.accountId, t, it.amount)
                },
            )
        }
        val states = ClosedLoopEngine.computeReimburseStates(views)
        val advState = states[advance.id]!!
        assertEquals(Money.ofYuan(300), advState.advancedAmount)
        assertEquals(Money.ofYuan(300), advState.settledAmount)
        assertEquals(Money.ZERO, advState.remainingReceivable)
        assertEquals(ReimburseStatus.SETTLED, advState.status)
    }

    @Test
    fun `budget pace status and rollover carry surplus and deficit accurately`() {
        val oct = YearMonth.of(2026, 10)
        val nov = YearMonth.of(2026, 11)
        val dec = YearMonth.of(2026, 12)
        val accounts = mapOf(
            "cat-food" to account("cat-food", "餐饮", AccountType.EXPENSE),
            "cat-fun" to account("cat-fun", "娱乐", AccountType.EXPENSE),
        )
        val rules = listOf(
            BudgetRuleSpec("b-total", null, "DEFAULT", Money.ofYuan(3000), rolloverEnabled = false),
            BudgetRuleSpec("b-food", "cat-food", "DEFAULT", Money.ofYuan(1000), rolloverEnabled = true),
            BudgetRuleSpec("b-fun", "cat-fun", "DEFAULT", Money.ofYuan(500), rolloverEnabled = false),
        )
        // Oct: food spent 800 (+200 surplus -> Nov effective 1200)
        // Nov: food spent 1350 (-150 deficit -> Dec effective 850)
        // Dec (today Dec 15, timeProgress = 15/31 ≈ 0.4839):
        //   food spent 500 -> ratio 500/850 = 0.588 > 0.484 => FAST
        //   fun spent 100 (no rollover from prior months) -> ratio 100/500 = 0.20 <= 0.484 => ON_TRACK
        //   total spent 600 + pending recurring 1200 => disposable = 3000 - 600 - 1200 = 1200
        val txs = listOf(
            expenseTx("o1", oct.atDay(12), "cat-food", "餐饮", "acc", "卡", Money.ofYuan(800)),
            expenseTx("n1", nov.atDay(15), "cat-food", "餐饮", "acc", "卡", Money.ofYuan(1350)),
            expenseTx("n2", nov.atDay(20), "cat-fun", "娱乐", "acc", "卡", Money.ofYuan(600)),
            expenseTx("d1", dec.atDay(5), "cat-food", "餐饮", "acc", "卡", Money.ofYuan(600)),
            refundTx("d2", dec.atDay(7), "cat-food", "餐饮", "acc", "卡", Money.ofYuan(100), "d1"),
            expenseTx("d3", dec.atDay(8), "cat-fun", "娱乐", "acc", "卡", Money.ofYuan(100)),
        )
        val snap = BudgetPaceEngine.computeMonthSnapshot(
            yearMonth = dec,
            rules = rules,
            accounts = accounts,
            txs = txs,
            pendingRecurringTotal = Money.ofYuan(1200),
            today = dec.atDay(15),
        )
        assertEquals(15f / 31f, snap.timeProgress, 0.0001f)
        val foodLine = snap.categoryBudgets.first { it.accountId == "cat-food" }
        assertEquals(-Money.ofYuan(150), foodLine.rolloverCarryIn)
        assertEquals(Money.ofYuan(850), foodLine.effectiveLimit)
        assertEquals(Money.ofYuan(500), foodLine.spent)
        assertEquals(BudgetPaceStatus.FAST, foodLine.status)

        val funLine = snap.categoryBudgets.first { it.accountId == "cat-fun" }
        assertEquals(Money.ZERO, funLine.rolloverCarryIn)
        assertEquals(Money.ofYuan(500), funLine.effectiveLimit)
        assertEquals(BudgetPaceStatus.ON_TRACK, funLine.status)

        assertEquals(Money.ofYuan(1200), snap.disposableBalance)
    }

    @Test
    fun `rollover does not conjure phantom surplus before earliest activity month`() {
        val dec = YearMonth.of(2026, 12)
        val food = account("cat-food", "餐饮", AccountType.EXPENSE)
        val rules = listOf(BudgetRuleSpec("b-food", "cat-food", "DEFAULT", Money.ofYuan(1000), rolloverEnabled = true))
        val txs = listOf(expenseTx("d1", dec.atDay(2), "cat-food", "餐饮", "acc", "卡", Money.ofYuan(100)))
        val snap = BudgetPaceEngine.computeMonthSnapshot(dec, rules, mapOf("cat-food" to food), txs, today = dec.atDay(15))
        val foodLine = snap.categoryBudgets.single()
        assertEquals(Money.ZERO, foodLine.rolloverCarryIn)
        assertEquals(Money.ofYuan(1000), foodLine.effectiveLimit)
        assertEquals(Money.ofYuan(900), foodLine.remaining)
    }

    @Test
    fun `recurring bills clamp short months respect installment end and compute disposable balance`() {
        val feb = YearMonth.of(2026, 2)
        val rules = listOf(
            RecurringRuleSpec("rent", "房租", Money.ofYuan(2500), "cat-house", "acc-cmb", 31, true, true, YearMonth.of(2026, 1), null),
            RecurringRuleSpec("phone", "手机分期", Money.ofYuan(400), "cat-shop", "acc-cmb", 15, true, false, YearMonth.of(2025, 6), YearMonth.of(2026, 2)),
            RecurringRuleSpec("expired", "旧会员", Money.ofYuan(20), "cat-sub", "acc-cmb", 5, true, false, YearMonth.of(2025, 1), YearMonth.of(2026, 1)),
            RecurringRuleSpec("paused", "暂停订阅", Money.ofYuan(50), "cat-sub", "acc-cmb", 10, false, false, YearMonth.of(2025, 1), null),
        )
        val paidMap = mapOf(RecurringEngine.externalIdFor("phone", feb) to "tx-phone-feb")
        val summary = RecurringEngine.resolveMonthOccurrences(rules, feb, LocalDate.of(2026, 2, 20), paidMap)

        assertEquals(1, summary.paid.size)
        assertEquals("phone", summary.paid[0].rule.id)
        assertEquals(Money.ofYuan(400), summary.paidTotal)

        assertEquals(1, summary.pending.size)
        assertEquals("rent", summary.pending[0].rule.id)
        assertEquals(LocalDate.of(2026, 2, 28), summary.pending[0].dueDate)
        assertEquals(RecurringStatus.UPCOMING, summary.pending[0].status)
        assertEquals(Money.ofYuan(2500), summary.pendingTotal)

        val autoDue = RecurringEngine.findDueAutoPosts(rules, LocalDate.of(2026, 2, 28), paidMap.keys)
        assertEquals(1, autoDue.size)
        assertEquals("rent", autoDue[0].rule.id)

        val disposable = RecurringEngine.computeDisposableBalance(Money.ofYuan(5000), Money.ofYuan(1100), summary.pendingTotal)
        assertEquals(Money.ofYuan(1400), disposable)
        assertNull(RecurringEngine.computeDisposableBalance(null, Money.ofYuan(1100), summary.pendingTotal))
    }

    @Test
    fun `search and multi filter produce accurate running totals with refunds netted`() {
        val dec = YearMonth.of(2026, 12)
        val nov = YearMonth.of(2026, 11)
        val txs = listOf(
            expenseTx("e1", dec.atDay(5), "cat-food", "餐饮", "acc-cmb", "招商银行", Money.ofYuan(80), "瑞幸咖啡"),
            refundTx("r1", dec.atDay(6), "cat-food", "餐饮", "acc-cmb", "招商银行", Money.ofYuan(20), "e1", "瑞幸退差价"),
            expenseTx("e2", nov.atDay(20), "cat-food", "餐饮", "acc-wx", "微信零钱", Money.ofYuan(50), "公司食堂"),
            TestTx(
                id = "i1",
                localDate = dec.atDay(1),
                kind = TransactionKind.INCOME,
                titleText = "工资",
                primaryCategoryNameText = "工资",
                primaryAccountNameText = "招商银行",
                postingAccountNames = listOf("招商银行", "工资"),
                postings = listOf(
                    LedgerPostingRecord("cat-sal", AccountType.INCOME, -Money.ofYuan(8000)),
                    LedgerPostingRecord("acc-cmb", AccountType.ASSET, Money.ofYuan(8000)),
                ),
            ),
            TestTx(
                id = "t1",
                localDate = dec.atDay(2),
                kind = TransactionKind.TRANSFER,
                titleText = "招商银行 → 微信零钱",
                postingAccountNames = listOf("招商银行", "微信零钱"),
                postings = listOf(
                    LedgerPostingRecord("acc-cmb", AccountType.ASSET, -Money.ofYuan(500)),
                    LedgerPostingRecord("acc-wx", AccountType.ASSET, Money.ofYuan(500)),
                ),
            ),
        )

        val byKeyword = TransactionFilterEngine.filter(
            txs,
            LedgerFilterState(query = "瑞幸", timeFilter = TxTimeFilter.ALL_TIME),
            dec,
            today = dec.atDay(15),
        )
        val kwTotals = TransactionFilterEngine.computeRunningTotals(byKeyword)
        assertEquals(2, kwTotals.count)
        assertEquals(Money.ofYuan(60), kwTotals.expense)
        assertEquals(Money.ZERO, kwTotals.income)

        val byBankAllTime = TransactionFilterEngine.filter(
            txs,
            LedgerFilterState(query = "招商", timeFilter = TxTimeFilter.ALL_TIME),
            dec,
            today = dec.atDay(15),
        )
        val bankTotals = TransactionFilterEngine.computeRunningTotals(byBankAllTime)
        assertEquals(4, bankTotals.count)
        assertEquals(Money.ofYuan(60), bankTotals.expense)
        assertEquals(Money.ofYuan(8000), bankTotals.income)

        val allTimeFood = TransactionFilterEngine.filter(
            txs,
            LedgerFilterState(categoryIds = setOf("cat-food"), timeFilter = TxTimeFilter.ALL_TIME),
            dec,
            today = dec.atDay(15),
        )
        assertEquals(3, allTimeFood.size)
        assertEquals(Money.ofYuan(110), TransactionFilterEngine.computeRunningTotals(allTimeFood).expense)

        val onlyTransfers = TransactionFilterEngine.filter(
            txs,
            LedgerFilterState(flowFilter = TxFlowFilter.TRANSFER, timeFilter = TxTimeFilter.CURRENT_MONTH),
            dec,
            today = dec.atDay(15),
        )
        assertEquals(1, onlyTransfers.size)
        assertEquals(Money.ZERO, TransactionFilterEngine.computeRunningTotals(onlyTransfers).expense)
        assertEquals(Money.ZERO, TransactionFilterEngine.computeRunningTotals(onlyTransfers).income)
    }

    @Test
    fun `subcategory spending rolls up into parent in analytics budget and filter`() {
        val dec = YearMonth.of(2026, 12)
        val food = LedgerAccountMeta("cat-food", "餐饮", AccountType.EXPENSE, AccountSubType.EXPENSE_CATEGORY, "fork_knife", Money.ZERO, false)
        val coffee = LedgerAccountMeta("cat-food-coffee", "咖啡茶饮", AccountType.EXPENSE, AccountSubType.EXPENSE_CATEGORY, "coffee", Money.ZERO, false, parentId = "cat-food")
        val delivery = LedgerAccountMeta("cat-food-delivery", "外卖", AccountType.EXPENSE, AccountSubType.EXPENSE_CATEGORY, "moped", Money.ZERO, false, parentId = "cat-food")
        val accounts = mapOf(food.id to food, coffee.id to coffee, delivery.id to delivery)

        val txs = listOf(
            expenseTx("t1", dec.atDay(10), "cat-food-coffee", "咖啡茶饮", "acc", "卡", Money.ofYuan(30)),
            expenseTx("t2", dec.atDay(9), "cat-food-delivery", "外卖", "acc", "卡", Money.ofYuan(50)),
            expenseTx("t3", dec.atDay(8), "cat-food", "餐饮", "acc", "卡", Money.ofYuan(20)),
        )
        val range = DateRange(dec.atDay(1), dec.atEndOfMonth())
        val reportDirect = AnalyticsEngine.computeReport(AnalyticsPeriodKind.MONTH, range, txs, accounts, dec.atDay(15), isSortedDesc = true)
        val index = DailyLedgerIndex.build(accounts.values.toList(), txs, isSortedDesc = true)
        val reportIndex = index.computeReport(AnalyticsPeriodKind.MONTH, range, accounts, dec.atDay(15))

        for (report in listOf(reportDirect, reportIndex)) {
            assertEquals(1, report.expenseSlicesFull.size)
            val slice = report.expenseSlicesFull.first()
            assertEquals("cat-food", slice.categoryId)
            assertEquals(Money.ofYuan(100), slice.amount)
            assertEquals(3, slice.txCount)
            assertEquals(setOf("cat-food-coffee", "cat-food-delivery"), slice.childCategoryIds.toSet())
        }

        val snap = BudgetPaceEngine.computeMonthSnapshot(
            yearMonth = dec,
            rules = listOf(BudgetRuleSpec("b-food", "cat-food", "DEFAULT", Money.ofYuan(80))),
            accounts = accounts,
            txs = txs,
            today = dec.atDay(15),
        )
        val foodLine = snap.categoryBudgets.single()
        assertEquals(Money.ofYuan(100), foodLine.spent)
        assertEquals(BudgetPaceStatus.OVER, foodLine.status)
        assertEquals(listOf("cat-food-delivery", "cat-food-coffee"), foodLine.topSubcategorySpends.map { it.accountId })

        val filtered = TransactionFilterEngine.filter(
            txs,
            LedgerFilterState(categoryIds = setOf("cat-food"), timeFilter = TxTimeFilter.CURRENT_MONTH),
            dec,
            today = dec.atDay(15),
            categoryParentMap = mapOf("cat-food-coffee" to "cat-food", "cat-food-delivery" to "cat-food"),
        )
        assertEquals(3, filtered.size)
    }
}

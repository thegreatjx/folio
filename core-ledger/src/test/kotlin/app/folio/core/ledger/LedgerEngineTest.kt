package app.folio.core.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerEngineTest {

    private val ledgerId = "ledger-main"
    private val now = 1_766_400_000_000L

    @Test(expected = LedgerValidationException::class)
    fun rejectsUnbalancedPostings() {
        LedgerEngine.validate(
            DraftTransaction(
                ledgerId = ledgerId,
                kind = TransactionKind.EXPENSE,
                occurredAt = now,
                postings = listOf(
                    DraftPosting(accountId = "asset-cmb", amount = -Money.ofYuan(100)),
                    DraftPosting(accountId = "exp-food", amount = Money.ofYuan(99)),
                ),
            )
        )
    }

    @Test
    fun expenseWithDiscountAndPaymentChannelKeepsExactDoubleEntry() {
        val tx = LedgerEngine.expense(
            ledgerId = ledgerId,
            occurredAt = now,
            paymentAccountId = "liab-cmb-credit",
            expenseCategoryId = "exp-dining",
            amount = Money.parse("25.50")!!,
            discount = Money.parse("5.00")!!,
            paymentChannel = PaymentChannel.WECHAT,
            payee = "美团外卖",
        )
        assertEquals(0L, tx.postings.sumOf { it.baseAmount.minor })
        assertEquals(PaymentChannel.WECHAT, tx.paymentChannel)
        assertEquals(Money.ofCents(500), tx.discount)
        assertEquals("¥25.50", tx.postings[1].amount.format())
    }

    @Test
    fun wechatWithdrawalWithFeeSplitsAtomically() {
        val tx = LedgerEngine.transfer(
            ledgerId = ledgerId,
            occurredAt = now,
            fromAccountId = "asset-wechat",
            toAccountId = "asset-icbc",
            amount = Money.ofYuan(1000),
            fee = Money.ofYuan(1),
            feeExpenseAccountId = "exp-fee",
            feeDeductedFromTransfer = true,
        )
        assertEquals(3, tx.postings.size)
        assertEquals(-Money.ofYuan(1000), tx.postings[0].amount)
        assertEquals(Money.ofYuan(999), tx.postings[1].amount)
        assertEquals(Money.ofYuan(1), tx.postings[2].amount)
        assertEquals(0L, tx.postings.sumOf { it.baseAmount.minor })
    }

    @Test
    fun partialRefundCreatesNegativeExpensePosting() {
        val original = LedgerEngine.expense(
            ledgerId = ledgerId,
            occurredAt = now,
            paymentAccountId = "liab-huabei",
            expenseCategoryId = "exp-clothes",
            amount = Money.ofYuan(200),
        )
        val refund = LedgerEngine.refund(
            ledgerId = ledgerId,
            occurredAt = now + 1000,
            refundToAccountId = "liab-huabei",
            originalExpenseCategoryId = "exp-clothes",
            amount = Money.ofYuan(80),
            linkedTxId = original.id,
        )
        val allPostings = original.postings + refund.postings
        val netClothesExpense = allPostings.filter { it.accountId == "exp-clothes" }.sumOf { it.amount.minor }
        val netHuabeiDelta = allPostings.filter { it.accountId == "liab-huabei" }.sumOf { it.amount.minor }
        assertEquals(Money.ofYuan(120).minor, netClothesExpense)
        assertEquals(-Money.ofYuan(120).minor, netHuabeiDelta)
    }

    @Test
    fun reimbursementAdvanceAndPartialSettlementRoutesShortfallToExpense() {
        val advance = LedgerEngine.reimburseAdvance(
            ledgerId = ledgerId,
            occurredAt = now,
            payAccountId = "asset-cmb",
            receivableAccountId = "asset-reimburse",
            amount = Money.ofYuan(120),
        )
        val settle = LedgerEngine.reimburseSettle(
            ledgerId = ledgerId,
            occurredAt = now + 86_400_000,
            receivableAccountId = "asset-reimburse",
            targetAssetId = "asset-icbc",
            advancedAmount = Money.ofYuan(120),
            settledAmount = Money.ofYuan(100),
            shortfallExpenseCategoryId = "exp-transport",
            linkedTxId = advance.id,
        )
        val all = advance.postings + settle.postings
        assertEquals(0L, all.filter { it.accountId == "asset-reimburse" }.sumOf { it.amount.minor })
        assertEquals(Money.ofYuan(100).minor, all.filter { it.accountId == "asset-icbc" }.sumOf { it.amount.minor })
        assertEquals(Money.ofYuan(20).minor, all.filter { it.accountId == "exp-transport" }.sumOf { it.amount.minor })
    }

    @Test
    fun aaSplitTracksMyExpenseAndReceivablesSeparately() {
        val tx = LedgerEngine.aaSplit(
            ledgerId = ledgerId,
            occurredAt = now,
            payAccountId = "asset-cmb",
            expenseCategoryId = "exp-dining",
            totalAmount = Money.ofYuan(300),
            myShare = Money.ofYuan(100),
            receivableShares = listOf(
                "asset-rec-a" to Money.ofYuan(100),
                "asset-rec-b" to Money.ofYuan(100),
            ),
        )
        assertEquals(0L, tx.postings.sumOf { it.baseAmount.minor })
        assertEquals(4, tx.postings.size)
    }

    @Test
    fun balanceAdjustmentComputesExactDeltaWithoutPollutingIncomeExpense() {
        val adj = LedgerEngine.balanceAdjustment(
            ledgerId = ledgerId,
            occurredAt = now,
            accountId = "asset-wechat",
            equityAccountId = "equity-adjust",
            currentBalance = Money.parse("130.00")!!,
            actualBalance = Money.parse("128.50")!!,
        )
        assertNotNull(adj)
        assertEquals(-Money.parse("1.50")!!, adj!!.postings[0].amount)
        assertEquals(Money.parse("1.50")!!, adj.postings[1].amount)
        assertTrue(adj.excludeFromStats && adj.excludeFromBudget)

        val noOp = LedgerEngine.balanceAdjustment(
            ledgerId = ledgerId,
            occurredAt = now,
            accountId = "asset-wechat",
            equityAccountId = "equity-adjust",
            currentBalance = Money.ofYuan(100),
            actualBalance = Money.ofYuan(100),
        )
        assertNull(noOp)
    }

    @Test
    fun calculatorEvaluatorHandlesOperatorPrecedenceAndChineseSymbols() {
        assertEquals(Money.parse("60.00"), CalculatorEvaluator.evaluate("35+12.5×2"))
        assertEquals(Money.parse("34.00"), CalculatorEvaluator.evaluate("68÷2"))
        assertEquals(Money.parse("42.50"), CalculatorEvaluator.evaluate("50-7.5+"))
        assertNull(CalculatorEvaluator.evaluate("10÷0"))
    }
}

package app.folio.core.ledger

object LedgerEngine {

    fun validate(draft: DraftTransaction): DraftTransaction {
        if (draft.postings.size < 2) {
            throw LedgerValidationException("复式分录至少需要 2 条记录")
        }
        if (draft.postings.any { it.amount.isZero || it.baseAmount.isZero }) {
            throw LedgerValidationException("分录金额不能为 0")
        }
        val balance = draft.postings.fold(0L) { acc, p -> Math.addExact(acc, p.baseAmount.minor) }
        if (balance != 0L) {
            throw LedgerValidationException("复式分录未借贷平衡，差额 minor=$balance")
        }
        if (draft.discount.isNegative) {
            throw LedgerValidationException("优惠金额不能为负数")
        }
        return draft
    }

    fun expense(
        ledgerId: String,
        occurredAt: Long,
        paymentAccountId: String,
        expenseCategoryId: String,
        amount: Money,
        discount: Money = Money.ZERO,
        paymentChannel: PaymentChannel = PaymentChannel.NONE,
        payee: String? = null,
        note: String? = null,
        postedAt: Long = occurredAt,
        excludeFromBudget: Boolean = false,
        excludeFromStats: Boolean = false,
        id: String = UuidV7.next(occurredAt),
    ): DraftTransaction {
        requirePositive(amount, "消费金额必须大于 0")
        return validate(
            DraftTransaction(
                id = id,
                ledgerId = ledgerId,
                kind = TransactionKind.EXPENSE,
                occurredAt = occurredAt,
                postedAt = postedAt,
                payee = payee?.trim()?.ifEmpty { null },
                note = note?.trim()?.ifEmpty { null },
                paymentChannel = paymentChannel,
                discount = discount,
                excludeFromBudget = excludeFromBudget,
                excludeFromStats = excludeFromStats,
                postings = listOf(
                    DraftPosting(accountId = paymentAccountId, amount = -amount),
                    DraftPosting(accountId = expenseCategoryId, amount = amount),
                ),
            )
        )
    }

    fun income(
        ledgerId: String,
        occurredAt: Long,
        targetAccountId: String,
        incomeCategoryId: String,
        amount: Money,
        paymentChannel: PaymentChannel = PaymentChannel.NONE,
        payee: String? = null,
        note: String? = null,
        id: String = UuidV7.next(occurredAt),
    ): DraftTransaction {
        requirePositive(amount, "收入金额必须大于 0")
        return validate(
            DraftTransaction(
                id = id,
                ledgerId = ledgerId,
                kind = TransactionKind.INCOME,
                occurredAt = occurredAt,
                payee = payee?.trim()?.ifEmpty { null },
                note = note?.trim()?.ifEmpty { null },
                paymentChannel = paymentChannel,
                postings = listOf(
                    DraftPosting(accountId = incomeCategoryId, amount = -amount),
                    DraftPosting(accountId = targetAccountId, amount = amount),
                ),
            )
        )
    }

    fun transfer(
        ledgerId: String,
        occurredAt: Long,
        fromAccountId: String,
        toAccountId: String,
        amount: Money,
        fee: Money = Money.ZERO,
        feeExpenseAccountId: String? = null,
        feeDeductedFromTransfer: Boolean = true,
        kind: TransactionKind = TransactionKind.TRANSFER,
        note: String? = null,
        id: String = UuidV7.next(occurredAt),
    ): DraftTransaction {
        requirePositive(amount, "转账金额必须大于 0")
        if (fromAccountId == toAccountId) {
            throw LedgerValidationException("转出账户与转入账户不能相同")
        }
        if (fee.isNegative) {
            throw LedgerValidationException("手续费不能为负数")
        }
        val postings = mutableListOf<DraftPosting>()
        if (fee.isZero) {
            postings += DraftPosting(accountId = fromAccountId, amount = -amount)
            postings += DraftPosting(accountId = toAccountId, amount = amount)
        } else {
            val feeAcc = feeExpenseAccountId
                ?: throw LedgerValidationException("存在手续费时必须指定手续费支出科目")
            if (feeDeductedFromTransfer) {
                val netReceived = amount - fee
                if (!netReceived.isPositive) {
                    throw LedgerValidationException("手续费必须小于转账金额")
                }
                postings += DraftPosting(accountId = fromAccountId, amount = -amount)
                postings += DraftPosting(accountId = toAccountId, amount = netReceived)
                postings += DraftPosting(accountId = feeAcc, amount = fee, memo = "转账手续费")
            } else {
                val totalOut = amount + fee
                postings += DraftPosting(accountId = fromAccountId, amount = -totalOut)
                postings += DraftPosting(accountId = toAccountId, amount = amount)
                postings += DraftPosting(accountId = feeAcc, amount = fee, memo = "转账手续费")
            }
        }
        return validate(
            DraftTransaction(
                id = id,
                ledgerId = ledgerId,
                kind = kind,
                occurredAt = occurredAt,
                note = note?.trim()?.ifEmpty { null },
                postings = postings,
            )
        )
    }

    fun creditRepayment(
        ledgerId: String,
        occurredAt: Long,
        fromAssetId: String,
        toLiabilityId: String,
        amount: Money,
        fee: Money = Money.ZERO,
        feeExpenseAccountId: String? = null,
        note: String? = null,
        id: String = UuidV7.next(occurredAt),
    ): DraftTransaction = transfer(
        ledgerId = ledgerId,
        occurredAt = occurredAt,
        fromAccountId = fromAssetId,
        toAccountId = toLiabilityId,
        amount = amount,
        fee = fee,
        feeExpenseAccountId = feeExpenseAccountId,
        feeDeductedFromTransfer = false,
        kind = TransactionKind.REPAYMENT,
        note = note,
        id = id,
    )

    fun refund(
        ledgerId: String,
        occurredAt: Long,
        refundToAccountId: String,
        originalExpenseCategoryId: String,
        amount: Money,
        linkedTxId: String? = null,
        note: String? = null,
        id: String = UuidV7.next(occurredAt),
    ): DraftTransaction {
        requirePositive(amount, "退款金额必须大于 0")
        return validate(
            DraftTransaction(
                id = id,
                ledgerId = ledgerId,
                kind = TransactionKind.REFUND,
                occurredAt = occurredAt,
                note = note?.trim()?.ifEmpty { null },
                linkedTxId = linkedTxId,
                postings = listOf(
                    DraftPosting(accountId = refundToAccountId, amount = amount),
                    DraftPosting(accountId = originalExpenseCategoryId, amount = -amount, memo = "消费退款回冲"),
                ),
            )
        )
    }

    fun reimburseAdvance(
        ledgerId: String,
        occurredAt: Long,
        payAccountId: String,
        receivableAccountId: String,
        amount: Money,
        paymentChannel: PaymentChannel = PaymentChannel.NONE,
        payee: String? = null,
        note: String? = null,
        id: String = UuidV7.next(occurredAt),
    ): DraftTransaction {
        requirePositive(amount, "垫付金额必须大于 0")
        return validate(
            DraftTransaction(
                id = id,
                ledgerId = ledgerId,
                kind = TransactionKind.REIMBURSE_ADVANCE,
                occurredAt = occurredAt,
                payee = payee?.trim()?.ifEmpty { null },
                note = note?.trim()?.ifEmpty { null },
                paymentChannel = paymentChannel,
                reimburseStatus = ReimburseStatus.PENDING,
                postings = listOf(
                    DraftPosting(accountId = payAccountId, amount = -amount),
                    DraftPosting(accountId = receivableAccountId, amount = amount, memo = "待报销垫付"),
                ),
            )
        )
    }

    fun reimburseSettle(
        ledgerId: String,
        occurredAt: Long,
        receivableAccountId: String,
        targetAssetId: String,
        advancedAmount: Money,
        settledAmount: Money,
        shortfallExpenseCategoryId: String? = null,
        linkedTxId: String? = null,
        note: String? = null,
        id: String = UuidV7.next(occurredAt),
    ): DraftTransaction {
        requirePositive(advancedAmount, "原垫付金额必须大于 0")
        requirePositive(settledAmount, "实报销金额必须大于 0")
        val postings = mutableListOf(
            DraftPosting(accountId = receivableAccountId, amount = -advancedAmount, memo = "报销核销"),
            DraftPosting(accountId = targetAssetId, amount = settledAmount),
        )
        val diff = advancedAmount - settledAmount
        if (diff.isPositive) {
            val expAcc = shortfallExpenseCategoryId
                ?: throw LedgerValidationException("报销差额需指定个人承担的支出科目")
            postings += DraftPosting(accountId = expAcc, amount = diff, memo = "未报销差额转个人支出")
        } else if (diff.isNegative) {
            throw LedgerValidationException("报销金额不能大于原垫付金额")
        }
        return validate(
            DraftTransaction(
                id = id,
                ledgerId = ledgerId,
                kind = TransactionKind.REIMBURSE_SETTLE,
                occurredAt = occurredAt,
                note = note?.trim()?.ifEmpty { null },
                linkedTxId = linkedTxId,
                reimburseStatus = ReimburseStatus.SETTLED,
                postings = postings,
            )
        )
    }

    fun debtLend(
        ledgerId: String,
        occurredAt: Long,
        fromAssetId: String,
        receivableAccountId: String,
        amount: Money,
        payee: String? = null,
        note: String? = null,
        id: String = UuidV7.next(occurredAt),
    ): DraftTransaction {
        requirePositive(amount, "借出金额必须大于 0")
        return validate(
            DraftTransaction(
                id = id,
                ledgerId = ledgerId,
                kind = TransactionKind.DEBT_LEND,
                occurredAt = occurredAt,
                payee = payee?.trim()?.ifEmpty { null },
                note = note?.trim()?.ifEmpty { null },
                postings = listOf(
                    DraftPosting(accountId = fromAssetId, amount = -amount),
                    DraftPosting(accountId = receivableAccountId, amount = amount),
                ),
            )
        )
    }

    fun debtBorrow(
        ledgerId: String,
        occurredAt: Long,
        toAssetId: String,
        payableAccountId: String,
        amount: Money,
        payee: String? = null,
        note: String? = null,
        id: String = UuidV7.next(occurredAt),
    ): DraftTransaction {
        requirePositive(amount, "借入金额必须大于 0")
        return validate(
            DraftTransaction(
                id = id,
                ledgerId = ledgerId,
                kind = TransactionKind.DEBT_BORROW,
                occurredAt = occurredAt,
                payee = payee?.trim()?.ifEmpty { null },
                note = note?.trim()?.ifEmpty { null },
                postings = listOf(
                    DraftPosting(accountId = payableAccountId, amount = -amount),
                    DraftPosting(accountId = toAssetId, amount = amount),
                ),
            )
        )
    }

    fun debtCollect(
        ledgerId: String,
        occurredAt: Long,
        receivableAccountId: String,
        toAssetId: String,
        amount: Money,
        linkedTxId: String? = null,
        payee: String? = null,
        note: String? = null,
        id: String = UuidV7.next(occurredAt),
    ): DraftTransaction {
        requirePositive(amount, "收回金额必须大于 0")
        return validate(
            DraftTransaction(
                id = id,
                ledgerId = ledgerId,
                kind = TransactionKind.DEBT_SETTLE,
                occurredAt = occurredAt,
                payee = payee?.trim()?.ifEmpty { null },
                note = note?.trim()?.ifEmpty { null },
                linkedTxId = linkedTxId,
                postings = listOf(
                    DraftPosting(accountId = receivableAccountId, amount = -amount),
                    DraftPosting(accountId = toAssetId, amount = amount),
                ),
            )
        )
    }

    fun aaSplit(
        ledgerId: String,
        occurredAt: Long,
        payAccountId: String,
        expenseCategoryId: String,
        totalAmount: Money,
        myShare: Money,
        receivableShares: List<Pair<String, Money>>,
        paymentChannel: PaymentChannel = PaymentChannel.NONE,
        payee: String? = null,
        note: String? = null,
        id: String = UuidV7.next(occurredAt),
    ): DraftTransaction {
        requirePositive(totalAmount, "总付款金额必须大于 0")
        if (receivableShares.isEmpty()) {
            throw LedgerValidationException("AA 分摊至少需要 1 份他人应收")
        }
        val postings = mutableListOf(
            DraftPosting(accountId = payAccountId, amount = -totalAmount)
        )
        if (myShare.isPositive) {
            postings += DraftPosting(accountId = expenseCategoryId, amount = myShare, memo = "个人分摊")
        }
        receivableShares.forEach { (accId, share) ->
            requirePositive(share, "他人分摊金额必须大于 0")
            postings += DraftPosting(accountId = accId, amount = share, memo = "AA 应收")
        }
        return validate(
            DraftTransaction(
                id = id,
                ledgerId = ledgerId,
                kind = TransactionKind.AA_SPLIT,
                occurredAt = occurredAt,
                payee = payee?.trim()?.ifEmpty { null },
                note = note?.trim()?.ifEmpty { null },
                paymentChannel = paymentChannel,
                postings = postings,
            )
        )
    }

    fun balanceAdjustment(
        ledgerId: String,
        occurredAt: Long,
        accountId: String,
        equityAccountId: String,
        currentBalance: Money,
        actualBalance: Money,
        note: String? = "余额对账校准",
        id: String = UuidV7.next(occurredAt),
    ): DraftTransaction? {
        val delta = actualBalance - currentBalance
        if (delta.isZero) return null
        return validate(
            DraftTransaction(
                id = id,
                ledgerId = ledgerId,
                kind = TransactionKind.ADJUST,
                occurredAt = occurredAt,
                note = note?.trim()?.ifEmpty { null },
                excludeFromBudget = true,
                excludeFromStats = true,
                postings = listOf(
                    DraftPosting(accountId = accountId, amount = delta),
                    DraftPosting(accountId = equityAccountId, amount = -delta),
                ),
            )
        )
    }

    private fun requirePositive(amount: Money, message: String) {
        if (!amount.isPositive) throw LedgerValidationException(message)
    }
}

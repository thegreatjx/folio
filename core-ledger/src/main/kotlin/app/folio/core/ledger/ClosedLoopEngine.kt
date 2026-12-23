package app.folio.core.ledger

interface LinkedFlowTxView {
    val id: String
    val kind: TransactionKind
    val linkedTxId: String?
    val reimburseStatus: ReimburseStatus
    val postings: List<LedgerPostingView>
}

data class LinkedRefundState(
    val originalTxId: String,
    val originalAmount: Money,
    val refundedAmount: Money,
    val netAmount: Money,
    val remainingRefundable: Money,
    val refundCount: Int,
) {
    val isPartiallyRefunded: Boolean get() = refundedAmount.isPositive && remainingRefundable.isPositive
    val isFullyRefunded: Boolean get() = refundedAmount.isPositive && remainingRefundable.isZero
}

data class LinkedReimburseState(
    val originalTxId: String,
    val receivableAccountId: String,
    val advancedAmount: Money,
    val settledAmount: Money,
    val remainingReceivable: Money,
    val status: ReimburseStatus,
)

object ClosedLoopEngine {

    fun computeRefundStates(txs: List<LinkedFlowTxView>): Map<String, LinkedRefundState> {
        val refundedByOrig = HashMap<String, Long>()
        val countByOrig = HashMap<String, Int>()
        for (i in txs.indices) {
            val tx = txs[i]
            if (tx.kind != TransactionKind.REFUND) continue
            val origId = tx.linkedTxId ?: continue
            var refMinor = 0L
            val postings = tx.postings
            for (j in postings.indices) {
                val p = postings[j]
                if (p.accountType == AccountType.EXPENSE && p.amount.isNegative) {
                    refMinor += -p.amount.minor
                }
            }
            if (refMinor > 0L) {
                refundedByOrig[origId] = (refundedByOrig[origId] ?: 0L) + refMinor
                countByOrig[origId] = (countByOrig[origId] ?: 0) + 1
            }
        }
        if (refundedByOrig.isEmpty()) return emptyMap()
        val result = HashMap<String, LinkedRefundState>(refundedByOrig.size * 2)
        for (i in txs.indices) {
            val tx = txs[i]
            if (tx.kind != TransactionKind.EXPENSE) continue
            val refMinor = refundedByOrig[tx.id] ?: continue
            val origMinor = expensePostingMinor(tx)
            if (origMinor <= 0L) continue
            val clampedRef = refMinor.coerceAtMost(origMinor)
            val remain = (origMinor - clampedRef).coerceAtLeast(0L)
            result[tx.id] = LinkedRefundState(
                originalTxId = tx.id,
                originalAmount = Money(origMinor),
                refundedAmount = Money(clampedRef),
                netAmount = Money(remain),
                remainingRefundable = Money(remain),
                refundCount = countByOrig[tx.id] ?: 1,
            )
        }
        return result
    }

    fun computeReimburseStates(txs: List<LinkedFlowTxView>): Map<String, LinkedReimburseState> {
        val settledByOrig = HashMap<String, Long>()
        val settleTxSeen = HashSet<String>()
        for (i in txs.indices) {
            val tx = txs[i]
            if (tx.kind != TransactionKind.REIMBURSE_SETTLE) continue
            val origId = tx.linkedTxId ?: continue
            var cleared = 0L
            val postings = tx.postings
            for (j in postings.indices) {
                val p = postings[j]
                if (p.accountType == AccountType.ASSET && p.amount.isNegative) {
                    cleared += -p.amount.minor
                }
            }
            if (cleared > 0L) {
                settledByOrig[origId] = (settledByOrig[origId] ?: 0L) + cleared
                settleTxSeen.add(origId)
            }
        }
        val result = HashMap<String, LinkedReimburseState>()
        for (i in txs.indices) {
            val tx = txs[i]
            if (tx.kind != TransactionKind.REIMBURSE_ADVANCE) continue
            val recPosting = tx.postings.firstOrNull { it.accountType == AccountType.ASSET && it.amount.isPositive } ?: continue
            val advMinor = recPosting.amount.minor
            val settledMinor = (settledByOrig[tx.id] ?: 0L).coerceAtMost(advMinor)
            val remain = (advMinor - settledMinor).coerceAtLeast(0L)
            val status = when {
                tx.reimburseStatus == ReimburseStatus.SETTLED || (remain == 0L && tx.id in settleTxSeen) -> ReimburseStatus.SETTLED
                settledMinor > 0L || tx.reimburseStatus == ReimburseStatus.PARTIAL -> ReimburseStatus.PARTIAL
                else -> ReimburseStatus.PENDING
            }
            result[tx.id] = LinkedReimburseState(
                originalTxId = tx.id,
                receivableAccountId = recPosting.accountId,
                advancedAmount = Money(advMinor),
                settledAmount = Money(settledMinor),
                remainingReceivable = Money(remain),
                status = status,
            )
        }
        return result
    }

    fun expensePostingMinor(tx: LinkedFlowTxView): Long {
        var sum = 0L
        val postings = tx.postings
        for (i in postings.indices) {
            val p = postings[i]
            if (p.accountType == AccountType.EXPENSE && p.amount.isPositive) sum += p.amount.minor
        }
        return sum
    }

    fun validateRefundAmount(originalAmount: Money, alreadyRefunded: Money, requestedRefund: Money): Money {
        if (!requestedRefund.isPositive) {
            throw LedgerValidationException("退款金额必须大于 0")
        }
        val remaining = originalAmount - alreadyRefunded
        if (!remaining.isPositive) {
            throw LedgerValidationException("该笔支出已全额退款")
        }
        if (requestedRefund > remaining) {
            throw LedgerValidationException("退款金额不能超过剩余可退额度 ${remaining.format()}")
        }
        return requestedRefund
    }

    fun reimbursePartialSettle(
        ledgerId: String,
        occurredAt: Long,
        receivableAccountId: String,
        targetAssetId: String,
        remainingReceivable: Money,
        receivedAmount: Money,
        linkedTxId: String,
        note: String? = null,
        id: String = UuidV7.next(occurredAt),
    ): Pair<DraftTransaction, ReimburseStatus> {
        if (!remainingReceivable.isPositive) {
            throw LedgerValidationException("当前待报销金额已为 0")
        }
        if (!receivedAmount.isPositive) {
            throw LedgerValidationException("回款金额必须大于 0")
        }
        if (receivedAmount > remainingReceivable) {
            throw LedgerValidationException("回款金额不能超过剩余待报销 ${remainingReceivable.format()}")
        }
        if (receivableAccountId == targetAssetId) {
            throw LedgerValidationException("应收账户与入账账户不能相同")
        }
        val nextStatus = if (receivedAmount == remainingReceivable) ReimburseStatus.SETTLED else ReimburseStatus.PARTIAL
        val draft = LedgerEngine.validate(
            DraftTransaction(
                id = id,
                ledgerId = ledgerId,
                kind = TransactionKind.REIMBURSE_SETTLE,
                occurredAt = occurredAt,
                note = note?.trim()?.ifEmpty { null },
                linkedTxId = linkedTxId,
                reimburseStatus = nextStatus,
                postings = listOf(
                    DraftPosting(accountId = receivableAccountId, amount = -receivedAmount, memo = "报销回款核销"),
                    DraftPosting(accountId = targetAssetId, amount = receivedAmount),
                ),
            ),
        )
        return draft to nextStatus
    }
}

package app.folio.core.ledger

import java.time.LocalDate
import java.time.YearMonth

enum class TxFlowFilter(val label: String) {
    ALL("全部"),
    EXPENSE("支出"),
    INCOME("收入"),
    TRANSFER("转账"),
    REFUND("退款"),
}

enum class TxTimeFilter(val label: String) {
    CURRENT_MONTH("本月"),
    LAST_7_DAYS("近7天"),
    LAST_30_DAYS("近30天"),
    ALL_TIME("全部时间"),
    CUSTOM("自定义"),
}

data class LedgerFilterState(
    val query: String = "",
    val flowFilter: TxFlowFilter = TxFlowFilter.ALL,
    val timeFilter: TxTimeFilter = TxTimeFilter.CURRENT_MONTH,
    val customRange: DateRange? = null,
    val categoryIds: Set<String> = emptySet(),
    val accountId: String? = null,
    val tagIds: Set<String> = emptySet(),
) {
    val isActive: Boolean
        get() = query.isNotBlank() ||
            flowFilter != TxFlowFilter.ALL ||
            timeFilter != TxTimeFilter.CURRENT_MONTH ||
            categoryIds.isNotEmpty() ||
            accountId != null ||
            tagIds.isNotEmpty()
}

data class RunningTotals(
    val count: Int,
    val expense: Money,
    val income: Money,
) {
    val net: Money get() = income - expense
}

interface FilterableTxView : LedgerTxView {
    val titleText: String
    val subtitleText: String
    val noteText: String?
    val payeeText: String?
    val primaryCategoryNameText: String?
    val primaryAccountNameText: String?
    val postingAccountNames: List<String>
    val tagIds: Set<String> get() = emptySet()
    val tagNames: List<String> get() = emptyList()
}

object TransactionFilterEngine {

    fun <T : FilterableTxView> filter(
        allTxs: List<T>,
        filter: LedgerFilterState,
        selectedMonth: YearMonth,
        today: LocalDate = LocalDate.now(),
        categoryParentMap: Map<String, String> = emptyMap(),
    ): List<T> {
        val range = resolveTimeRange(filter, selectedMonth, today)
        val q = filter.query.trim()
        val hasQuery = q.isNotEmpty()
        val cats = filter.categoryIds
        val accId = filter.accountId
        val tags = filter.tagIds
        val result = ArrayList<T>()

        for (i in allTxs.indices) {
            val tx = allTxs[i]
            if (range != null && tx.epochDay !in range.startEpochDay..range.endEpochDay) continue
            if (!matchesFlow(tx, filter.flowFilter)) continue
            if (cats.isNotEmpty() && tx.postings.none { it.accountId in cats || categoryParentMap[it.accountId] in cats }) continue
            if (accId != null && tx.postings.none { it.accountId == accId }) continue
            if (tags.isNotEmpty() && tx.tagIds.none { it in tags }) continue
            if (hasQuery && !matchesQuery(tx, q)) continue
            result.add(tx)
        }
        return result
    }

    fun computeRunningTotals(txs: List<LedgerTxView>): RunningTotals {
        var expMinor = 0L
        var incMinor = 0L
        for (i in txs.indices) {
            val tx = txs[i]
            if (tx.excludeFromStats) continue
            val postings = tx.postings
            for (j in postings.indices) {
                val p = postings[j]
                when (p.accountType) {
                    AccountType.EXPENSE -> expMinor += p.amount.minor
                    AccountType.INCOME -> incMinor += -p.amount.minor
                    else -> Unit
                }
            }
        }
        return RunningTotals(count = txs.size, expense = Money(expMinor), income = Money(incMinor))
    }

    private fun resolveTimeRange(filter: LedgerFilterState, selectedMonth: YearMonth, today: LocalDate): DateRange? =
        when (filter.timeFilter) {
            TxTimeFilter.CURRENT_MONTH -> DateRange(selectedMonth.atDay(1), selectedMonth.atEndOfMonth())
            TxTimeFilter.LAST_7_DAYS -> DateRange(today.minusDays(6), today)
            TxTimeFilter.LAST_30_DAYS -> DateRange(today.minusDays(29), today)
            TxTimeFilter.ALL_TIME -> null
            TxTimeFilter.CUSTOM -> filter.customRange ?: DateRange(selectedMonth.atDay(1), selectedMonth.atEndOfMonth())
        }

    private fun matchesFlow(tx: LedgerTxView, flow: TxFlowFilter): Boolean = when (flow) {
        TxFlowFilter.ALL -> true
        TxFlowFilter.EXPENSE -> tx.kind == TransactionKind.EXPENSE ||
            tx.kind == TransactionKind.AA_SPLIT ||
            (tx.kind == TransactionKind.REIMBURSE_SETTLE && tx.postings.any { it.accountType == AccountType.EXPENSE })
        TxFlowFilter.INCOME -> tx.kind == TransactionKind.INCOME
        TxFlowFilter.TRANSFER -> tx.kind == TransactionKind.TRANSFER || tx.kind == TransactionKind.REPAYMENT
        TxFlowFilter.REFUND -> tx.kind == TransactionKind.REFUND
    }

    private fun matchesQuery(tx: FilterableTxView, q: String): Boolean {
        if (tx.titleText.contains(q, ignoreCase = true)) return true
        if (tx.subtitleText.contains(q, ignoreCase = true)) return true
        if (tx.noteText?.contains(q, ignoreCase = true) == true) return true
        if (tx.payeeText?.contains(q, ignoreCase = true) == true) return true
        if (tx.primaryCategoryNameText?.contains(q, ignoreCase = true) == true) return true
        if (tx.primaryAccountNameText?.contains(q, ignoreCase = true) == true) return true
        if (tx.tagNames.any { it.contains(q, ignoreCase = true) }) return true
        return tx.postingAccountNames.any { it.contains(q, ignoreCase = true) }
    }
}

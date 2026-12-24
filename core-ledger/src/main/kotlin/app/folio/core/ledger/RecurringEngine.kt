package app.folio.core.ledger

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

data class RecurringRuleSpec(
    val id: String,
    val name: String,
    val amount: Money,
    val categoryId: String,
    val accountId: String,
    val dayOfMonth: Int,
    val enabled: Boolean = true,
    val autoPost: Boolean = false,
    val startYearMonth: YearMonth,
    val endYearMonth: YearMonth? = null,
    val note: String? = null,
)

enum class RecurringStatus(val label: String) {
    PAID("本月已扣"),
    DUE_TODAY("今日待扣"),
    OVERDUE("已过扣款日"),
    UPCOMING("即将待扣"),
}

data class RecurringOccurrence(
    val rule: RecurringRuleSpec,
    val yearMonth: YearMonth,
    val dueDate: LocalDate,
    val externalId: String,
    val status: RecurringStatus,
    val paidTxId: String?,
    val daysUntilDue: Int,
    val paidAmount: Money? = null,
) {
    val isPaid: Boolean get() = status == RecurringStatus.PAID
    val effectiveAmount: Money get() = paidAmount ?: rule.amount
}

data class MonthlyRecurringSummary(
    val yearMonth: YearMonth,
    val paid: List<RecurringOccurrence>,
    val pending: List<RecurringOccurrence>,
    val paidTotal: Money,
    val pendingTotal: Money,
) {
    val totalCount: Int get() = paid.size + pending.size
    val totalAmount: Money get() = paidTotal + pendingTotal
}

object RecurringEngine {
    const val EXTERNAL_ID_PREFIX = "recurring:"

    fun externalIdFor(ruleId: String, yearMonth: YearMonth): String = "$EXTERNAL_ID_PREFIX$ruleId:$yearMonth"

    fun dueDateFor(yearMonth: YearMonth, dayOfMonth: Int): LocalDate =
        yearMonth.atDay(dayOfMonth.coerceIn(1, yearMonth.lengthOfMonth()))

    fun isActiveInMonth(rule: RecurringRuleSpec, yearMonth: YearMonth): Boolean {
        if (!rule.enabled) return false
        if (yearMonth.isBefore(rule.startYearMonth)) return false
        if (rule.endYearMonth != null && yearMonth.isAfter(rule.endYearMonth)) return false
        return true
    }

    fun resolveMonthOccurrences(
        rules: List<RecurringRuleSpec>,
        yearMonth: YearMonth,
        today: LocalDate = LocalDate.now(),
        postedExternalIdToTxId: Map<String, String> = emptyMap(),
        postedExternalIdToAmount: Map<String, Money> = emptyMap(),
    ): MonthlyRecurringSummary {
        val paid = ArrayList<RecurringOccurrence>()
        val pending = ArrayList<RecurringOccurrence>()
        var paidMinor = 0L
        var pendingMinor = 0L

        for (i in rules.indices) {
            val rule = rules[i]
            if (!isActiveInMonth(rule, yearMonth)) continue
            val dueDate = dueDateFor(yearMonth, rule.dayOfMonth)
            val extId = externalIdFor(rule.id, yearMonth)
            val paidTxId = postedExternalIdToTxId[extId]
            val daysUntil = ChronoUnit.DAYS.between(today, dueDate).toInt()
            val status = when {
                paidTxId != null -> RecurringStatus.PAID
                dueDate.isBefore(today) -> RecurringStatus.OVERDUE
                dueDate == today -> RecurringStatus.DUE_TODAY
                else -> RecurringStatus.UPCOMING
            }
            val actualPaidAmount = if (paidTxId != null) postedExternalIdToAmount[extId] else null
            val occ = RecurringOccurrence(rule, yearMonth, dueDate, extId, status, paidTxId, daysUntil, actualPaidAmount)
            if (paidTxId != null) {
                paid.add(occ)
                paidMinor += (actualPaidAmount ?: rule.amount).minor
            } else {
                pending.add(occ)
                pendingMinor += rule.amount.minor
            }
        }
        paid.sortWith(compareBy<RecurringOccurrence> { it.dueDate }.thenBy { it.rule.name })
        pending.sortWith(compareBy<RecurringOccurrence> { it.dueDate }.thenBy { it.rule.name })
        return MonthlyRecurringSummary(
            yearMonth = yearMonth,
            paid = paid,
            pending = pending,
            paidTotal = Money(paidMinor),
            pendingTotal = Money(pendingMinor),
        )
    }

    fun reconcilePaidAmounts(
        summary: MonthlyRecurringSummary,
        postedTxAmountsById: Map<String, Money>,
    ): MonthlyRecurringSummary {
        if (summary.paid.isEmpty()) return summary
        var changed = false
        var paidMinor = 0L
        val updatedPaid = summary.paid.map { occ ->
            val resolved = occ.paidTxId?.let { postedTxAmountsById[it] } ?: occ.paidAmount
            val next = if (resolved != occ.paidAmount) {
                changed = true
                occ.copy(paidAmount = resolved)
            } else occ
            paidMinor += next.effectiveAmount.minor
            next
        }
        val nextPaidTotal = Money(paidMinor)
        if (!changed && nextPaidTotal == summary.paidTotal) return summary
        return summary.copy(paid = updatedPaid, paidTotal = nextPaidTotal)
    }

    fun findDueAutoPosts(
        rules: List<RecurringRuleSpec>,
        today: LocalDate = LocalDate.now(),
        postedExternalIds: Set<String> = emptySet(),
    ): List<RecurringOccurrence> {
        val currentYm = YearMonth.from(today)
        val lookup = postedExternalIds.associateWith { it }
        return resolveMonthOccurrences(rules, currentYm, today, lookup).pending
            .filter { it.rule.autoPost && !it.dueDate.isAfter(today) }
    }

    fun computeDisposableBalance(
        effectiveBudget: Money?,
        netSpent: Money,
        pendingRecurring: Money,
    ): Money? = effectiveBudget?.let { it - netSpent - pendingRecurring }
}

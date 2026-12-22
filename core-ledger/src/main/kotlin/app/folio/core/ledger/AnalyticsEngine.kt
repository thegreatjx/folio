package app.folio.core.ledger

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

enum class AnalyticsPeriodKind(val label: String) {
    WEEK("周"),
    MONTH("月"),
    YEAR("年"),
    ALL("全部"),
    CUSTOM("自定义"),
}

data class DateRange(
    val start: LocalDate,
    val endInclusive: LocalDate,
) {
    val dayCount: Int
        get() = (ChronoUnit.DAYS.between(start, endInclusive).toInt() + 1).coerceAtLeast(1)

    operator fun contains(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(endInclusive)
}

data class LedgerAccountMeta(
    val id: String,
    val name: String,
    val type: AccountType,
    val subType: AccountSubType,
    val iconKey: String,
    val currentBalance: Money,
    val includeInNetWorth: Boolean,
)

data class LedgerPostingRecord(
    val accountId: String,
    val accountType: AccountType,
    val amount: Money,
)

data class LedgerTxRecord(
    val id: String,
    val localDate: LocalDate,
    val kind: TransactionKind,
    val paymentChannel: PaymentChannel,
    val discount: Money,
    val excludeFromStats: Boolean,
    val postings: List<LedgerPostingRecord>,
)

data class CategorySlice(
    val categoryId: String,
    val categoryName: String,
    val iconKey: String,
    val amount: Money,
    val exactRatio: Double,
    val percentInt: Int,
    val txCount: Int,
    val mergedCategoryIds: List<String> = emptyList(),
) {
    val isMergedOther: Boolean get() = mergedCategoryIds.isNotEmpty()
}

data class TrendBucket(
    val label: String,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val expense: Money,
    val income: Money,
    val net: Money,
)

data class ChannelSlice(
    val channel: PaymentChannel,
    val label: String,
    val amount: Money,
    val exactRatio: Double,
    val percentInt: Int,
    val txCount: Int,
)

data class PeriodDelta(
    val previousAmount: Money,
    val deltaAmount: Money,
    val deltaRatio: Double?,
)

data class NetWorthPoint(
    val date: LocalDate,
    val label: String,
    val totalAssets: Money,
    val totalLiabilities: Money,
    val netWorth: Money,
)

data class AnalyticsReport(
    val periodKind: AnalyticsPeriodKind,
    val range: DateRange,
    val expense: Money,
    val income: Money,
    val net: Money,
    val savedDiscount: Money,
    val savingsRate: Double?,
    val dailyAverageExpense: Money,
    val dailyAverageIncome: Money,
    val expenseDelta: PeriodDelta?,
    val incomeDelta: PeriodDelta?,
    val expenseSlicesFull: List<CategorySlice>,
    val expenseSlicesGrouped: List<CategorySlice>,
    val incomeSlicesFull: List<CategorySlice>,
    val incomeSlicesGrouped: List<CategorySlice>,
    val trendBuckets: List<TrendBucket>,
    val topExpenseTxIds: List<Pair<String, Money>>,
    val channelBreakdown: List<ChannelSlice>,
    val dailyTotals: Map<LocalDate, Pair<Money, Money>>,
    val txCount: Int,
)

object AnalyticsEngine {

    const val MERGED_OTHER_ID = "__merged_other__"

    fun resolveRange(
        kind: AnalyticsPeriodKind,
        anchorDate: LocalDate,
        customRange: DateRange? = null,
        allDates: Collection<LocalDate> = emptyList(),
    ): DateRange = when (kind) {
        AnalyticsPeriodKind.WEEK -> {
            val monday = anchorDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            DateRange(monday, monday.plusDays(6))
        }
        AnalyticsPeriodKind.MONTH -> {
            val ym = YearMonth.from(anchorDate)
            DateRange(ym.atDay(1), ym.atEndOfMonth())
        }
        AnalyticsPeriodKind.YEAR -> {
            DateRange(LocalDate.of(anchorDate.year, 1, 1), LocalDate.of(anchorDate.year, 12, 31))
        }
        AnalyticsPeriodKind.ALL -> {
            val minDate = allDates.minOrNull() ?: anchorDate.withDayOfMonth(1)
            val maxDate = maxOf(allDates.maxOrNull() ?: anchorDate, anchorDate)
            DateRange(minDate, maxDate)
        }
        AnalyticsPeriodKind.CUSTOM -> {
            if (customRange != null && !customRange.endInclusive.isBefore(customRange.start)) {
                customRange
            } else {
                DateRange(anchorDate.minusDays(29), anchorDate)
            }
        }
    }

    fun previousRange(kind: AnalyticsPeriodKind, current: DateRange): DateRange? = when (kind) {
        AnalyticsPeriodKind.WEEK -> DateRange(current.start.minusWeeks(1), current.endInclusive.minusWeeks(1))
        AnalyticsPeriodKind.MONTH -> {
            val prevYm = YearMonth.from(current.start).minusMonths(1)
            DateRange(prevYm.atDay(1), prevYm.atEndOfMonth())
        }
        AnalyticsPeriodKind.YEAR -> {
            val prevYear = current.start.year - 1
            DateRange(LocalDate.of(prevYear, 1, 1), LocalDate.of(prevYear, 12, 31))
        }
        AnalyticsPeriodKind.CUSTOM -> {
            val span = current.dayCount.toLong()
            DateRange(current.start.minusDays(span), current.endInclusive.minusDays(span))
        }
        AnalyticsPeriodKind.ALL -> null
    }

    fun computeReport(
        periodKind: AnalyticsPeriodKind,
        range: DateRange,
        allTxs: List<LedgerTxRecord>,
        accounts: Map<String, LedgerAccountMeta>,
        today: LocalDate = LocalDate.now(),
        maxDonutSlices: Int = 6,
    ): AnalyticsReport {
        val prevRange = previousRange(periodKind, range)

        var totalExpense = 0L
        var totalIncome = 0L
        var totalDiscount = 0L
        var txCount = 0

        var prevExpense = 0L
        var prevIncome = 0L

        val dailyExp = mutableMapOf<LocalDate, Long>()
        val dailyInc = mutableMapOf<LocalDate, Long>()
        val catExp = mutableMapOf<String, Long>()
        val catExpCount = mutableMapOf<String, Int>()
        val catInc = mutableMapOf<String, Long>()
        val catIncCount = mutableMapOf<String, Int>()
        val channelExp = mutableMapOf<PaymentChannel, Long>()
        val channelExpCount = mutableMapOf<PaymentChannel, Int>()
        val txExpenseList = mutableListOf<Pair<String, Long>>()

        allTxs.forEach { tx ->
            if (tx.excludeFromStats) return@forEach
            val inCurrent = tx.localDate in range
            val inPrev = prevRange != null && tx.localDate in prevRange
            if (!inCurrent && !inPrev) return@forEach

            var txExpMinor = 0L
            var txIncMinor = 0L
            tx.postings.forEach { p ->
                when (p.accountType) {
                    AccountType.EXPENSE -> {
                        txExpMinor += p.amount.minor
                        if (inCurrent) {
                            catExp[p.accountId] = (catExp[p.accountId] ?: 0L) + p.amount.minor
                            if (p.amount.minor > 0L) {
                                catExpCount[p.accountId] = (catExpCount[p.accountId] ?: 0) + 1
                            }
                        }
                    }
                    AccountType.INCOME -> {
                        val inc = -p.amount.minor
                        txIncMinor += inc
                        if (inCurrent) {
                            catInc[p.accountId] = (catInc[p.accountId] ?: 0L) + inc
                            if (inc > 0L) {
                                catIncCount[p.accountId] = (catIncCount[p.accountId] ?: 0) + 1
                            }
                        }
                    }
                    else -> Unit
                }
            }

            if (inCurrent) {
                totalExpense += txExpMinor
                totalIncome += txIncMinor
                totalDiscount += tx.discount.minor
                if (txExpMinor != 0L || txIncMinor != 0L) {
                    txCount++
                }
                if (txExpMinor != 0L) {
                    dailyExp[tx.localDate] = (dailyExp[tx.localDate] ?: 0L) + txExpMinor
                }
                if (txIncMinor != 0L) {
                    dailyInc[tx.localDate] = (dailyInc[tx.localDate] ?: 0L) + txIncMinor
                }
                if (txExpMinor > 0L && tx.kind == TransactionKind.EXPENSE) {
                    txExpenseList += tx.id to txExpMinor
                    channelExp[tx.paymentChannel] = (channelExp[tx.paymentChannel] ?: 0L) + txExpMinor
                    channelExpCount[tx.paymentChannel] = (channelExpCount[tx.paymentChannel] ?: 0) + 1
                }
            }
            if (inPrev) {
                prevExpense += txExpMinor
                prevIncome += txIncMinor
            }
        }

        val allDates = dailyExp.keys + dailyInc.keys
        val dailyTotals = allDates.associateWith { d ->
            Money(dailyExp[d] ?: 0L) to Money(dailyInc[d] ?: 0L)
        }

        val expenseSlicesFull = buildCategorySlices(catExp, catExpCount, accounts, fallbackName = "其他", fallbackIcon = "dots_three")
        val expenseSlicesGrouped = groupLongTail(expenseSlicesFull, maxVisible = maxDonutSlices)
        val incomeSlicesFull = buildCategorySlices(catInc, catIncCount, accounts, fallbackName = "其他收入", fallbackIcon = "plus_circle")
        val incomeSlicesGrouped = groupLongTail(incomeSlicesFull, maxVisible = maxDonutSlices)

        val trendBuckets = buildTrendBuckets(periodKind, range, dailyExp, dailyInc)
        val topExpenses = txExpenseList
            .sortedByDescending { it.second }
            .take(10)
            .map { it.first to Money(it.second) }

        val channelBreakdown = buildChannelSlices(channelExp, channelExpCount)

        // Effective elapsed days for daily average (don't divide by future days in current month/year)
        val effectiveEnd = if (today in range) today else range.endInclusive
        val elapsedDays = (ChronoUnit.DAYS.between(range.start, effectiveEnd).toInt() + 1)
            .coerceIn(1, range.dayCount)

        val savingsRate = if (totalIncome > 0L) {
            (totalIncome - totalExpense).toDouble() / totalIncome.toDouble()
        } else {
            null
        }

        val expenseDelta = prevRange?.let { computeDelta(totalExpense, prevExpense) }
        val incomeDelta = prevRange?.let { computeDelta(totalIncome, prevIncome) }

        return AnalyticsReport(
            periodKind = periodKind,
            range = range,
            expense = Money(totalExpense),
            income = Money(totalIncome),
            net = Money(totalIncome - totalExpense),
            savedDiscount = Money(totalDiscount),
            savingsRate = savingsRate,
            dailyAverageExpense = Money(totalExpense / elapsedDays),
            dailyAverageIncome = Money(totalIncome / elapsedDays),
            expenseDelta = expenseDelta,
            incomeDelta = incomeDelta,
            expenseSlicesFull = expenseSlicesFull,
            expenseSlicesGrouped = expenseSlicesGrouped,
            incomeSlicesFull = incomeSlicesFull,
            incomeSlicesGrouped = incomeSlicesGrouped,
            trendBuckets = trendBuckets,
            topExpenseTxIds = topExpenses,
            channelBreakdown = channelBreakdown,
            dailyTotals = dailyTotals,
            txCount = txCount,
        )
    }

    /**
     * Largest Remainder Method: integer percentages guaranteed to sum to 100 for any non-empty positive list.
     */
    fun allocateExactPercentages(amounts: List<Long>): List<Int> {
        if (amounts.isEmpty()) return emptyList()
        val total = amounts.sum()
        if (total <= 0L) return List(amounts.size) { 0 }

        val exacts = amounts.map { (it.toDouble() / total.toDouble()) * 100.0 }
        val floors = exacts.map { it.toInt() }.toMutableList()
        var remainder = 100 - floors.sum()

        val order = exacts.indices.sortedWith(
            compareByDescending<Int> { exacts[it] - floors[it] }
                .thenByDescending { amounts[it] }
        )
        var cursor = 0
        while (remainder > 0 && cursor < order.size) {
            floors[order[cursor]] += 1
            remainder--
            cursor++
        }
        return floors
    }

    /**
     * Groups categories beyond [maxVisible] into a single merged "其他" slice and recalculates exact 100% ratios.
     */
    fun groupLongTail(slices: List<CategorySlice>, maxVisible: Int = 6): List<CategorySlice> {
        if (slices.size <= maxVisible) return slices
        val head = slices.take(maxVisible)
        val tail = slices.drop(maxVisible)
        val tailAmount = tail.sumOf { it.amount.minor }
        val tailCount = tail.sumOf { it.txCount }
        val mergedIds = tail.flatMap { if (it.isMergedOther) it.mergedCategoryIds else listOf(it.categoryId) }
        val combined = head + CategorySlice(
            categoryId = MERGED_OTHER_ID,
            categoryName = "其他 (${tail.size}项)",
            iconKey = "dots_three",
            amount = Money(tailAmount),
            exactRatio = 0.0,
            percentInt = 0,
            txCount = tailCount,
            mergedCategoryIds = mergedIds,
        )
        val total = combined.sumOf { it.amount.minor }.coerceAtLeast(1L)
        val percents = allocateExactPercentages(combined.map { it.amount.minor })
        return combined.mapIndexed { idx, s ->
            s.copy(
                exactRatio = s.amount.minor.toDouble() / total.toDouble(),
                percentInt = percents[idx],
            )
        }
    }

    /**
     * Reverse double-entry net worth series: starts from live account balances and walks postings
     * backwards in time so every historical checkpoint is exact (including opening & adjustment entries).
     */
    fun computeNetWorthSeries(
        accounts: List<LedgerAccountMeta>,
        allTxs: List<LedgerTxRecord>,
        monthsBack: Int = 6,
        today: LocalDate = LocalDate.now(),
    ): List<NetWorthPoint> {
        val count = monthsBack.coerceIn(2, 24)
        val currentYm = YearMonth.from(today)
        val checkpoints = (count - 1 downTo 0).map { offset ->
            val ym = currentYm.minusMonths(offset.toLong())
            val date = if (offset == 0) today else ym.atEndOfMonth()
            val label = if (offset == 0) "今" else "${ym.monthValue}月"
            date to label
        }

        val trackedAccounts = accounts.filter {
            it.includeInNetWorth && (it.type == AccountType.ASSET || it.type == AccountType.LIABILITY)
        }
        val runningBalances = trackedAccounts.associate { it.id to it.currentBalance.minor }.toMutableMap()
        val accountTypes = trackedAccounts.associate { it.id to it.type }

        val sortedTxsDesc = allTxs.sortedByDescending { it.localDate }
        var txIdx = 0

        val pointsDesc = mutableListOf<NetWorthPoint>()
        for (i in checkpoints.indices.reversed()) {
            val (cpDate, label) = checkpoints[i]
            while (txIdx < sortedTxsDesc.size && sortedTxsDesc[txIdx].localDate.isAfter(cpDate)) {
                val tx = sortedTxsDesc[txIdx]
                tx.postings.forEach { p ->
                    val current = runningBalances[p.accountId]
                    if (current != null) {
                        runningBalances[p.accountId] = current - p.amount.minor
                    }
                }
                txIdx++
            }
            var assets = 0L
            var liabilities = 0L
            runningBalances.forEach { (accId, bal) ->
                when (accountTypes[accId]) {
                    AccountType.ASSET -> assets += bal
                    AccountType.LIABILITY -> liabilities += bal
                    else -> Unit
                }
            }
            pointsDesc += NetWorthPoint(
                date = cpDate,
                label = label,
                totalAssets = Money(assets),
                totalLiabilities = Money(-liabilities),
                netWorth = Money(assets + liabilities),
            )
        }
        return pointsDesc.reversed()
    }

    /**
     * P90-capped log1p heatmap normalization: returns discrete intensity levels 0..4 per date,
     * preventing a single huge outlier (e.g. rent) from washing out normal daily spending.
     */
    fun computeHeatmapLevels(dailyTotals: Map<LocalDate, Pair<Money, Money>>): Map<LocalDate, Int> {
        val positives = dailyTotals.values.mapNotNull { (exp, _) ->
            exp.minor.takeIf { it > 0L }
        }.sorted()
        if (positives.isEmpty()) return emptyMap()

        val p90Idx = ((positives.size - 1) * 0.90).toInt().coerceIn(0, positives.lastIndex)
        val cap = positives[p90Idx].coerceAtLeast(1L).toDouble()
        val logCap = ln(1.0 + cap)

        return dailyTotals.mapValues { (_, pair) ->
            val minor = pair.first.minor
            if (minor <= 0L) {
                0
            } else {
                val norm = (ln(1.0 + min(minor.toDouble(), cap)) / logCap).coerceIn(0.0, 1.0)
                when {
                    norm < 0.25 -> 1
                    norm < 0.50 -> 2
                    norm < 0.78 -> 3
                    else -> 4
                }
            }
        }
    }

    private fun buildCategorySlices(
        catAmounts: Map<String, Long>,
        catCounts: Map<String, Int>,
        accounts: Map<String, LedgerAccountMeta>,
        fallbackName: String,
        fallbackIcon: String,
    ): List<CategorySlice> {
        val positiveEntries = catAmounts.entries
            .filter { it.value > 0L }
            .sortedByDescending { it.value }
        if (positiveEntries.isEmpty()) return emptyList()

        val total = positiveEntries.sumOf { it.value }.coerceAtLeast(1L)
        val percents = allocateExactPercentages(positiveEntries.map { it.value })
        return positiveEntries.mapIndexed { idx, (catId, minor) ->
            val acc = accounts[catId]
            CategorySlice(
                categoryId = catId,
                categoryName = acc?.name ?: fallbackName,
                iconKey = acc?.iconKey ?: fallbackIcon,
                amount = Money(minor),
                exactRatio = minor.toDouble() / total.toDouble(),
                percentInt = percents[idx],
                txCount = catCounts[catId] ?: 1,
            )
        }
    }

    private fun buildChannelSlices(
        channelAmounts: Map<PaymentChannel, Long>,
        channelCounts: Map<PaymentChannel, Int>,
    ): List<ChannelSlice> {
        val positiveEntries = channelAmounts.entries
            .filter { it.value > 0L }
            .sortedByDescending { it.value }
        if (positiveEntries.isEmpty()) return emptyList()

        val total = positiveEntries.sumOf { it.value }.coerceAtLeast(1L)
        val percents = allocateExactPercentages(positiveEntries.map { it.value })
        return positiveEntries.mapIndexed { idx, (channel, minor) ->
            ChannelSlice(
                channel = channel,
                label = channel.label,
                amount = Money(minor),
                exactRatio = minor.toDouble() / total.toDouble(),
                percentInt = percents[idx],
                txCount = channelCounts[channel] ?: 1,
            )
        }
    }

    private fun buildTrendBuckets(
        periodKind: AnalyticsPeriodKind,
        range: DateRange,
        dailyExp: Map<LocalDate, Long>,
        dailyInc: Map<LocalDate, Long>,
    ): List<TrendBucket> {
        val useMonthly = periodKind == AnalyticsPeriodKind.YEAR ||
            periodKind == AnalyticsPeriodKind.ALL ||
            range.dayCount > 62

        if (!useMonthly) {
            val days = range.dayCount
            return (0 until days).map { offset ->
                val d = range.start.plusDays(offset.toLong())
                val exp = dailyExp[d] ?: 0L
                val inc = dailyInc[d] ?: 0L
                val label = when (periodKind) {
                    AnalyticsPeriodKind.WEEK -> weekdayShort(d.dayOfWeek)
                    AnalyticsPeriodKind.MONTH -> d.dayOfMonth.toString()
                    else -> "${d.monthValue}/${d.dayOfMonth}"
                }
                TrendBucket(
                    label = label,
                    startDate = d,
                    endDate = d,
                    expense = Money(exp),
                    income = Money(inc),
                    net = Money(inc - exp),
                )
            }
        }

        val startYm = YearMonth.from(range.start)
        val endYm = YearMonth.from(range.endInclusive)
        val months = mutableListOf<YearMonth>()
        var cursor = startYm
        while (!cursor.isAfter(endYm)) {
            months += cursor
            cursor = cursor.plusMonths(1)
        }
        // Cap ALL view to last 12 months if spanning many years so chart remains crisp
        val visibleMonths = if (months.size > 12) months.takeLast(12) else months
        val multiYear = visibleMonths.first().year != visibleMonths.last().year

        val monthExp = mutableMapOf<YearMonth, Long>()
        val monthInc = mutableMapOf<YearMonth, Long>()
        dailyExp.forEach { (d, v) ->
            val ym = YearMonth.from(d)
            monthExp[ym] = (monthExp[ym] ?: 0L) + v
        }
        dailyInc.forEach { (d, v) ->
            val ym = YearMonth.from(d)
            monthInc[ym] = (monthInc[ym] ?: 0L) + v
        }

        return visibleMonths.map { ym ->
            val exp = monthExp[ym] ?: 0L
            val inc = monthInc[ym] ?: 0L
            val label = if (multiYear && ym.monthValue == 1) {
                "${ym.year % 100}/${ym.monthValue}月"
            } else {
                "${ym.monthValue}月"
            }
            TrendBucket(
                label = label,
                startDate = ym.atDay(1),
                endDate = ym.atEndOfMonth(),
                expense = Money(exp),
                income = Money(inc),
                net = Money(inc - exp),
            )
        }
    }

    private fun computeDelta(current: Long, previous: Long): PeriodDelta {
        val delta = current - previous
        val ratio = if (previous > 0L) delta.toDouble() / previous.toDouble() else null
        return PeriodDelta(
            previousAmount = Money(previous),
            deltaAmount = Money(delta),
            deltaRatio = ratio,
        )
    }

    private fun weekdayShort(dow: DayOfWeek): String = when (dow) {
        DayOfWeek.MONDAY -> "一"
        DayOfWeek.TUESDAY -> "二"
        DayOfWeek.WEDNESDAY -> "三"
        DayOfWeek.THURSDAY -> "四"
        DayOfWeek.FRIDAY -> "五"
        DayOfWeek.SATURDAY -> "六"
        DayOfWeek.SUNDAY -> "日"
    }
}

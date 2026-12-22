package app.folio.core.ledger

import java.math.BigInteger
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.ln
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
    val startEpochDay: Long = start.toEpochDay()
    val endEpochDay: Long = endInclusive.toEpochDay()

    val dayCount: Int
        get() = ((endEpochDay - startEpochDay).toInt() + 1).coerceAtLeast(1)

    operator fun contains(date: LocalDate): Boolean {
        val d = date.toEpochDay()
        return d in startEpochDay..endEpochDay
    }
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
) {
    val epochDay: Long = localDate.toEpochDay()
}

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

private class CatAcc {
    var minor: Long = 0L
    var count: Int = 0
}

private class DayAcc {
    var exp: Long = 0L
    var inc: Long = 0L
}

object AnalyticsEngine {

    const val MERGED_OTHER_ID = "__merged_other__"
    private val CHANNEL_COUNT = PaymentChannel.entries.size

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
            var minD: LocalDate? = null
            var maxD: LocalDate? = null
            for (d in allDates) {
                if (minD == null || d.isBefore(minD)) minD = d
                if (maxD == null || d.isAfter(maxD)) maxD = d
            }
            val start = minD ?: anchorDate.withDayOfMonth(1)
            val end = if (maxD != null && maxD.isAfter(anchorDate)) maxD else anchorDate
            DateRange(start, end)
        }
        AnalyticsPeriodKind.CUSTOM -> {
            if (customRange != null && customRange.endEpochDay >= customRange.startEpochDay) {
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
        val safeRange = if (range.endEpochDay < range.startEpochDay) {
            DateRange(range.start, range.start)
        } else {
            range
        }
        val prevRange = previousRange(periodKind, safeRange)

        val curStart = safeRange.startEpochDay
        val curEnd = safeRange.endEpochDay
        val prevStart = prevRange?.startEpochDay ?: Long.MAX_VALUE
        val prevEnd = prevRange?.endEpochDay ?: Long.MIN_VALUE

        val daySpan = (curEnd - curStart + 1L).toInt()
        val useDenseDays = daySpan in 1..4096
        val denseExp = if (useDenseDays) LongArray(daySpan) else null
        val denseInc = if (useDenseDays) LongArray(daySpan) else null
        val sparseDays = if (!useDenseDays) HashMap<LocalDate, DayAcc>() else null

        var totalExpense = 0L
        var totalIncome = 0L
        var totalDiscount = 0L
        var txCount = 0
        var prevExpense = 0L
        var prevIncome = 0L

        val catExp = HashMap<String, CatAcc>(16)
        val catInc = HashMap<String, CatAcc>(8)
        val channelExp = LongArray(CHANNEL_COUNT)
        val channelExpCount = IntArray(CHANNEL_COUNT)

        // Fixed-size top-10 tracker (avoids allocating & sorting all expense txs)
        val topIds = arrayOfNulls<String>(10)
        val topAmts = LongArray(10)
        var topSize = 0

        for (i in allTxs.indices) {
            val tx = allTxs[i]
            if (tx.excludeFromStats) continue
            val day = tx.epochDay
            val inCurrent = day in curStart..curEnd
            val inPrev = day in prevStart..prevEnd
            if (!inCurrent && !inPrev) continue

            var txExpMinor = 0L
            var txIncMinor = 0L
            val postings = tx.postings
            for (j in postings.indices) {
                val p = postings[j]
                when (p.accountType) {
                    AccountType.EXPENSE -> {
                        val m = p.amount.minor
                        txExpMinor += m
                        if (inCurrent) {
                            var acc = catExp[p.accountId]
                            if (acc == null) {
                                acc = CatAcc()
                                catExp[p.accountId] = acc
                            }
                            acc.minor += m
                            if (m > 0L) acc.count++
                        }
                    }
                    AccountType.INCOME -> {
                        val inc = -p.amount.minor
                        txIncMinor += inc
                        if (inCurrent) {
                            var acc = catInc[p.accountId]
                            if (acc == null) {
                                acc = CatAcc()
                                catInc[p.accountId] = acc
                            }
                            acc.minor += inc
                            if (inc > 0L) acc.count++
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
                    if (useDenseDays) {
                        val idx = (day - curStart).toInt()
                        denseExp!![idx] += txExpMinor
                        denseInc!![idx] += txIncMinor
                    } else {
                        val acc = sparseDays!!.getOrPut(tx.localDate) { DayAcc() }
                        acc.exp += txExpMinor
                        acc.inc += txIncMinor
                    }
                }
                if (txExpMinor > 0L && tx.kind == TransactionKind.EXPENSE) {
                    val chIdx = tx.paymentChannel.ordinal
                    channelExp[chIdx] += txExpMinor
                    channelExpCount[chIdx]++

                    if (topSize < 10 || txExpMinor > topAmts[topSize - 1] ||
                        (txExpMinor == topAmts[topSize - 1] && tx.id < topIds[topSize - 1]!!)
                    ) {
                        var ins = if (topSize < 10) topSize++ else 9
                        while (ins > 0 && (txExpMinor > topAmts[ins - 1] ||
                                (txExpMinor == topAmts[ins - 1] && tx.id < topIds[ins - 1]!!))
                        ) {
                            topAmts[ins] = topAmts[ins - 1]
                            topIds[ins] = topIds[ins - 1]
                            ins--
                        }
                        topAmts[ins] = txExpMinor
                        topIds[ins] = tx.id
                    }
                }
            }
            if (inPrev) {
                prevExpense += txExpMinor
                prevIncome += txIncMinor
            }
        }

        val dailyTotals = HashMap<LocalDate, Pair<Money, Money>>()
        if (useDenseDays) {
            val dExp = denseExp!!
            val dInc = denseInc!!
            for (k in 0 until daySpan) {
                val e = dExp[k]
                val inc = dInc[k]
                if (e != 0L || inc != 0L) {
                    dailyTotals[LocalDate.ofEpochDay(curStart + k)] = Money(e) to Money(inc)
                }
            }
        } else {
            sparseDays!!.forEach { (d, acc) ->
                if (acc.exp != 0L || acc.inc != 0L) {
                    dailyTotals[d] = Money(acc.exp) to Money(acc.inc)
                }
            }
        }

        val expenseSlicesFull = buildCategorySlices(catExp, accounts, "其他", "dots_three")
        val expenseSlicesGrouped = groupLongTail(expenseSlicesFull, maxVisible = maxDonutSlices)
        val incomeSlicesFull = buildCategorySlices(catInc, accounts, "其他收入", "plus_circle")
        val incomeSlicesGrouped = groupLongTail(incomeSlicesFull, maxVisible = maxDonutSlices)

        val trendBuckets = buildTrendBuckets(periodKind, safeRange, denseExp, denseInc, sparseDays)
        val topExpenses = ArrayList<Pair<String, Money>>(topSize)
        for (k in 0 until topSize) {
            topExpenses.add(topIds[k]!! to Money(topAmts[k]))
        }

        val channelBreakdown = buildChannelSlices(channelExp, channelExpCount)

        val todayEpoch = today.toEpochDay()
        val effectiveEndEpoch = if (todayEpoch in curStart..curEnd) todayEpoch else curEnd
        val elapsedDays = ((effectiveEndEpoch - curStart).toInt() + 1).coerceIn(1, safeRange.dayCount)

        val savingsRate = if (totalIncome > 0L) {
            (totalIncome - totalExpense).toDouble() / totalIncome.toDouble()
        } else {
            null
        }

        val expenseDelta = prevRange?.let { computeDelta(totalExpense, prevExpense) }
        val incomeDelta = prevRange?.let { computeDelta(totalIncome, prevIncome) }

        return AnalyticsReport(
            periodKind = periodKind,
            range = safeRange,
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
     * Exact Largest Remainder Method using overflow-free integer division/remainders.
     * Guaranteed to sum to 100 for any non-empty list containing at least one positive value (non-positive clamped to 0).
     */
    fun allocateExactPercentages(amounts: List<Long>): List<Int> {
        val n = amounts.size
        if (n == 0) return emptyList()

        var total = 0L
        var overflow = false
        for (i in 0 until n) {
            val a = amounts[i]
            if (a <= 0L) continue
            if (!overflow) {
                val sum = total + a
                if (sum < total) overflow = true else total = sum
            }
        }
        if (!overflow && total == 0L) return List(n) { 0 }

        val floors = IntArray(n)
        var floorSum = 0

        if (!overflow && total <= Long.MAX_VALUE / 100L) {
            val rems = LongArray(n)
            for (i in 0 until n) {
                val a = amounts[i]
                if (a > 0L) {
                    val scaled = a * 100L
                    val q = (scaled / total).toInt()
                    floors[i] = q
                    rems[i] = scaled % total
                    floorSum += q
                }
            }
            var remainder = 100 - floorSum
            if (remainder > 0) {
                val order = Array(n) { it }
                order.sortWith { a, b ->
                    val cmp = rems[b].compareTo(rems[a])
                    if (cmp != 0) cmp else amounts[b].compareTo(amounts[a])
                }
                var cursor = 0
                while (remainder > 0 && cursor < n) {
                    floors[order[cursor++]]++
                    remainder--
                }
            }
            return floors.asList()
        }

        // Exact BigInteger path when total > Long.MAX_VALUE / 100
        var bigTotal = BigInteger.ZERO
        for (i in 0 until n) {
            val a = amounts[i]
            if (a > 0L) bigTotal = bigTotal.add(BigInteger.valueOf(a))
        }
        if (bigTotal <= BigInteger.ZERO) return List(n) { 0 }
        val hundred = BigInteger.valueOf(100L)
        val bigRems = Array(n) { BigInteger.ZERO }
        for (i in 0 until n) {
            val a = amounts[i]
            if (a > 0L) {
                val dr = BigInteger.valueOf(a).multiply(hundred).divideAndRemainder(bigTotal)
                val q = dr[0].toInt()
                floors[i] = q
                bigRems[i] = dr[1]
                floorSum += q
            }
        }
        var remainder = 100 - floorSum
        if (remainder > 0) {
            val order = Array(n) { it }
            order.sortWith { a, b ->
                val cmp = bigRems[b].compareTo(bigRems[a])
                if (cmp != 0) cmp else amounts[b].compareTo(amounts[a])
            }
            var cursor = 0
            while (remainder > 0 && cursor < n) {
                floors[order[cursor++]]++
                remainder--
            }
        }
        return floors.asList()
    }

    fun groupLongTail(slices: List<CategorySlice>, maxVisible: Int = 6): List<CategorySlice> {
        val safeMax = maxVisible.coerceAtLeast(1)
        if (slices.size <= safeMax) return slices
        val head = slices.take(safeMax)
        val tail = slices.drop(safeMax)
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
     * Single-pass O(N) reverse double-entry net worth series without sorting allTxs.
     */
    fun computeNetWorthSeries(
        accounts: List<LedgerAccountMeta>,
        allTxs: List<LedgerTxRecord>,
        monthsBack: Int = 6,
        today: LocalDate = LocalDate.now(),
    ): List<NetWorthPoint> {
        val count = monthsBack.coerceIn(2, 24)
        val currentYm = YearMonth.from(today)
        val cpDates = arrayOfNulls<LocalDate>(count)
        val cpEpochDays = LongArray(count)
        val cpLabels = arrayOfNulls<String>(count)
        for (idx in 0 until count) {
            val offset = count - 1 - idx
            val ym = currentYm.minusMonths(offset.toLong())
            val d = if (offset == 0) today else ym.atEndOfMonth()
            cpDates[idx] = d
            cpEpochDays[idx] = d.toEpochDay()
            cpLabels[idx] = if (offset == 0) "今" else "${ym.monthValue}月"
        }

        // Deduplicate accounts by ID (last wins, matching associate()) and track type: 1 = ASSET, -1 = LIABILITY
        val trackedType = HashMap<String, Int>(accounts.size * 2)
        val trackedInitBal = HashMap<String, Long>(accounts.size * 2)
        for (i in accounts.indices) {
            val acc = accounts[i]
            if (!acc.includeInNetWorth) continue
            val t = when (acc.type) {
                AccountType.ASSET -> 1
                AccountType.LIABILITY -> -1
                else -> 0
            }
            if (t != 0) {
                trackedType[acc.id] = t
                trackedInitBal[acc.id] = acc.currentBalance.minor
            }
        }

        var liveAssets = 0L
        var liveLiabilities = 0L
        trackedInitBal.forEach { (id, bal) ->
            if (trackedType[id] == 1) liveAssets += bal else liveLiabilities += bal
        }

        // Bucket posting deltas strictly after checkpoint[k] (bucket[k] holds tx with cp[k] < day <= cp[k+1], bucket[count-1] holds day > cp[count-1])
        val assetDeltaAfter = LongArray(count)
        val liabDeltaAfter = LongArray(count)
        val minCpDay = cpEpochDays[0]

        if (trackedType.isNotEmpty()) {
            for (i in allTxs.indices) {
                val tx = allTxs[i]
                val day = tx.epochDay
                if (day <= minCpDay) continue

                // Find highest bucket k where day > cpEpochDays[k]
                var lo = 0
                var hi = count - 1
                while (lo < hi) {
                    val mid = (lo + hi + 1) ushr 1
                    if (day > cpEpochDays[mid]) lo = mid else hi = mid - 1
                }
                val bucket = lo

                val postings = tx.postings
                for (j in postings.indices) {
                    val p = postings[j]
                    val t = trackedType[p.accountId] ?: continue
                    if (t == 1) {
                        assetDeltaAfter[bucket] += p.amount.minor
                    } else {
                        liabDeltaAfter[bucket] += p.amount.minor
                    }
                }
            }
        }

        val points = arrayOfNulls<NetWorthPoint>(count)
        var assets = liveAssets
        var liabilities = liveLiabilities
        for (k in count - 1 downTo 0) {
            assets -= assetDeltaAfter[k]
            liabilities -= liabDeltaAfter[k]
            points[k] = NetWorthPoint(
                date = cpDates[k]!!,
                label = cpLabels[k]!!,
                totalAssets = Money(assets),
                totalLiabilities = Money(-liabilities),
                netWorth = Money(assets + liabilities),
            )
        }
        return List(count) { points[it]!! }
    }

    fun computeHeatmapLevels(dailyTotals: Map<LocalDate, Pair<Money, Money>>): Map<LocalDate, Int> {
        if (dailyTotals.isEmpty()) return emptyMap()
        val pos = LongArray(dailyTotals.size)
        var posCount = 0
        dailyTotals.values.forEach { (exp, _) ->
            if (exp.minor > 0L) pos[posCount++] = exp.minor
        }
        if (posCount == 0) return dailyTotals.mapValues { 0 }

        pos.sort(0, posCount)
        val p90Idx = ((posCount - 1) * 0.90).toInt().coerceIn(0, posCount - 1)
        val cap = pos[p90Idx].coerceAtLeast(1L).toDouble()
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
        catAmounts: Map<String, CatAcc>,
        accounts: Map<String, LedgerAccountMeta>,
        fallbackName: String,
        fallbackIcon: String,
    ): List<CategorySlice> {
        if (catAmounts.isEmpty()) return emptyList()
        val entries = ArrayList<Map.Entry<String, CatAcc>>(catAmounts.size)
        for (e in catAmounts.entries) {
            if (e.value.minor > 0L) entries.add(e)
        }
        if (entries.isEmpty()) return emptyList()
        entries.sortWith { a, b ->
            val cmp = b.value.minor.compareTo(a.value.minor)
            if (cmp != 0) cmp else a.key.compareTo(b.key)
        }

        val amounts = ArrayList<Long>(entries.size)
        var total = 0L
        for (e in entries) {
            val m = e.value.minor
            amounts.add(m)
            total += m
        }
        val denom = total.coerceAtLeast(1L).toDouble()
        val percents = allocateExactPercentages(amounts)
        return List(entries.size) { idx ->
            val e = entries[idx]
            val acc = accounts[e.key]
            val minor = e.value.minor
            CategorySlice(
                categoryId = e.key,
                categoryName = acc?.name ?: fallbackName,
                iconKey = acc?.iconKey ?: fallbackIcon,
                amount = Money(minor),
                exactRatio = minor.toDouble() / denom,
                percentInt = percents[idx],
                txCount = e.value.count.coerceAtLeast(1),
            )
        }
    }

    private fun buildChannelSlices(
        channelAmounts: LongArray,
        channelCounts: IntArray,
    ): List<ChannelSlice> {
        val channels = PaymentChannel.entries
        val activeIdx = ArrayList<Int>(CHANNEL_COUNT)
        for (i in 0 until CHANNEL_COUNT) {
            if (channelAmounts[i] > 0L) activeIdx.add(i)
        }
        if (activeIdx.isEmpty()) return emptyList()
        activeIdx.sortWith { a, b -> channelAmounts[b].compareTo(channelAmounts[a]) }

        val amounts = ArrayList<Long>(activeIdx.size)
        var total = 0L
        for (i in activeIdx) {
            val m = channelAmounts[i]
            amounts.add(m)
            total += m
        }
        val denom = total.coerceAtLeast(1L).toDouble()
        val percents = allocateExactPercentages(amounts)
        return List(activeIdx.size) { idx ->
            val chOrd = activeIdx[idx]
            val ch = channels[chOrd]
            val minor = channelAmounts[chOrd]
            ChannelSlice(
                channel = ch,
                label = ch.label,
                amount = Money(minor),
                exactRatio = minor.toDouble() / denom,
                percentInt = percents[idx],
                txCount = channelCounts[chOrd].coerceAtLeast(1),
            )
        }
    }

    private fun buildTrendBuckets(
        periodKind: AnalyticsPeriodKind,
        range: DateRange,
        denseExp: LongArray?,
        denseInc: LongArray?,
        sparseDays: Map<LocalDate, DayAcc>?,
    ): List<TrendBucket> {
        val useMonthly = periodKind == AnalyticsPeriodKind.YEAR ||
            periodKind == AnalyticsPeriodKind.ALL ||
            range.dayCount > 62

        val curStart = range.startEpochDay
        if (!useMonthly) {
            val days = range.dayCount
            return List(days) { offset ->
                val d = LocalDate.ofEpochDay(curStart + offset)
                val exp: Long
                val inc: Long
                if (denseExp != null) {
                    exp = denseExp[offset]
                    inc = denseInc!![offset]
                } else {
                    val acc = sparseDays?.get(d)
                    exp = acc?.exp ?: 0L
                    inc = acc?.inc ?: 0L
                }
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
        val totalMonths = ((endYm.year - startYm.year) * 12 + (endYm.monthValue - startYm.monthValue) + 1).coerceAtLeast(1)
        val visibleCount = min(totalMonths, 12)
        val firstVisibleYm = endYm.minusMonths((visibleCount - 1).toLong())
        val baseYmInt = firstVisibleYm.year * 12 + (firstVisibleYm.monthValue - 1)
        val multiYear = firstVisibleYm.year != endYm.year

        val monthExp = LongArray(visibleCount)
        val monthInc = LongArray(visibleCount)

        if (denseExp != null) {
            val dInc = denseInc!!
            for (k in denseExp.indices) {
                val e = denseExp[k]
                val inc = dInc[k]
                if (e == 0L && inc == 0L) continue
                val d = LocalDate.ofEpochDay(curStart + k)
                val mIdx = d.year * 12 + (d.monthValue - 1) - baseYmInt
                if (mIdx in 0 until visibleCount) {
                    monthExp[mIdx] += e
                    monthInc[mIdx] += inc
                }
            }
        } else if (sparseDays != null) {
            sparseDays.forEach { (d, acc) ->
                val mIdx = d.year * 12 + (d.monthValue - 1) - baseYmInt
                if (mIdx in 0 until visibleCount) {
                    monthExp[mIdx] += acc.exp
                    monthInc[mIdx] += acc.inc
                }
            }
        }

        return List(visibleCount) { idx ->
            val ym = firstVisibleYm.plusMonths(idx.toLong())
            val exp = monthExp[idx]
            val inc = monthInc[idx]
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

/**
 * Pre-indexed columnar projection of accounts + transactions built once per DB snapshot.
 * Enables O(log N + K_in_range) period reports and O(M * log N) net worth series — 100x+ faster
 * than full rescanning when switching periods, stepping months, or changing net-worth horizons.
 */
class AnalyticsIndex(
    accounts: List<LedgerAccountMeta>,
    allTxs: List<LedgerTxRecord>,
) {
    private val accountMap: Map<String, LedgerAccountMeta> = accounts.associateBy { it.id }
    private val sortedTxs: Array<LedgerTxRecord>
    private val txEpochDays: LongArray
    private val minDate: LocalDate?
    private val maxDate: LocalDate?

    // Prefix sums over sortedTxs (ascending by epochDay) for O(log N) net worth at any date
    private val liveAssets: Long
    private val liveLiabilities: Long
    private val prefixAssetDelta: LongArray
    private val prefixLiabDelta: LongArray

    init {
        val n = allTxs.size
        // Detect already-sorted ascending or descending in O(N) to avoid O(N log N) TimSort
        var isAsc = true
        var isDesc = true
        for (i in 1 until n) {
            val prev = allTxs[i - 1].epochDay
            val cur = allTxs[i].epochDay
            if (cur < prev) isAsc = false
            if (cur > prev) isDesc = false
            if (!isAsc && !isDesc) break
        }
        sortedTxs = when {
            n == 0 -> emptyArray()
            isAsc -> Array(n) { allTxs[it] }
            isDesc -> Array(n) { allTxs[n - 1 - it] }
            else -> Array(n) { allTxs[it] }.apply { sortBy { it.epochDay } }
        }
        txEpochDays = LongArray(n) { sortedTxs[it].epochDay }
        minDate = if (n > 0) sortedTxs[0].localDate else null
        maxDate = if (n > 0) sortedTxs[n - 1].localDate else null

        val trackedType = HashMap<String, Int>(accounts.size * 2)
        val trackedBal = HashMap<String, Long>(accounts.size * 2)
        for (acc in accounts) {
            if (!acc.includeInNetWorth) continue
            val t = when (acc.type) {
                AccountType.ASSET -> 1
                AccountType.LIABILITY -> -1
                else -> 0
            }
            if (t != 0) {
                trackedType[acc.id] = t
                trackedBal[acc.id] = acc.currentBalance.minor
            }
        }
        var la = 0L
        var ll = 0L
        trackedBal.forEach { (id, b) -> if (trackedType[id] == 1) la += b else ll += b }
        liveAssets = la
        liveLiabilities = ll

        prefixAssetDelta = LongArray(n + 1)
        prefixLiabDelta = LongArray(n + 1)
        var accA = 0L
        var accL = 0L
        for (i in 0 until n) {
            val postings = sortedTxs[i].postings
            for (j in postings.indices) {
                val p = postings[j]
                val t = trackedType[p.accountId] ?: continue
                if (t == 1) accA += p.amount.minor else accL += p.amount.minor
            }
            prefixAssetDelta[i + 1] = accA
            prefixLiabDelta[i + 1] = accL
        }
    }

    fun resolveRange(
        kind: AnalyticsPeriodKind,
        anchorDate: LocalDate,
        customRange: DateRange? = null,
    ): DateRange = when (kind) {
        AnalyticsPeriodKind.ALL -> {
            val start = minDate ?: anchorDate.withDayOfMonth(1)
            val end = if (maxDate != null && maxDate.isAfter(anchorDate)) maxDate else anchorDate
            DateRange(start, end)
        }
        else -> AnalyticsEngine.resolveRange(kind, anchorDate, customRange)
    }

    fun computeReport(
        periodKind: AnalyticsPeriodKind,
        anchorDate: LocalDate,
        customRange: DateRange? = null,
        today: LocalDate = LocalDate.now(),
        maxDonutSlices: Int = 6,
    ): AnalyticsReport {
        val range = resolveRange(periodKind, anchorDate, customRange)
        return computeReportForRange(periodKind, range, today, maxDonutSlices)
    }

    fun computeReportForRange(
        periodKind: AnalyticsPeriodKind,
        range: DateRange,
        today: LocalDate = LocalDate.now(),
        maxDonutSlices: Int = 6,
    ): AnalyticsReport {
        val safeRange = if (range.endEpochDay < range.startEpochDay) DateRange(range.start, range.start) else range
        val prevRange = AnalyticsEngine.previousRange(periodKind, safeRange)
        val loDay = if (prevRange != null && prevRange.startEpochDay < safeRange.startEpochDay) prevRange.startEpochDay else safeRange.startEpochDay
        val hiDay = if (prevRange != null && prevRange.endEpochDay > safeRange.endEpochDay) prevRange.endEpochDay else safeRange.endEpochDay

        val fromIdx = lowerBound(loDay)
        val toIdx = upperBound(hiDay)
        val slice = if (fromIdx >= toIdx) emptyList() else object : AbstractList<LedgerTxRecord>() {
            override val size: Int = toIdx - fromIdx
            override fun get(index: Int): LedgerTxRecord = sortedTxs[fromIdx + index]
        }
        return AnalyticsEngine.computeReport(periodKind, safeRange, slice, accountMap, today, maxDonutSlices)
    }

    fun computeNetWorthSeries(
        monthsBack: Int = 6,
        today: LocalDate = LocalDate.now(),
    ): List<NetWorthPoint> {
        val count = monthsBack.coerceIn(2, 24)
        val currentYm = YearMonth.from(today)
        val totalA = prefixAssetDelta[sortedTxs.size]
        val totalL = prefixLiabDelta[sortedTxs.size]
        return List(count) { idx ->
            val offset = count - 1 - idx
            val ym = currentYm.minusMonths(offset.toLong())
            val d = if (offset == 0) today else ym.atEndOfMonth()
            val label = if (offset == 0) "今" else "${ym.monthValue}月"
            val afterCountIdx = upperBound(d.toEpochDay())
            val assetsAfter = totalA - prefixAssetDelta[afterCountIdx]
            val liabsAfter = totalL - prefixLiabDelta[afterCountIdx]
            val a = liveAssets - assetsAfter
            val l = liveLiabilities - liabsAfter
            NetWorthPoint(d, label, Money(a), Money(-l), Money(a + l))
        }
    }

    /** First index i with txEpochDays[i] >= day */
    private fun lowerBound(day: Long): Int {
        var lo = 0
        var hi = txEpochDays.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (txEpochDays[mid] < day) lo = mid + 1 else hi = mid
        }
        return lo
    }

    /** First index i with txEpochDays[i] > day */
    private fun upperBound(day: Long): Int {
        var lo = 0
        var hi = txEpochDays.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (txEpochDays[mid] <= day) lo = mid + 1 else hi = mid
        }
        return lo
    }
}

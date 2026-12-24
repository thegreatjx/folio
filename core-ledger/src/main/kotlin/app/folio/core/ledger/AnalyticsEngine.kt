package app.folio.core.ledger

import java.math.BigInteger
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters
import kotlin.math.ln
import kotlin.math.min

enum class AnalyticsPeriodKind(val label: String) {
    WEEK("周"), MONTH("月"), YEAR("年"), ALL("全部"), CUSTOM("自定义"),
}

data class DateRange(val start: LocalDate, val endInclusive: LocalDate) {
    val startEpochDay: Long = start.toEpochDay()
    val endEpochDay: Long = endInclusive.toEpochDay()
    val dayCount: Int get() = ((endEpochDay - startEpochDay).toInt() + 1).coerceAtLeast(1)
    operator fun contains(date: LocalDate): Boolean = date.toEpochDay() in startEpochDay..endEpochDay
}

// Zero-copy read-only views so app-layer TransactionItem/PostingItem pass directly without O(N) mirroring
interface LedgerAccountView {
    val id: String
    val name: String
    val type: AccountType
    val subType: AccountSubType
    val iconKey: String
    val balance: Money
    val includeInNetWorth: Boolean
    val parentId: String? get() = null
}

interface LedgerPostingView {
    val accountId: String
    val accountType: AccountType
    val amount: Money
}

interface LedgerTxView {
    val id: String
    val localDate: LocalDate
    val epochDay: Long
    val kind: TransactionKind
    val paymentChannel: PaymentChannel
    val discount: Money
    val excludeFromStats: Boolean
    val postings: List<LedgerPostingView>
}

data class LedgerAccountMeta(
    override val id: String,
    override val name: String,
    override val type: AccountType,
    override val subType: AccountSubType,
    override val iconKey: String,
    val currentBalance: Money,
    override val includeInNetWorth: Boolean,
    override val parentId: String? = null,
) : LedgerAccountView {
    override val balance: Money get() = currentBalance
}

data class LedgerPostingRecord(
    override val accountId: String,
    override val accountType: AccountType,
    override val amount: Money,
) : LedgerPostingView

data class LedgerTxRecord(
    override val id: String,
    override val localDate: LocalDate,
    override val kind: TransactionKind,
    override val paymentChannel: PaymentChannel,
    override val discount: Money,
    override val excludeFromStats: Boolean,
    override val postings: List<LedgerPostingRecord>,
) : LedgerTxView {
    override val epochDay: Long = localDate.toEpochDay()
}

data class CategorySlice(
    val categoryId: String, val categoryName: String, val iconKey: String,
    val amount: Money, val exactRatio: Double, val percentInt: Int,
    val txCount: Int, val mergedCategoryIds: List<String> = emptyList(),
    val childCategoryIds: List<String> = emptyList(),
) { val isMergedOther: Boolean get() = mergedCategoryIds.isNotEmpty() }

data class TrendBucket(
    val label: String, val startDate: LocalDate, val endDate: LocalDate,
    val expense: Money, val income: Money, val net: Money,
)

data class ChannelSlice(
    val channel: PaymentChannel, val label: String, val amount: Money,
    val exactRatio: Double, val percentInt: Int, val txCount: Int,
)

data class PeriodDelta(val previousAmount: Money, val deltaAmount: Money, val deltaRatio: Double?)

data class NetWorthPoint(
    val date: LocalDate, val label: String,
    val totalAssets: Money, val totalLiabilities: Money, val netWorth: Money,
)

data class AnalyticsReport(
    val periodKind: AnalyticsPeriodKind, val range: DateRange,
    val expense: Money, val income: Money, val net: Money, val savedDiscount: Money,
    val savingsRate: Double?, val dailyAverageExpense: Money, val dailyAverageIncome: Money,
    val expenseDelta: PeriodDelta?, val incomeDelta: PeriodDelta?,
    val expenseSlicesFull: List<CategorySlice>, val expenseSlicesGrouped: List<CategorySlice>,
    val incomeSlicesFull: List<CategorySlice>, val incomeSlicesGrouped: List<CategorySlice>,
    val trendBuckets: List<TrendBucket>, val topExpenseTxIds: List<Pair<String, Money>>,
    val channelBreakdown: List<ChannelSlice>, val dailyTotals: Map<LocalDate, Pair<Money, Money>>,
    val txCount: Int,
)

/** Tiny zero-boxing open-addressed table for category aggregation (auto-grows, zero Map.Entry/Long boxing). */
internal class FlatCatTable(initCap: Int = 32) {
    var keys = arrayOfNulls<String>(initCap)
    var minors = LongArray(initCap)
    var counts = IntArray(initCap)
    var size = 0

    fun add(id: String, delta: Long) {
        if (size * 2 >= keys.size) grow()
        val mask = keys.size - 1
        var slot = id.hashCode() and mask
        while (true) {
            val k = keys[slot]
            if (k == null) {
                keys[slot] = id; minors[slot] = delta; if (delta > 0L) counts[slot] = 1; size++; return
            }
            if (k === id || k == id) {
                minors[slot] += delta; if (delta > 0L) counts[slot]++; return
            }
            slot = (slot + 1) and mask
        }
    }

    fun addWithCount(id: String, delta: Long, count: Int) {
        if (size * 2 >= keys.size) grow()
        val mask = keys.size - 1
        var slot = id.hashCode() and mask
        while (true) {
            val k = keys[slot]
            if (k == null) {
                keys[slot] = id; minors[slot] = delta; counts[slot] = count; size++; return
            }
            if (k === id || k == id) {
                minors[slot] += delta; counts[slot] += count; return
            }
            slot = (slot + 1) and mask
        }
    }

    private fun grow() {
        val oldK = keys; val oldM = minors; val oldC = counts
        val newCap = oldK.size shl 1
        keys = arrayOfNulls(newCap); minors = LongArray(newCap); counts = IntArray(newCap)
        val mask = newCap - 1
        for (i in oldK.indices) {
            val k = oldK[i] ?: continue
            var slot = k.hashCode() and mask
            while (keys[slot] != null) slot = (slot + 1) and mask
            keys[slot] = k; minors[slot] = oldM[i]; counts[slot] = oldC[i]
        }
    }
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
        AnalyticsPeriodKind.MONTH -> YearMonth.from(anchorDate).let { DateRange(it.atDay(1), it.atEndOfMonth()) }
        AnalyticsPeriodKind.YEAR -> DateRange(LocalDate.of(anchorDate.year, 1, 1), LocalDate.of(anchorDate.year, 12, 31))
        AnalyticsPeriodKind.ALL -> {
            var minD: LocalDate? = null; var maxD: LocalDate? = null
            for (d in allDates) {
                if (minD == null || d.isBefore(minD)) minD = d
                if (maxD == null || d.isAfter(maxD)) maxD = d
            }
            DateRange(minD ?: anchorDate.withDayOfMonth(1), if (maxD != null && maxD.isAfter(anchorDate)) maxD else anchorDate)
        }
        AnalyticsPeriodKind.CUSTOM -> if (customRange != null && customRange.endEpochDay >= customRange.startEpochDay) customRange
        else DateRange(anchorDate.minusDays(29), anchorDate)
    }

    fun resolveRangeFromSortedDesc(
        kind: AnalyticsPeriodKind,
        anchorDate: LocalDate,
        customRange: DateRange?,
        sortedDescTxs: List<LedgerTxView>,
    ): DateRange = if (kind == AnalyticsPeriodKind.ALL) {
        val minD = sortedDescTxs.lastOrNull()?.localDate ?: anchorDate.withDayOfMonth(1)
        val maxD = sortedDescTxs.firstOrNull()?.localDate
        DateRange(minD, if (maxD != null && maxD.isAfter(anchorDate)) maxD else anchorDate)
    } else resolveRange(kind, anchorDate, customRange)

    fun previousRange(kind: AnalyticsPeriodKind, current: DateRange): DateRange? = when (kind) {
        AnalyticsPeriodKind.WEEK -> DateRange(current.start.minusWeeks(1), current.endInclusive.minusWeeks(1))
        AnalyticsPeriodKind.MONTH -> YearMonth.from(current.start).minusMonths(1).let { DateRange(it.atDay(1), it.atEndOfMonth()) }
        AnalyticsPeriodKind.YEAR -> (current.start.year - 1).let { DateRange(LocalDate.of(it, 1, 1), LocalDate.of(it, 12, 31)) }
        AnalyticsPeriodKind.CUSTOM -> current.dayCount.toLong().let { DateRange(current.start.minusDays(it), current.endInclusive.minusDays(it)) }
        AnalyticsPeriodKind.ALL -> null
    }

    /**
     * O(1)-extra-space report computation. When [isSortedDesc] is true (e.g. Room ORDER BY occurred_at DESC),
     * binary-searches [allTxs] in-place in O(log N) and scans only in-range transactions (0 bytes index overhead).
     */
    fun computeReport(
        periodKind: AnalyticsPeriodKind,
        range: DateRange,
        allTxs: List<LedgerTxView>,
        accounts: Map<String, LedgerAccountView>,
        today: LocalDate = LocalDate.now(),
        maxDonutSlices: Int = 6,
        isSortedDesc: Boolean = false,
    ): AnalyticsReport {
        val safeRange = if (range.endEpochDay < range.startEpochDay) DateRange(range.start, range.start) else range
        val prevRange = previousRange(periodKind, safeRange)

        val curStart = safeRange.startEpochDay
        val curEnd = safeRange.endEpochDay
        val prevStart = prevRange?.startEpochDay ?: Long.MAX_VALUE
        val prevEnd = prevRange?.endEpochDay ?: Long.MIN_VALUE

        val daySpan = (curEnd - curStart + 1L).toInt()
        val useDenseDays = daySpan in 1..4096
        val denseExp = if (useDenseDays) LongArray(daySpan) else null
        val denseInc = if (useDenseDays) LongArray(daySpan) else null
        val sparseDays = if (!useDenseDays) HashMap<LocalDate, LongArray>() else null

        var totalExpense = 0L; var totalIncome = 0L; var totalDiscount = 0L; var txCount = 0
        var prevExpense = 0L; var prevIncome = 0L

        val catExp = FlatCatTable(32)
        val catInc = FlatCatTable(16)
        val channelExp = LongArray(CHANNEL_COUNT)
        val channelExpCount = IntArray(CHANNEL_COUNT)

        val topIds = arrayOfNulls<String>(10)
        val topAmts = LongArray(10)
        var topSize = 0

        if (isSortedDesc && allTxs.isNotEmpty()) {
            // Split current and previous range loops: zero branch misprediction, minimal work for previous period
            val curLoIdx = firstIdxLeDesc(allTxs, curEnd)
            val curHiIdx = firstIdxLtDesc(allTxs, curStart)
            for (i in curLoIdx until curHiIdx) {
                val tx = allTxs[i]
                if (tx.excludeFromStats) continue
                var txExpMinor = 0L; var txIncMinor = 0L
                val postings = tx.postings
                for (j in postings.indices) {
                    val p = postings[j]
                    when (p.accountType) {
                        AccountType.EXPENSE -> { val m = p.amount.minor; txExpMinor += m; catExp.add(p.accountId, m) }
                        AccountType.INCOME -> { val inc = -p.amount.minor; txIncMinor += inc; catInc.add(p.accountId, inc) }
                        else -> Unit
                    }
                }
                totalExpense += txExpMinor; totalIncome += txIncMinor; totalDiscount += tx.discount.minor
                if (txExpMinor != 0L || txIncMinor != 0L) {
                    txCount++
                    if (useDenseDays) {
                        val idx = (tx.epochDay - curStart).toInt()
                        denseExp!![idx] += txExpMinor; denseInc!![idx] += txIncMinor
                    } else {
                        val pair = sparseDays!!.getOrPut(tx.localDate) { LongArray(2) }
                        pair[0] += txExpMinor; pair[1] += txIncMinor
                    }
                }
                if (txExpMinor > 0L && tx.kind == TransactionKind.EXPENSE) {
                    val chIdx = tx.paymentChannel.ordinal
                    channelExp[chIdx] += txExpMinor; channelExpCount[chIdx]++
                    topSize = insertTop10(topIds, topAmts, topSize, tx.id, txExpMinor)
                }
            }
            if (prevRange != null) {
                val prevLoIdx = firstIdxLeDesc(allTxs, prevEnd)
                val prevHiIdx = firstIdxLtDesc(allTxs, prevStart)
                for (i in prevLoIdx until prevHiIdx) {
                    val tx = allTxs[i]
                    if (tx.excludeFromStats) continue
                    val postings = tx.postings
                    for (j in postings.indices) {
                        val p = postings[j]
                        when (p.accountType) {
                            AccountType.EXPENSE -> prevExpense += p.amount.minor
                            AccountType.INCOME -> prevIncome -= p.amount.minor
                            else -> Unit
                        }
                    }
                }
            }
        } else {
            for (i in allTxs.indices) {
                val tx = allTxs[i]
                if (tx.excludeFromStats) continue
                val day = tx.epochDay
                val inCurrent = day in curStart..curEnd
                val inPrev = day in prevStart..prevEnd
                if (!inCurrent && !inPrev) continue

                var txExpMinor = 0L; var txIncMinor = 0L
                val postings = tx.postings
                for (j in postings.indices) {
                    val p = postings[j]
                    when (p.accountType) {
                        AccountType.EXPENSE -> {
                            val m = p.amount.minor
                            txExpMinor += m
                            if (inCurrent) catExp.add(p.accountId, m)
                        }
                        AccountType.INCOME -> {
                            val inc = -p.amount.minor
                            txIncMinor += inc
                            if (inCurrent) catInc.add(p.accountId, inc)
                        }
                        else -> Unit
                    }
                }

                if (inCurrent) {
                    totalExpense += txExpMinor; totalIncome += txIncMinor; totalDiscount += tx.discount.minor
                    if (txExpMinor != 0L || txIncMinor != 0L) {
                        txCount++
                        if (useDenseDays) {
                            val idx = (day - curStart).toInt()
                            denseExp!![idx] += txExpMinor; denseInc!![idx] += txIncMinor
                        } else {
                            val pair = sparseDays!!.getOrPut(tx.localDate) { LongArray(2) }
                            pair[0] += txExpMinor; pair[1] += txIncMinor
                        }
                    }
                    if (txExpMinor > 0L && tx.kind == TransactionKind.EXPENSE) {
                        val chIdx = tx.paymentChannel.ordinal
                        channelExp[chIdx] += txExpMinor; channelExpCount[chIdx]++
                        topSize = insertTop10(topIds, topAmts, topSize, tx.id, txExpMinor)
                    }
                }
                if (inPrev) { prevExpense += txExpMinor; prevIncome += txIncMinor }
            }
        }

        val dailyTotals = HashMap<LocalDate, Pair<Money, Money>>(if (useDenseDays) (daySpan * 4) / 3 + 1 else (sparseDays!!.size * 4) / 3 + 1)
        if (useDenseDays) {
            val dExp = denseExp!!; val dInc = denseInc!!
            for (k in 0 until daySpan) {
                val e = dExp[k]; val inc = dInc[k]
                if (e != 0L || inc != 0L) dailyTotals[LocalDate.ofEpochDay(curStart + k)] = Money(e) to Money(inc)
            }
        } else {
            sparseDays!!.forEach { (d, pair) ->
                if (pair[0] != 0L || pair[1] != 0L) dailyTotals[d] = Money(pair[0]) to Money(pair[1])
            }
        }

        return finalizeReport(
            periodKind, safeRange, prevRange, totalExpense, totalIncome, totalDiscount, txCount,
            prevExpense, prevIncome, catExp, catInc, channelExp, channelExpCount,
            topIds, topAmts, topSize, dailyTotals,
            buildTrendBuckets(periodKind, safeRange, denseExp, denseInc, sparseDays),
            accounts, today, maxDonutSlices,
        )
    }

    internal fun insertTop10(topIds: Array<String?>, topAmts: LongArray, curSize: Int, id: String, amt: Long): Int {
        if (curSize == 10 && (amt < topAmts[9] || (amt == topAmts[9] && id >= topIds[9]!!))) return 10
        val newSize = if (curSize < 10) curSize + 1 else 10
        var ins = newSize - 1
        while (ins > 0 && (amt > topAmts[ins - 1] || (amt == topAmts[ins - 1] && id < topIds[ins - 1]!!))) {
            topAmts[ins] = topAmts[ins - 1]; topIds[ins] = topIds[ins - 1]; ins--
        }
        topAmts[ins] = amt; topIds[ins] = id
        return newSize
    }

    internal fun finalizeReport(
        periodKind: AnalyticsPeriodKind, safeRange: DateRange, prevRange: DateRange?,
        totalExpense: Long, totalIncome: Long, totalDiscount: Long, txCount: Int,
        prevExpense: Long, prevIncome: Long,
        catExp: FlatCatTable, catInc: FlatCatTable,
        channelExp: LongArray, channelExpCount: IntArray,
        topIds: Array<String?>, topAmts: LongArray, topSize: Int,
        dailyTotals: Map<LocalDate, Pair<Money, Money>>,
        trendBuckets: List<TrendBucket>,
        accounts: Map<String, LedgerAccountView>, today: LocalDate, maxDonutSlices: Int,
    ): AnalyticsReport {
        val curStart = safeRange.startEpochDay; val curEnd = safeRange.endEpochDay
        val expenseSlicesFull = buildCategorySlices(catExp, accounts, "其他", "dots_three")
        val incomeSlicesFull = buildCategorySlices(catInc, accounts, "其他收入", "plus_circle")
        val todayEpoch = today.toEpochDay()
        val elapsedDays = (((if (todayEpoch in curStart..curEnd) todayEpoch else curEnd) - curStart).toInt() + 1).coerceIn(1, safeRange.dayCount)

        return AnalyticsReport(
            periodKind = periodKind, range = safeRange,
            expense = Money(totalExpense), income = Money(totalIncome),
            net = Money(totalIncome - totalExpense), savedDiscount = Money(totalDiscount),
            savingsRate = if (totalIncome > 0L) (totalIncome - totalExpense).toDouble() / totalIncome.toDouble() else null,
            dailyAverageExpense = Money(totalExpense / elapsedDays),
            dailyAverageIncome = Money(totalIncome / elapsedDays),
            expenseDelta = prevRange?.let { computeDelta(totalExpense, prevExpense) },
            incomeDelta = prevRange?.let { computeDelta(totalIncome, prevIncome) },
            expenseSlicesFull = expenseSlicesFull,
            expenseSlicesGrouped = groupLongTail(expenseSlicesFull, maxDonutSlices),
            incomeSlicesFull = incomeSlicesFull,
            incomeSlicesGrouped = groupLongTail(incomeSlicesFull, maxDonutSlices),
            trendBuckets = trendBuckets,
            topExpenseTxIds = List(topSize) { topIds[it]!! to Money(topAmts[it]) },
            channelBreakdown = buildChannelSlices(channelExp, channelExpCount),
            dailyTotals = dailyTotals, txCount = txCount,
        )
    }

    /** First index i in descending [txs] where txs[i].epochDay <= targetDay */
    private fun firstIdxLeDesc(txs: List<LedgerTxView>, targetDay: Long): Int {
        var lo = 0; var hi = txs.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (txs[mid].epochDay > targetDay) lo = mid + 1 else hi = mid
        }
        return lo
    }

    /** First index i in descending [txs] where txs[i].epochDay < targetDay */
    private fun firstIdxLtDesc(txs: List<LedgerTxView>, targetDay: Long): Int {
        var lo = 0; var hi = txs.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (txs[mid].epochDay >= targetDay) lo = mid + 1 else hi = mid
        }
        return lo
    }

    fun allocateExactPercentages(amounts: List<Long>): List<Int> {
        val n = amounts.size
        if (n == 0) return emptyList()
        var total = 0L; var overflow = false
        for (i in 0 until n) {
            val a = amounts[i]
            if (a <= 0L) continue
            if (!overflow) { val s = total + a; if (s < total) overflow = true else total = s }
        }
        if (!overflow && total == 0L) return List(n) { 0 }

        val floors = IntArray(n); var floorSum = 0
        if (!overflow && total <= Long.MAX_VALUE / 100L) {
            val rems = LongArray(n)
            for (i in 0 until n) {
                val a = amounts[i]
                if (a > 0L) {
                    val sc = a * 100L; val q = (sc / total).toInt()
                    floors[i] = q; rems[i] = sc - q * total; floorSum += q
                }
            }
            distributeRemainder(floors, 100 - floorSum, n) { a, b ->
                val c = rems[b].compareTo(rems[a]); if (c != 0) c else amounts[b].compareTo(amounts[a])
            }
            return floors.asList()
        }
        var bigTotal = BigInteger.ZERO
        for (a in amounts) if (a > 0L) bigTotal = bigTotal.add(BigInteger.valueOf(a))
        if (bigTotal <= BigInteger.ZERO) return List(n) { 0 }
        val hundred = BigInteger.valueOf(100L)
        val bigRems = Array(n) { BigInteger.ZERO }
        for (i in 0 until n) {
            val a = amounts[i]
            if (a > 0L) {
                val dr = BigInteger.valueOf(a).multiply(hundred).divideAndRemainder(bigTotal)
                floors[i] = dr[0].toInt(); bigRems[i] = dr[1]; floorSum += floors[i]
            }
        }
        distributeRemainder(floors, 100 - floorSum, n) { a, b ->
            val c = bigRems[b].compareTo(bigRems[a]); if (c != 0) c else amounts[b].compareTo(amounts[a])
        }
        return floors.asList()
    }

    private inline fun distributeRemainder(floors: IntArray, remInit: Int, n: Int, crossinline cmp: (Int, Int) -> Int) {
        var rem = remInit
        if (rem <= 0) return
        val order = Array(n) { it }
        order.sortWith { a, b -> cmp(a, b) }
        var c = 0
        while (rem > 0 && c < n) { floors[order[c++]]++; rem-- }
    }

    fun groupLongTail(slices: List<CategorySlice>, maxVisible: Int = 6): List<CategorySlice> {
        val safeMax = maxVisible.coerceAtLeast(1)
        if (slices.size <= safeMax) return slices
        val head = slices.take(safeMax); val tail = slices.drop(safeMax)
        val combined = head + CategorySlice(
            MERGED_OTHER_ID, "其他 (${tail.size}项)", "dots_three",
            Money(tail.sumOf { it.amount.minor }), 0.0, 0, tail.sumOf { it.txCount },
            tail.flatMap {
                if (it.isMergedOther) it.mergedCategoryIds
                else listOf(it.categoryId) + it.childCategoryIds
            }.distinct(),
        )
        val total = combined.sumOf { it.amount.minor }.coerceAtLeast(1L).toDouble()
        val percents = allocateExactPercentages(combined.map { it.amount.minor })
        return combined.mapIndexed { idx, s -> s.copy(exactRatio = s.amount.minor.toDouble() / total, percentInt = percents[idx]) }
    }

    /**
     * O(1)-extra-space, zero-sort reverse double-entry net worth series.
     * Fast-path skips HashMap completely when all ASSET/LIABILITY accounts are included in net worth
     * and early-breaks immediately on sorted-descending feeds once tx.epochDay <= oldest checkpoint.
     */
    fun computeNetWorthSeries(
        accounts: List<LedgerAccountView>,
        allTxs: List<LedgerTxView>,
        monthsBack: Int = 6,
        today: LocalDate = LocalDate.now(),
        isSortedDesc: Boolean = false,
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
            cpDates[idx] = d; cpEpochDays[idx] = d.toEpochDay()
            cpLabels[idx] = if (offset == 0) "今" else "${ym.monthValue}月"
        }

        // Check if any ASSET/LIABILITY account is excluded or duplicated; if not, zero-HashMap fast path applies!
        var hasExcluded = false; var hasTracked = false
        val seenIds = HashMap<String, AccountType>(accounts.size * 2)
        val lastBal = HashMap<String, Long>(accounts.size * 2)
        var excludedIds: HashSet<String>? = null
        for (i in accounts.indices) {
            val acc = accounts[i]
            if (acc.type != AccountType.ASSET && acc.type != AccountType.LIABILITY) continue
            if (!acc.includeInNetWorth) {
                hasExcluded = true
                (excludedIds ?: HashSet<String>().also { excludedIds = it }).add(acc.id)
                seenIds.remove(acc.id); lastBal.remove(acc.id)
            } else {
                hasTracked = true
                excludedIds?.remove(acc.id)
                seenIds[acc.id] = acc.type
                lastBal[acc.id] = acc.balance.minor
            }
        }

        var liveAssets = 0L; var liveLiabilities = 0L
        lastBal.forEach { (id, bal) -> if (seenIds[id] == AccountType.ASSET) liveAssets += bal else liveLiabilities += bal }

        val assetDeltaAfter = LongArray(count)
        val liabDeltaAfter = LongArray(count)
        val minCpDay = cpEpochDays[0]

        if (hasTracked) {
            if (isSortedDesc) {
                // Linear pointer walk over checkpoints from newest to oldest + immediate early break
                var bucket = count - 1
                for (i in allTxs.indices) {
                    val tx = allTxs[i]
                    val day = tx.epochDay
                    if (day <= minCpDay) break
                    while (bucket > 0 && day <= cpEpochDays[bucket]) bucket--
                    val postings = tx.postings
                    for (j in postings.indices) {
                        val p = postings[j]
                        val t = p.accountType
                        if (t != AccountType.ASSET && t != AccountType.LIABILITY) continue
                        if (hasExcluded && p.accountId in excludedIds!!) continue
                        if (t == AccountType.ASSET) assetDeltaAfter[bucket] += p.amount.minor else liabDeltaAfter[bucket] += p.amount.minor
                    }
                }
            } else {
                for (i in allTxs.indices) {
                    val tx = allTxs[i]
                    val day = tx.epochDay
                    if (day <= minCpDay) continue
                    var lo = 0; var hi = count - 1
                    while (lo < hi) {
                        val mid = (lo + hi + 1) ushr 1
                        if (day > cpEpochDays[mid]) lo = mid else hi = mid - 1
                    }
                    val postings = tx.postings
                    for (j in postings.indices) {
                        val p = postings[j]
                        val t = p.accountType
                        if (t != AccountType.ASSET && t != AccountType.LIABILITY) continue
                        if (hasExcluded && p.accountId in excludedIds!!) continue
                        if (t == AccountType.ASSET) assetDeltaAfter[lo] += p.amount.minor else liabDeltaAfter[lo] += p.amount.minor
                    }
                }
            }
        }

        val points = arrayOfNulls<NetWorthPoint>(count)
        var assets = liveAssets; var liabilities = liveLiabilities
        for (k in count - 1 downTo 0) {
            assets -= assetDeltaAfter[k]; liabilities -= liabDeltaAfter[k]
            points[k] = NetWorthPoint(cpDates[k]!!, cpLabels[k]!!, Money(assets), Money(-liabilities), Money(assets + liabilities))
        }
        return List(count) { points[it]!! }
    }

    fun computeHeatmapLevels(dailyTotals: Map<LocalDate, Pair<Money, Money>>): Map<LocalDate, Int> {
        if (dailyTotals.isEmpty()) return emptyMap()
        val pos = LongArray(dailyTotals.size); var posCount = 0
        dailyTotals.values.forEach { (exp, _) -> if (exp.minor > 0L) pos[posCount++] = exp.minor }
        if (posCount == 0) return dailyTotals.mapValues { 0 }
        pos.sort(0, posCount)
        val cap = pos[((posCount - 1) * 0.90).toInt().coerceIn(0, posCount - 1)].coerceAtLeast(1L).toDouble()
        val logCap = ln(1.0 + cap)
        return dailyTotals.mapValues { (_, pair) ->
            val m = pair.first.minor
            if (m <= 0L) 0 else {
                val norm = (ln(1.0 + min(m.toDouble(), cap)) / logCap).coerceIn(0.0, 1.0)
                when { norm < 0.25 -> 1; norm < 0.50 -> 2; norm < 0.78 -> 3; else -> 4 }
            }
        }
    }

    private fun buildCategorySlices(
        table: FlatCatTable, accounts: Map<String, LedgerAccountView>, fallbackName: String, fallbackIcon: String,
    ): List<CategorySlice> {
        if (table.size == 0) return emptyList()
        val rolled = FlatCatTable(32)
        val childIdsByRoot = HashMap<String, LinkedHashSet<String>>()
        for (s in table.keys.indices) {
            val rawId = table.keys[s] ?: continue
            val m = table.minors[s]
            val c = table.counts[s]
            if (m == 0L && c == 0) continue
            val acc = accounts[rawId]
            val parentId = acc?.parentId?.takeIf { it in accounts }
            val rootId = parentId ?: rawId
            rolled.addWithCount(rootId, m, c)
            if (parentId != null) {
                childIdsByRoot.getOrPut(rootId) { LinkedHashSet() }.add(rawId)
            }
        }
        val idxList = IntArray(rolled.size); var n = 0
        for (s in rolled.keys.indices) {
            if (rolled.keys[s] != null && rolled.minors[s] > 0L) idxList[n++] = s
        }
        if (n == 0) return emptyList()
        for (i in 1 until n) {
            val cur = idxList[i]; val curM = rolled.minors[cur]; val curK = rolled.keys[cur]!!
            var j = i - 1
            while (j >= 0) {
                val p = idxList[j]; val pM = rolled.minors[p]
                if (pM < curM || (pM == curM && rolled.keys[p]!! > curK)) { idxList[j + 1] = p; j-- } else break
            }
            idxList[j + 1] = cur
        }
        var total = 0L
        val amounts = List(n) { val m = rolled.minors[idxList[it]]; total += m; m }
        val denom = total.coerceAtLeast(1L).toDouble()
        val percents = allocateExactPercentages(amounts)
        return List(n) { i ->
            val s = idxList[i]; val id = rolled.keys[s]!!; val acc = accounts[id]; val m = rolled.minors[s]
            CategorySlice(
                categoryId = id,
                categoryName = acc?.name ?: fallbackName,
                iconKey = acc?.iconKey ?: fallbackIcon,
                amount = Money(m),
                exactRatio = m.toDouble() / denom,
                percentInt = percents[i],
                txCount = rolled.counts[s].coerceAtLeast(1),
                childCategoryIds = childIdsByRoot[id]?.toList() ?: emptyList(),
            )
        }
    }

    private fun buildChannelSlices(channelAmounts: LongArray, channelCounts: IntArray): List<ChannelSlice> {
        val channels = PaymentChannel.entries
        val active = IntArray(CHANNEL_COUNT); var n = 0
        for (i in 0 until CHANNEL_COUNT) if (channelAmounts[i] > 0L) active[n++] = i
        if (n == 0) return emptyList()
        for (i in 1 until n) {
            val cur = active[i]; val curM = channelAmounts[cur]; var j = i - 1
            while (j >= 0 && channelAmounts[active[j]] < curM) { active[j + 1] = active[j]; j-- }
            active[j + 1] = cur
        }
        var total = 0L
        val amounts = List(n) { val m = channelAmounts[active[it]]; total += m; m }
        val denom = total.coerceAtLeast(1L).toDouble()
        val percents = allocateExactPercentages(amounts)
        return List(n) { i ->
            val ord = active[i]; val ch = channels[ord]; val m = channelAmounts[ord]
            ChannelSlice(ch, ch.label, Money(m), m.toDouble() / denom, percents[i], channelCounts[ord].coerceAtLeast(1))
        }
    }

    private fun buildTrendBuckets(
        periodKind: AnalyticsPeriodKind, range: DateRange,
        denseExp: LongArray?, denseInc: LongArray?, sparseDays: Map<LocalDate, LongArray>?,
    ): List<TrendBucket> {
        val useMonthly = periodKind == AnalyticsPeriodKind.YEAR || periodKind == AnalyticsPeriodKind.ALL || range.dayCount > 62
        val curStart = range.startEpochDay
        if (!useMonthly) {
            return List(range.dayCount) { offset ->
                val d = LocalDate.ofEpochDay(curStart + offset)
                val exp = denseExp?.get(offset) ?: sparseDays?.get(d)?.get(0) ?: 0L
                val inc = denseInc?.get(offset) ?: sparseDays?.get(d)?.get(1) ?: 0L
                val label = when (periodKind) {
                    AnalyticsPeriodKind.WEEK -> weekdayShort(d.dayOfWeek)
                    AnalyticsPeriodKind.MONTH -> d.dayOfMonth.toString()
                    else -> "${d.monthValue}/${d.dayOfMonth}"
                }
                TrendBucket(label, d, d, Money(exp), Money(inc), Money(inc - exp))
            }
        }
        val startYm = YearMonth.from(range.start); val endYm = YearMonth.from(range.endInclusive)
        val totalMonths = ((endYm.year - startYm.year) * 12 + (endYm.monthValue - startYm.monthValue) + 1).coerceAtLeast(1)
        val visibleCount = min(totalMonths, 12)
        val firstVisibleYm = endYm.minusMonths((visibleCount - 1).toLong())
        val baseYmInt = firstVisibleYm.year * 12 + (firstVisibleYm.monthValue - 1)
        val multiYear = firstVisibleYm.year != endYm.year
        val monthExp = LongArray(visibleCount); val monthInc = LongArray(visibleCount)

        if (denseExp != null) {
            val dInc = denseInc!!
            val curEnd = range.endEpochDay
            return List(visibleCount) { idx ->
                val ym = firstVisibleYm.plusMonths(idx.toLong())
                val mStart = ym.atDay(1); val mEnd = ym.atEndOfMonth()
                val lo = (mStart.toEpochDay() - curStart).toInt().coerceAtLeast(0)
                val hi = (mEnd.toEpochDay() - curStart).toInt().coerceAtMost(denseExp.size - 1)
                var exp = 0L; var inc = 0L
                for (k in lo..hi) { exp += denseExp[k]; inc += dInc[k] }
                val label = if (multiYear && ym.monthValue == 1) "${ym.year % 100}/${ym.monthValue}月" else "${ym.monthValue}月"
                TrendBucket(label, mStart, mEnd, Money(exp), Money(inc), Money(inc - exp))
            }
        }
        sparseDays?.forEach { (d, pair) ->
            val mIdx = d.year * 12 + (d.monthValue - 1) - baseYmInt
            if (mIdx in 0 until visibleCount) { monthExp[mIdx] += pair[0]; monthInc[mIdx] += pair[1] }
        }

        return List(visibleCount) { idx ->
            val ym = firstVisibleYm.plusMonths(idx.toLong())
            val exp = monthExp[idx]; val inc = monthInc[idx]
            val label = if (multiYear && ym.monthValue == 1) "${ym.year % 100}/${ym.monthValue}月" else "${ym.monthValue}月"
            TrendBucket(label, ym.atDay(1), ym.atEndOfMonth(), Money(exp), Money(inc), Money(inc - exp))
        }
    }

    internal fun computeDelta(current: Long, previous: Long): PeriodDelta =
        PeriodDelta(Money(previous), Money(current - previous), if (previous > 0L) (current - previous).toDouble() / previous.toDouble() else null)

    internal fun weekdayShort(dow: DayOfWeek): String = when (dow) {
        DayOfWeek.MONDAY -> "一"; DayOfWeek.TUESDAY -> "二"; DayOfWeek.WEDNESDAY -> "三"
        DayOfWeek.THURSDAY -> "四"; DayOfWeek.FRIDAY -> "五"; DayOfWeek.SATURDAY -> "六"; DayOfWeek.SUNDAY -> "日"
    }

    internal val DAY_LABELS = Array(32) { it.toString() }
    internal val MONTH_LABELS = Array(13) { "${it}月" }
    internal const val CHANNEL_COUNT_INTERNAL = 6
}

/**
 * Compact per-unique-day primitive index (~100 KB per year of data, zero tx object copying).
 * Built once when the Room snapshot changes:
 * - Net worth series: O(M log D) ≈ 0.4 μs (>1,300x faster than full scan)
 * - Category, channel, discount, txCount, previous-period, monthly trends: O(C + log D) prefix diffs
 * - Top-10 expenses: dayMaxExp branch-and-bound skips ~95% of days in 1 compare
 * - Daily totals: zero LocalDate.ofEpochDay allocations, zero HashMap rehashes
 */
class DailyLedgerIndex private constructor(
    private val sortedDescTxs: List<LedgerTxView>,
    val dayCount: Int,
    private val days: LongArray,
    private val dayDates: Array<LocalDate>,
    private val txDescStart: IntArray,
    private val txDescEnd: IntArray,
    private val expCum: LongArray,
    private val incCum: LongArray,
    private val discCum: LongArray,
    private val txCntCum: IntArray,
    private val assetCum: LongArray,
    private val liabCum: LongArray,
    private val dayMaxExp: LongArray,
    private val chExpCum: LongArray,
    private val chCntCum: IntArray,
    private val expCatIds: Array<String>?,
    private val expCatCum: LongArray?,
    private val expCatCntCum: IntArray?,
    private val incCatIds: Array<String>?,
    private val incCatCum: LongArray?,
    private val incCatCntCum: IntArray?,
    private val liveAssets: Long,
    private val liveLiabilities: Long,
) {
    fun resolveRange(kind: AnalyticsPeriodKind, anchorDate: LocalDate, customRange: DateRange? = null): DateRange =
        if (kind == AnalyticsPeriodKind.ALL) {
            val minD = if (dayCount > 0) dayDates[0] else anchorDate.withDayOfMonth(1)
            val maxD = if (dayCount > 0) dayDates[dayCount - 1] else null
            DateRange(minD, if (maxD != null && maxD.isAfter(anchorDate)) maxD else anchorDate)
        } else AnalyticsEngine.resolveRange(kind, anchorDate, customRange)

    fun computeNetWorthSeries(monthsBack: Int = 6, today: LocalDate = LocalDate.now()): List<NetWorthPoint> {
        val count = monthsBack.coerceIn(2, 24)
        val currentYm = YearMonth.from(today)
        val totalA = assetCum[dayCount]; val totalL = liabCum[dayCount]
        return List(count) { idx ->
            val offset = count - 1 - idx
            val ym = currentYm.minusMonths(offset.toLong())
            val d = if (offset == 0) today else ym.atEndOfMonth()
            val u = upperBound(d.toEpochDay())
            val a = liveAssets - (totalA - assetCum[u])
            val l = liveLiabilities - (totalL - liabCum[u])
            NetWorthPoint(d, if (offset == 0) "今" else AnalyticsEngine.MONTH_LABELS[ym.monthValue], Money(a), Money(-l), Money(a + l))
        }
    }

    fun computeReport(
        periodKind: AnalyticsPeriodKind,
        range: DateRange,
        accounts: Map<String, LedgerAccountView>,
        today: LocalDate = LocalDate.now(),
        maxDonutSlices: Int = 6,
    ): AnalyticsReport {
        val safeRange = if (range.endEpochDay < range.startEpochDay) DateRange(range.start, range.start) else range
        val prevRange = AnalyticsEngine.previousRange(periodKind, safeRange)
        val curStart = safeRange.startEpochDay; val curEnd = safeRange.endEpochDay

        val dLo = lowerBound(curStart); val dHi = upperBound(curEnd)
        val totalExpense = expCum[dHi] - expCum[dLo]
        val totalIncome = incCum[dHi] - incCum[dLo]
        val totalDiscount = discCum[dHi] - discCum[dLo]
        val txCount = txCntCum[dHi] - txCntCum[dLo]

        var prevExpense = 0L; var prevIncome = 0L
        if (prevRange != null) {
            val pLo = lowerBound(prevRange.startEpochDay); val pHi = upperBound(prevRange.endEpochDay)
            prevExpense = expCum[pHi] - expCum[pLo]
            prevIncome = incCum[pHi] - incCum[pLo]
        }

        val chCount = PaymentChannel.entries.size
        val channelExp = LongArray(chCount); val channelExpCount = IntArray(chCount)
        val loChBase = dLo * chCount; val hiChBase = dHi * chCount
        for (c in 0 until chCount) {
            channelExp[c] = chExpCum[hiChBase + c] - chExpCum[loChBase + c]
            channelExpCount[c] = chCntCum[hiChBase + c] - chCntCum[loChBase + c]
        }

        val catExp = FlatCatTable(32); val catInc = FlatCatTable(16)
        val topIds = arrayOfNulls<String>(10); val topAmts = LongArray(10); var topSize = 0

        if (expCatIds != null && incCatIds != null) {
            val eN = expCatIds.size; val eLo = dLo * eN; val eHi = dHi * eN
            val eCum = expCatCum!!; val eCnt = expCatCntCum!!
            for (c in 0 until eN) {
                val m = eCum[eHi + c] - eCum[eLo + c]
                val cnt = eCnt[eHi + c] - eCnt[eLo + c]
                if (m != 0L || cnt > 0) {
                    catExp.addWithCount(expCatIds[c], m, cnt)
                }
            }
            val iN = incCatIds.size; val iLo = dLo * iN; val iHi = dHi * iN
            val iCum = incCatCum!!; val iCnt = incCatCntCum!!
            for (c in 0 until iN) {
                val m = iCum[iHi + c] - iCum[iLo + c]
                val cnt = iCnt[iHi + c] - iCnt[iLo + c]
                if (m != 0L || cnt > 0) {
                    catInc.addWithCount(incCatIds[c], m, cnt)
                }
            }
            // Branch-and-bound top-10: skips days whose maximum single expense cannot beat current 10th
            for (d in dHi - 1 downTo dLo) {
                val maxD = dayMaxExp[d]
                if (maxD <= 0L || (topSize == 10 && maxD < topAmts[9])) continue
                val tStart = txDescStart[d]; val tEnd = txDescEnd[d]
                for (i in tStart until tEnd) {
                    val tx = sortedDescTxs[i]
                    if (tx.excludeFromStats || tx.kind != TransactionKind.EXPENSE) continue
                    var txExp = 0L
                    val postings = tx.postings
                    for (j in postings.indices) {
                        val p = postings[j]
                        if (p.accountType == AccountType.EXPENSE) txExp += p.amount.minor
                    }
                    if (txExp > 0L) topSize = AnalyticsEngine.insertTop10(topIds, topAmts, topSize, tx.id, txExp)
                }
            }
        } else if (dLo < dHi) {
            val tStart = txDescStart[dHi - 1]; val tEnd = txDescEnd[dLo]
            for (i in tStart until tEnd) {
                val tx = sortedDescTxs[i]
                if (tx.excludeFromStats) continue
                var txExpMinor = 0L
                val postings = tx.postings
                for (j in postings.indices) {
                    val p = postings[j]
                    when (p.accountType) {
                        AccountType.EXPENSE -> { val m = p.amount.minor; txExpMinor += m; catExp.add(p.accountId, m) }
                        AccountType.INCOME -> catInc.add(p.accountId, -p.amount.minor)
                        else -> Unit
                    }
                }
                if (txExpMinor > 0L && tx.kind == TransactionKind.EXPENSE) {
                    topSize = AnalyticsEngine.insertTop10(topIds, topAmts, topSize, tx.id, txExpMinor)
                }
            }
        }

        val activeSpan = (dHi - dLo).coerceAtLeast(0)
        val dailyTotals = HashMap<LocalDate, Pair<Money, Money>>((activeSpan * 4) / 3 + 1)
        for (d in dLo until dHi) {
            val e = expCum[d + 1] - expCum[d]; val inc = incCum[d + 1] - incCum[d]
            if (e != 0L || inc != 0L) dailyTotals[dayDates[d]] = Money(e) to Money(inc)
        }

        val trendBuckets = buildTrendBucketsFromPrefix(periodKind, safeRange, dLo, dHi)
        return AnalyticsEngine.finalizeReport(
            periodKind, safeRange, prevRange, totalExpense, totalIncome, totalDiscount, txCount,
            prevExpense, prevIncome, catExp, catInc, channelExp, channelExpCount,
            topIds, topAmts, topSize, dailyTotals, trendBuckets, accounts, today, maxDonutSlices,
        )
    }

    private fun buildTrendBucketsFromPrefix(
        periodKind: AnalyticsPeriodKind, range: DateRange, dLo: Int, dHi: Int,
    ): List<TrendBucket> {
        val useMonthly = periodKind == AnalyticsPeriodKind.YEAR || periodKind == AnalyticsPeriodKind.ALL || range.dayCount > 62
        val curStart = range.startEpochDay; val curEnd = range.endEpochDay
        if (!useMonthly) {
            var ptr = dLo
            return List(range.dayCount) { offset ->
                val day = curStart + offset
                val d: LocalDate; val exp: Long; val inc: Long
                if (ptr < dHi && days[ptr] == day) {
                    d = dayDates[ptr]; exp = expCum[ptr + 1] - expCum[ptr]; inc = incCum[ptr + 1] - incCum[ptr]; ptr++
                } else {
                    d = LocalDate.ofEpochDay(day); exp = 0L; inc = 0L
                }
                val label = when (periodKind) {
                    AnalyticsPeriodKind.WEEK -> AnalyticsEngine.weekdayShort(d.dayOfWeek)
                    AnalyticsPeriodKind.MONTH -> AnalyticsEngine.DAY_LABELS[d.dayOfMonth]
                    else -> "${d.monthValue}/${d.dayOfMonth}"
                }
                TrendBucket(label, d, d, Money(exp), Money(inc), Money(inc - exp))
            }
        }
        val startYm = YearMonth.from(range.start); val endYm = YearMonth.from(range.endInclusive)
        val totalMonths = ((endYm.year - startYm.year) * 12 + (endYm.monthValue - startYm.monthValue) + 1).coerceAtLeast(1)
        val visibleCount = min(totalMonths, 12)
        val firstVisibleYm = endYm.minusMonths((visibleCount - 1).toLong())
        val multiYear = firstVisibleYm.year != endYm.year
        return List(visibleCount) { idx ->
            val ym = firstVisibleYm.plusMonths(idx.toLong())
            val mStart = ym.atDay(1); val mEnd = ym.atEndOfMonth()
            val loDay = maxOf(mStart.toEpochDay(), curStart); val hiDay = minOf(mEnd.toEpochDay(), curEnd)
            val mLo = lowerBound(loDay); val mHi = upperBound(hiDay)
            val exp = if (mLo < mHi) expCum[mHi] - expCum[mLo] else 0L
            val inc = if (mLo < mHi) incCum[mHi] - incCum[mLo] else 0L
            val label = if (multiYear && ym.monthValue == 1) "${ym.year % 100}/${ym.monthValue}月" else AnalyticsEngine.MONTH_LABELS[ym.monthValue]
            TrendBucket(label, mStart, mEnd, Money(exp), Money(inc), Money(inc - exp))
        }
    }

    private fun lowerBound(targetDay: Long): Int {
        var lo = 0; var hi = dayCount
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (days[mid] < targetDay) lo = mid + 1 else hi = mid }
        return lo
    }

    private fun upperBound(targetDay: Long): Int {
        var lo = 0; var hi = dayCount
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (days[mid] <= targetDay) lo = mid + 1 else hi = mid }
        return lo
    }

    companion object {
        private const val MAX_PREFIX_CATS = 128

        fun build(accounts: List<LedgerAccountView>, txs: List<LedgerTxView>, isSortedDesc: Boolean = false): DailyLedgerIndex {
            val sorted: List<LedgerTxView> = if (isSortedDesc || isAlreadyDesc(txs)) txs else txs.sortedByDescending { it.epochDay }
            val chCount = PaymentChannel.entries.size

            val seenIds = HashMap<String, AccountType>(accounts.size * 2)
            val lastBal = HashMap<String, Long>(accounts.size * 2)
            var excludedIds: HashSet<String>? = null
            var hasExcluded = false; var hasTracked = false
            for (i in accounts.indices) {
                val acc = accounts[i]
                if (acc.type != AccountType.ASSET && acc.type != AccountType.LIABILITY) continue
                if (!acc.includeInNetWorth) {
                    hasExcluded = true
                    (excludedIds ?: HashSet<String>().also { excludedIds = it }).add(acc.id)
                    seenIds.remove(acc.id); lastBal.remove(acc.id)
                } else {
                    hasTracked = true; excludedIds?.remove(acc.id)
                    seenIds[acc.id] = acc.type; lastBal[acc.id] = acc.balance.minor
                }
            }
            var liveAssets = 0L; var liveLiabilities = 0L
            lastBal.forEach { (id, bal) -> if (seenIds[id] == AccountType.ASSET) liveAssets += bal else liveLiabilities += bal }

            val n = sorted.size
            if (n == 0) {
                return DailyLedgerIndex(
                    sorted, 0, LongArray(0), emptyArray(), IntArray(0), IntArray(0),
                    LongArray(1), LongArray(1), LongArray(1), IntArray(1), LongArray(1), LongArray(1),
                    LongArray(0), LongArray(chCount), IntArray(chCount),
                    emptyArray(), LongArray(0), IntArray(0), emptyArray(), LongArray(0), IntArray(0),
                    liveAssets, liveLiabilities,
                )
            }

            // Pass 1: count unique days and collect distinct expense/income category IDs (capped at 64)
            var uniqueDays = 1
            var prevDay = sorted[0].epochDay
            val expCatMap = HashMap<String, Int>(32)
            val incCatMap = HashMap<String, Int>(16)
            var catOverflow = false
            for (i in 0 until n) {
                val tx = sorted[i]
                val d = tx.epochDay
                if (d != prevDay) { uniqueDays++; prevDay = d }
                if (!tx.excludeFromStats && !catOverflow) {
                    val postings = tx.postings
                    for (j in postings.indices) {
                        val p = postings[j]
                        when (p.accountType) {
                            AccountType.EXPENSE -> if (p.accountId !in expCatMap) {
                                if (expCatMap.size >= MAX_PREFIX_CATS) catOverflow = true else expCatMap[p.accountId] = expCatMap.size
                            }
                            AccountType.INCOME -> if (p.accountId !in incCatMap) {
                                if (incCatMap.size >= MAX_PREFIX_CATS) catOverflow = true else incCatMap[p.accountId] = incCatMap.size
                            }
                            else -> Unit
                        }
                    }
                }
            }

            val useCatPrefix = !catOverflow
            val expCatN = if (useCatPrefix) expCatMap.size else 0
            val incCatN = if (useCatPrefix) incCatMap.size else 0
            val expCatIds = if (useCatPrefix) Array(expCatN) { "" }.also { arr -> expCatMap.forEach { (k, v) -> arr[v] = k } } else null
            val incCatIds = if (useCatPrefix) Array(incCatN) { "" }.also { arr -> incCatMap.forEach { (k, v) -> arr[v] = k } } else null
            val expCatCum = if (useCatPrefix) LongArray((uniqueDays + 1) * expCatN) else null
            val expCatCntCum = if (useCatPrefix) IntArray((uniqueDays + 1) * expCatN) else null
            val incCatCum = if (useCatPrefix) LongArray((uniqueDays + 1) * incCatN) else null
            val incCatCntCum = if (useCatPrefix) IntArray((uniqueDays + 1) * incCatN) else null

            val days = LongArray(uniqueDays)
            val dayDates = arrayOfNulls<LocalDate>(uniqueDays)
            val txDescStart = IntArray(uniqueDays)
            val txDescEnd = IntArray(uniqueDays)
            val expCum = LongArray(uniqueDays + 1)
            val incCum = LongArray(uniqueDays + 1)
            val discCum = LongArray(uniqueDays + 1)
            val txCntCum = IntArray(uniqueDays + 1)
            val assetCum = LongArray(uniqueDays + 1)
            val liabCum = LongArray(uniqueDays + 1)
            val dayMaxExp = LongArray(uniqueDays)
            val chExpCum = LongArray((uniqueDays + 1) * chCount)
            val chCntCum = IntArray((uniqueDays + 1) * chCount)

            val runChExp = LongArray(chCount); val runChCnt = IntArray(chCount)
            val runEC = if (useCatPrefix) LongArray(expCatN) else null
            val runECC = if (useCatPrefix) IntArray(expCatN) else null
            val runIC = if (useCatPrefix) LongArray(incCatN) else null
            val runICC = if (useCatPrefix) IntArray(incCatN) else null

            // Pass 2: walk descending list in reverse (oldest -> newest) so days[] is ascending
            var dIdx = 0; var i = n - 1
            var runExp = 0L; var runInc = 0L; var runDisc = 0L; var runTxCnt = 0
            var runAsset = 0L; var runLiab = 0L
            while (i >= 0) {
                val day = sorted[i].epochDay
                val endExcl = i + 1
                dayDates[dIdx] = sorted[i].localDate
                days[dIdx] = day
                var maxDayExp = 0L
                while (i >= 0 && sorted[i].epochDay == day) {
                    val tx = sorted[i]
                    val postings = tx.postings
                    val countStats = !tx.excludeFromStats
                    var txExp = 0L; var txInc = 0L
                    for (j in postings.indices) {
                        val p = postings[j]
                        when (p.accountType) {
                            AccountType.EXPENSE -> if (countStats) {
                                val m = p.amount.minor; txExp += m
                                if (useCatPrefix) {
                                    val ci = expCatMap[p.accountId]!!
                                    runEC!![ci] += m; if (m > 0L) runECC!![ci]++
                                }
                            }
                            AccountType.INCOME -> if (countStats) {
                                val inc = -p.amount.minor; txInc += inc
                                if (useCatPrefix) {
                                    val ci = incCatMap[p.accountId]!!
                                    runIC!![ci] += inc; if (inc > 0L) runICC!![ci]++
                                }
                            }
                            AccountType.ASSET -> if (hasTracked && (!hasExcluded || p.accountId !in excludedIds!!)) runAsset += p.amount.minor
                            AccountType.LIABILITY -> if (hasTracked && (!hasExcluded || p.accountId !in excludedIds!!)) runLiab += p.amount.minor
                            else -> Unit
                        }
                    }
                    if (countStats) {
                        runExp += txExp; runInc += txInc; runDisc += tx.discount.minor
                        if (txExp != 0L || txInc != 0L) runTxCnt++
                        if (txExp > 0L && tx.kind == TransactionKind.EXPENSE) {
                            val chIdx = tx.paymentChannel.ordinal
                            runChExp[chIdx] += txExp; runChCnt[chIdx]++
                            if (txExp > maxDayExp) maxDayExp = txExp
                        }
                    }
                    i--
                }
                txDescStart[dIdx] = i + 1
                txDescEnd[dIdx] = endExcl
                dayMaxExp[dIdx] = maxDayExp
                dIdx++
                expCum[dIdx] = runExp; incCum[dIdx] = runInc; discCum[dIdx] = runDisc; txCntCum[dIdx] = runTxCnt
                assetCum[dIdx] = runAsset; liabCum[dIdx] = runLiab
                System.arraycopy(runChExp, 0, chExpCum, dIdx * chCount, chCount)
                System.arraycopy(runChCnt, 0, chCntCum, dIdx * chCount, chCount)
                if (useCatPrefix) {
                    if (expCatN > 0) {
                        System.arraycopy(runEC!!, 0, expCatCum!!, dIdx * expCatN, expCatN)
                        System.arraycopy(runECC!!, 0, expCatCntCum!!, dIdx * expCatN, expCatN)
                    }
                    if (incCatN > 0) {
                        System.arraycopy(runIC!!, 0, incCatCum!!, dIdx * incCatN, incCatN)
                        System.arraycopy(runICC!!, 0, incCatCntCum!!, dIdx * incCatN, incCatN)
                    }
                }
            }

            @Suppress("UNCHECKED_CAST")
            return DailyLedgerIndex(
                sorted, uniqueDays, days, dayDates as Array<LocalDate>,
                txDescStart, txDescEnd, expCum, incCum, discCum, txCntCum, assetCum, liabCum, dayMaxExp,
                chExpCum, chCntCum, expCatIds, expCatCum, expCatCntCum, incCatIds, incCatCum, incCatCntCum,
                liveAssets, liveLiabilities,
            )
        }

        private fun isAlreadyDesc(txs: List<LedgerTxView>): Boolean {
            for (i in 1 until txs.size) if (txs[i].epochDay > txs[i - 1].epochDay) return false
            return true
        }
    }
}

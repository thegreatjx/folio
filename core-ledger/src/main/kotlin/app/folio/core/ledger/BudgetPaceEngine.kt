package app.folio.core.ledger

import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt

data class BudgetRuleSpec(
    val id: String,
    val accountId: String?,
    val yearMonth: String,
    val limit: Money,
    val rolloverEnabled: Boolean = false,
    val effectiveFromYm: String? = null,
)

enum class BudgetPaceStatus(val label: String) {
    ON_TRACK("节奏平稳"),
    FAST("节奏偏快"),
    OVER("已超支"),
}

interface BudgetTxView : LedgerTxView {
    val excludeFromBudget: Boolean
}

data class SubcategorySpentItem(
    val accountId: String,
    val name: String,
    val iconKey: String,
    val spent: Money,
    val ratioOfParent: Float,
)

data class BudgetLineProgress(
    val accountId: String?,
    val name: String,
    val iconKey: String,
    val baseLimit: Money,
    val rolloverCarryIn: Money,
    val effectiveLimit: Money,
    val spent: Money,
    val remaining: Money,
    val ratio: Float,
    val timeProgress: Float,
    val status: BudgetPaceStatus,
    val rolloverEnabled: Boolean,
    val paceDeltaPercent: Int,
    val topSubcategorySpends: List<SubcategorySpentItem> = emptyList(),
) {
    val hasRolloverDelta: Boolean get() = !rolloverCarryIn.isZero
}

data class BudgetMonthSnapshot(
    val yearMonth: YearMonth,
    val timeProgress: Float,
    val totalBudget: BudgetLineProgress?,
    val categoryBudgets: List<BudgetLineProgress>,
    val pendingRecurringTotal: Money,
    val disposableBalance: Money?,
)

object BudgetPaceEngine {
    const val DEFAULT_PERIOD = "DEFAULT"
    private const val MAX_ROLLOVER_LOOKBACK = 12
    private const val MAX_LEGACY_ROLLOVER_LOOKBACK = 2

    fun computeTimeProgress(yearMonth: YearMonth, today: LocalDate = LocalDate.now()): Float {
        val currentYm = YearMonth.from(today)
        return when {
            yearMonth.isBefore(currentYm) -> 1f
            yearMonth.isAfter(currentYm) -> 0f
            else -> (today.dayOfMonth.toFloat() / yearMonth.lengthOfMonth().toFloat()).coerceIn(0f, 1f)
        }
    }

    fun resolveStatus(spent: Money, effectiveLimit: Money, timeProgress: Float): BudgetPaceStatus {
        if (effectiveLimit.minor <= 0L) {
            return if (spent.isPositive) BudgetPaceStatus.OVER else BudgetPaceStatus.ON_TRACK
        }
        if (spent.minor > effectiveLimit.minor) return BudgetPaceStatus.OVER
        val spendRatio = spent.minor.toDouble() / effectiveLimit.minor.toDouble()
        return if (spendRatio > timeProgress.toDouble() + 1e-6) BudgetPaceStatus.FAST else BudgetPaceStatus.ON_TRACK
    }

    fun computeMonthSnapshot(
        yearMonth: YearMonth,
        rules: List<BudgetRuleSpec>,
        accounts: Map<String, LedgerAccountView>,
        txs: List<LedgerTxView>,
        pendingRecurringTotal: Money = Money.ZERO,
        today: LocalDate = LocalDate.now(),
    ): BudgetMonthSnapshot {
        val timeProgress = computeTimeProgress(yearMonth, today)
        val rulesByAcc = rules.groupBy { it.accountId }

        val monthlyTotalExp = HashMap<YearMonth, Long>()
        val monthlyCatExp = HashMap<YearMonth, HashMap<String, Long>>()
        val activeExpenseMonths = HashSet<YearMonth>()
        val activeCatMonths = HashMap<String, HashSet<YearMonth>>()
        val earliestCatExpYm = HashMap<String, YearMonth>()
        var earliestTxYm: YearMonth? = null

        for (i in txs.indices) {
            val tx = txs[i]
            if (tx.excludeFromStats || (tx is BudgetTxView && tx.excludeFromBudget)) continue
            val ym = YearMonth.from(tx.localDate)
            val postings = tx.postings
            var txExp = 0L
            var hasExpensePosting = false
            for (j in postings.indices) {
                val p = postings[j]
                if (p.accountType == AccountType.EXPENSE) {
                    hasExpensePosting = true
                    val m = p.amount.minor
                    txExp += m
                    val catMap = monthlyCatExp.getOrPut(ym) { HashMap() }
                    catMap[p.accountId] = (catMap[p.accountId] ?: 0L) + m
                    activeCatMonths.getOrPut(p.accountId) { HashSet() }.add(ym)
                    val prevCatYm = earliestCatExpYm[p.accountId]
                    if (prevCatYm == null || ym.isBefore(prevCatYm)) {
                        earliestCatExpYm[p.accountId] = ym
                    }
                }
            }
            if (hasExpensePosting) {
                activeExpenseMonths.add(ym)
                if (earliestTxYm == null || ym.isBefore(earliestTxYm)) earliestTxYm = ym
                if (txExp != 0L) {
                    monthlyTotalExp[ym] = (monthlyTotalExp[ym] ?: 0L) + txExp
                }
            }
        }

        val childrenByParent = HashMap<String, MutableList<String>>()
        accounts.values.forEach { acc ->
            val pid = acc.parentId
            if (pid != null) childrenByParent.getOrPut(pid) { ArrayList() }.add(acc.id)
        }

        fun earliestExpenseFor(accId: String?): YearMonth? {
            if (accId == null) return earliestTxYm
            var minYm = earliestCatExpYm[accId]
            val children = childrenByParent[accId]
            if (children != null) {
                for (k in children.indices) {
                    val cYm = earliestCatExpYm[children[k]]
                    if (cYm != null && (minYm == null || cYm.isBefore(minYm))) {
                        minYm = cYm
                    }
                }
            }
            return minYm
        }

        val spentFn: (YearMonth, String?) -> Long = { ym, accId ->
            if (accId == null) {
                monthlyTotalExp[ym] ?: 0L
            } else {
                val catMap = monthlyCatExp[ym]
                var sum = catMap?.get(accId) ?: 0L
                val children = childrenByParent[accId]
                if (catMap != null && children != null) {
                    for (k in children.indices) {
                        sum += catMap[children[k]] ?: 0L
                    }
                }
                sum
            }
        }

        val hasActivityFn: (YearMonth, String?) -> Boolean = { ym, accId ->
            if (accId == null) {
                ym in activeExpenseMonths
            } else {
                activeCatMonths[accId]?.contains(ym) == true ||
                    childrenByParent[accId]?.any { activeCatMonths[it]?.contains(ym) == true } == true
            }
        }

        val totalRule = resolveEffectiveRule(rulesByAcc[null].orEmpty(), yearMonth)
        val totalProgress = totalRule?.let {
            buildLineProgress(
                accountId = null,
                name = "月度总预算",
                iconKey = "sliders",
                targetYm = yearMonth,
                accRules = rulesByAcc[null].orEmpty(),
                currentRule = it,
                earliestTxYm = earliestExpenseFor(null),
                activeExpenseMonths = activeExpenseMonths,
                hasActivityFn = hasActivityFn,
                timeProgress = timeProgress,
                spentFn = spentFn,
            )
        }

        val catIds = rulesByAcc.keys.filterNotNull()
        val targetCatMap = monthlyCatExp[yearMonth]
        val categoryLines = catIds.mapNotNull { catId ->
            val accRules = rulesByAcc[catId].orEmpty()
            val rule = resolveEffectiveRule(accRules, yearMonth) ?: return@mapNotNull null
            val acc = accounts[catId]
            val line = buildLineProgress(
                accountId = catId,
                name = acc?.name ?: "已归档分类",
                iconKey = acc?.iconKey ?: "dots_three",
                targetYm = yearMonth,
                accRules = accRules,
                currentRule = rule,
                earliestTxYm = earliestExpenseFor(catId),
                activeExpenseMonths = activeExpenseMonths,
                hasActivityFn = hasActivityFn,
                timeProgress = timeProgress,
                spentFn = spentFn,
            )
            val childIds = childrenByParent[catId]
            val topSubs = if (targetCatMap != null && !childIds.isNullOrEmpty() && line.spent.isPositive) {
                val parentMinor = line.spent.minor.toDouble()
                childIds.mapNotNull { cid ->
                    val cm = targetCatMap[cid] ?: 0L
                    if (cm <= 0L) return@mapNotNull null
                    val cAcc = accounts[cid] ?: return@mapNotNull null
                    SubcategorySpentItem(
                        accountId = cid,
                        name = cAcc.name,
                        iconKey = cAcc.iconKey,
                        spent = Money(cm),
                        ratioOfParent = (cm.toDouble() / parentMinor).toFloat().coerceIn(0f, 1f),
                    )
                }.sortedByDescending { it.spent.minor }.take(3)
            } else emptyList()
            if (topSubs.isEmpty()) line else line.copy(topSubcategorySpends = topSubs)
        }.sortedWith(compareByDescending<BudgetLineProgress> { it.ratio }.thenByDescending { it.spent.minor })

        val disposable = totalProgress?.let { it.effectiveLimit - it.spent - pendingRecurringTotal }
        return BudgetMonthSnapshot(
            yearMonth = yearMonth,
            timeProgress = timeProgress,
            totalBudget = totalProgress,
            categoryBudgets = categoryLines,
            pendingRecurringTotal = pendingRecurringTotal,
            disposableBalance = disposable,
        )
    }

    internal fun computeRolloverCarryIn(
        accountId: String?,
        targetMonth: YearMonth,
        accRules: List<BudgetRuleSpec>,
        earliestTxYm: YearMonth?,
        spentFn: (YearMonth, String?) -> Long,
        activeExpenseMonths: Set<YearMonth> = emptySet(),
        hasActivityFn: (YearMonth, String?) -> Boolean = { ym, _ -> ym in activeExpenseMonths },
    ): Money {
        val currentRule = resolveEffectiveRule(accRules, targetMonth) ?: return Money.ZERO
        if (!currentRule.rolloverEnabled) return Money.ZERO
        val currentEffectiveFrom = parseYearMonthOrNull(currentRule.effectiveFromYm)
        if (currentEffectiveFrom != null && !currentEffectiveFrom.isBefore(targetMonth)) {
            return Money.ZERO
        }

        val explicitStart = accRules
            .mapNotNull { if (it.yearMonth == DEFAULT_PERIOD) null else parseYearMonthOrNull(it.yearMonth) }
            .minOrNull()
        val earliestActivity = if (currentEffectiveFrom != null) {
            currentEffectiveFrom
        } else {
            listOfNotNull(earliestTxYm, explicitStart).minOrNull() ?: return Money.ZERO
        }
        if (!earliestActivity.isBefore(targetMonth)) return Money.ZERO

        val lookbackLimit = if (currentEffectiveFrom == null && currentRule.yearMonth == DEFAULT_PERIOD && explicitStart == null) {
            MAX_LEGACY_ROLLOVER_LOOKBACK
        } else {
            MAX_ROLLOVER_LOOKBACK
        }

        val chain = ArrayList<Pair<YearMonth, BudgetRuleSpec>>()
        var cursor = targetMonth.minusMonths(1)
        var steps = 0
        while (steps < lookbackLimit && !cursor.isBefore(earliestActivity)) {
            val rule = resolveEffectiveRule(accRules, cursor)
            if (rule == null || !rule.rolloverEnabled) break
            val ruleEffectiveFrom = parseYearMonthOrNull(rule.effectiveFromYm)
            if (ruleEffectiveFrom != null && cursor.isBefore(ruleEffectiveFrom)) break
            if (ruleEffectiveFrom == null && rule.yearMonth == DEFAULT_PERIOD && !hasActivityFn(cursor, accountId)) break
            chain.add(cursor to rule)
            cursor = cursor.minusMonths(1)
            steps++
        }
        if (chain.isEmpty()) return Money.ZERO

        var carry = 0L
        for (idx in chain.indices.reversed()) {
            val (ym, rule) = chain[idx]
            val available = rule.limit.minor + carry
            val spent = spentFn(ym, accountId)
            carry = available - spent
        }
        return Money(carry)
    }

    private fun parseYearMonthOrNull(raw: String?): YearMonth? =
        raw?.takeIf { it.isNotBlank() }?.let { runCatching { YearMonth.parse(it) }.getOrNull() }

    private fun resolveEffectiveRule(accRules: List<BudgetRuleSpec>, ym: YearMonth): BudgetRuleSpec? {
        if (accRules.isEmpty()) return null
        val ymStr = ym.toString()
        return accRules.firstOrNull { it.yearMonth == ymStr }
            ?: accRules.firstOrNull { it.yearMonth == DEFAULT_PERIOD }
    }

    private fun buildLineProgress(
        accountId: String?,
        name: String,
        iconKey: String,
        targetYm: YearMonth,
        accRules: List<BudgetRuleSpec>,
        currentRule: BudgetRuleSpec,
        earliestTxYm: YearMonth?,
        activeExpenseMonths: Set<YearMonth>,
        hasActivityFn: (YearMonth, String?) -> Boolean,
        timeProgress: Float,
        spentFn: (YearMonth, String?) -> Long,
    ): BudgetLineProgress {
        val carryIn = if (currentRule.rolloverEnabled) {
            computeRolloverCarryIn(accountId, targetYm, accRules, earliestTxYm, spentFn, activeExpenseMonths, hasActivityFn)
        } else Money.ZERO
        val effective = currentRule.limit + carryIn
        val spent = Money(spentFn(targetYm, accountId))
        val remaining = effective - spent
        val ratio = when {
            effective.minor > 0L -> (spent.minor.toDouble() / effective.minor.toDouble()).toFloat().coerceAtLeast(0f)
            spent.isPositive -> 1.25f
            else -> 0f
        }
        val status = resolveStatus(spent, effective, timeProgress)
        val deltaPct = ((ratio - timeProgress) * 100f).roundToInt()
        return BudgetLineProgress(
            accountId = accountId,
            name = name,
            iconKey = iconKey,
            baseLimit = currentRule.limit,
            rolloverCarryIn = carryIn,
            effectiveLimit = effective,
            spent = spent,
            remaining = remaining,
            ratio = ratio,
            timeProgress = timeProgress,
            status = status,
            rolloverEnabled = currentRule.rolloverEnabled,
            paceDeltaPercent = deltaPct,
        )
    }
}

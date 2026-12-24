package app.folio.core.ledger

import kotlin.math.ceil
import kotlin.math.min

data class BudgetRebalanceCandidate(
    val accountId: String,
    val name: String,
    val iconKey: String,
    val currentBaseLimit: Money,
    val currentEffectiveLimit: Money,
    val spent: Money,
    val availableSurplus: Money,
    val rolloverEnabled: Boolean,
)

data class BudgetRebalancePlan(
    val targetAccountId: String,
    val targetName: String,
    val targetBaseLimit: Money,
    val targetEffectiveLimit: Money,
    val targetSpent: Money,
    val targetRolloverEnabled: Boolean,
    val deficitAmount: Money,
    val candidates: List<BudgetRebalanceCandidate>,
    val totalAvailableSurplus: Money,
) {
    val canRebalance: Boolean get() = candidates.isNotEmpty() && totalAvailableSurplus.isPositive
}

data class BudgetRebalanceAllocation(
    val fromAccountId: String,
    val toAccountId: String,
    val transferAmount: Money,
    val fromOldBaseLimit: Money,
    val fromNewBaseLimit: Money,
    val toOldBaseLimit: Money,
    val toNewBaseLimit: Money,
    val fromRolloverEnabled: Boolean,
    val toRolloverEnabled: Boolean,
) {
    val totalPreserved: Boolean
        get() = (fromNewBaseLimit.minor + toNewBaseLimit.minor) == (fromOldBaseLimit.minor + toOldBaseLimit.minor)
}

object BudgetRebalanceEngine {
    private val MIN_RETAINED_LIMIT_MINOR = Money.ofYuan(1L).minor // ¥1.00 minimum budget floor
    private val DEFAULT_FAST_BUFFER_MINOR = Money.ofYuan(50L).minor // ¥50.00 default suggested buffer
    private val ROUND_STEP_MINOR = Money.ofYuan(10L).minor // ¥10.00 rounding step

    fun buildPlan(
        snapshot: BudgetMonthSnapshot,
        targetCategoryId: String,
    ): BudgetRebalancePlan? {
        val target = snapshot.categoryBudgets.firstOrNull { it.accountId == targetCategoryId } ?: return null
        val deficit = computeSuggestedDeficit(target, snapshot.timeProgress)
        val candidates = snapshot.categoryBudgets.mapNotNull { line ->
            val id = line.accountId ?: return@mapNotNull null
            if (id == targetCategoryId) return@mapNotNull null
            if (!line.remaining.isPositive) return@mapNotNull null
            val maxTransferFromBase = (line.baseLimit.minor - MIN_RETAINED_LIMIT_MINOR).coerceAtLeast(0L)
            val surplusMinor = min(line.remaining.minor, maxTransferFromBase)
            if (surplusMinor <= 0L) return@mapNotNull null
            BudgetRebalanceCandidate(
                accountId = id,
                name = line.name,
                iconKey = line.iconKey,
                currentBaseLimit = line.baseLimit,
                currentEffectiveLimit = line.effectiveLimit,
                spent = line.spent,
                availableSurplus = Money(surplusMinor),
                rolloverEnabled = line.rolloverEnabled,
            )
        }.sortedByDescending { it.availableSurplus.minor }

        val totalSurplus = Money(candidates.sumOf { it.availableSurplus.minor })
        return BudgetRebalancePlan(
            targetAccountId = targetCategoryId,
            targetName = target.name,
            targetBaseLimit = target.baseLimit,
            targetEffectiveLimit = target.effectiveLimit,
            targetSpent = target.spent,
            targetRolloverEnabled = target.rolloverEnabled,
            deficitAmount = deficit,
            candidates = candidates,
            totalAvailableSurplus = totalSurplus,
        )
    }

    fun computeAllocation(
        snapshot: BudgetMonthSnapshot,
        fromCategoryId: String,
        toCategoryId: String,
        transferAmount: Money,
    ): BudgetRebalanceAllocation {
        require(fromCategoryId != toCategoryId) { "调出与调入分类不能相同" }
        require(transferAmount.isPositive) { "调拨金额必须大于 0" }
        val from = snapshot.categoryBudgets.firstOrNull { it.accountId == fromCategoryId }
            ?: throw IllegalArgumentException("未找到调出分类预算")
        val to = snapshot.categoryBudgets.firstOrNull { it.accountId == toCategoryId }
            ?: throw IllegalArgumentException("未找到目标分类预算")

        val maxTransferFromBase = (from.baseLimit.minor - MIN_RETAINED_LIMIT_MINOR).coerceAtLeast(0L)
        val maxAllowed = min(from.remaining.minor.coerceAtLeast(0L), maxTransferFromBase)
        require(transferAmount.minor <= maxAllowed) {
            "调拨金额超出「${from.name}」可调余量 ${Money(maxAllowed).format()}"
        }

        val fromNew = Money(from.baseLimit.minor - transferAmount.minor)
        val toNew = Money(to.baseLimit.minor + transferAmount.minor)
        return BudgetRebalanceAllocation(
            fromAccountId = fromCategoryId,
            toAccountId = toCategoryId,
            transferAmount = transferAmount,
            fromOldBaseLimit = from.baseLimit,
            fromNewBaseLimit = fromNew,
            toOldBaseLimit = to.baseLimit,
            toNewBaseLimit = toNew,
            fromRolloverEnabled = from.rolloverEnabled,
            toRolloverEnabled = to.rolloverEnabled,
        )
    }

    fun hasRebalanceableSurplus(snapshot: BudgetMonthSnapshot, targetCategoryId: String): Boolean =
        buildPlan(snapshot, targetCategoryId)?.canRebalance == true

    private fun computeSuggestedDeficit(target: BudgetLineProgress, timeProgress: Float): Money {
        if (target.remaining.isNegative) return target.remaining.absolute
        if (target.status == BudgetPaceStatus.FAST) {
            val pace = timeProgress.coerceIn(0.15f, 1f).toDouble()
            val projected = ceil(target.spent.minor.toDouble() / pace).toLong()
            val gap = (projected - target.effectiveLimit.minor).coerceAtLeast(DEFAULT_FAST_BUFFER_MINOR)
            val roundedYuan = ((gap + ROUND_STEP_MINOR - 1L) / ROUND_STEP_MINOR) * ROUND_STEP_MINOR
            return Money(roundedYuan)
        }
        return Money(DEFAULT_FAST_BUFFER_MINOR)
    }
}

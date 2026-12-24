package app.folio.feature.budget.data

import androidx.room.withTransaction
import app.folio.core.ledger.BudgetPaceEngine
import app.folio.core.ledger.BudgetRebalanceAllocation
import app.folio.core.ledger.BudgetRuleSpec
import app.folio.core.ledger.HlcClock
import app.folio.core.ledger.LedgerEngine
import app.folio.core.ledger.Money
import app.folio.core.ledger.RecurringEngine
import app.folio.core.ledger.RecurringOccurrence
import app.folio.core.ledger.RecurringRuleSpec
import app.folio.core.ledger.TransactionSource
import app.folio.core.ledger.UuidV7
import app.folio.data.db.BudgetEntity
import app.folio.data.db.FolioDatabase
import app.folio.data.db.RecurringRuleEntity
import app.folio.data.db.SeedData
import app.folio.data.repo.FolioRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

data class SaveRecurringRuleInput(
    val id: String? = null,
    val name: String,
    val amount: Money,
    val categoryId: String,
    val accountId: String,
    val dayOfMonth: Int,
    val enabled: Boolean = true,
    val autoPost: Boolean = false,
    val startYearMonth: YearMonth = YearMonth.now(),
    val endYearMonth: YearMonth? = null,
    val note: String? = null,
)

data class AutoPostRecurringFailure(
    val ledgerId: String,
    val ruleId: String? = null,
    val ruleName: String? = null,
    val reason: String,
)

data class AutoPostRecurringResult(
    val postedCount: Int,
    val postedTxIds: List<String> = emptyList(),
    val failures: List<AutoPostRecurringFailure> = emptyList(),
) {
    val hasFailures: Boolean get() = failures.isNotEmpty()
}

class BudgetRecurringRepository(
    private val db: FolioDatabase,
    private val folioRepo: FolioRepository,
) {
    private val folioDao = db.dao()
    private val phase2Dao = db.phase2Dao()

    fun observeBudgetSpecs(ledgerId: String = SeedData.DEFAULT_LEDGER_ID): Flow<List<BudgetRuleSpec>> =
        folioDao.observeBudgets(ledgerId).map { rows ->
            rows.map {
                BudgetRuleSpec(
                    id = it.id,
                    accountId = it.accountId,
                    yearMonth = it.yearMonth,
                    limit = Money(it.limitMinor),
                    rolloverEnabled = it.rolloverEnabled,
                    effectiveFromYm = it.effectiveFromYm,
                )
            }
        }

    fun observeRecurringRules(ledgerId: String = SeedData.DEFAULT_LEDGER_ID): Flow<List<RecurringRuleSpec>> =
        phase2Dao.observeRecurringRules(ledgerId).map { rows -> rows.map { it.toSpec() } }

    private fun totalBudgetId(ledgerId: String): String =
        if (ledgerId == SeedData.DEFAULT_LEDGER_ID) "budget-total-default" else "budget-total-$ledgerId"

    private fun categoryBudgetId(ledgerId: String, categoryId: String): String =
        if (ledgerId == SeedData.DEFAULT_LEDGER_ID) "budget-cat-$categoryId-default" else "budget-cat-$ledgerId-$categoryId"

    private fun resolveEffectiveFromYm(
        existing: BudgetEntity?,
        rolloverEnabled: Boolean,
        currentYm: YearMonth,
    ): String? = when {
        existing == null || existing.deletedAt != null -> currentYm.toString()
        !existing.rolloverEnabled && rolloverEnabled -> currentYm.toString()
        else -> existing.effectiveFromYm
    }

    suspend fun saveTotalBudget(
        limit: Money,
        rolloverEnabled: Boolean,
        ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
        currentYm: YearMonth = YearMonth.now(),
    ) {
        require(limit.isPositive) { "预算金额必须大于 0" }
        val id = totalBudgetId(ledgerId)
        val existing = folioDao.findBudgetById(id)
        folioDao.upsertBudget(
            BudgetEntity(
                id = id,
                ledgerId = ledgerId,
                accountId = null,
                yearMonth = BudgetPaceEngine.DEFAULT_PERIOD,
                limitMinor = limit.minor,
                updatedHlc = HlcClock.now(),
                rolloverEnabled = rolloverEnabled,
                effectiveFromYm = resolveEffectiveFromYm(existing, rolloverEnabled, currentYm),
            ),
        )
    }

    suspend fun saveCategoryBudget(
        categoryId: String,
        limit: Money,
        rolloverEnabled: Boolean,
        ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
        currentYm: YearMonth = YearMonth.now(),
    ) {
        require(categoryId.isNotBlank()) { "请选择支出分类" }
        require(limit.isPositive) { "预算金额必须大于 0" }
        val id = categoryBudgetId(ledgerId, categoryId)
        val existing = folioDao.findBudgetById(id)
        folioDao.upsertBudget(
            BudgetEntity(
                id = id,
                ledgerId = ledgerId,
                accountId = categoryId,
                yearMonth = BudgetPaceEngine.DEFAULT_PERIOD,
                limitMinor = limit.minor,
                updatedHlc = HlcClock.now(),
                rolloverEnabled = rolloverEnabled,
                effectiveFromYm = resolveEffectiveFromYm(existing, rolloverEnabled, currentYm),
            ),
        )
    }

    suspend fun deleteTotalBudget(ledgerId: String = SeedData.DEFAULT_LEDGER_ID) {
        phase2Dao.deleteBudgetById(totalBudgetId(ledgerId))
    }

    suspend fun deleteCategoryBudget(categoryId: String, ledgerId: String = SeedData.DEFAULT_LEDGER_ID) {
        phase2Dao.deleteBudgetById(categoryBudgetId(ledgerId, categoryId))
    }

    suspend fun applyBudgetRebalance(
        allocation: BudgetRebalanceAllocation,
        ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
        currentYm: YearMonth = YearMonth.now(),
    ) {
        require(allocation.totalPreserved) { "再平衡前后月度总预算必须保持恒定" }
        val hlc = HlcClock.now()
        val fromId = categoryBudgetId(ledgerId, allocation.fromAccountId)
        val toId = categoryBudgetId(ledgerId, allocation.toAccountId)
        db.withTransaction {
            val existingFrom = folioDao.findBudgetById(fromId)
            val existingTo = folioDao.findBudgetById(toId)
            folioDao.upsertBudget(
                BudgetEntity(
                    id = fromId,
                    ledgerId = ledgerId,
                    accountId = allocation.fromAccountId,
                    yearMonth = BudgetPaceEngine.DEFAULT_PERIOD,
                    limitMinor = allocation.fromNewBaseLimit.minor,
                    updatedHlc = hlc,
                    rolloverEnabled = allocation.fromRolloverEnabled,
                    effectiveFromYm = resolveEffectiveFromYm(existingFrom, allocation.fromRolloverEnabled, currentYm),
                ),
            )
            folioDao.upsertBudget(
                BudgetEntity(
                    id = toId,
                    ledgerId = ledgerId,
                    accountId = allocation.toAccountId,
                    yearMonth = BudgetPaceEngine.DEFAULT_PERIOD,
                    limitMinor = allocation.toNewBaseLimit.minor,
                    updatedHlc = hlc,
                    rolloverEnabled = allocation.toRolloverEnabled,
                    effectiveFromYm = resolveEffectiveFromYm(existingTo, allocation.toRolloverEnabled, currentYm),
                ),
            )
        }
    }

    suspend fun saveRecurringRule(
        input: SaveRecurringRuleInput,
        ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
    ): String {
        val cleanName = input.name.trim()
        require(cleanName.isNotEmpty()) { "固定支出名称不能为空" }
        require(input.amount.isPositive) { "固定支出金额必须大于 0" }
        require(input.categoryId.isNotBlank()) { "请选择支出分类" }
        require(input.accountId.isNotBlank()) { "请选择扣款账户" }
        if (input.endYearMonth != null && input.endYearMonth.isBefore(input.startYearMonth)) {
            throw IllegalArgumentException("结束月份不能早于开始月份")
        }
        val now = System.currentTimeMillis()
        val id = input.id ?: UuidV7.next(now)
        phase2Dao.upsertRecurringRule(
            RecurringRuleEntity(
                id = id,
                ledgerId = ledgerId,
                name = cleanName,
                amountMinor = input.amount.minor,
                categoryId = input.categoryId,
                accountId = input.accountId,
                dayOfMonth = input.dayOfMonth.coerceIn(1, 31),
                enabled = input.enabled,
                autoPost = input.autoPost,
                startYearMonth = input.startYearMonth.toString(),
                endYearMonth = input.endYearMonth?.toString(),
                note = input.note?.trim()?.ifEmpty { null },
                updatedAt = now,
            ),
        )
        return id
    }

    suspend fun setRecurringRuleEnabled(id: String, enabled: Boolean) {
        phase2Dao.setRecurringRuleEnabled(id, enabled, System.currentTimeMillis())
    }

    suspend fun deleteRecurringRule(id: String) {
        phase2Dao.deleteRecurringRule(id)
    }

    suspend fun confirmRecurringOccurrence(
        occ: RecurringOccurrence,
        ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
    ): String? {
        val occurredAt = occ.dueDate.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val draft = LedgerEngine.expense(
            ledgerId = ledgerId,
            occurredAt = occurredAt,
            paymentAccountId = occ.rule.accountId,
            expenseCategoryId = occ.rule.categoryId,
            amount = occ.rule.amount,
            note = occ.rule.note?.ifBlank { null } ?: "周期固定 · ${occ.rule.name}",
            payee = occ.rule.name,
        ).copy(
            source = TransactionSource.RECURRING,
            externalId = occ.externalId,
        )
        return db.withTransaction {
            if (folioDao.findActiveTxIdByExternalId(ledgerId, occ.externalId) != null) {
                return@withTransaction null
            }
            folioRepo.commitDraft(draft)
        }
    }

    suspend fun autoPostDueRecurringRules(
        today: LocalDate = LocalDate.now(),
        ledgerId: String? = null,
    ): AutoPostRecurringResult {
        val targetLedgers = if (ledgerId != null) listOf(ledgerId) else folioDao.getActiveLedgerIds()
        return executeAutoPostDueRecurringRules(
            targetLedgers = targetLedgers,
            loadDue = { activeLedgerId ->
                val specs = phase2Dao.getRecurringRules(activeLedgerId).map { it.toSpec() }
                if (specs.isEmpty()) emptyList()
                else {
                    val postedIds = phase2Dao.findExternalIdsByPrefix(activeLedgerId, "${RecurringEngine.EXTERNAL_ID_PREFIX}%").toSet()
                    RecurringEngine.findDueAutoPosts(specs, today, postedIds)
                }
            },
            confirmOccurrence = { occ, activeLedgerId -> confirmRecurringOccurrence(occ, activeLedgerId) },
        )
    }

    private fun RecurringRuleEntity.toSpec(): RecurringRuleSpec = RecurringRuleSpec(
        id = id,
        name = name,
        amount = Money(amountMinor),
        categoryId = categoryId,
        accountId = accountId,
        dayOfMonth = dayOfMonth,
        enabled = enabled,
        autoPost = autoPost,
        startYearMonth = runCatching { YearMonth.parse(startYearMonth) }.getOrDefault(YearMonth.now()),
        endYearMonth = endYearMonth?.let { runCatching { YearMonth.parse(it) }.getOrNull() },
        note = note,
    )

    companion object {
        internal suspend fun executeAutoPostDueRecurringRules(
            targetLedgers: List<String>,
            loadDue: suspend (String) -> List<RecurringOccurrence>,
            confirmOccurrence: suspend (RecurringOccurrence, String) -> String?,
        ): AutoPostRecurringResult {
            val postedTxIds = ArrayList<String>()
            val failures = ArrayList<AutoPostRecurringFailure>()
            for (activeLedgerId in targetLedgers) {
                val dueList = try {
                    loadDue(activeLedgerId)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (err: Throwable) {
                    failures.add(
                        AutoPostRecurringFailure(
                            ledgerId = activeLedgerId,
                            reason = err.message ?: err.javaClass.simpleName,
                        ),
                    )
                    continue
                }
                for (occ in dueList) {
                    try {
                        val txId = confirmOccurrence(occ, activeLedgerId)
                        if (txId != null) postedTxIds.add(txId)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (err: Throwable) {
                        failures.add(
                            AutoPostRecurringFailure(
                                ledgerId = activeLedgerId,
                                ruleId = occ.rule.id,
                                ruleName = occ.rule.name,
                                reason = err.message ?: err.javaClass.simpleName,
                            ),
                        )
                    }
                }
            }
            return AutoPostRecurringResult(
                postedCount = postedTxIds.size,
                postedTxIds = postedTxIds,
                failures = failures,
            )
        }
    }
}

package app.folio

import app.folio.core.ledger.Money
import app.folio.core.ledger.RecurringOccurrence
import app.folio.core.ledger.RecurringRuleSpec
import app.folio.core.ledger.RecurringStatus
import app.folio.feature.budget.data.BudgetRecurringRepository
import app.folio.ui.runSuspendCatching
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class BatchB4CancellationTest {

    private fun sampleOccurrence(id: String, name: String): RecurringOccurrence {
        val rule = RecurringRuleSpec(
            id = id,
            name = name,
            amount = Money.ofYuan(100),
            categoryId = "cat-housing",
            accountId = "acc-cash",
            dayOfMonth = 5,
            enabled = true,
            autoPost = true,
            startYearMonth = YearMonth.of(2026, 1),
        )
        return RecurringOccurrence(
            rule = rule,
            yearMonth = YearMonth.of(2026, 12),
            dueDate = LocalDate.of(2026, 12, 5),
            externalId = "recurring:$id:2026-12",
            status = RecurringStatus.OVERDUE,
            paidTxId = null,
            daysUntilDue = -18,
        )
    }

    @Test
    fun autoPostDueRecurringRulesRethrowsCancellationFromLoadAndConfirm() = runBlocking {
        try {
            BudgetRecurringRepository.executeAutoPostDueRecurringRules(
                targetLedgers = listOf("ledger-1"),
                loadDue = { throw CancellationException("load cancelled") },
                confirmOccurrence = { _, _ -> null },
            )
            fail("Expected CancellationException from loadDue")
        } catch (_: CancellationException) {
        }

        val occ = sampleOccurrence("r1", "房租")
        try {
            BudgetRecurringRepository.executeAutoPostDueRecurringRules(
                targetLedgers = listOf("ledger-1"),
                loadDue = { listOf(occ) },
                confirmOccurrence = { _, _ -> throw CancellationException("confirm cancelled") },
            )
            fail("Expected CancellationException from confirmOccurrence")
        } catch (_: CancellationException) {
        }
    }

    @Test
    fun autoPostDueRecurringRulesRecordsRealFailuresWithoutStoppingOtherItems() = runBlocking {
        val occ1 = sampleOccurrence("r1", "房租")
        val occ2 = sampleOccurrence("r2", "网费")
        val res = BudgetRecurringRepository.executeAutoPostDueRecurringRules(
            targetLedgers = listOf("ledger-bad", "ledger-ok"),
            loadDue = { ledgerId ->
                if (ledgerId == "ledger-bad") throw IllegalStateException("db locked")
                listOf(occ1, occ2)
            },
            confirmOccurrence = { occ, _ ->
                if (occ.rule.id == "r1") throw IllegalArgumentException("账户不存在")
                "tx-r2"
            },
        )
        assertEquals(1, res.postedCount)
        assertEquals(listOf("tx-r2"), res.postedTxIds)
        assertEquals(2, res.failures.size)
        assertEquals("ledger-bad", res.failures[0].ledgerId)
        assertEquals("db locked", res.failures[0].reason)
        assertEquals("r1", res.failures[1].ruleId)
        assertEquals("账户不存在", res.failures[1].reason)
    }

    @Test
    fun runSuspendCatchingRethrowsCancellationAndWrapsRealFailure() {
        try {
            runSuspendCatching<Unit> { throw CancellationException("cancelled") }
            fail("Expected CancellationException to propagate")
        } catch (_: CancellationException) {
        }

        val failed = runSuspendCatching<String> { throw IllegalStateException("boom") }
        assertTrue(failed.isFailure)
        assertEquals("boom", failed.exceptionOrNull()?.message)

        val ok = runSuspendCatching { "ok" }
        assertEquals("ok", ok.getOrNull())
    }
}

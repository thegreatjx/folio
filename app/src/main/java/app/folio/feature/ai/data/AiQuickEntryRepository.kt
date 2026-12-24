package app.folio.feature.ai.data

import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.AnalyticsPeriodKind
import app.folio.core.ledger.BudgetMonthSnapshot
import app.folio.core.ledger.ClosedLoopEngine
import app.folio.core.ledger.DailyLedgerIndex
import app.folio.core.ledger.DraftTransaction
import app.folio.core.ledger.LinkedRefundState
import app.folio.core.ledger.MonthlyRecurringSummary
import app.folio.core.ledger.ai.AiAccountOption
import app.folio.core.ledger.ai.AiActionType
import app.folio.core.ledger.ai.AiBillParser
import app.folio.core.ledger.ai.AiCategoryOption
import app.folio.core.ledger.ai.AiConfig
import app.folio.core.ledger.ai.AiConnectionResult
import app.folio.core.ledger.ai.AiDraftItem
import app.folio.core.ledger.ai.AiLedgerContext
import app.folio.core.ledger.ai.AiParseResult
import app.folio.core.ledger.ai.MarkdownReviewSummaryGenerator
import app.folio.core.ledger.ai.OpenAiCompatibleAiBillParser
import app.folio.core.ledger.ai.RefundCandidate
import app.folio.core.ledger.ai.ReviewSummaryInput
import app.folio.core.ledger.ai.SummaryExpenseItem
import app.folio.core.ledger.ai.SummaryRecurringItem
import app.folio.data.db.SeedData
import app.folio.data.repo.AccountModel
import app.folio.data.repo.TransactionItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

data class AiDraftBuildItem(
    val source: AiDraftItem,
    val draft: DraftTransaction,
)

data class AiDraftRejection(
    val index: Int,
    val item: AiDraftItem,
    val reason: String,
)

data class AiDraftBuildResult(
    val validItems: List<AiDraftBuildItem>,
    val rejections: List<AiDraftRejection>,
) {
    val drafts: List<DraftTransaction> get() = validItems.map { it.draft }
    val totalMinor: Long get() = validItems.sumOf { it.source.amount.minor }
    val hasRejections: Boolean get() = rejections.isNotEmpty()
}

class AiQuickEntryRepository(
    private val configStore: AiConfigStore,
    private val parser: AiBillParser = OpenAiCompatibleAiBillParser(),
) {
    val state: StateFlow<AiStoredState> = configStore.state
    val isStorageAvailable: Boolean get() = configStore.isStorageAvailable

    fun saveConfig(config: AiConfig): Result<Unit> = configStore.saveConfig(config)

    suspend fun testConnection(config: AiConfig): AiConnectionResult {
        configStore.setChecking(true)
        return try {
            val result = withContext(Dispatchers.IO) { parser.testConnection(config) }
            configStore.recordCheckResult(result.ok, result.message)
            result
        } catch (ce: CancellationException) {
            throw ce
        } finally {
            configStore.setChecking(false)
        }
    }

    suspend fun parseLongText(
        input: String,
        accounts: List<AccountModel>,
        defaultAccountId: String?,
        today: LocalDate = LocalDate.now(),
        overrideConfig: AiConfig? = null,
    ): AiParseResult {
        val cfg = overrideConfig ?: configStore.currentConfig()
        val ctx = buildLedgerContext(accounts, defaultAccountId, today)
        return withContext(Dispatchers.IO) {
            parser.parse(input, ctx, cfg)
        }
    }

    fun prepareDraftTransactions(
        items: List<AiDraftItem>,
        accounts: List<AccountModel>,
        defaultAccountId: String,
        today: LocalDate = LocalDate.now(),
        ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
        existingTransactions: List<TransactionItem> = emptyList(),
        refundStates: Map<String, LinkedRefundState> = ClosedLoopEngine.computeRefundStates(existingTransactions),
    ): AiDraftBuildResult = Companion.prepareDraftTransactions(
        items = items,
        accounts = accounts,
        defaultAccountId = defaultAccountId,
        today = today,
        ledgerId = ledgerId,
        existingTransactions = existingTransactions,
        refundStates = refundStates,
    )

    fun buildDraftTransactions(
        items: List<AiDraftItem>,
        accounts: List<AccountModel>,
        defaultAccountId: String,
        today: LocalDate = LocalDate.now(),
        ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
        existingTransactions: List<TransactionItem> = emptyList(),
        refundStates: Map<String, LinkedRefundState> = ClosedLoopEngine.computeRefundStates(existingTransactions),
    ): List<DraftTransaction> = Companion.buildDraftTransactions(
        items = items,
        accounts = accounts,
        defaultAccountId = defaultAccountId,
        today = today,
        ledgerId = ledgerId,
        existingTransactions = existingTransactions,
        refundStates = refundStates,
    )

    fun buildMarkdownReviewSummary(
        isYear: Boolean,
        selectedMonth: YearMonth,
        accounts: List<AccountModel>,
        allTransactions: List<TransactionItem>,
        budgetSnapshot: BudgetMonthSnapshot,
        recurringSummary: MonthlyRecurringSummary,
    ): String {
        val kind = if (isYear) AnalyticsPeriodKind.YEAR else AnalyticsPeriodKind.MONTH
        val anchor = selectedMonth.atDay(1)
        val index = DailyLedgerIndex.build(accounts, allTransactions, isSortedDesc = true)
        val range = index.resolveRange(kind, anchor, null)
        val report = index.computeReport(kind, range, accounts.associateBy { it.id })
        val txById = allTransactions.associateBy { it.id }
        val topExpenses = report.topExpenseTxIds.mapNotNull { (id, amt) ->
            val tx = txById[id] ?: return@mapNotNull null
            SummaryExpenseItem(
                date = tx.localDate,
                categoryName = tx.categoryFullPath ?: tx.primaryCategoryName ?: "未分类",
                note = tx.note?.takeIf { it.isNotBlank() } ?: tx.title,
                amount = amt,
            )
        }
        val recItems = if (!isYear) {
            (recurringSummary.paid.map {
                SummaryRecurringItem(it.rule.name, it.effectiveAmount, it.dueDate.dayOfMonth, posted = true)
            } + recurringSummary.pending.map {
                SummaryRecurringItem(it.rule.name, it.rule.amount, it.dueDate.dayOfMonth, posted = false)
            }).sortedBy { it.dueDay }
        } else emptyList()

        return MarkdownReviewSummaryGenerator.generate(
            ReviewSummaryInput(
                periodTitle = if (isYear) {
                    MarkdownReviewSummaryGenerator.formatYearTitle(selectedMonth.year)
                } else {
                    MarkdownReviewSummaryGenerator.formatMonthTitle(selectedMonth)
                },
                periodKind = kind,
                report = report,
                topExpenses = topExpenses,
                budgetSnapshot = if (!isYear) budgetSnapshot else null,
                recurringSummary = if (!isYear && recItems.isNotEmpty()) recurringSummary else null,
                recurringItems = recItems,
            ),
        )
    }

    fun findRefundCandidates(
        item: AiDraftItem,
        allTransactions: List<TransactionItem>,
        today: LocalDate = LocalDate.now(),
    ): List<RefundCandidate> {
        if (item.action != AiActionType.REFUND) return emptyList()
        val cutoff = today.minusDays(30)
        val kw = item.refundKeyword?.trim()?.lowercase().orEmpty()
        val noteLower = item.note.trim().lowercase()
        val targetMinor = item.amount.minor

        return allTransactions.asSequence()
            .filter { tx ->
                tx.kind == app.folio.core.ledger.TransactionKind.EXPENSE &&
                    !tx.localDate.isBefore(cutoff) &&
                    !tx.excludeFromStats
            }
            .mapNotNull { tx ->
                val txMinor = tx.displayAmount.absolute.minor
                if (txMinor <= 0L) return@mapNotNull null
                var score = 0
                val itemCatId = item.categoryId
                if (itemCatId != null) {
                    val txRootId = tx.parentCategoryId ?: tx.primaryCategoryId
                    when {
                        tx.primaryCategoryId == itemCatId -> score += 3
                        txRootId == itemCatId || tx.parentCategoryId == itemCatId -> score += 2
                    }
                }
                val haystack = "${tx.title} ${tx.note.orEmpty()}".lowercase()
                if (kw.isNotEmpty() && haystack.contains(kw)) score += 6
                if (noteLower.isNotEmpty() && noteLower.length >= 2 && haystack.contains(noteLower.take(2))) score += 2
                val diffRatio = kotlin.math.abs(txMinor - targetMinor).toDouble() / targetMinor.coerceAtLeast(1L).toDouble()
                when {
                    txMinor == targetMinor -> score += 5
                    diffRatio <= 0.15 -> score += 2
                    txMinor > targetMinor && diffRatio <= 2.0 -> score += 1
                }
                if (score <= 0) null else score to RefundCandidate(
                    txId = tx.id,
                    title = tx.note?.takeIf { it.isNotBlank() } ?: tx.title,
                    date = tx.localDate,
                    amount = tx.displayAmount.absolute,
                    categoryId = tx.primaryCategoryId,
                    categoryName = tx.primaryCategoryName,
                    accountName = tx.primaryAccountName,
                )
            }
            .sortedByDescending { it.first }
            .map { it.second }
            .take(2)
            .toList()
    }

    private fun buildLedgerContext(
        accounts: List<AccountModel>,
        defaultAccountId: String?,
        today: LocalDate,
    ): AiLedgerContext {
        val expCats = accounts.filter { it.type == AccountType.EXPENSE }
            .sortedWith(compareBy<AccountModel> { it.parentId != null }.thenBy { it.sortOrder })
            .map { AiCategoryOption(it.id, it.name, isIncome = false, parentId = it.parentId) }
        val incCats = accounts.filter { it.type == AccountType.INCOME }
            .sortedWith(compareBy<AccountModel> { it.parentId != null }.thenBy { it.sortOrder })
            .map { AiCategoryOption(it.id, it.name, isIncome = true, parentId = it.parentId) }
        val funding = accounts.filter {
            (it.type == AccountType.ASSET || it.type == AccountType.LIABILITY) &&
                it.subType != AccountSubType.RECEIVABLE && it.subType != AccountSubType.PAYABLE
        }.map {
            // Strictly omit cardLast4, bank numbers, and notes from outbound AI prompts.
            AiAccountOption(id = it.id, name = it.name, isLiability = it.type == AccountType.LIABILITY)
        }
        val resolvedDefault = defaultAccountId?.takeIf { id -> funding.any { it.id == id } } ?: funding.firstOrNull()?.id
        return AiLedgerContext(
            today = today,
            expenseCategories = expCats,
            incomeCategories = incCats,
            accounts = funding,
            defaultAccountId = resolvedDefault,
        )
    }

    companion object {
        fun prepareDraftTransactions(
            items: List<AiDraftItem>,
            accounts: List<AccountModel>,
            defaultAccountId: String,
            today: LocalDate = LocalDate.now(),
            ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
            existingTransactions: List<TransactionItem> = emptyList(),
            refundStates: Map<String, LinkedRefundState> = ClosedLoopEngine.computeRefundStates(existingTransactions),
        ): AiDraftBuildResult = AiDraftTransactionBuilder.prepareDraftTransactions(
            items = items,
            accounts = accounts,
            defaultAccountId = defaultAccountId,
            today = today,
            ledgerId = ledgerId,
            existingTransactions = existingTransactions,
            refundStates = refundStates,
        )

        fun buildDraftTransactions(
            items: List<AiDraftItem>,
            accounts: List<AccountModel>,
            defaultAccountId: String,
            today: LocalDate = LocalDate.now(),
            ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
            existingTransactions: List<TransactionItem> = emptyList(),
            refundStates: Map<String, LinkedRefundState> = ClosedLoopEngine.computeRefundStates(existingTransactions),
        ): List<DraftTransaction> = AiDraftTransactionBuilder.buildDraftTransactions(
            items = items,
            accounts = accounts,
            defaultAccountId = defaultAccountId,
            today = today,
            ledgerId = ledgerId,
            existingTransactions = existingTransactions,
            refundStates = refundStates,
        )
    }
}

package app.folio.feature.ai.data

import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.AnalyticsPeriodKind
import app.folio.core.ledger.BudgetMonthSnapshot
import app.folio.core.ledger.DailyLedgerIndex
import app.folio.core.ledger.DraftTransaction
import app.folio.core.ledger.LedgerEngine
import app.folio.core.ledger.Money
import app.folio.core.ledger.MonthlyRecurringSummary
import app.folio.core.ledger.PaymentChannel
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class AiQuickEntryRepository(
    private val configStore: AiConfigStore,
    private val parser: AiBillParser = OpenAiCompatibleAiBillParser(),
) {
    val state: StateFlow<AiStoredState> = configStore.state

    fun saveConfig(config: AiConfig) = configStore.saveConfig(config)

    suspend fun testConnection(config: AiConfig): AiConnectionResult {
        configStore.setChecking(true)
        val result = withContext(Dispatchers.IO) { parser.testConnection(config) }
        configStore.recordCheckResult(result.ok, result.message)
        return result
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

    fun buildDraftTransactions(
        items: List<AiDraftItem>,
        accounts: List<AccountModel>,
        defaultAccountId: String,
        channel: PaymentChannel = PaymentChannel.NONE,
        today: LocalDate = LocalDate.now(),
    ): List<DraftTransaction> {
        val fundingAccounts = accounts.filter {
            (it.type == AccountType.ASSET || it.type == AccountType.LIABILITY) &&
                it.subType != AccountSubType.RECEIVABLE && it.subType != AccountSubType.PAYABLE
        }
        val expCats = accounts.filter { it.type == AccountType.EXPENSE }
        val incCats = accounts.filter { it.type == AccountType.INCOME }
        val fallbackExpCatId = expCats.firstOrNull { it.name.contains("其他") }?.id ?: expCats.firstOrNull()?.id
        val fallbackIncCatId = incCats.firstOrNull { it.name.contains("其他") }?.id ?: incCats.firstOrNull()?.id
        val fallbackAccId = fundingAccounts.firstOrNull { it.id == defaultAccountId }?.id
            ?: fundingAccounts.firstOrNull()?.id
            ?: defaultAccountId
        val reimburseAccId = (accounts.firstOrNull { it.id == SeedData.ACC_REIMBURSE }
            ?: accounts.firstOrNull { it.subType == AccountSubType.RECEIVABLE })?.id
        val feeCatId = (accounts.firstOrNull { it.id == SeedData.CAT_EXP_FEE } ?: expCats.lastOrNull())?.id
        val zoneId = ZoneId.systemDefault()

        return items.mapNotNull { item ->
            if (!item.amount.isPositive) return@mapNotNull null
            val ts = if (item.date == today) {
                System.currentTimeMillis()
            } else {
                item.date.atTime(12, 0).atZone(zoneId).toInstant().toEpochMilli()
            }
            val accId = item.accountId?.takeIf { id -> fundingAccounts.any { it.id == id } } ?: fallbackAccId
            val note = item.note.trim().ifBlank { item.categoryName ?: item.action.label }
            when (item.action) {
                AiActionType.EXPENSE -> LedgerEngine.expense(
                    ledgerId = SeedData.DEFAULT_LEDGER_ID,
                    occurredAt = ts,
                    paymentAccountId = accId,
                    expenseCategoryId = item.categoryId?.takeIf { id -> expCats.any { it.id == id } }
                        ?: fallbackExpCatId ?: return@mapNotNull null,
                    amount = item.amount,
                    paymentChannel = channel,
                    note = note,
                )
                AiActionType.INCOME -> LedgerEngine.income(
                    ledgerId = SeedData.DEFAULT_LEDGER_ID,
                    occurredAt = ts,
                    targetAccountId = accId,
                    incomeCategoryId = item.categoryId?.takeIf { id -> incCats.any { it.id == id } }
                        ?: fallbackIncCatId ?: return@mapNotNull null,
                    amount = item.amount,
                    paymentChannel = channel,
                    note = note,
                )
                AiActionType.TRANSFER -> {
                    val toId = item.toAccountId?.takeIf { id -> id != accId && fundingAccounts.any { it.id == id } }
                        ?: fundingAccounts.firstOrNull { it.id != accId }?.id
                        ?: return@mapNotNull null
                    LedgerEngine.transfer(
                        ledgerId = SeedData.DEFAULT_LEDGER_ID,
                        occurredAt = ts,
                        fromAccountId = accId,
                        toAccountId = toId,
                        amount = item.amount,
                        fee = Money.ZERO,
                        feeExpenseAccountId = feeCatId,
                        note = note,
                    )
                }
                AiActionType.REFUND -> LedgerEngine.refund(
                    ledgerId = SeedData.DEFAULT_LEDGER_ID,
                    occurredAt = ts,
                    refundToAccountId = accId,
                    originalExpenseCategoryId = item.categoryId?.takeIf { id -> expCats.any { it.id == id } }
                        ?: fallbackExpCatId ?: return@mapNotNull null,
                    amount = item.amount,
                    linkedTxId = item.linkedTxId,
                    note = note,
                )
                AiActionType.REIMBURSEMENT -> LedgerEngine.reimburseAdvance(
                    ledgerId = SeedData.DEFAULT_LEDGER_ID,
                    occurredAt = ts,
                    payAccountId = accId,
                    receivableAccountId = reimburseAccId ?: return@mapNotNull null,
                    amount = item.amount,
                    paymentChannel = channel,
                    note = note,
                )
            }
        }
    }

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
                categoryName = tx.primaryCategoryName ?: "未分类",
                note = tx.note?.takeIf { it.isNotBlank() } ?: tx.title,
                amount = amt,
            )
        }
        val recItems = if (!isYear) {
            (recurringSummary.paid.map {
                SummaryRecurringItem(it.rule.name, it.rule.amount, it.dueDate.dayOfMonth, posted = true)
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
                if (item.categoryId != null && tx.primaryCategoryId == item.categoryId) score += 3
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
            .map { AiCategoryOption(it.id, it.name, isIncome = false) }
        val incCats = accounts.filter { it.type == AccountType.INCOME }
            .map { AiCategoryOption(it.id, it.name, isIncome = true) }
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
}

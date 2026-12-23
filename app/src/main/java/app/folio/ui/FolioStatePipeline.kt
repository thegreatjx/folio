package app.folio.ui

import app.folio.core.ledger.AnalyticsPeriodKind
import app.folio.core.ledger.AnalyticsReport
import app.folio.core.ledger.BudgetMonthSnapshot
import app.folio.core.ledger.BudgetPaceEngine
import app.folio.core.ledger.BudgetRuleSpec
import app.folio.core.ledger.ClosedLoopEngine
import app.folio.core.ledger.DailyLedgerIndex
import app.folio.core.ledger.DateRange
import app.folio.core.ledger.LedgerFilterState
import app.folio.core.ledger.LinkedReimburseState
import app.folio.core.ledger.LinkedRefundState
import app.folio.core.ledger.MonthlyRecurringSummary
import app.folio.core.ledger.ParserCategoryRule
import app.folio.core.ledger.RecurringEngine
import app.folio.core.ledger.RecurringRuleSpec
import app.folio.core.ledger.RunningTotals
import app.folio.core.ledger.TransactionFilterEngine
import app.folio.data.prefs.FolioPreferences
import app.folio.data.prefs.UserPrefs
import app.folio.data.repo.AccountModel
import app.folio.data.repo.FolioRepository
import app.folio.data.repo.MonthlySummary
import app.folio.data.repo.NetWorthSummary
import app.folio.data.repo.ProfileStats
import app.folio.data.repo.TransactionItem
import app.folio.feature.budget.data.BudgetRecurringRepository
import app.folio.feature.quickentry.data.QuickEntryRepository
import app.folio.feature.quickentry.data.QuickTemplateModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import java.time.LocalDate
import java.time.YearMonth

private class BaseSnapshot(
    val accounts: List<AccountModel>,
    val accountMap: Map<String, AccountModel>,
    val allItems: List<TransactionItem>,
    val index: DailyLedgerIndex,
    val netWorth: NetWorthSummary,
    val budgetSpecs: List<BudgetRuleSpec>,
    val recurringRules: List<RecurringRuleSpec>,
    val refundStates: Map<String, LinkedRefundState>,
    val reimburseStates: Map<String, LinkedReimburseState>,
)

private data class MonthBundle(
    val ym: YearMonth,
    val summary: MonthlySummary,
    val budgetSnapshot: BudgetMonthSnapshot,
    val recurringSummary: MonthlyRecurringSummary,
)

private data class FilterBundle(
    val filter: LedgerFilterState,
    val filtered: List<TransactionItem>,
    val totals: RunningTotals,
)

private data class ReportBundle(
    val kind: AnalyticsPeriodKind,
    val anchor: LocalDate,
    val report: AnalyticsReport,
)

private data class TransientUi(
    val prefs: UserPrefs,
    val rules: List<ParserCategoryRule>,
    val templates: List<QuickTemplateModel>,
    val toast: UndoEvent?,
    val lastId: String?,
)

internal fun buildFolioUiStateFlow(
    repo: FolioRepository,
    quickEntryRepo: QuickEntryRepository,
    budgetRepo: BudgetRecurringRepository,
    preferences: FolioPreferences,
    selectedMonth: Flow<YearMonth>,
    analyticsPeriodKind: Flow<AnalyticsPeriodKind>,
    analyticsAnchorDate: Flow<LocalDate>,
    analyticsCustomRange: Flow<DateRange?>,
    netWorthMonthsBack: Flow<Int>,
    ledgerFilter: Flow<LedgerFilterState>,
    toastEvent: Flow<UndoEvent?>,
    lastInsertedTxId: Flow<String?>,
): Flow<FolioUiState> {
    val baseDataFlow = combine(
        repo.observeAccounts(),
        repo.observeRawTransactions(),
        budgetRepo.observeBudgetSpecs(),
        budgetRepo.observeRecurringRules(),
    ) { accounts, rawTx, budgetSpecs, recurringRules ->
        val allItems = repo.mapTransactions(rawTx, accounts)
        BaseSnapshot(
            accounts = accounts,
            accountMap = accounts.associateBy { it.id },
            allItems = allItems,
            index = DailyLedgerIndex.build(accounts, allItems, isSortedDesc = true),
            netWorth = repo.computeNetWorth(accounts),
            budgetSpecs = budgetSpecs,
            recurringRules = recurringRules,
            refundStates = ClosedLoopEngine.computeRefundStates(allItems),
            reimburseStates = ClosedLoopEngine.computeReimburseStates(allItems),
        )
    }.flowOn(Dispatchers.Default)

    val monthlyFlow = combine(selectedMonth, baseDataFlow) { ym, base ->
        val today = LocalDate.now()
        val summary = repo.computeMonthlySummary(ym, base.allItems)
        val postedExtIds = HashMap<String, String>()
        for (i in base.allItems.indices) {
            val item = base.allItems[i]
            val extId = item.externalId
            if (extId != null) postedExtIds[extId] = item.id
        }
        val recSummary = RecurringEngine.resolveMonthOccurrences(base.recurringRules, ym, today, postedExtIds)
        val budgetSnap = BudgetPaceEngine.computeMonthSnapshot(
            ym, base.budgetSpecs, base.accountMap, base.allItems, recSummary.pendingTotal, today,
        )
        MonthBundle(ym, summary, budgetSnap, recSummary)
    }.flowOn(Dispatchers.Default)

    val filterFlow = combine(ledgerFilter, selectedMonth, baseDataFlow) { filter, ym, base ->
        val filtered = TransactionFilterEngine.filter(base.allItems, filter, ym, LocalDate.now())
        FilterBundle(filter, filtered, TransactionFilterEngine.computeRunningTotals(filtered))
    }.flowOn(Dispatchers.Default)

    val monthAndFilterFlow = combine(monthlyFlow, filterFlow) { m, f -> m to f }

    val analyticsReportFlow = combine(
        analyticsPeriodKind, analyticsAnchorDate, analyticsCustomRange, selectedMonth, baseDataFlow,
    ) { kind, anchor, custom, ym, base ->
        val effectiveAnchor = if (kind == AnalyticsPeriodKind.MONTH) ym.atDay(1) else anchor
        val range = base.index.resolveRange(kind, effectiveAnchor, custom)
        ReportBundle(kind, effectiveAnchor, base.index.computeReport(kind, range, base.accountMap))
    }.flowOn(Dispatchers.Default)

    val netWorthSeriesFlow = combine(netWorthMonthsBack, baseDataFlow) { months, base ->
        months to base.index.computeNetWorthSeries(months)
    }.flowOn(Dispatchers.Default)

    val quickEntryFlow = combine(
        quickEntryRepo.observeCategoryRules(),
        quickEntryRepo.observeTemplates(),
    ) { rules, templates -> rules to templates }

    val transientUiFlow = combine(
        preferences.prefs, quickEntryFlow, toastEvent, lastInsertedTxId,
    ) { prefs, (rules, templates), toast, lastId -> TransientUi(prefs, rules, templates, toast, lastId) }

    return combine(
        baseDataFlow, monthAndFilterFlow, analyticsReportFlow, netWorthSeriesFlow, transientUiFlow,
    ) { base, (m, f), reportBundle, (nwMonths, nwSeries), ui ->
        FolioUiState(
            selectedMonth = m.ym,
            accounts = base.accounts,
            allTransactions = base.allItems,
            netWorth = base.netWorth,
            monthly = m.summary,
            profileStats = ProfileStats(base.index.dayCount, base.allItems.size, m.summary.transactions.size),
            monthlyBudget = m.budgetSnapshot.totalBudget?.baseLimit,
            budgetSnapshot = m.budgetSnapshot,
            recurringSummary = m.recurringSummary,
            refundStates = base.refundStates,
            reimburseStates = base.reimburseStates,
            ledgerFilter = f.filter,
            filteredTransactions = f.filtered,
            runningTotals = f.totals,
            analyticsPeriodKind = reportBundle.kind,
            analyticsAnchorDate = reportBundle.anchor,
            analyticsReport = reportBundle.report,
            netWorthSeries = nwSeries,
            netWorthMonthsBack = nwMonths,
            prefs = ui.prefs,
            categoryRules = ui.rules,
            quickTemplates = ui.templates,
            searchQuery = f.filter.query,
            lastInsertedTxId = ui.lastId,
            toastEvent = ui.toast,
        )
    }
}

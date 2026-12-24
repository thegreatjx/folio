package app.folio.ui

import app.folio.core.ledger.AccountType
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
import app.folio.data.db.SeedData
import app.folio.data.prefs.FolioPreferences
import app.folio.data.prefs.UserPrefs
import app.folio.data.repo.AccountModel
import app.folio.data.repo.FolioRepository
import app.folio.data.repo.LedgerModel
import app.folio.data.repo.MonthlySummary
import app.folio.data.repo.NetWorthSummary
import app.folio.data.repo.ProfileStats
import app.folio.data.repo.TagModel
import app.folio.data.repo.TransactionItem
import app.folio.feature.budget.data.BudgetRecurringRepository
import app.folio.feature.quickentry.data.QuickEntryRepository
import app.folio.feature.quickentry.data.QuickTemplateModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.shareIn
import java.time.LocalDate
import java.time.YearMonth

private class BaseSnapshot(
    val ledgers: List<LedgerModel>,
    val activeLedgerId: String,
    val accounts: List<AccountModel>,
    val archivedAccounts: List<AccountModel>,
    val tags: List<TagModel>,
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

private data class PrefsAndQuickEntry(
    val prefs: UserPrefs,
    val ledgerId: String,
    val rules: List<ParserCategoryRule>,
    val templates: List<QuickTemplateModel>,
)

internal data class FolioStatePipeline(
    val uiStateFlow: Flow<FolioUiState>,
    val analyticsStateFlow: Flow<AnalyticsUiState>,
)

@OptIn(ExperimentalCoroutinesApi::class)
internal fun buildFolioStatePipeline(
    scope: CoroutineScope,
    repo: FolioRepository,
    quickEntryRepo: QuickEntryRepository,
    budgetRepo: BudgetRecurringRepository,
    preferences: FolioPreferences,
    selectedMonth: Flow<YearMonth>,
    analyticsActive: Flow<Boolean>,
    analyticsPeriodKind: Flow<AnalyticsPeriodKind>,
    analyticsAnchorDate: Flow<LocalDate>,
    analyticsCustomRange: Flow<DateRange?>,
    netWorthMonthsBack: Flow<Int>,
    ledgerFilter: Flow<LedgerFilterState>,
): FolioStatePipeline {
    val ledgersFlow = repo.observeLedgers()
    val activeLedgerFlow = combine(ledgersFlow, preferences.prefs) { ledgers, prefs ->
        val validId = ledgers.firstOrNull { it.id == prefs.activeLedgerId }?.id
            ?: ledgers.firstOrNull()?.id
            ?: SeedData.DEFAULT_LEDGER_ID
        ledgers to validId
    }.distinctUntilChanged()

    val tagDataFlow = combine(
        repo.observeTags(),
        repo.observeTransactionTagMap(),
    ) { tags, txTagMap -> tags to txTagMap }

    val baseDataFlow = activeLedgerFlow.flatMapLatest { (ledgers, ledgerId) ->
        combine(
            repo.observeAllAccounts(ledgerId),
            repo.observeRawTransactions(ledgerId),
            tagDataFlow,
            budgetRepo.observeBudgetSpecs(ledgerId),
            budgetRepo.observeRecurringRules(ledgerId),
        ) { allAccounts, rawTx, (tags, txTagMap), budgetSpecs, recurringRules ->
            val activeAccounts = allAccounts.filter { !it.archived }
            val archivedAccounts = allAccounts.filter {
                it.archived && (it.type == AccountType.ASSET || it.type == AccountType.LIABILITY)
            }
            val allItems = repo.mapTransactions(rawTx, allAccounts, tags, txTagMap)
            BaseSnapshot(
                ledgers = ledgers,
                activeLedgerId = ledgerId,
                accounts = activeAccounts,
                archivedAccounts = archivedAccounts,
                tags = tags,
                accountMap = allAccounts.associateBy { it.id },
                allItems = allItems,
                index = DailyLedgerIndex.build(allAccounts, allItems, isSortedDesc = true),
                netWorth = repo.computeNetWorth(allAccounts),
                budgetSpecs = budgetSpecs,
                recurringRules = recurringRules,
                refundStates = ClosedLoopEngine.computeRefundStates(allItems),
                reimburseStates = ClosedLoopEngine.computeReimburseStates(allItems),
            )
        }
    }.flowOn(Dispatchers.Default).shareIn(scope, SharingStarted.WhileSubscribed(5_000), replay = 1)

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
        val catParentMap = base.accounts.mapNotNull { a -> a.parentId?.let { a.id to it } }.toMap()
        val filtered = TransactionFilterEngine.filter(base.allItems, filter, ym, LocalDate.now(), catParentMap)
        FilterBundle(filter, filtered, TransactionFilterEngine.computeRunningTotals(filtered))
    }.flowOn(Dispatchers.Default)

    val monthAndFilterFlow = combine(monthlyFlow, filterFlow) { m, f -> m to f }

    val quickEntryFlow = activeLedgerFlow.flatMapLatest { (_, ledgerId) ->
        combine(
            quickEntryRepo.observeCategoryRules(ledgerId),
            quickEntryRepo.observeTemplates(ledgerId),
        ) { rules, templates -> Triple(ledgerId, rules, templates) }
    }

    val prefsAndQuickEntryFlow = combine(
        preferences.prefs, quickEntryFlow,
    ) { prefs, (ledgerId, rules, templates) -> PrefsAndQuickEntry(prefs, ledgerId, rules, templates) }

    val uiStateFlow = combine(
        baseDataFlow, monthAndFilterFlow, prefsAndQuickEntryFlow,
    ) { base, (m, f), ui ->
        FolioUiState(
            ledgers = base.ledgers,
            activeLedgerId = base.activeLedgerId,
            selectedMonth = m.ym,
            accounts = base.accounts,
            archivedAccounts = base.archivedAccounts,
            tags = base.tags,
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
            prefs = ui.prefs,
            categoryRules = run {
                val activeUserRules = if (ui.ledgerId == base.activeLedgerId) ui.rules else emptyList()
                val userKws = activeUserRules.mapTo(HashSet()) { it.keyword.trim().lowercase() }
                activeUserRules + SeedData.presetSubcategoryRules(base.activeLedgerId).filter {
                    it.keyword.trim().lowercase() !in userKws
                }
            },
            quickTemplates = if (ui.ledgerId == base.activeLedgerId) ui.templates else emptyList(),
            searchQuery = f.filter.query,
        )
    }

    val analyticsStateFlow = analyticsActive.flatMapLatest { active ->
        if (!active) emptyFlow()
        else {
            val reportFlow = combine(
                analyticsPeriodKind, analyticsAnchorDate, analyticsCustomRange, selectedMonth, baseDataFlow,
            ) { kind, anchor, custom, ym, base ->
                val effectiveAnchor = if (kind == AnalyticsPeriodKind.MONTH) ym.atDay(1) else anchor
                val range = base.index.resolveRange(kind, effectiveAnchor, custom)
                ReportBundle(kind, effectiveAnchor, base.index.computeReport(kind, range, base.accountMap))
            }.flowOn(Dispatchers.Default)

            val netWorthSeriesFlow = combine(netWorthMonthsBack, baseDataFlow) { months, base ->
                months to base.index.computeNetWorthSeries(months)
            }.flowOn(Dispatchers.Default)

            combine(reportFlow, netWorthSeriesFlow) { reportBundle, (nwMonths, nwSeries) ->
                AnalyticsUiState(
                    analyticsPeriodKind = reportBundle.kind,
                    analyticsAnchorDate = reportBundle.anchor,
                    analyticsReport = reportBundle.report,
                    netWorthSeries = nwSeries,
                    netWorthMonthsBack = nwMonths,
                )
            }
        }
    }

    return FolioStatePipeline(uiStateFlow = uiStateFlow, analyticsStateFlow = analyticsStateFlow)
}

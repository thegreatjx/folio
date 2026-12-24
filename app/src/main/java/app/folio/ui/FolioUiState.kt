package app.folio.ui

import androidx.compose.runtime.Immutable
import app.folio.core.ledger.AnalyticsPeriodKind
import app.folio.core.ledger.AnalyticsReport
import app.folio.core.ledger.BudgetMonthSnapshot
import app.folio.core.ledger.LedgerFilterState
import app.folio.core.ledger.LinkedReimburseState
import app.folio.core.ledger.LinkedRefundState
import app.folio.core.ledger.Money
import app.folio.core.ledger.MonthlyRecurringSummary
import app.folio.core.ledger.NetWorthPoint
import app.folio.core.ledger.ParserCategoryRule
import app.folio.core.ledger.RunningTotals
import app.folio.data.db.SeedData
import app.folio.data.prefs.UserPrefs
import app.folio.data.repo.AccountModel
import app.folio.data.repo.LedgerModel
import app.folio.data.repo.MonthlySummary
import app.folio.data.repo.NetWorthSummary
import app.folio.data.repo.ProfileStats
import app.folio.data.repo.TagModel
import app.folio.data.repo.TransactionItem
import app.folio.feature.quickentry.data.QuickTemplateModel
import java.time.LocalDate
import java.time.YearMonth

@Immutable
data class UndoEvent(
    val message: String,
    val undoTxIds: List<String> = emptyList(),
    val isDeleteUndo: Boolean = false,
)

@Immutable
data class AnalyticsUiState(
    val analyticsPeriodKind: AnalyticsPeriodKind = AnalyticsPeriodKind.MONTH,
    val analyticsAnchorDate: LocalDate = LocalDate.now(),
    val analyticsReport: AnalyticsReport? = null,
    val netWorthSeries: List<NetWorthPoint> = emptyList(),
    val netWorthMonthsBack: Int = 6,
)

@Immutable
data class FolioUiState(
    val ledgers: List<LedgerModel> = emptyList(),
    val activeLedgerId: String = SeedData.DEFAULT_LEDGER_ID,
    val selectedMonth: YearMonth = YearMonth.now(),
    val accounts: List<AccountModel> = emptyList(),
    val archivedAccounts: List<AccountModel> = emptyList(),
    val tags: List<TagModel> = emptyList(),
    val allTransactions: List<TransactionItem> = emptyList(),
    val netWorth: NetWorthSummary = NetWorthSummary(Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
    val monthly: MonthlySummary = MonthlySummary(
        YearMonth.now(), Money.ZERO, Money.ZERO, Money.ZERO, emptyList(), emptyMap(), List(7) { 0f },
    ),
    val profileStats: ProfileStats = ProfileStats(),
    val monthlyBudget: Money? = null,
    val budgetSnapshot: BudgetMonthSnapshot = BudgetMonthSnapshot(
        YearMonth.now(), 0f, null, emptyList(), Money.ZERO, null,
    ),
    val recurringSummary: MonthlyRecurringSummary = MonthlyRecurringSummary(
        YearMonth.now(), emptyList(), emptyList(), Money.ZERO, Money.ZERO,
    ),
    val refundStates: Map<String, LinkedRefundState> = emptyMap(),
    val reimburseStates: Map<String, LinkedReimburseState> = emptyMap(),
    val ledgerFilter: LedgerFilterState = LedgerFilterState(),
    val filteredTransactions: List<TransactionItem> = emptyList(),
    val runningTotals: RunningTotals = RunningTotals(0, Money.ZERO, Money.ZERO),
    val prefs: UserPrefs = UserPrefs(),
    val categoryRules: List<ParserCategoryRule> = emptyList(),
    val quickTemplates: List<QuickTemplateModel> = emptyList(),
    val searchQuery: String = "",
) {
    val activeLedger: LedgerModel? get() = ledgers.firstOrNull { it.id == activeLedgerId } ?: ledgers.firstOrNull()
}

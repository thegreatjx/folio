package app.folio.ui.analytics

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.*
import app.folio.data.repo.TagModel
import app.folio.data.repo.TransactionItem
import app.folio.feature.ai.ui.AnalyticsSummaryCopyRow
import app.folio.ui.AnalyticsUiState
import app.folio.ui.FolioUiState
import app.folio.ui.components.*
import app.folio.ui.home.TransactionDetailSheet
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt

internal val ANALYTICS_DIVIDER_INDENT = 66.dp

@Composable
fun AnalyticsScreen(
    state: FolioUiState,
    analyticsState: AnalyticsUiState,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSelectMonth: (YearMonth) -> Unit,
    onToggleCalendarMode: (Boolean) -> Unit,
    onSelectPeriodKind: (AnalyticsPeriodKind) -> Unit,
    onStepPeriod: (Int) -> Unit,
    onSelectCustomRange: (LocalDate, LocalDate) -> Unit,
    onSelectNetWorthMonths: (Int) -> Unit,
    onQuickAddForDate: (LocalDate) -> Unit,
    onDeleteTx: (String, String?) -> Unit,
    onUpdateTx: (DraftTransaction, List<String>, () -> Unit) -> Unit,
    onRefundTx: (TransactionItem, Money, String, String) -> Unit,
    onSettleReimburse: (TransactionItem, Money, String, String?) -> Unit,
    onSettleReimbursePartial: (TransactionItem, Money, String) -> Unit,
    onBuildSummary: (isYear: Boolean) -> String,
    onShowNotice: (String) -> Unit,
    onCreateTag: (suspend (String, String) -> Result<TagModel>)? = null,
    onHeaderCollapsedChange: (Boolean) -> Unit = {},
) {
    val colors = LocalFolioColors.current
    val listState = rememberLazyListState()
    val masked = state.prefs.hideAmounts
    val showCalendar = state.prefs.analyticsCalendarTab
    val report = analyticsState.analyticsReport

    var flowKindIdx by remember { mutableIntStateOf(0) }
    var inspectingTx by remember { mutableStateOf<TransactionItem?>(null) }
    var drilldownSlice by remember { mutableStateOf<Pair<CategorySlice, Boolean>?>(null) }
    var showCustomRangeSheet by remember { mutableStateOf(false) }

    val periodTitle = remember(showCalendar, state.selectedMonth, analyticsState.analyticsPeriodKind, report?.range) {
        if (showCalendar || analyticsState.analyticsPeriodKind == AnalyticsPeriodKind.MONTH) {
            "${state.selectedMonth.year}年${state.selectedMonth.monthValue}月"
        } else {
            val r = report?.range
            when (analyticsState.analyticsPeriodKind) {
                AnalyticsPeriodKind.WEEK -> r?.let { "${it.start.monthValue}/${it.start.dayOfMonth} - ${it.endInclusive.monthValue}/${it.endInclusive.dayOfMonth}" } ?: "本周"
                AnalyticsPeriodKind.YEAR -> "${r?.start?.year ?: analyticsState.analyticsAnchorDate.year}年"
                AnalyticsPeriodKind.ALL -> "全部时间"
                AnalyticsPeriodKind.CUSTOM -> r?.let { "${it.start.monthValue}/${it.start.dayOfMonth} - ${it.endInclusive.monthValue}/${it.endInclusive.dayOfMonth}" } ?: "自定义"
                AnalyticsPeriodKind.MONTH -> ""
            }
        }
    }
    val canStep = showCalendar || analyticsState.analyticsPeriodKind != AnalyticsPeriodKind.ALL

    Box(Modifier.fillMaxSize().background(colors.canvas)) {
        CopilotImmersionHeader(
            listState = listState,
            backdropHeight = 264.dp,
            onCollapseChanged = onHeaderCollapsedChange,
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(
                start = FolioSpacing.screenHorizontal,
                end = FolioSpacing.screenHorizontal,
                bottom = FolioSpacing.dockBottomClearance,
            ),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.sectionGap),
        ) {
            item(key = "header", contentType = "header") {
                ImmersionPeriodHeaderRow(
                    title = periodTitle,
                    onPrev = { if (showCalendar) onPrevMonth() else onStepPeriod(-1) },
                    onNext = { if (showCalendar) onNextMonth() else onStepPeriod(1) },
                    canStep = canStep,
                ) {
                    Box(Modifier.offset(x = (-6).dp).width(106.dp)) {
                        EditorialSegmentedBar(
                            options = listOf("统计", "日历"),
                            selectedIndex = if (showCalendar) 1 else 0,
                            onSelect = { onToggleCalendarMode(it == 1) },
                            onImmersionHeader = true,
                        )
                    }
                }
            }

            if (!showCalendar && report != null) {
                item(key = "overview", contentType = "overview") { PeriodOverviewCard(report, masked) }
                item(key = "period_strip", contentType = "period_filter") {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(FolioSpacing.sm)) {
                        AnalyticsPeriodKind.entries.forEach { kind ->
                            FilterPill(kind.label, analyticsState.analyticsPeriodKind == kind, {
                                if (kind == AnalyticsPeriodKind.CUSTOM) showCustomRangeSheet = true else onSelectPeriodKind(kind)
                            })
                        }
                    }
                }
                item(key = "flow_switch", contentType = "flow_filter") {
                    Row(horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                        FilterPill("支出 ${if (masked) "••••" else report.expense.format()}", flowKindIdx == 0, { flowKindIdx = 0 })
                        FilterPill("收入 ${if (masked) "••••" else report.income.format()}", flowKindIdx == 1, { flowKindIdx = 1 })
                    }
                }
                item(key = "donut", contentType = "donut") {
                    val isIncome = flowKindIdx == 1
                    InteractiveDonutAndRanking(
                        title = if (isIncome) "收入构成" else "支出构成",
                        totalMoney = if (isIncome) report.income else report.expense,
                        groupedSlices = if (isIncome) report.incomeSlicesGrouped else report.expenseSlicesGrouped,
                        fullSlices = if (isIncome) report.incomeSlicesFull else report.expenseSlicesFull,
                        masked = masked,
                        onDrilldown = { drilldownSlice = it to isIncome },
                    )
                }
                item(key = "trend", contentType = "trend") { CashflowTrendCard(report, masked) }
                item(key = "networth_trend", contentType = "networth_trend") { NetWorthTrendCard(analyticsState.netWorthSeries, analyticsState.netWorthMonthsBack, masked, onSelectNetWorthMonths) }
                if (report.topExpenseTxIds.isNotEmpty() && flowKindIdx == 0) {
                    item(key = "top_expenses", contentType = "top_expenses") {
                        val txById = remember(state.allTransactions) { state.allTransactions.associateBy { it.id } }
                        val topItems = remember(report.topExpenseTxIds, txById, masked) {
                            report.topExpenseTxIds.mapNotNull { (id, amt) ->
                                txById[id]?.let { tx -> (if (masked) tx.copy(subtitle = tx.maskedSubtitle) else tx) to amt }
                            }
                        }
                        if (topItems.isNotEmpty()) TopExpensesCard(topItems, masked) { inspectingTx = it }
                    }
                }
                item(key = "copy_summary", contentType = "copy_summary") {
                    AnalyticsSummaryCopyRow(onBuildSummary = onBuildSummary, onCopied = onShowNotice)
                }
            } else if (showCalendar) {
                item(key = "calendar", contentType = "calendar") { HeatmapCalendarSection(state, masked, onSelectMonth, { inspectingTx = it }, onQuickAddForDate) }
            } else {
                item(key = "report_loading", contentType = "loading_skeleton") {
                    Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sectionGap)) {
                        HeroSurfaceCard {
                            Column(Modifier.fillMaxWidth().padding(FolioSpacing.xl), Arrangement.spacedBy(FolioSpacing.md)) {
                                Box(Modifier.width(96.dp).height(14.dp).clip(RoundedCornerShape(7.dp)).background(colors.surfaceSubtle))
                                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.sm)) {
                                    repeat(3) {
                                        Box(Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(FolioRadii.chip)).background(colors.surfaceSubtle))
                                    }
                                }
                            }
                        }
                        FolioCard {
                            Column(Modifier.fillMaxWidth().padding(FolioSpacing.xl), Arrangement.spacedBy(FolioSpacing.md)) {
                                Box(Modifier.width(120.dp).height(16.dp).clip(RoundedCornerShape(8.dp)).background(colors.surfaceSubtle))
                                Box(Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(FolioRadii.cardInner)).background(colors.surfaceSubtle))
                            }
                        }
                    }
                }
            }
        }
        CopilotStatusBarScrim(listState = listState, modifier = Modifier.align(Alignment.TopCenter))
    }

    drilldownSlice?.let { (slice, isIncome) ->
        val range = report?.range
        val targetIds = remember(slice, state.accounts) {
            val baseIds = if (slice.isMergedOther) slice.mergedCategoryIds else listOf(slice.categoryId) + slice.childCategoryIds
            val roots = baseIds.toSet()
            val childIds = state.accounts.filter { acc -> acc.parentId != null && acc.parentId in roots }.map { it.id }
            (baseIds + childIds).toSet()
        }
        val accountType = if (isIncome) AccountType.INCOME else AccountType.EXPENSE
        val matchingTxs = remember(state.allTransactions, range, targetIds, accountType) {
            if (range == null) emptyList() else state.allTransactions.filter { tx ->
                !tx.excludeFromStats && tx.localDate in range && tx.postings.any { p ->
                    p.accountId in targetIds && p.accountType == accountType
                }
            }.sortedByDescending { it.displayAmount.absolute.minor }
        }
        CategoryDrilldownSheet(slice, matchingTxs, targetIds, isIncome, masked, { drilldownSlice = null }) { drilldownSlice = null; inspectingTx = it }
    }

    if (showCustomRangeSheet) {
        CustomRangeSheet({ showCustomRangeSheet = false }) { s, e -> onSelectCustomRange(s, e); showCustomRangeSheet = false }
    }

    inspectingTx?.let { tx ->
        TransactionDetailSheet(
            tx = tx,
            accounts = state.accounts,
            tags = state.tags,
            masked = masked,
            refundState = state.refundStates[tx.id],
            reimburseState = state.reimburseStates[tx.id],
            onUpdateTx = onUpdateTx,
            onDismiss = { inspectingTx = null },
            onDelete = { onDeleteTx(tx.id, tx.title); inspectingTx = null },
            onRefund = { amt, accId -> onRefundTx(tx, amt, accId, ""); inspectingTx = null },
            onRefundWithNote = { amt, accId, note -> onRefundTx(tx, amt, accId, note); inspectingTx = null },
            onSettleReimburse = { amt, accId, catId -> onSettleReimburse(tx, amt, accId, catId); inspectingTx = null },
            onSettleReimbursePartial = { amt, accId -> onSettleReimbursePartial(tx, amt, accId); inspectingTx = null },
            onCreateTag = onCreateTag,
        )
    }
}

@Composable
private fun PeriodOverviewCard(report: AnalyticsReport, masked: Boolean) {
    val colors = LocalFolioColors.current
    HeroSurfaceCard {
        Column(Modifier.fillMaxWidth().padding(FolioSpacing.xl), Arrangement.spacedBy(FolioSpacing.lg)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.sm)) {
                MetricCol("总支出", report.expense, colors.inkPrimary, masked, report.expenseDelta, true, Modifier.weight(1f))
                MetricCol("总收入", report.income, colors.income, masked, report.incomeDelta, false, Modifier.weight(1f))
                MetricCol("净结余", report.net, if (report.net.isNegative) colors.danger else colors.inkPrimary, masked, null, false, Modifier.weight(1f))
            }
            HairlineDivider()
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("日均支出 ${if (masked) "••••" else report.dailyAverageExpense.format()}", style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures), color = colors.inkSecondary)
                val rateText = report.savingsRate?.let { "${(it * 100.0).roundToInt()}%" } ?: "--"
                Text("结余率 ${if (masked) "••••" else rateText} · ${report.txCount} 笔", style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures), color = colors.inkSecondary)
            }
        }
    }
}

@Composable
internal fun MetricCol(
    label: String,
    money: Money,
    color: Color,
    masked: Boolean,
    delta: PeriodDelta? = null,
    invertDeltaColor: Boolean = false,
    modifier: Modifier = Modifier,
    align: Alignment.Horizontal = Alignment.Start,
) {
    val colors = LocalFolioColors.current
    Column(modifier, Arrangement.spacedBy(FolioSpacing.xs), align) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
        AmountText(money, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold), color = color, masked = masked)
        delta?.deltaRatio?.takeIf { !masked }?.let { ratio ->
            val pct = (ratio * 100.0).roundToInt()
            val isGood = if (invertDeltaColor) pct <= 0 else pct >= 0
            TrendDeltaPill(text = "${if (pct > 0) "+" else ""}$pct%", positive = isGood, neutral = pct == 0)
        }
    }
}

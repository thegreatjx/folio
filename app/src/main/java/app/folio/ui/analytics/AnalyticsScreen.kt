package app.folio.ui.analytics

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.*
import app.folio.data.repo.TransactionItem
import app.folio.feature.ai.ui.AnalyticsSummaryCopyRow
import app.folio.ui.FolioUiState
import app.folio.ui.components.*
import app.folio.ui.home.TransactionDetailSheet
import app.folio.ui.home.TransactionRow
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import com.kizitonwose.calendar.compose.HorizontalCalendar
import com.kizitonwose.calendar.compose.rememberCalendarState
import com.kizitonwose.calendar.core.DayPosition
import kotlinx.coroutines.flow.distinctUntilChanged
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlin.math.*

private val LEDGER_DIVIDER_INDENT = 66.dp

@Composable
fun AnalyticsScreen(
    state: FolioUiState,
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
    onRefundTx: (TransactionItem, Money, String) -> Unit,
    onSettleReimburse: (TransactionItem, Money, String, String?) -> Unit,
    onBuildSummary: (isYear: Boolean) -> String,
    onShowNotice: (String) -> Unit,
) {
    val colors = LocalFolioColors.current
    val masked = state.prefs.hideAmounts
    val showCalendar = state.prefs.analyticsCalendarTab
    val report = state.analyticsReport

    var flowKindIdx by remember { mutableIntStateOf(0) }
    var inspectingTx by remember { mutableStateOf<TransactionItem?>(null) }
    var drilldownSlice by remember { mutableStateOf<Pair<CategorySlice, Boolean>?>(null) }
    var showCustomRangeSheet by remember { mutableStateOf(false) }

    val periodTitle = remember(showCalendar, state.selectedMonth, state.analyticsPeriodKind, report?.range) {
        if (showCalendar || state.analyticsPeriodKind == AnalyticsPeriodKind.MONTH) {
            "${state.selectedMonth.year}年${state.selectedMonth.monthValue}月"
        } else {
            val r = report?.range
            when (state.analyticsPeriodKind) {
                AnalyticsPeriodKind.WEEK -> r?.let { "${it.start.monthValue}/${it.start.dayOfMonth} - ${it.endInclusive.monthValue}/${it.endInclusive.dayOfMonth}" } ?: "本周"
                AnalyticsPeriodKind.YEAR -> "${r?.start?.year ?: state.analyticsAnchorDate.year}年"
                AnalyticsPeriodKind.ALL -> "全部时间"
                AnalyticsPeriodKind.CUSTOM -> r?.let { "${it.start.monthValue}/${it.start.dayOfMonth} - ${it.endInclusive.monthValue}/${it.endInclusive.dayOfMonth}" } ?: "自定义"
                AnalyticsPeriodKind.MONTH -> ""
            }
        }
    }
    val canStep = showCalendar || state.analyticsPeriodKind != AnalyticsPeriodKind.ALL

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(colors.canvas).navigationBarsPadding(),
        contentPadding = PaddingValues(
            start = FolioSpacing.screenHorizontal,
            end = FolioSpacing.screenHorizontal,
            top = FolioSpacing.sm,
            bottom = FolioSpacing.dockBottomClearance,
        ),
        verticalArrangement = Arrangement.spacedBy(FolioSpacing.sectionGap),
    ) {
        item(key = "header") {
            PeriodSwitcherHeader(
                title = periodTitle,
                onPrev = { if (showCalendar) onPrevMonth() else onStepPeriod(-1) },
                onNext = { if (showCalendar) onNextMonth() else onStepPeriod(1) },
                canStep = canStep,
            ) {
                Box(Modifier.offset(x = (-10).dp).width(108.dp)) {
                    EditorialSegmentedBar(listOf("统计", "日历"), if (showCalendar) 1 else 0, { onToggleCalendarMode(it == 1) })
                }
            }
        }

        if (!showCalendar && report != null) {
            item(key = "period_strip") {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(FolioSpacing.sm)) {
                    AnalyticsPeriodKind.entries.forEach { kind ->
                        FilterPill(kind.label, state.analyticsPeriodKind == kind, {
                            if (kind == AnalyticsPeriodKind.CUSTOM) showCustomRangeSheet = true else onSelectPeriodKind(kind)
                        })
                    }
                }
            }
            item(key = "overview") { PeriodOverviewCard(report, masked) }
            item(key = "copy_summary") {
                AnalyticsSummaryCopyRow(
                    onBuildSummary = onBuildSummary,
                    onCopied = onShowNotice,
                )
            }
            item(key = "flow_switch") {
                Row(horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                    FilterPill("支出 ${if (masked) "••••" else report.expense.format()}", flowKindIdx == 0, { flowKindIdx = 0 })
                    FilterPill("收入 ${if (masked) "••••" else report.income.format()}", flowKindIdx == 1, { flowKindIdx = 1 })
                }
            }
            item(key = "donut") {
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
            item(key = "trend") { CashflowTrendCard(report, masked) }
            item(key = "networth_trend") { NetWorthTrendCard(state.netWorthSeries, state.netWorthMonthsBack, masked, onSelectNetWorthMonths) }
            if (report.topExpenseTxIds.isNotEmpty() && flowKindIdx == 0) {
                item(key = "top_expenses") {
                    val txById = remember(state.allTransactions) { state.allTransactions.associateBy { it.id } }
                    val topItems = remember(report.topExpenseTxIds, txById) { report.topExpenseTxIds.mapNotNull { (id, amt) -> txById[id]?.let { it to amt } } }
                    if (topItems.isNotEmpty()) TopExpensesCard(topItems, masked) { inspectingTx = it }
                }
            }
            if (report.channelBreakdown.isNotEmpty() && flowKindIdx == 0) {
                item(key = "channels") { ChannelDistributionCard(report.channelBreakdown, masked) }
            }
        } else if (showCalendar) {
            item(key = "calendar") { HeatmapCalendarSection(state, masked, onSelectMonth, { inspectingTx = it }, onQuickAddForDate) }
        }
    }

    drilldownSlice?.let { (slice, isIncome) ->
        val range = report?.range
        val targetIds = remember(slice) { if (slice.isMergedOther) slice.mergedCategoryIds.toSet() else setOf(slice.categoryId) }
        val matchingTxs = remember(state.allTransactions, range, targetIds, isIncome) {
            if (range == null) emptyList() else state.allTransactions.filter { tx ->
                !tx.excludeFromStats && tx.localDate in range && tx.postings.any { p ->
                    p.accountId in targetIds && ((isIncome && p.accountType == AccountType.INCOME) || (!isIncome && p.accountType == AccountType.EXPENSE))
                }
            }.sortedByDescending { it.displayAmount.absolute.minor }
        }
        CategoryDrilldownSheet(slice, matchingTxs, masked, { drilldownSlice = null }) { drilldownSlice = null; inspectingTx = it }
    }

    if (showCustomRangeSheet) {
        CustomRangeSheet({ showCustomRangeSheet = false }) { s, e -> onSelectCustomRange(s, e); showCustomRangeSheet = false }
    }

    inspectingTx?.let { tx ->
        TransactionDetailSheet(
            tx = tx,
            accounts = state.accounts,
            refundState = state.refundStates[tx.id],
            reimburseState = state.reimburseStates[tx.id],
            onDismiss = { inspectingTx = null },
            onDelete = { onDeleteTx(tx.id, tx.title); inspectingTx = null },
            onRefund = { amt, accId -> onRefundTx(tx, amt, accId); inspectingTx = null },
            onSettleReimburse = { amt, accId, catId -> onSettleReimburse(tx, amt, accId, catId); inspectingTx = null },
        )
    }
}

@Composable
private fun PeriodOverviewCard(report: AnalyticsReport, masked: Boolean) {
    val colors = LocalFolioColors.current
    FolioCard(cornerRadius = FolioRadii.hero) {
        Column(Modifier.fillMaxWidth().padding(FolioSpacing.xl), Arrangement.spacedBy(FolioSpacing.lg)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                MetricCol("总支出", report.expense, colors.inkPrimary, masked, report.expenseDelta, true, Modifier.weight(1f))
                MetricCol("总收入", report.income, colors.income, masked, report.incomeDelta, false, Modifier.weight(1f))
                MetricCol("净结余", report.net, if (report.net.isNegative) colors.danger else colors.inkPrimary, masked, null, false, Modifier.weight(1f))
            }
            HairlineDivider()
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(
                    "日均支出 ${if (masked) "••••" else report.dailyAverageExpense.format()}",
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures),
                    color = colors.inkSecondary,
                )
                val rateText = report.savingsRate?.let { "${(it * 100.0).roundToInt()}%" } ?: "--"
                Text(
                    "结余率 $rateText · ${report.txCount} 笔",
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures),
                    color = colors.inkSecondary,
                )
            }
        }
    }
}

@Composable
private fun MetricCol(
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
        AmountText(
            money,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
            color = color,
            masked = masked,
        )
        delta?.deltaRatio?.takeIf { !masked }?.let { ratio ->
            val pct = (ratio * 100.0).roundToInt()
            val isGood = if (invertDeltaColor) pct <= 0 else pct >= 0
            Text(
                "较上期 ${if (pct > 0) "+" else ""}$pct%",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontFeatureSettings = FolioTabularFeatures),
                color = if (pct == 0) colors.inkTertiary else if (isGood) colors.income else colors.danger,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun InteractiveDonutAndRanking(
    title: String,
    totalMoney: Money,
    groupedSlices: List<CategorySlice>,
    fullSlices: List<CategorySlice>,
    masked: Boolean,
    onDrilldown: (CategorySlice) -> Unit,
) {
    val colors = LocalFolioColors.current
    var showAllSlices by remember(groupedSlices) { mutableStateOf(false) }
    val displaySlices = if (showAllSlices) fullSlices else groupedSlices
    var selectedIdx by remember(displaySlices) { mutableIntStateOf(-1) }
    val selectedItem = displaySlices.getOrNull(selectedIdx)
    val hasMergedTail = groupedSlices.size < fullSlices.size

    Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.lg)) {
        FolioCard {
            Column(
                modifier = Modifier.fillMaxWidth().padding(FolioSpacing.xl),
                verticalArrangement = Arrangement.spacedBy(FolioSpacing.lg),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                    when {
                        selectedItem != null -> Text(
                            "明细 (${selectedItem.txCount}笔)",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.accent,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.accentSoft)
                                .pressScaleClickable(haptic = FolioHaptic.TICK) { onDrilldown(selectedItem) }
                                .padding(horizontal = FolioSpacing.md, vertical = FolioSpacing.xs),
                        )
                        hasMergedTail -> Text(
                            if (showAllSlices) "合并小项" else "全部(${fullSlices.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.accent,
                            modifier = Modifier.pressScaleClickable(haptic = FolioHaptic.TICK) { showAllSlices = !showAllSlices },
                        )
                    }
                }
                if (displaySlices.isEmpty()) {
                    Box(Modifier.fillMaxWidth().height(120.dp), Alignment.Center) {
                        Text("当前周期暂无分类数据", style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
                    }
                } else {
                    val segmentColors = remember(displaySlices, colors.isDark) { displaySlices.map { colors.categoryColor(it.iconKey) } }
                    val gapDegrees = if (displaySlices.size > 1) 4f else 0f
                    val availableSweep = (360f - gapDegrees * displaySlices.size).coerceAtLeast(180f)
                    val normalizedSweeps = remember(displaySlices, availableSweep) {
                        val raw = displaySlices.map { (it.exactRatio.toFloat() * availableSweep).coerceAtLeast(2.5f) }
                        val sum = raw.sum().coerceAtLeast(1f)
                        raw.map { it * (availableSweep / sum) }
                    }
                    Box(
                        modifier = Modifier
                            .size(196.dp)
                            .pointerInput(displaySlices, normalizedSweeps) {
                                detectTapGestures { offset ->
                                    val dx = offset.x - size.width / 2f
                                    val dy = offset.y - size.height / 2f
                                    if (hypot(dx.toDouble(), dy.toDouble()) < size.width * 0.25) {
                                        selectedIdx = -1
                                        return@detectTapGestures
                                    }
                                    var deg = (atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat() + 90f
                                    if (deg < 0f) deg += 360f
                                    var cursor = 0f
                                    for (i in displaySlices.indices) {
                                        val sweep = normalizedSweeps[i] + gapDegrees
                                        if (deg in cursor..(cursor + sweep)) {
                                            selectedIdx = if (selectedIdx == i) -1 else i
                                            break
                                        }
                                        cursor += sweep
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(Modifier.fillMaxSize()) {
                            val stroke = 20.dp.toPx()
                            val inset = stroke / 2f + 6.dp.toPx()
                            val baseSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                            var startAngle = -90f
                            displaySlices.forEachIndexed { idx, _ ->
                                val sweep = normalizedSweeps[idx]
                                val isSel = idx == selectedIdx
                                val midRad = (startAngle + sweep / 2f) * PI / 180.0
                                val shift = if (isSel) 5.dp.toPx() else 0f
                                drawArc(
                                    segmentColors[idx],
                                    startAngle,
                                    sweep,
                                    false,
                                    Offset(inset + (cos(midRad) * shift).toFloat(), inset + (sin(midRad) * shift).toFloat()),
                                    baseSize,
                                    style = Stroke(if (isSel) stroke + 3.dp.toPx() else stroke, cap = StrokeCap.Round),
                                )
                                startAngle += sweep + gapDegrees
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(selectedItem?.categoryName ?: "总计", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary, maxLines = 1)
                            AmountText(
                                selectedItem?.amount ?: totalMoney,
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                                color = colors.inkPrimary,
                                masked = masked,
                            )
                            selectedItem?.let {
                                Text(
                                    "${it.percentInt}% · ${it.txCount}笔",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                                    color = colors.categoryColor(it.iconKey),
                                )
                            }
                        }
                    }
                }
            }
        }

        if (displaySlices.isNotEmpty()) {
            FolioCard {
                displaySlices.forEachIndexed { idx, cat ->
                    key(cat.categoryId) {
                        val catColor = colors.categoryColor(cat.iconKey)
                        val isSel = idx == selectedIdx
                        val animatedRatio by animateFloatAsState(
                            cat.exactRatio.toFloat().coerceAtLeast(0.03f),
                            spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
                            label = "bar_${cat.categoryId}",
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isSel) colors.accentSoft.copy(alpha = 0.35f) else Color.Transparent)
                                .pressScaleClickable(pressedScale = 0.985f, haptic = FolioHaptic.TICK) {
                                    if (isSel) onDrilldown(cat) else selectedIdx = idx
                                }
                                .padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
                        ) {
                            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.md), Alignment.CenterVertically) {
                                CategoryBadge(cat.iconKey, selected = isSel, size = 38.dp, iconSize = 18.dp)
                                Column(Modifier.weight(1f)) {
                                    Text(cat.categoryName, style = MaterialTheme.typography.bodyLarge, color = colors.inkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${cat.txCount} 笔${if (isSel) " · 再点查看明细" else ""}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isSel) colors.accent else colors.inkTertiary,
                                    )
                                }
                                Text("${cat.percentInt}%", style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures), color = colors.inkTertiary)
                                AmountText(cat.amount, style = MaterialTheme.typography.titleSmall, color = colors.inkPrimary, masked = masked)
                                Icon(
                                    FolioIcons.ChevronRight,
                                    "查看明细",
                                    Modifier.size(16.dp).pressScaleClickable(haptic = FolioHaptic.TICK) { onDrilldown(cat) },
                                    colors.inkTertiary,
                                )
                            }
                            BudgetProgressPill(
                                progress = animatedRatio,
                                fillColor = catColor,
                                modifier = Modifier.padding(start = 50.dp),
                                height = 6.dp,
                            )
                        }
                        if (idx < displaySlices.lastIndex) HairlineDivider(startIndent = LEDGER_DIVIDER_INDENT)
                    }
                }
            }
        }
    }
}

@Composable
private fun CashflowTrendCard(report: AnalyticsReport, masked: Boolean) {
    val colors = LocalFolioColors.current
    var modeIdx by remember { mutableIntStateOf(0) }
    val buckets = report.trendBuckets
    val hasData = remember(buckets) { buckets.any { it.expense.isPositive || it.income.isPositive } }
    val netPoints = remember(buckets) { buckets.map { it.label to it.net } }

    FolioCard {
        Column(Modifier.fillMaxWidth().padding(FolioSpacing.xl), Arrangement.spacedBy(FolioSpacing.md)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("收支趋势", style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                Box(Modifier.width(132.dp)) { EditorialSegmentedBar(listOf("对比柱", "结余线"), modeIdx, { modeIdx = it }) }
            }
            when {
                !hasData -> Box(Modifier.fillMaxWidth().height(120.dp), Alignment.Center) {
                    Text("当前周期暂无收支趋势数据", style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
                }
                modeIdx == 0 -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(FolioSpacing.lg)) {
                        LegendDot(colors.accent, "支出")
                        LegendDot(colors.income, "收入")
                    }
                    GroupedBarChart(buckets, colors.accent, colors.income)
                }
                else -> InteractiveLineChart(netPoints, colors.accent, masked)
            }
        }
    }
}

@Composable
private fun GroupedBarChart(buckets: List<TrendBucket>, expColor: Color, incColor: Color) {
    val colors = LocalFolioColors.current
    val maxMinor = remember(buckets) { buckets.maxOfOrNull { maxOf(it.expense.minor, it.income.minor) }?.coerceAtLeast(1L) ?: 1L }
    Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
        Canvas(Modifier.fillMaxWidth().height(148.dp)) {
            if (buckets.isEmpty()) return@Canvas
            val padTop = 8.dp.toPx()
            val padBottom = 4.dp.toPx()
            val usableH = size.height - padTop - padBottom
            val groupW = size.width / buckets.size
            val barW = (groupW * 0.34f).coerceIn(4.dp.toPx(), 10.dp.toPx())
            val gap = (barW * 0.25f).coerceAtLeast(1.5.dp.toPx())
            val radius = CornerRadius(barW / 2f, barW / 2f)
            val baseY = padTop + usableH
            buckets.forEachIndexed { idx, b ->
                val cx = idx * groupW + groupW / 2f
                val expH = ((b.expense.minor.coerceAtLeast(0L).toFloat() / maxMinor.toFloat()) * usableH).coerceIn(0f, usableH)
                val incH = ((b.income.minor.coerceAtLeast(0L).toFloat() / maxMinor.toFloat()) * usableH).coerceIn(0f, usableH)
                if (expH > 0f) drawRoundRect(expColor, Offset(cx - barW - gap / 2f, baseY - expH), Size(barW, expH), radius)
                if (incH > 0f) drawRoundRect(incColor, Offset(cx + gap / 2f, baseY - incH), Size(barW, incH), radius)
            }
        }
        val step = (buckets.size / 6).coerceAtLeast(1)
        Row(Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.xs), Arrangement.SpaceBetween) {
            buckets.forEachIndexed { idx, b ->
                if (idx % step == 0 || idx == buckets.lastIndex) {
                    Text(
                        b.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontFeatureSettings = FolioTabularFeatures),
                        color = colors.inkTertiary,
                    )
                }
            }
        }
    }
}

@Composable
private fun NetWorthTrendCard(series: List<NetWorthPoint>, monthsBack: Int, masked: Boolean, onSelectMonths: (Int) -> Unit) {
    val colors = LocalFolioColors.current
    val latest = series.lastOrNull()
    val first = series.firstOrNull()
    val diff = if (latest != null && first != null) latest.netWorth - first.netWorth else Money.ZERO
    val points = remember(series) { series.map { it.label to it.netWorth } }

    FolioCard {
        Column(Modifier.fillMaxWidth().padding(FolioSpacing.xl), Arrangement.spacedBy(FolioSpacing.md)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("净资产走势", style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                    if (latest != null) {
                        Text(
                            "近${monthsBack}月变化 ${if (masked) "••••" else "${if (diff.isPositive) "+" else ""}${diff.format()}"}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                            color = if (diff.isNegative) colors.danger else colors.income,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(3 to "3月", 6 to "6月", 12 to "1年").forEach { (m, label) ->
                        val active = monthsBack == m
                        Text(
                            label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium),
                            color = if (active) colors.onAccentSoft else colors.inkSecondary,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) colors.accentSoft else colors.surfaceSubtle)
                                .pressScaleClickable(haptic = FolioHaptic.TICK) { onSelectMonths(m) }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            if (points.size < 2) {
                Box(Modifier.fillMaxWidth().height(120.dp), Alignment.Center) {
                    Text("暂无资产历史数据", style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
                }
            } else {
                InteractiveLineChart(points, colors.income, masked)
            }
        }
    }
}

@Composable
private fun InteractiveLineChart(points: List<Pair<String, Money>>, lineColor: Color, masked: Boolean) {
    val colors = LocalFolioColors.current
    var selectedIdx by remember(points) { mutableIntStateOf(points.lastIndex) }
    val clampedIdx = selectedIdx.coerceIn(0, (points.size - 1).coerceAtLeast(0))
    val activePoint = points.getOrNull(clampedIdx)
    val values = remember(points) { points.map { it.second.minor.toFloat() } }
    val minVal = remember(values) { values.minOrNull() ?: 0f }
    val maxVal = remember(values) { values.maxOrNull() ?: 0f }
    val span = (maxVal - minVal).coerceAtLeast(1f)

    Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
        activePoint?.let {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(it.first, style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                AmountText(it.second, style = MaterialTheme.typography.titleSmall, color = lineColor, masked = masked)
            }
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .pointerInput(points) {
                    detectTapGestures { offset ->
                        if (points.size >= 2) {
                            val padX = 12.dp.toPx()
                            val frac = ((offset.x - padX) / (size.width - padX * 2f).coerceAtLeast(1f)).coerceIn(0f, 1f)
                            selectedIdx = (frac * (points.size - 1)).roundToInt()
                        }
                    }
                },
        ) {
            if (points.size < 2) return@Canvas
            val padX = 12.dp.toPx()
            val padY = 12.dp.toPx()
            val usableW = size.width - padX * 2f
            val usableH = size.height - padY * 2f
            val stepX = usableW / (points.size - 1)
            val coords = values.mapIndexed { idx, v ->
                Offset(padX + idx * stepX, padY + usableH * (1f - ((v - minVal) / span).coerceIn(0f, 1f)))
            }
            drawSmoothAreaLine(
                coords,
                padY + usableH,
                lineColor,
                listOf(lineColor.copy(alpha = 0.22f), Color.Transparent),
                2.5.dp.toPx(),
            )
            val sel = coords[clampedIdx]
            drawLine(lineColor.copy(alpha = 0.28f), Offset(sel.x, padY), Offset(sel.x, padY + usableH), 1.dp.toPx())
            drawCircle(colors.surface, 6.dp.toPx(), sel)
            drawCircle(lineColor, 4.dp.toPx(), sel)
        }
        val step = (points.size / 6).coerceAtLeast(1)
        Row(Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.sm), Arrangement.SpaceBetween) {
            points.forEachIndexed { idx, (label, _) ->
                if (idx % step == 0 || idx == points.lastIndex) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = if (idx == clampedIdx) FontWeight.SemiBold else FontWeight.Normal,
                            fontFeatureSettings = FolioTabularFeatures,
                        ),
                        color = if (idx == clampedIdx) lineColor else colors.inkTertiary,
                    )
                }
            }
        }
    }
}

@Composable
private fun TopExpensesCard(items: List<Pair<TransactionItem, Money>>, masked: Boolean, onClickTx: (TransactionItem) -> Unit) {
    val colors = LocalFolioColors.current
    FolioCard {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.xl, vertical = FolioSpacing.lg),
            Arrangement.SpaceBetween,
            Alignment.CenterVertically,
        ) {
            Text("大额消费排行", style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
            Text("Top ${items.size}", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
        }
        HairlineDivider()
        items.forEachIndexed { idx, (tx, _) ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .pressScaleClickable(pressedScale = 0.985f) { onClickTx(tx) }
                    .padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
                Arrangement.spacedBy(FolioSpacing.md),
                Alignment.CenterVertically,
            ) {
                Text(
                    "${idx + 1}",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = FolioTabularFeatures),
                    color = if (idx < 3) colors.accent else colors.inkTertiary,
                    modifier = Modifier.width(18.dp),
                    textAlign = TextAlign.Center,
                )
                CategoryBadge(tx.iconKey, size = 36.dp, iconSize = 17.dp)
                Column(Modifier.weight(1f)) {
                    Text(tx.title, style = MaterialTheme.typography.bodyLarge, color = colors.inkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${tx.localDate.monthValue}月${tx.localDate.dayOfMonth}日 · ${tx.subtitle}", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                AmountText(tx.displayAmount, style = MaterialTheme.typography.titleSmall, color = colors.inkPrimary, masked = masked)
            }
            if (idx < items.lastIndex) HairlineDivider(startIndent = 82.dp)
        }
    }
}

@Composable
private fun ChannelDistributionCard(channels: List<ChannelSlice>, masked: Boolean) {
    val colors = LocalFolioColors.current
    FolioCard {
        Column(Modifier.fillMaxWidth().padding(FolioSpacing.xl), Arrangement.spacedBy(FolioSpacing.md)) {
            Text("支付渠道分布", style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
            channels.forEach { ch ->
                val (code, brandColor, monogram) = when (ch.channel) {
                    PaymentChannel.WECHAT -> Triple("WECHAT", colors.income, "微")
                    PaymentChannel.ALIPAY -> Triple("ALIPAY", colors.accent, "支")
                    PaymentChannel.UNIONPAY -> Triple("UNIONPAY", colors.danger, "闪")
                    PaymentChannel.BANK_CARD -> Triple(null, colors.transfer, "卡")
                    PaymentChannel.CASH -> Triple(null, colors.warning, "现")
                    else -> Triple(null, colors.inkSecondary, "付")
                }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.md), Alignment.CenterVertically) {
                    BankBadge(monogram, brandColor, size = 34.dp, fontSize = 13.sp, bankCode = code)
                    Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                            Text("${ch.label} (${ch.txCount}笔)", style = MaterialTheme.typography.bodyMedium, color = colors.inkPrimary)
                            Text(
                                "${ch.percentInt}% · ${if (masked) "••••" else ch.amount.format()}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures),
                                color = colors.inkSecondary,
                            )
                        }
                        BudgetProgressPill(ch.exactRatio.toFloat().coerceIn(0.03f, 1f), brandColor, height = 6.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.labelSmall, color = LocalFolioColors.current.inkSecondary)
    }
}

@Composable
private fun HeatmapCalendarSection(
    state: FolioUiState,
    masked: Boolean,
    onSelectMonth: (YearMonth) -> Unit,
    onClickTx: (TransactionItem) -> Unit,
    onQuickAddForDate: (LocalDate) -> Unit,
) {
    val colors = LocalFolioColors.current
    val today = remember { LocalDate.now() }
    val startMonth = remember { YearMonth.now().minusMonths(24) }
    val endMonth = remember { YearMonth.now().plusMonths(6) }
    val calendarState = rememberCalendarState(startMonth, endMonth, state.selectedMonth, firstDayOfWeek = DayOfWeek.MONDAY)
    var selectedDate by remember(state.selectedMonth) {
        mutableStateOf(if (state.selectedMonth == YearMonth.now()) today else state.selectedMonth.atDay(1))
    }

    LaunchedEffect(state.selectedMonth) {
        if (calendarState.firstVisibleMonth.yearMonth != state.selectedMonth) calendarState.scrollToMonth(state.selectedMonth)
    }
    LaunchedEffect(calendarState) {
        snapshotFlow { calendarState.firstVisibleMonth.yearMonth }.distinctUntilChanged().collect { visible ->
            if (visible != state.selectedMonth) onSelectMonth(visible)
        }
    }

    val heatLevels = remember(state.monthly.dailyTotals) { AnalyticsEngine.computeHeatmapLevels(state.monthly.dailyTotals) }
    val heatAlphas = remember { floatArrayOf(0f, 0.10f, 0.20f, 0.32f, 0.44f) }

    Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.lg)) {
        FolioCard {
            Row(Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.xl, vertical = FolioSpacing.lg), Arrangement.SpaceBetween) {
                MetricCol("月支出", state.monthly.expense, colors.inkPrimary, masked, align = Alignment.Start)
                MetricCol("月收入", state.monthly.income, colors.income, masked, align = Alignment.CenterHorizontally)
                MetricCol("月结余", state.monthly.net, if (state.monthly.net.isNegative) colors.danger else colors.inkPrimary, masked, align = Alignment.End)
            }
        }

        FolioCard {
            Column(Modifier.padding(FolioSpacing.lg)) {
                Row(Modifier.fillMaxWidth()) {
                    listOf("一", "二", "三", "四", "五", "六", "日").forEach { wd ->
                        Text(wd, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
                    }
                }
                Spacer(Modifier.height(FolioSpacing.sm))
                HorizontalCalendar(
                    state = calendarState,
                    dayContent = { day ->
                        val isMonth = day.position == DayPosition.MonthDate
                        val isSelected = isMonth && day.date == selectedDate
                        val isToday = isMonth && day.date == today
                        val totals = if (isMonth) state.monthly.dailyTotals[day.date] else null
                        val exp = totals?.first ?: Money.ZERO
                        val inc = totals?.second ?: Money.ZERO
                        val heatAlpha = if (isMonth) heatAlphas[(heatLevels[day.date] ?: 0).coerceIn(0, 4)] else 0f
                        val cellBg = when {
                            isSelected -> colors.accent
                            heatAlpha > 0f -> colors.accent.copy(alpha = heatAlpha)
                            else -> Color.Transparent
                        }
                        val cellShape = RoundedCornerShape(FolioRadii.chip)
                        Column(
                            modifier = Modifier
                                .aspectRatio(0.84f)
                                .padding(2.dp)
                                .clip(cellShape)
                                .background(cellBg)
                                .then(if (isToday && !isSelected) Modifier.border(0.75.dp, colors.accent, cellShape) else Modifier)
                                .pressScaleClickable(enabled = isMonth, pressedScale = 0.94f, haptic = FolioHaptic.TICK) { selectedDate = day.date }
                                .padding(vertical = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                day.date.dayOfMonth.toString(),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected || isToday) FontWeight.SemiBold else FontWeight.Normal,
                                    fontFeatureSettings = FolioTabularFeatures,
                                ),
                                color = when {
                                    isSelected -> colors.onAccent
                                    isToday -> colors.accent
                                    isMonth -> colors.inkPrimary
                                    else -> colors.inkTertiary.copy(alpha = 0.35f)
                                },
                            )
                            if (isMonth && exp.isPositive) {
                                Text(
                                    if (masked) "••" else "-${formatCompactYuan(exp)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, lineHeight = 10.sp, fontFeatureSettings = FolioTabularFeatures),
                                    color = if (isSelected) colors.onAccent.copy(alpha = 0.9f) else colors.inkSecondary,
                                    maxLines = 1,
                                )
                            }
                            if (isMonth && inc.isPositive) {
                                Text(
                                    if (masked) "••" else "+${formatCompactYuan(inc)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, lineHeight = 10.sp, fontFeatureSettings = FolioTabularFeatures),
                                    color = if (isSelected) colors.onAccent else colors.income,
                                    maxLines = 1,
                                )
                            }
                        }
                    },
                )
                Spacer(Modifier.height(FolioSpacing.sm))
                Row(Modifier.fillMaxWidth(), Arrangement.End, Alignment.CenterVertically) {
                    Text("消费热力 低", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = colors.inkTertiary)
                    Spacer(Modifier.width(FolioSpacing.xs))
                    listOf(0.10f, 0.20f, 0.32f, 0.44f).forEach { a ->
                        Box(Modifier.padding(horizontal = 2.dp).size(10.dp).clip(RoundedCornerShape(3.dp)).background(colors.accent.copy(alpha = a)))
                    }
                    Spacer(Modifier.width(FolioSpacing.xs))
                    Text("高", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = colors.inkTertiary)
                }
            }
        }

        val dayTx = remember(state.monthly.transactions, selectedDate) { state.monthly.transactions.filter { it.localDate == selectedDate } }
        Row(Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.xs), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("${selectedDate.monthValue}月${selectedDate.dayOfMonth}日 明细（${dayTx.size} 笔）", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(colors.accentSoft)
                    .pressScaleClickable(haptic = FolioHaptic.TICK) { onQuickAddForDate(selectedDate) }
                    .padding(horizontal = FolioSpacing.md, vertical = 5.dp),
                Arrangement.spacedBy(FolioSpacing.xs),
                Alignment.CenterVertically,
            ) {
                Icon(FolioIcons.Plus, null, Modifier.size(13.dp), colors.onAccentSoft)
                Text("补记这一天", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = colors.onAccentSoft)
            }
        }

        if (dayTx.isEmpty()) {
            FolioCard {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .pressScaleClickable(pressedScale = 0.985f) { onQuickAddForDate(selectedDate) }
                        .padding(vertical = FolioSpacing.xxl),
                    Alignment.Center,
                ) {
                    Text("当日无收支记录，点此补记一笔", style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
                }
            }
        } else {
            FolioCard {
                dayTx.forEachIndexed { idx, item ->
                    TransactionRow(item, masked, onClick = { onClickTx(item) })
                    if (idx < dayTx.lastIndex) HairlineDivider(startIndent = LEDGER_DIVIDER_INDENT)
                }
            }
        }
    }
}

@Composable
private fun CategoryDrilldownSheet(
    slice: CategorySlice,
    transactions: List<TransactionItem>,
    masked: Boolean,
    onDismiss: () -> Unit,
    onClickTx: (TransactionItem) -> Unit,
) {
    val colors = LocalFolioColors.current
    FolioBottomSheet(onDismiss) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md)) {
                CategoryBadge(slice.iconKey, size = 38.dp, iconSize = 18.dp)
                Column {
                    Text(slice.categoryName, style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                    Text("${transactions.size} 笔 · 占比 ${slice.percentInt}%", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
                }
            }
            AmountText(slice.amount, style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary, masked = masked)
        }
        if (transactions.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), Alignment.Center) {
                Text("该分类暂无明细", style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
            }
        } else {
            FolioCard {
                LazyColumn(Modifier.height((transactions.size * 66).coerceAtMost(380).dp)) {
                    itemsIndexed(transactions, key = { _, tx -> tx.id }) { idx, tx ->
                        TransactionRow(tx, masked, onClick = { onClickTx(tx) })
                        if (idx < transactions.lastIndex) HairlineDivider(startIndent = LEDGER_DIVIDER_INDENT)
                    }
                }
            }
        }
        Spacer(Modifier.height(FolioSpacing.md))
    }
}

@Composable
private fun CustomRangeSheet(onDismiss: () -> Unit, onPickRange: (LocalDate, LocalDate) -> Unit) {
    val colors = LocalFolioColors.current
    val today = remember { LocalDate.now() }
    val presets = remember(today) {
        val qStart = LocalDate.of(today.year, ((today.monthValue - 1) / 3) * 3 + 1, 1)
        listOf(
            Triple("近 7 天", today.minusDays(6), today),
            Triple("近 30 天", today.minusDays(29), today),
            Triple("近 90 天", today.minusDays(89), today),
            Triple("本季度", qStart, today),
            Triple("上季度", qStart.minusMonths(3), qStart.minusDays(1)),
            Triple("今年以来", LocalDate.of(today.year, 1, 1), today),
        )
    }
    FolioBottomSheet(onDismiss) {
        Text("选择统计时间区间", style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
        FolioCard {
            presets.forEachIndexed { idx, (label, start, end) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .pressScaleClickable(pressedScale = 0.985f, haptic = FolioHaptic.TICK) { onPickRange(start, end) }
                        .padding(horizontal = FolioSpacing.lg, vertical = 14.dp),
                    Arrangement.SpaceBetween,
                    Alignment.CenterVertically,
                ) {
                    Text(label, style = MaterialTheme.typography.bodyLarge, color = colors.inkPrimary)
                    Text(
                        "${start.year}/${start.monthValue}/${start.dayOfMonth} - ${end.monthValue}/${end.dayOfMonth}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures),
                        color = colors.inkTertiary,
                    )
                }
                if (idx < presets.lastIndex) HairlineDivider(startIndent = FolioSpacing.lg)
            }
        }
        Spacer(Modifier.height(FolioSpacing.md))
    }
}

private fun formatCompactYuan(money: Money): String {
    val yuan = abs(money.minor) / Money.SCALE
    return when {
        yuan >= 10_000 -> "${yuan / 10000}w"
        yuan >= 1_000 -> String.format(Locale.US, "%.1fk", yuan / 1000.0)
        else -> "$yuan"
    }
}

package app.folio.ui.analytics

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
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
import app.folio.ui.FolioUiState
import app.folio.ui.components.*
import app.folio.ui.home.TransactionDetailSheet
import app.folio.ui.home.TransactionRow
import app.folio.ui.icons.FolioIcons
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
        modifier = Modifier.fillMaxSize().background(colors.canvas),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "header") {
            PeriodSwitcherHeader(
                title = periodTitle,
                onPrev = { if (showCalendar) onPrevMonth() else onStepPeriod(-1) },
                onNext = { if (showCalendar) onNextMonth() else onStepPeriod(1) },
                canStep = canStep,
            ) {
                Box(Modifier.width(116.dp)) {
                    EditorialSegmentedBar(listOf("统计", "日历"), if (showCalendar) 1 else 0, { onToggleCalendarMode(it == 1) })
                }
            }
        }

        if (!showCalendar && report != null) {
            item(key = "period_strip") {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    AnalyticsPeriodKind.entries.forEach { kind ->
                        FilterPill(kind.label, state.analyticsPeriodKind == kind, {
                            if (kind == AnalyticsPeriodKind.CUSTOM) showCustomRangeSheet = true else onSelectPeriodKind(kind)
                        })
                    }
                }
            }
            item(key = "overview") { PeriodOverviewCard(report, masked) }
            item(key = "flow_switch") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
            tx = tx, accounts = state.accounts, onDismiss = { inspectingTx = null },
            onDelete = { onDeleteTx(tx.id, tx.title); inspectingTx = null },
            onRefund = { amt, accId -> onRefundTx(tx, amt, accId); inspectingTx = null },
            onSettleReimburse = { amt, accId, catId -> onSettleReimburse(tx, amt, accId, catId); inspectingTx = null },
        )
    }
}

@Composable
private fun PeriodOverviewCard(report: AnalyticsReport, masked: Boolean) {
    val colors = LocalFolioColors.current
    EditorialCard(cornerRadius = 22.dp) {
        Column(Modifier.fillMaxWidth().padding(18.dp), Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                MetricCol("总支出", report.expense, colors.inkPrimary, masked, report.expenseDelta, true, Modifier.weight(1f))
                MetricCol("总收入", report.income, colors.income, masked, report.incomeDelta, false, Modifier.weight(1f))
                MetricCol("净结余", report.net, if (report.net.isNegative) colors.expense else colors.accent, masked, null, false, Modifier.weight(1f))
            }
            HairlineDivider()
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("日均支出 ${if (masked) "••••" else report.dailyAverageExpense.format()}", style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures), color = colors.inkSecondary)
                val rateText = report.savingsRate?.let { "${(it * 100.0).roundToInt()}%" } ?: "--"
                Text("结余率 $rateText · ${report.txCount} 笔", style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures), color = colors.inkSecondary)
            }
        }
    }
}

@Composable
private fun MetricCol(
    label: String, money: Money, color: Color, masked: Boolean,
    delta: PeriodDelta? = null, invertDeltaColor: Boolean = false,
    modifier: Modifier = Modifier, align: Alignment.Horizontal = Alignment.Start,
) {
    val colors = LocalFolioColors.current
    Column(modifier, Arrangement.spacedBy(3.dp), align) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
        AmountText(money, style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold), color = color, masked = masked)
        delta?.deltaRatio?.takeIf { !masked }?.let { ratio ->
            val pct = (ratio * 100.0).roundToInt()
            val isGood = if (invertDeltaColor) pct <= 0 else pct >= 0
            Text(
                "较上期 ${if (pct > 0) "+" else ""}$pct%",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontFeatureSettings = FolioTabularFeatures),
                color = if (pct == 0) colors.inkTertiary else if (isGood) colors.income else colors.expense, maxLines = 1,
            )
        }
    }
}

@Composable
private fun InteractiveDonutAndRanking(
    title: String, totalMoney: Money, groupedSlices: List<CategorySlice>,
    fullSlices: List<CategorySlice>, masked: Boolean, onDrilldown: (CategorySlice) -> Unit,
) {
    val colors = LocalFolioColors.current
    var showAllSlices by remember(groupedSlices) { mutableStateOf(false) }
    val displaySlices = if (showAllSlices) fullSlices else groupedSlices
    var selectedIdx by remember(displaySlices) { mutableIntStateOf(-1) }
    val selectedItem = displaySlices.getOrNull(selectedIdx)
    val hasMergedTail = groupedSlices.size < fullSlices.size

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        EditorialCard(cornerRadius = 22.dp) {
            Column(Modifier.fillMaxWidth().padding(20.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.inkPrimary)
                    when {
                        selectedItem != null -> Text(
                            "查看明细 (${selectedItem.txCount}笔) →", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.accent,
                            modifier = Modifier.clip(CircleShape).background(colors.accentSoft).clickable { onDrilldown(selectedItem) }.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                        hasMergedTail -> Text(
                            if (showAllSlices) "合并小项" else "展开全部(${fullSlices.size})",
                            style = MaterialTheme.typography.labelSmall, color = colors.accent,
                            modifier = Modifier.clickable { showAllSlices = !showAllSlices },
                        )
                    }
                }
                if (displaySlices.isEmpty()) {
                    Box(Modifier.size(180.dp), Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()) {
                            val stroke = 20.dp.toPx()
                            drawArc(colors.accent.copy(alpha = 0.16f), 0f, 360f, false, Offset(stroke / 2f, stroke / 2f), Size(size.width - stroke, size.height - stroke), style = Stroke(stroke, cap = StrokeCap.Round))
                        }
                        Text("暂无分类数据", style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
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
                        modifier = Modifier.size(200.dp).pointerInput(displaySlices, normalizedSweeps) {
                            detectTapGestures { offset ->
                                val dx = offset.x - size.width / 2f; val dy = offset.y - size.height / 2f
                                if (hypot(dx.toDouble(), dy.toDouble()) < size.width * 0.25) { selectedIdx = -1; return@detectTapGestures }
                                var deg = (atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat() + 90f
                                if (deg < 0f) deg += 360f
                                var cursor = 0f
                                for (i in displaySlices.indices) {
                                    val sweep = normalizedSweeps[i] + gapDegrees
                                    if (deg in cursor..(cursor + sweep)) { selectedIdx = if (selectedIdx == i) -1 else i; break }
                                    cursor += sweep
                                }
                            }
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(Modifier.fillMaxSize()) {
                            val stroke = 22.dp.toPx(); val inset = stroke / 2f + 6.dp.toPx()
                            val baseSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                            var startAngle = -90f
                            displaySlices.forEachIndexed { idx, _ ->
                                val sweep = normalizedSweeps[idx]; val isSel = idx == selectedIdx
                                val midRad = (startAngle + sweep / 2f) * PI / 180.0
                                val shift = if (isSel) 5.dp.toPx() else 0f
                                drawArc(
                                    segmentColors[idx], startAngle, sweep, false,
                                    Offset(inset + (cos(midRad) * shift).toFloat(), inset + (sin(midRad) * shift).toFloat()),
                                    baseSize, style = Stroke(if (isSel) stroke + 3.dp.toPx() else stroke, cap = StrokeCap.Round),
                                )
                                startAngle += sweep + gapDegrees
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(selectedItem?.categoryName ?: "总计", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary, maxLines = 1)
                            Spacer(Modifier.height(2.dp))
                            AmountText(selectedItem?.amount ?: totalMoney, style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold), color = colors.inkPrimary, masked = masked)
                            selectedItem?.let {
                                Text("${it.percentInt}% · ${it.txCount}笔", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = FolioTabularFeatures), color = colors.categoryColor(it.iconKey))
                            }
                        }
                    }
                }
            }
        }

        if (displaySlices.isNotEmpty()) {
            EditorialCard {
                displaySlices.forEachIndexed { idx, cat ->
                    key(cat.categoryId) {
                        val catColor = colors.categoryColor(cat.iconKey)
                        val isSel = idx == selectedIdx
                        val animatedRatio by animateFloatAsState(cat.exactRatio.toFloat().coerceAtLeast(0.03f), spring(0.8f, 360f), label = "bar_${cat.categoryId}")
                        Column(
                            modifier = Modifier.fillMaxWidth().background(if (isSel) colors.accentSoft.copy(alpha = 0.35f) else Color.Transparent)
                                .clickable { if (isSel) onDrilldown(cat) else selectedIdx = idx }.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                                CategoryBadge(cat.iconKey, selected = isSel, size = 36.dp, iconSize = 17.dp)
                                Column(Modifier.weight(1f)) {
                                    Text(cat.categoryName, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = colors.inkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${cat.txCount} 笔${if (isSel) " · 再点查看明细" else ""}", style = MaterialTheme.typography.labelSmall, color = if (isSel) colors.accent else colors.inkTertiary)
                                }
                                Text("${cat.percentInt}%", style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures), color = colors.inkTertiary)
                                AmountText(cat.amount, style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp), color = colors.inkPrimary, masked = masked)
                                Icon(FolioIcons.ChevronRight, "查看明细", Modifier.size(16.dp).clickable { onDrilldown(cat) }, colors.inkTertiary)
                            }
                            ProgressBarTrack(animatedRatio, Brush.horizontalGradient(listOf(catColor.copy(alpha = 0.65f), catColor)), Modifier.padding(start = 48.dp), height = 5.dp)
                        }
                        if (idx < displaySlices.lastIndex) HairlineDivider(startIndent = 64.dp)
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

    EditorialCard {
        Column(Modifier.fillMaxWidth().padding(20.dp), Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("收支趋势", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.inkPrimary)
                Box(Modifier.width(136.dp)) { EditorialSegmentedBar(listOf("对比柱", "结余线"), modeIdx, { modeIdx = it }) }
            }
            when {
                !hasData -> Box(Modifier.fillMaxWidth().height(130.dp), Alignment.Center) {
                    Text("当前周期暂无收支趋势数据", style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
                }
                modeIdx == 0 -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        LegendDot(colors.accent, "支出"); LegendDot(colors.income, "收入")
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
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.fillMaxWidth().height(152.dp)) {
            if (buckets.isEmpty()) return@Canvas
            val padTop = 10.dp.toPx(); val padBottom = 6.dp.toPx()
            val usableH = size.height - padTop - padBottom
            val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
            for (g in 0..2) {
                val y = padTop + usableH * (g / 2f)
                drawLine(colors.border, Offset(0f, y), Offset(size.width, y), 1f, pathEffect = dash)
            }
            val groupW = size.width / buckets.size
            val barW = (groupW * 0.32f).coerceIn(3.dp.toPx(), 10.dp.toPx())
            val gap = (barW * 0.25f).coerceAtLeast(1.dp.toPx())
            val radius = CornerRadius(barW * 0.4f, barW * 0.4f)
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
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), Arrangement.SpaceBetween) {
            buckets.forEachIndexed { idx, b ->
                if (idx % step == 0 || idx == buckets.lastIndex) {
                    Text(b.label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontFeatureSettings = FolioTabularFeatures), color = colors.inkTertiary)
                }
            }
        }
    }
}

@Composable
private fun NetWorthTrendCard(series: List<NetWorthPoint>, monthsBack: Int, masked: Boolean, onSelectMonths: (Int) -> Unit) {
    val colors = LocalFolioColors.current
    val latest = series.lastOrNull(); val first = series.firstOrNull()
    val diff = if (latest != null && first != null) latest.netWorth - first.netWorth else Money.ZERO
    val points = remember(series) { series.map { it.label to it.netWorth } }

    EditorialCard {
        Column(Modifier.fillMaxWidth().padding(20.dp), Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Column {
                    Text("净资产走势", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.inkPrimary)
                    if (latest != null) {
                        Text(
                            "近${monthsBack}月变化 ${if (masked) "••••" else "${if (diff.isPositive) "+" else ""}${diff.format()}"}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                            color = if (diff.isNegative) colors.expense else colors.income,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(3 to "3月", 6 to "6月", 12 to "1年").forEach { (m, label) ->
                        val active = monthsBack == m
                        Text(
                            label, style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal),
                            color = if (active) colors.accent else colors.inkSecondary,
                            modifier = Modifier.clip(CircleShape).background(if (active) colors.accentSoft else colors.surfaceSubtle).clickable { onSelectMonths(m) }.padding(horizontal = 9.dp, vertical = 4.dp),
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

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        activePoint?.let {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("选中：${it.first}", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
                AmountText(it.second, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = lineColor, masked = masked)
            }
        }
        Canvas(
            modifier = Modifier.fillMaxWidth().height(152.dp).pointerInput(points) {
                detectTapGestures { offset ->
                    if (points.size >= 2) {
                        val padX = 16.dp.toPx()
                        val frac = ((offset.x - padX) / (size.width - padX * 2f).coerceAtLeast(1f)).coerceIn(0f, 1f)
                        selectedIdx = (frac * (points.size - 1)).roundToInt()
                    }
                }
            },
        ) {
            if (points.size < 2) return@Canvas
            val padX = 16.dp.toPx(); val padY = 14.dp.toPx()
            val usableW = size.width - padX * 2f; val usableH = size.height - padY * 2f
            val stepX = usableW / (points.size - 1)
            val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
            for (g in 0..2) {
                val y = padY + usableH * (g / 2f)
                drawLine(colors.border, Offset(padX, y), Offset(size.width - padX, y), 1f, pathEffect = dash)
            }
            val coords = values.mapIndexed { idx, v ->
                Offset(padX + idx * stepX, padY + usableH * (1f - ((v - minVal) / span).coerceIn(0f, 1f)))
            }
            drawSmoothAreaLine(coords, padY + usableH, lineColor, listOf(lineColor.copy(alpha = 0.24f), Color.Transparent), 2.5.dp.toPx())
            val sel = coords[clampedIdx]
            drawLine(lineColor.copy(alpha = 0.35f), Offset(sel.x, padY), Offset(sel.x, padY + usableH), 1.5f)
            drawCircle(colors.surface, 6.dp.toPx(), sel)
            drawCircle(lineColor, 4.dp.toPx(), sel)
        }
        val step = (points.size / 6).coerceAtLeast(1)
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.SpaceBetween) {
            points.forEachIndexed { idx, (label, _) ->
                if (idx % step == 0 || idx == points.lastIndex) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = if (idx == clampedIdx) FontWeight.SemiBold else FontWeight.Normal, fontFeatureSettings = FolioTabularFeatures),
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
    EditorialCard {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("大额消费排行", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.inkPrimary)
            Text("Top ${items.size}", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
        }
        HairlineDivider()
        items.forEachIndexed { idx, (tx, _) ->
            Row(
                Modifier.fillMaxWidth().clickable { onClickTx(tx) }.padding(horizontal = 16.dp, vertical = 11.dp),
                Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
            ) {
                Text(
                    "${idx + 1}", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = FolioTabularFeatures),
                    color = if (idx < 3) colors.accent else colors.inkTertiary, modifier = Modifier.width(18.dp), textAlign = TextAlign.Center,
                )
                CategoryBadge(tx.iconKey, size = 34.dp, iconSize = 16.dp)
                Column(Modifier.weight(1f)) {
                    Text(tx.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = colors.inkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${tx.localDate.monthValue}月${tx.localDate.dayOfMonth}日 · ${tx.subtitle}", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                AmountText(tx.displayAmount, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = colors.inkPrimary, masked = masked)
            }
            if (idx < items.lastIndex) HairlineDivider(startIndent = 64.dp)
        }
    }
}

@Composable
private fun ChannelDistributionCard(channels: List<ChannelSlice>, masked: Boolean) {
    val colors = LocalFolioColors.current
    EditorialCard {
        Column(Modifier.fillMaxWidth().padding(18.dp), Arrangement.spacedBy(12.dp)) {
            Text("支付渠道分布", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.inkPrimary)
            channels.forEach { ch ->
                val (code, brandColor, monogram) = when (ch.channel) {
                    PaymentChannel.WECHAT -> Triple("WECHAT", Color(0xFF07C160), "微")
                    PaymentChannel.ALIPAY -> Triple("ALIPAY", Color(0xFF1677FF), "支")
                    PaymentChannel.UNIONPAY -> Triple("UNIONPAY", Color(0xFFD9242B), "闪")
                    PaymentChannel.BANK_CARD -> Triple(null, colors.accent, "卡")
                    PaymentChannel.CASH -> Triple(null, Color(0xFF2B9E78), "现")
                    else -> Triple(null, colors.inkSecondary, "付")
                }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    BankBadge(monogram, brandColor, size = 32.dp, fontSize = 13.sp, bankCode = code)
                    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                            Text("${ch.label} (${ch.txCount}笔)", style = MaterialTheme.typography.bodyMedium, color = colors.inkPrimary)
                            Text("${ch.percentInt}% · ${if (masked) "••••" else ch.amount.format()}", style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures), color = colors.inkSecondary)
                        }
                        ProgressBarTrack(ch.exactRatio.toFloat().coerceIn(0.03f, 1f), Brush.horizontalGradient(listOf(brandColor, brandColor)), height = 5.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.labelSmall, color = LocalFolioColors.current.inkSecondary)
    }
}

@Composable
private fun HeatmapCalendarSection(
    state: FolioUiState, masked: Boolean, onSelectMonth: (YearMonth) -> Unit,
    onClickTx: (TransactionItem) -> Unit, onQuickAddForDate: (LocalDate) -> Unit,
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

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        EditorialCard(cornerRadius = 18.dp) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.SpaceBetween) {
                MetricCol("月支出", state.monthly.expense, colors.inkPrimary, masked, align = Alignment.Start)
                MetricCol("月收入", state.monthly.income, colors.income, masked, align = Alignment.CenterHorizontally)
                MetricCol("月结余", state.monthly.net, if (state.monthly.net.isNegative) colors.expense else colors.accent, masked, align = Alignment.End)
            }
        }

        EditorialCard(cornerRadius = 22.dp) {
            Column(Modifier.padding(14.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    listOf("一", "二", "三", "四", "五", "六", "日").forEach { wd ->
                        Text(wd, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
                    }
                }
                Spacer(Modifier.height(8.dp))
                HorizontalCalendar(
                    state = calendarState,
                    dayContent = { day ->
                        val isMonth = day.position == DayPosition.MonthDate
                        val isSelected = isMonth && day.date == selectedDate
                        val isToday = isMonth && day.date == today
                        val totals = if (isMonth) state.monthly.dailyTotals[day.date] else null
                        val exp = totals?.first ?: Money.ZERO; val inc = totals?.second ?: Money.ZERO
                        val heatAlpha = if (isMonth) heatAlphas[(heatLevels[day.date] ?: 0).coerceIn(0, 4)] else 0f
                        val cellBg = when { isSelected -> colors.accent; heatAlpha > 0f -> colors.accent.copy(alpha = heatAlpha); else -> Color.Transparent }
                        Column(
                            modifier = Modifier.aspectRatio(0.82f).padding(2.dp).clip(RoundedCornerShape(11.dp)).background(cellBg)
                                .then(if (isToday && !isSelected) Modifier.border(1.5.dp, colors.accent, RoundedCornerShape(11.dp)) else Modifier)
                                .clickable(enabled = isMonth) { selectedDate = day.date }.padding(vertical = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                day.date.dayOfMonth.toString(),
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = if (isSelected || isToday) FontWeight.SemiBold else FontWeight.Normal, fontFeatureSettings = FolioTabularFeatures),
                                color = when { isSelected -> Color.White; isToday -> colors.accent; isMonth -> colors.inkPrimary; else -> colors.inkTertiary.copy(alpha = 0.35f) },
                            )
                            if (isMonth && exp.isPositive) {
                                Text(
                                    if (masked) "••" else "-${formatCompactYuan(exp)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, lineHeight = 10.sp, fontFeatureSettings = FolioTabularFeatures),
                                    color = if (isSelected) Color.White.copy(alpha = 0.92f) else colors.inkSecondary, maxLines = 1,
                                )
                            }
                            if (isMonth && inc.isPositive) {
                                Text(
                                    if (masked) "••" else "+${formatCompactYuan(inc)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, lineHeight = 10.sp, fontFeatureSettings = FolioTabularFeatures),
                                    color = if (isSelected) Color(0xFF9BFFDE) else colors.income, maxLines = 1,
                                )
                            }
                        }
                    },
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), Arrangement.End, Alignment.CenterVertically) {
                    Text("消费热力 低", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = colors.inkTertiary)
                    Spacer(Modifier.width(4.dp))
                    listOf(0.10f, 0.20f, 0.32f, 0.44f).forEach { a ->
                        Box(Modifier.padding(horizontal = 2.dp).size(10.dp).clip(RoundedCornerShape(3.dp)).background(colors.accent.copy(alpha = a)))
                    }
                    Spacer(Modifier.width(4.dp))
                    Text("高", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = colors.inkTertiary)
                }
            }
        }

        val dayTx = remember(state.monthly.transactions, selectedDate) { state.monthly.transactions.filter { it.localDate == selectedDate } }
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("${selectedDate.monthValue}月${selectedDate.dayOfMonth}日 明细（${dayTx.size} 笔）", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
            Row(
                Modifier.clip(CircleShape).background(colors.accentSoft).clickable { onQuickAddForDate(selectedDate) }.padding(horizontal = 10.dp, vertical = 5.dp),
                Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
            ) {
                Icon(FolioIcons.Plus, null, Modifier.size(13.dp), colors.accent)
                Text("补记这一天", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = colors.accent)
            }
        }

        if (dayTx.isEmpty()) {
            EditorialCard(cornerRadius = 18.dp) {
                Box(Modifier.fillMaxWidth().clickable { onQuickAddForDate(selectedDate) }.padding(vertical = 26.dp), Alignment.Center) {
                    Text("当日无收支记录，点此补记一笔", style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
                }
            }
        } else {
            EditorialCard {
                dayTx.forEachIndexed { idx, item ->
                    TransactionRow(item, masked, onClick = { onClickTx(item) })
                    if (idx < dayTx.lastIndex) HairlineDivider(startIndent = 68.dp)
                }
            }
        }
    }
}

@Composable
private fun CategoryDrilldownSheet(
    slice: CategorySlice, transactions: List<TransactionItem>, masked: Boolean,
    onDismiss: () -> Unit, onClickTx: (TransactionItem) -> Unit,
) {
    val colors = LocalFolioColors.current
    FolioBottomSheet(onDismiss, cornerRadius = 28.dp) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CategoryBadge(slice.iconKey, size = 38.dp, iconSize = 18.dp)
                Column {
                    Text(slice.categoryName, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.inkPrimary)
                    Text("${transactions.size} 笔 · 占比 ${slice.percentInt}%", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
                }
            }
            AmountText(slice.amount, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.inkPrimary, masked = masked)
        }
        if (transactions.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), Alignment.Center) {
                Text("该分类暂无明细", style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
            }
        } else {
            EditorialCard {
                LazyColumn(Modifier.height((transactions.size * 66).coerceAtMost(380).dp)) {
                    itemsIndexed(transactions, key = { _, tx -> tx.id }) { idx, tx ->
                        TransactionRow(tx, masked, onClick = { onClickTx(tx) })
                        if (idx < transactions.lastIndex) HairlineDivider(startIndent = 68.dp)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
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
    FolioBottomSheet(onDismiss, cornerRadius = 28.dp) {
        Text("选择统计时间区间", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.inkPrimary)
        EditorialCard {
            presets.forEachIndexed { idx, (label, start, end) ->
                Row(
                    Modifier.fillMaxWidth().clickable { onPickRange(start, end) }.padding(horizontal = 16.dp, vertical = 14.dp),
                    Arrangement.SpaceBetween, Alignment.CenterVertically,
                ) {
                    Text(label, style = MaterialTheme.typography.bodyLarge, color = colors.inkPrimary)
                    Text("${start.year}/${start.monthValue}/${start.dayOfMonth} - ${end.monthValue}/${end.dayOfMonth}", style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures), color = colors.inkTertiary)
                }
                if (idx < presets.lastIndex) HairlineDivider(startIndent = 16.dp)
            }
        }
        Spacer(Modifier.height(12.dp))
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

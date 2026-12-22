package app.folio.ui.analytics

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.AnalyticsEngine
import app.folio.core.ledger.AnalyticsPeriodKind
import app.folio.core.ledger.AnalyticsReport
import app.folio.core.ledger.CategorySlice
import app.folio.core.ledger.ChannelSlice
import app.folio.core.ledger.Money
import app.folio.core.ledger.NetWorthPoint
import app.folio.core.ledger.PaymentChannel
import app.folio.core.ledger.PeriodDelta
import app.folio.core.ledger.TrendBucket
import app.folio.data.repo.TransactionItem
import app.folio.ui.FolioUiState
import app.folio.ui.components.AmountText
import app.folio.ui.components.BankBadge
import app.folio.ui.components.CategoryBadge
import app.folio.ui.components.EditorialCard
import app.folio.ui.components.EditorialSegmentedBar
import app.folio.ui.components.FilterPill
import app.folio.ui.components.HairlineDivider
import app.folio.ui.home.SmallIconButton
import app.folio.ui.home.TransactionDetailSheet
import app.folio.ui.home.TransactionRow
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import com.kizitonwose.calendar.compose.HorizontalCalendar
import com.kizitonwose.calendar.compose.rememberCalendarState
import com.kizitonwose.calendar.core.DayPosition
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberBottom
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberStart
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.common.component.rememberLineComponent
import com.patrykandpatrick.vico.compose.common.fill
import com.patrykandpatrick.vico.core.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.core.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.core.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.core.cartesian.data.columnSeries
import com.patrykandpatrick.vico.core.cartesian.layer.ColumnCartesianLayer
import com.patrykandpatrick.vico.core.common.shape.CorneredShape
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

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

    var flowKindIdx by remember { mutableIntStateOf(0) } // 0=支出, 1=收入
    var inspectingTx by remember { mutableStateOf<TransactionItem?>(null) }
    var drilldownSlice by remember { mutableStateOf<Pair<CategorySlice, Boolean>?>(null) } // (slice, isIncome)
    var showCustomRangeSheet by remember { mutableStateOf(false) }

    val periodTitle = remember(showCalendar, state.selectedMonth, state.analyticsPeriodKind, report?.range) {
        if (showCalendar) {
            "${state.selectedMonth.year}年${state.selectedMonth.monthValue}月"
        } else {
            val r = report?.range
            when (state.analyticsPeriodKind) {
                AnalyticsPeriodKind.WEEK -> if (r != null) "${r.start.monthValue}/${r.start.dayOfMonth} - ${r.endInclusive.monthValue}/${r.endInclusive.dayOfMonth}" else "本周"
                AnalyticsPeriodKind.MONTH -> "${state.selectedMonth.year}年${state.selectedMonth.monthValue}月"
                AnalyticsPeriodKind.YEAR -> "${r?.start?.year ?: state.analyticsAnchorDate.year}年"
                AnalyticsPeriodKind.ALL -> "全部时间"
                AnalyticsPeriodKind.CUSTOM -> if (r != null) "${r.start.monthValue}/${r.start.dayOfMonth} - ${r.endInclusive.monthValue}/${r.endInclusive.dayOfMonth}" else "自定义"
            }
        }
    }
    val canStep = showCalendar || state.analyticsPeriodKind != AnalyticsPeriodKind.ALL

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Header: Period/Month switcher + Stats/Calendar toggle
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (canStep) {
                        SmallIconButton(
                            icon = FolioIcons.ChevronLeft,
                            contentDescription = "上一周期",
                            onClick = { if (showCalendar) onPrevMonth() else onStepPeriod(-1) },
                        )
                    }
                    Text(
                        text = periodTitle,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 19.sp,
                            fontFeatureSettings = FolioTabularFeatures,
                        ),
                        color = colors.inkPrimary,
                        maxLines = 1,
                    )
                    if (canStep) {
                        SmallIconButton(
                            icon = FolioIcons.ChevronRight,
                            contentDescription = "下一周期",
                            onClick = { if (showCalendar) onNextMonth() else onStepPeriod(1) },
                        )
                    }
                }

                Box(modifier = Modifier.width(116.dp)) {
                    EditorialSegmentedBar(
                        options = listOf("统计", "日历"),
                        selectedIndex = if (showCalendar) 1 else 0,
                        onSelect = { onToggleCalendarMode(it == 1) },
                    )
                }
            }
        }

        if (!showCalendar && report != null) {
            // Period Kind selector strip
            item(key = "period_strip") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AnalyticsPeriodKind.entries.forEach { kind ->
                        FilterPill(
                            label = kind.label,
                            selected = state.analyticsPeriodKind == kind,
                            onClick = {
                                if (kind == AnalyticsPeriodKind.CUSTOM) {
                                    showCustomRangeSheet = true
                                } else {
                                    onSelectPeriodKind(kind)
                                }
                            },
                        )
                    }
                }
            }

            // Overview KPI card (Expense, Income, Net, Savings Rate, MoM delta)
            item(key = "overview") {
                PeriodOverviewCard(report = report, masked = masked)
            }

            // Expense / Income switch
            item(key = "flow_switch") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterPill(
                        label = "支出 ${if (masked) "••••" else report.expense.format()}",
                        selected = flowKindIdx == 0,
                        onClick = { flowKindIdx = 0 },
                    )
                    FilterPill(
                        label = "收入 ${if (masked) "••••" else report.income.format()}",
                        selected = flowKindIdx == 1,
                        onClick = { flowKindIdx = 1 },
                    )
                }
            }

            // Interactive Donut Chart + Long-tail Breakdown with Drill-down
            item(key = "donut") {
                val isIncome = flowKindIdx == 1
                val grouped = if (isIncome) report.incomeSlicesGrouped else report.expenseSlicesGrouped
                val full = if (isIncome) report.incomeSlicesFull else report.expenseSlicesFull
                val totalMoney = if (isIncome) report.income else report.expense
                InteractiveDonutAndRanking(
                    title = if (isIncome) "收入构成" else "支出构成",
                    totalMoney = totalMoney,
                    groupedSlices = grouped,
                    fullSlices = full,
                    masked = masked,
                    onDrilldown = { slice -> drilldownSlice = slice to isIncome },
                )
            }

            // Adaptive Cashflow Trend Chart (Dual Bar or Net Line)
            item(key = "trend") {
                CashflowTrendCard(
                    report = report,
                    masked = masked,
                )
            }

            // Double-entry Reverse Net Worth History Curve
            item(key = "networth_trend") {
                NetWorthTrendCard(
                    series = state.netWorthSeries,
                    monthsBack = state.netWorthMonthsBack,
                    masked = masked,
                    onSelectMonths = onSelectNetWorthMonths,
                )
            }

            // Top Large Expenses Ranking
            if (report.topExpenseTxIds.isNotEmpty() && flowKindIdx == 0) {
                item(key = "top_expenses") {
                    val txById = remember(state.allTransactions) { state.allTransactions.associateBy { it.id } }
                    val topItems = remember(report.topExpenseTxIds, txById) {
                        report.topExpenseTxIds.mapNotNull { (id, amt) -> txById[id]?.let { it to amt } }
                    }
                    if (topItems.isNotEmpty()) {
                        TopExpensesCard(
                            items = topItems,
                            masked = masked,
                            onClickTx = { inspectingTx = it },
                        )
                    }
                }
            }

            // Payment Channel Distribution
            if (report.channelBreakdown.isNotEmpty() && flowKindIdx == 0) {
                item(key = "channels") {
                    ChannelDistributionCard(
                        channels = report.channelBreakdown,
                        masked = masked,
                    )
                }
            }
        } else if (showCalendar) {
            // Upgraded Heatmap Calendar View
            item(key = "calendar") {
                HeatmapCalendarSection(
                    state = state,
                    masked = masked,
                    onSelectMonth = onSelectMonth,
                    onClickTx = { inspectingTx = it },
                    onQuickAddForDate = onQuickAddForDate,
                )
            }
        }
    }

    // Category drill-down bottom sheet
    drilldownSlice?.let { (slice, isIncome) ->
        val range = report?.range
        val targetIds = remember(slice) {
            if (slice.isMergedOther) slice.mergedCategoryIds.toSet() else setOf(slice.categoryId)
        }
        val matchingTxs = remember(state.allTransactions, range, targetIds, isIncome) {
            if (range == null) {
                emptyList()
            } else {
                state.allTransactions.filter { tx ->
                    !tx.excludeFromStats && tx.localDate in range && tx.postings.any { p ->
                        p.accountId in targetIds &&
                            ((isIncome && p.accountType == AccountType.INCOME) ||
                                (!isIncome && p.accountType == AccountType.EXPENSE))
                    }
                }.sortedByDescending { it.displayAmount.absolute.minor }
            }
        }
        CategoryDrilldownSheet(
            slice = slice,
            transactions = matchingTxs,
            masked = masked,
            onDismiss = { drilldownSlice = null },
            onClickTx = { tx ->
                drilldownSlice = null
                inspectingTx = tx
            },
        )
    }

    // Custom date range preset sheet
    if (showCustomRangeSheet) {
        CustomRangeSheet(
            onDismiss = { showCustomRangeSheet = false },
            onPickRange = { start, end ->
                onSelectCustomRange(start, end)
                showCustomRangeSheet = false
            },
        )
    }

    inspectingTx?.let { tx ->
        TransactionDetailSheet(
            tx = tx,
            accounts = state.accounts,
            onDismiss = { inspectingTx = null },
            onDelete = {
                onDeleteTx(tx.id, tx.title)
                inspectingTx = null
            },
            onRefund = { amount, targetAccId ->
                onRefundTx(tx, amount, targetAccId)
                inspectingTx = null
            },
            onSettleReimburse = { settledAmount, targetAccId, shortfallCatId ->
                onSettleReimburse(tx, settledAmount, targetAccId, shortfallCatId)
                inspectingTx = null
            },
        )
    }
}

@Composable
private fun PeriodOverviewCard(
    report: AnalyticsReport,
    masked: Boolean,
) {
    val colors = LocalFolioColors.current
    EditorialCard(cornerRadius = 22.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                MetricCol(
                    label = "总支出",
                    money = report.expense,
                    color = colors.inkPrimary,
                    masked = masked,
                    delta = report.expenseDelta,
                    invertDeltaColor = true,
                    modifier = Modifier.weight(1f),
                )
                MetricCol(
                    label = "总收入",
                    money = report.income,
                    color = colors.income,
                    masked = masked,
                    delta = report.incomeDelta,
                    invertDeltaColor = false,
                    modifier = Modifier.weight(1f),
                )
                MetricCol(
                    label = "净结余",
                    money = report.net,
                    color = if (report.net.isNegative) colors.expense else colors.accent,
                    masked = masked,
                    delta = null,
                    invertDeltaColor = false,
                    modifier = Modifier.weight(1f),
                )
            }

            HairlineDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "日均支出 ${if (masked) "••••" else report.dailyAverageExpense.format()}",
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures),
                    color = colors.inkSecondary,
                )
                val rateText = report.savingsRate?.let { "${(it * 100.0).roundToInt()}%" } ?: "--"
                Text(
                    text = "结余率 $rateText · ${report.txCount} 笔",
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
    delta: PeriodDelta?,
    invertDeltaColor: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.inkTertiary,
        )
        AmountText(
            money = money,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = color,
            masked = masked,
        )
        val ratio = delta?.deltaRatio
        if (ratio != null && !masked) {
            val pct = (ratio * 100.0).roundToInt()
            val sign = if (pct > 0) "+" else ""
            val isGood = if (invertDeltaColor) pct <= 0 else pct >= 0
            val badgeColor = if (pct == 0) colors.inkTertiary else if (isGood) colors.income else colors.expense
            Text(
                text = "较上期 $sign$pct%",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontFeatureSettings = FolioTabularFeatures,
                ),
                color = badgeColor,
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

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        EditorialCard(cornerRadius = 22.dp) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.inkPrimary,
                    )
                    if (selectedItem != null) {
                        Text(
                            text = "查看明细 (${selectedItem.txCount}笔) →",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.accent,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.accentSoft)
                                .clickable { onDrilldown(selectedItem) }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    } else if (hasMergedTail) {
                        Text(
                            text = if (showAllSlices) "合并小项" else "展开全部(${fullSlices.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.accent,
                            modifier = Modifier.clickable { showAllSlices = !showAllSlices },
                        )
                    }
                }

                if (displaySlices.isEmpty()) {
                    Box(
                        modifier = Modifier.size(180.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val stroke = 20.dp.toPx()
                            drawArc(
                                color = colors.accent.copy(alpha = 0.16f),
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = Offset(stroke / 2f, stroke / 2f),
                                size = Size(size.width - stroke, size.height - stroke),
                                style = Stroke(width = stroke, cap = StrokeCap.Round),
                            )
                        }
                        Text(
                            text = "暂无分类数据",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.inkTertiary,
                        )
                    }
                } else {
                    val segmentColors = displaySlices.map { colors.categoryColor(it.iconKey) }
                    val gapDegrees = if (displaySlices.size > 1) 4f else 0f
                    val availableSweep = (360f - gapDegrees * displaySlices.size).coerceAtLeast(180f)
                    val normalizedSweeps = remember(displaySlices, availableSweep) {
                        val raw = displaySlices.map { (it.exactRatio.toFloat() * availableSweep).coerceAtLeast(2.5f) }
                        val sum = raw.sum().coerceAtLeast(1f)
                        raw.map { it * (availableSweep / sum) }
                    }

                    Box(
                        modifier = Modifier
                            .size(200.dp)
                            .pointerInput(displaySlices, normalizedSweeps) {
                                detectTapGestures { offset ->
                                    val cx = size.width / 2f
                                    val cy = size.height / 2f
                                    val dx = offset.x - cx
                                    val dy = offset.y - cy
                                    val dist = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
                                    if (dist < size.width * 0.25f) {
                                        selectedIdx = -1
                                        return@detectTapGestures
                                    }
                                    var deg = (atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat() + 90f
                                    if (deg < 0f) deg += 360f
                                    var cursor = 0f
                                    for (i in displaySlices.indices) {
                                        val sweep = normalizedSweeps[i] + gapDegrees
                                        if (deg >= cursor && deg <= cursor + sweep) {
                                            selectedIdx = if (selectedIdx == i) -1 else i
                                            break
                                        }
                                        cursor += sweep
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val stroke = 22.dp.toPx()
                            val inset = stroke / 2f + 6.dp.toPx()
                            val baseSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                            var startAngle = -90f
                            displaySlices.forEachIndexed { idx, _ ->
                                val sweep = normalizedSweeps[idx]
                                val isSel = idx == selectedIdx
                                val midRad = ((startAngle + sweep / 2f) * PI / 180.0)
                                val shift = if (isSel) 5.dp.toPx() else 0f
                                val offsetX = (cos(midRad) * shift).toFloat()
                                val offsetY = (sin(midRad) * shift).toFloat()
                                drawArc(
                                    color = segmentColors[idx],
                                    startAngle = startAngle,
                                    sweepAngle = sweep,
                                    useCenter = false,
                                    topLeft = Offset(inset + offsetX, inset + offsetY),
                                    size = baseSize,
                                    style = Stroke(
                                        width = if (isSel) stroke + 3.dp.toPx() else stroke,
                                        cap = StrokeCap.Round,
                                    ),
                                )
                                startAngle += sweep + gapDegrees
                            }
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = selectedItem?.categoryName ?: "总计",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.inkSecondary,
                                maxLines = 1,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            AmountText(
                                money = selectedItem?.amount ?: totalMoney,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = colors.inkPrimary,
                                masked = masked,
                            )
                            if (selectedItem != null) {
                                Text(
                                    text = "${selectedItem.percentInt}% · ${selectedItem.txCount}笔",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = FolioTabularFeatures,
                                    ),
                                    color = colors.categoryColor(selectedItem.iconKey),
                                )
                            }
                        }
                    }
                }
            }
        }

        if (displaySlices.isNotEmpty()) {
            EditorialCard(cornerRadius = 20.dp) {
                displaySlices.forEachIndexed { idx, cat ->
                    val catColor = colors.categoryColor(cat.iconKey)
                    val isSel = idx == selectedIdx
                    val animatedRatio by animateFloatAsState(
                        targetValue = cat.exactRatio.toFloat().coerceAtLeast(0.03f),
                        animationSpec = spring(dampingRatio = 0.8f, stiffness = 360f),
                        label = "bar_$idx",
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (isSel) colors.accentSoft.copy(alpha = 0.35f) else Color.Transparent)
                            .clickable {
                                if (isSel) {
                                    onDrilldown(cat)
                                } else {
                                    selectedIdx = idx
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CategoryBadge(iconKey = cat.iconKey, selected = isSel, size = 36.dp, iconSize = 17.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = cat.categoryName,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                    color = colors.inkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${cat.txCount} 笔${if (isSel) " · 再点查看明细" else ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSel) colors.accent else colors.inkTertiary,
                                )
                            }
                            Text(
                                text = "${cat.percentInt}%",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures),
                                color = colors.inkTertiary,
                            )
                            AmountText(
                                money = cat.amount,
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                                color = colors.inkPrimary,
                                masked = masked,
                            )
                            Icon(
                                imageVector = FolioIcons.ChevronRight,
                                contentDescription = "查看明细",
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable { onDrilldown(cat) },
                                tint = colors.inkTertiary,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 48.dp)
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(colors.surfaceSubtle),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(animatedRatio)
                                    .height(5.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(catColor.copy(alpha = 0.65f), catColor)
                                        )
                                    ),
                            )
                        }
                    }
                    if (idx < displaySlices.lastIndex) HairlineDivider(startIndent = 64.dp)
                }
            }
        }
    }
}

@Composable
private fun CashflowTrendCard(
    report: AnalyticsReport,
    masked: Boolean,
) {
    val colors = LocalFolioColors.current
    var modeIdx by remember { mutableIntStateOf(0) } // 0=收支柱状, 1=结余折线
    val buckets = report.trendBuckets
    val modelProducer = remember { CartesianChartModelProducer() }

    val expValues = remember(buckets) {
        buckets.map { (it.expense.minor.toDouble() / Money.SCALE.toDouble()).coerceAtLeast(0.0) }
    }
    val incValues = remember(buckets) {
        buckets.map { (it.income.minor.toDouble() / Money.SCALE.toDouble()).coerceAtLeast(0.0) }
    }
    val hasData = remember(expValues, incValues) {
        expValues.any { it > 0.0 } || incValues.any { it > 0.0 }
    }

    LaunchedEffect(expValues, incValues, modeIdx) {
        if (hasData && modeIdx == 0) {
            modelProducer.runTransaction {
                columnSeries {
                    series(x = buckets.indices.map { it + 1 }, y = expValues)
                    series(x = buckets.indices.map { it + 1 }, y = incValues)
                }
            }
        }
    }

    EditorialCard(cornerRadius = 20.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "收支趋势",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.inkPrimary,
                )
                Box(modifier = Modifier.width(136.dp)) {
                    EditorialSegmentedBar(
                        options = listOf("对比柱", "结余线"),
                        selectedIndex = modeIdx,
                        onSelect = { modeIdx = it },
                    )
                }
            }

            if (!hasData) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(130.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "当前周期暂无收支趋势数据",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkTertiary,
                    )
                }
            } else if (modeIdx == 0) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    LegendDot(color = colors.accent, label = "支出")
                    LegendDot(color = colors.income, label = "收入")
                }
                val expBar = rememberLineComponent(
                    fill = fill(colors.accent),
                    thickness = if (buckets.size > 15) 5.dp else 9.dp,
                    shape = CorneredShape.rounded(topLeftPercent = 40, topRightPercent = 40),
                )
                val incBar = rememberLineComponent(
                    fill = fill(colors.income),
                    thickness = if (buckets.size > 15) 5.dp else 9.dp,
                    shape = CorneredShape.rounded(topLeftPercent = 40, topRightPercent = 40),
                )
                CartesianChartHost(
                    chart = rememberCartesianChart(
                        rememberColumnCartesianLayer(
                            columnProvider = ColumnCartesianLayer.ColumnProvider.series(expBar, incBar),
                        ),
                        startAxis = VerticalAxis.rememberStart(),
                        bottomAxis = HorizontalAxis.rememberBottom(),
                    ),
                    modelProducer = modelProducer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp),
                )
            } else {
                InteractiveLineChart(
                    points = buckets.map { it.label to it.net },
                    lineColor = colors.accent,
                    masked = masked,
                )
            }
        }
    }
}

@Composable
private fun NetWorthTrendCard(
    series: List<NetWorthPoint>,
    monthsBack: Int,
    masked: Boolean,
    onSelectMonths: (Int) -> Unit,
) {
    val colors = LocalFolioColors.current
    val latest = series.lastOrNull()
    val first = series.firstOrNull()
    val diff = if (latest != null && first != null) latest.netWorth - first.netWorth else Money.ZERO

    EditorialCard(cornerRadius = 20.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "净资产走势",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.inkPrimary,
                    )
                    if (latest != null) {
                        val sign = if (diff.isPositive) "+" else ""
                        Text(
                            text = "近${monthsBack}月变化 ${if (masked) "••••" else "$sign${diff.format()}"}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                            color = if (diff.isNegative) colors.expense else colors.income,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(3 to "3月", 6 to "6月", 12 to "1年").forEach { (m, label) ->
                        val active = monthsBack == m
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = if (active) colors.accent else colors.inkSecondary,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) colors.accentSoft else colors.surfaceSubtle)
                                .clickable { onSelectMonths(m) }
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            if (series.size < 2) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(120.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("暂无资产历史数据", style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
                }
            } else {
                InteractiveLineChart(
                    points = series.map { it.label to it.netWorth },
                    lineColor = colors.income,
                    masked = masked,
                )
            }
        }
    }
}

@Composable
private fun InteractiveLineChart(
    points: List<Pair<String, Money>>,
    lineColor: Color,
    masked: Boolean,
) {
    val colors = LocalFolioColors.current
    var selectedIdx by remember(points) { mutableIntStateOf(points.lastIndex) }
    val clampedIdx = selectedIdx.coerceIn(0, (points.size - 1).coerceAtLeast(0))
    val activePoint = points.getOrNull(clampedIdx)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (activePoint != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "选中：${activePoint.first}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.inkTertiary,
                )
                AmountText(
                    money = activePoint.second,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = lineColor,
                    masked = masked,
                )
            }
        }

        val values = remember(points) { points.map { it.second.minor.toFloat() } }
        val minVal = remember(values) { values.minOrNull() ?: 0f }
        val maxVal = remember(values) { values.maxOrNull() ?: 0f }
        val span = (maxVal - minVal).let { if (it < 1f) 1f else it }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(152.dp)
                .pointerInput(points) {
                    detectTapGestures { offset ->
                        if (points.size >= 2) {
                            val padX = 16.dp.toPx()
                            val usableW = (size.width - padX * 2f).coerceAtLeast(1f)
                            val frac = ((offset.x - padX) / usableW).coerceIn(0f, 1f)
                            selectedIdx = (frac * (points.size - 1)).roundToInt()
                        }
                    }
                },
        ) {
            if (points.size < 2) return@Canvas
            val padX = 16.dp.toPx()
            val padTop = 14.dp.toPx()
            val padBottom = 14.dp.toPx()
            val usableW = size.width - padX * 2f
            val usableH = size.height - padTop - padBottom
            val stepX = usableW / (points.size - 1)

            // Subtle horizontal reference grid lines
            val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
            for (g in 0..2) {
                val y = padTop + usableH * (g / 2f)
                drawLine(
                    color = colors.border,
                    start = Offset(padX, y),
                    end = Offset(size.width - padX, y),
                    strokeWidth = 1f,
                    pathEffect = dash,
                )
            }

            val coords = values.mapIndexed { idx, v ->
                val norm = ((v - minVal) / span).coerceIn(0f, 1f)
                Offset(padX + idx * stepX, padTop + usableH * (1f - norm))
            }

            val linePath = Path().apply {
                moveTo(coords.first().x, coords.first().y)
                for (i in 1 until coords.size) {
                    val prev = coords[i - 1]
                    val curr = coords[i]
                    val midX = (prev.x + curr.x) / 2f
                    cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                }
            }
            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(coords.last().x, padTop + usableH)
                lineTo(coords.first().x, padTop + usableH)
                close()
            }

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(lineColor.copy(alpha = 0.24f), Color.Transparent),
                    startY = padTop,
                    endY = padTop + usableH,
                ),
            )
            drawPath(
                path = linePath,
                color = lineColor,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )

            // Vertical guide & highlighted dot for selected point
            val selCoord = coords[clampedIdx]
            drawLine(
                color = lineColor.copy(alpha = 0.35f),
                start = Offset(selCoord.x, padTop),
                end = Offset(selCoord.x, padTop + usableH),
                strokeWidth = 1.5f,
            )
            drawCircle(color = colors.surface, radius = 6.dp.toPx(), center = selCoord)
            drawCircle(color = lineColor, radius = 4.dp.toPx(), center = selCoord)
        }

        // X-axis tick labels (evenly sampled so they never collide)
        val step = (points.size / 6).coerceAtLeast(1)
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            points.forEachIndexed { idx, (label, _) ->
                if (idx % step == 0 || idx == points.lastIndex) {
                    Text(
                        text = label,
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
private fun TopExpensesCard(
    items: List<Pair<TransactionItem, Money>>,
    masked: Boolean,
    onClickTx: (TransactionItem) -> Unit,
) {
    val colors = LocalFolioColors.current
    EditorialCard(cornerRadius = 20.dp) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "大额消费排行",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.inkPrimary,
                )
                Text(
                    text = "Top ${items.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.inkTertiary,
                )
            }
            HairlineDivider()
            items.forEachIndexed { idx, (tx, _) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onClickTx(tx) }
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "${idx + 1}",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = FolioTabularFeatures,
                        ),
                        color = if (idx < 3) colors.accent else colors.inkTertiary,
                        modifier = Modifier.width(18.dp),
                        textAlign = TextAlign.Center,
                    )
                    CategoryBadge(iconKey = tx.iconKey, size = 34.dp, iconSize = 16.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tx.title,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = colors.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${tx.localDate.monthValue}月${tx.localDate.dayOfMonth}日 · ${tx.subtitle}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    AmountText(
                        money = tx.displayAmount,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.inkPrimary,
                        masked = masked,
                    )
                }
                if (idx < items.lastIndex) HairlineDivider(startIndent = 64.dp)
            }
        }
    }
}

@Composable
private fun ChannelDistributionCard(
    channels: List<ChannelSlice>,
    masked: Boolean,
) {
    val colors = LocalFolioColors.current
    EditorialCard(cornerRadius = 20.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "支付渠道分布",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.inkPrimary,
            )
            channels.forEach { ch ->
                val (code, brandColor, monogram) = when (ch.channel) {
                    PaymentChannel.WECHAT -> Triple("WECHAT", Color(0xFF07C160), "微")
                    PaymentChannel.ALIPAY -> Triple("ALIPAY", Color(0xFF1677FF), "支")
                    PaymentChannel.UNIONPAY -> Triple("UNIONPAY", Color(0xFFD9242B), "闪")
                    PaymentChannel.BANK_CARD -> Triple(null, colors.accent, "卡")
                    PaymentChannel.CASH -> Triple(null, Color(0xFF2B9E78), "现")
                    else -> Triple(null, colors.inkSecondary, "付")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BankBadge(
                        monogram = monogram,
                        brandColor = brandColor,
                        bankCode = code,
                        size = 32.dp,
                        fontSize = 13.sp,
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "${ch.label} (${ch.txCount}笔)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.inkPrimary,
                            )
                            Text(
                                text = "${ch.percentInt}% · ${if (masked) "••••" else ch.amount.format()}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures),
                                color = colors.inkSecondary,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(colors.surfaceSubtle),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(ch.exactRatio.toFloat().coerceIn(0.03f, 1f))
                                    .height(5.dp)
                                    .clip(CircleShape)
                                    .background(brandColor),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    val colors = LocalFolioColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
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
    val calendarState = rememberCalendarState(
        startMonth = startMonth,
        endMonth = endMonth,
        firstVisibleMonth = state.selectedMonth,
        firstDayOfWeek = DayOfWeek.MONDAY,
    )
    var selectedDate by remember(state.selectedMonth) {
        mutableStateOf(
            if (state.selectedMonth == YearMonth.now()) today else state.selectedMonth.atDay(1)
        )
    }

    LaunchedEffect(state.selectedMonth) {
        if (calendarState.firstVisibleMonth.yearMonth != state.selectedMonth) {
            calendarState.scrollToMonth(state.selectedMonth)
        }
    }
    LaunchedEffect(calendarState.firstVisibleMonth) {
        val visible = calendarState.firstVisibleMonth.yearMonth
        if (visible != state.selectedMonth) {
            onSelectMonth(visible)
        }
    }

    val heatLevels = remember(state.monthly.dailyTotals) {
        AnalyticsEngine.computeHeatmapLevels(state.monthly.dailyTotals)
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Monthly Calendar Summary Strip
        EditorialCard(cornerRadius = 18.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("月支出", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
                    AmountText(
                        money = state.monthly.expense,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.inkPrimary,
                        masked = masked,
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("月收入", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
                    AmountText(
                        money = state.monthly.income,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.income,
                        masked = masked,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("月结余", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
                    AmountText(
                        money = state.monthly.net,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (state.monthly.net.isNegative) colors.expense else colors.accent,
                        masked = masked,
                    )
                }
            }
        }

        EditorialCard(cornerRadius = 22.dp) {
            Column(modifier = Modifier.padding(14.dp)) {
                val weekdays = listOf("一", "二", "三", "四", "五", "六", "日")
                Row(modifier = Modifier.fillMaxWidth()) {
                    weekdays.forEach { wd ->
                        Text(
                            text = wd,
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkTertiary,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalCalendar(
                    state = calendarState,
                    dayContent = { day ->
                        val isMonth = day.position == DayPosition.MonthDate
                        val isSelected = isMonth && day.date == selectedDate
                        val isToday = isMonth && day.date == today
                        val totals = if (isMonth) state.monthly.dailyTotals[day.date] else null
                        val exp = totals?.first ?: Money.ZERO
                        val inc = totals?.second ?: Money.ZERO

                        val level = if (isMonth) (heatLevels[day.date] ?: 0) else 0
                        val heatAlpha = when (level) {
                            1 -> 0.10f
                            2 -> 0.20f
                            3 -> 0.32f
                            4 -> 0.44f
                            else -> 0f
                        }

                        val cellBg = when {
                            isSelected -> colors.accent
                            heatAlpha > 0f -> colors.accent.copy(alpha = heatAlpha)
                            else -> Color.Transparent
                        }

                        Column(
                            modifier = Modifier
                                .aspectRatio(0.82f)
                                .padding(2.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(cellBg)
                                .then(
                                    if (isToday && !isSelected) {
                                        Modifier.border(1.5.dp, colors.accent, RoundedCornerShape(11.dp))
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable(enabled = isMonth) { selectedDate = day.date }
                                .padding(vertical = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = day.date.dayOfMonth.toString(),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected || isToday) FontWeight.SemiBold else FontWeight.Normal,
                                    fontFeatureSettings = FolioTabularFeatures,
                                ),
                                color = when {
                                    isSelected -> Color.White
                                    isToday -> colors.accent
                                    isMonth -> colors.inkPrimary
                                    else -> colors.inkTertiary.copy(alpha = 0.35f)
                                },
                            )
                            if (isMonth && exp.isPositive) {
                                Text(
                                    text = if (masked) "••" else "-${formatCompactYuan(exp)}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 8.5.sp,
                                        lineHeight = 10.sp,
                                        fontFeatureSettings = FolioTabularFeatures,
                                    ),
                                    color = if (isSelected) Color.White.copy(alpha = 0.92f) else colors.inkSecondary,
                                    maxLines = 1,
                                )
                            }
                            if (isMonth && inc.isPositive) {
                                Text(
                                    text = if (masked) "••" else "+${formatCompactYuan(inc)}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 8.5.sp,
                                        lineHeight = 10.sp,
                                        fontFeatureSettings = FolioTabularFeatures,
                                    ),
                                    color = if (isSelected) Color(0xFF9BFFDE) else colors.income,
                                    maxLines = 1,
                                )
                            }
                        }
                    },
                )

                // Subtle heatmap legend
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("消费热力 低", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = colors.inkTertiary)
                    Spacer(modifier = Modifier.width(4.dp))
                    listOf(0.10f, 0.20f, 0.32f, 0.44f).forEach { a ->
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 2.dp)
                                .size(10.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(colors.accent.copy(alpha = a)),
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("高", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = colors.inkTertiary)
                }
            }
        }

        val dayTx = remember(state.monthly.transactions, selectedDate) {
            state.monthly.transactions.filter { it.localDate == selectedDate }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${selectedDate.monthValue}月${selectedDate.dayOfMonth}日 明细（${dayTx.size} 笔）",
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkSecondary,
            )
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.accentSoft)
                    .clickable { onQuickAddForDate(selectedDate) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = FolioIcons.Plus,
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                    tint = colors.accent,
                )
                Text(
                    text = "补记这一天",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.accent,
                )
            }
        }

        if (dayTx.isEmpty()) {
            EditorialCard(cornerRadius = 18.dp) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onQuickAddForDate(selectedDate) }
                        .padding(vertical = 26.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "当日无收支记录，点此补记一笔",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkTertiary,
                    )
                }
            }
        } else {
            EditorialCard(cornerRadius = 20.dp) {
                dayTx.forEachIndexed { idx, item ->
                    TransactionRow(item = item, masked = masked, onClick = { onClickTx(item) })
                    if (idx < dayTx.lastIndex) HairlineDivider(startIndent = 68.dp)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryDrilldownSheet(
    slice: CategorySlice,
    transactions: List<TransactionItem>,
    masked: Boolean,
    onDismiss: () -> Unit,
    onClickTx: (TransactionItem) -> Unit,
) {
    val colors = LocalFolioColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.canvas,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CategoryBadge(iconKey = slice.iconKey, size = 38.dp, iconSize = 18.dp)
                    Column {
                        Text(
                            text = slice.categoryName,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.inkPrimary,
                        )
                        Text(
                            text = "${transactions.size} 笔 · 占比 ${slice.percentInt}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkTertiary,
                        )
                    }
                }
                AmountText(
                    money = slice.amount,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.inkPrimary,
                    masked = masked,
                )
            }

            if (transactions.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("该分类暂无明细", style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
                }
            } else {
                EditorialCard(cornerRadius = 20.dp) {
                    LazyColumn(
                        modifier = Modifier.height((transactions.size * 66).coerceAtMost(380).dp),
                    ) {
                        itemsIndexed(transactions, key = { _, tx -> tx.id }) { idx, tx ->
                            TransactionRow(item = tx, masked = masked, onClick = { onClickTx(tx) })
                            if (idx < transactions.lastIndex) HairlineDivider(startIndent = 68.dp)
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomRangeSheet(
    onDismiss: () -> Unit,
    onPickRange: (LocalDate, LocalDate) -> Unit,
) {
    val colors = LocalFolioColors.current
    val today = remember { LocalDate.now() }
    val presets = remember(today) {
        val qStartMonth = ((today.monthValue - 1) / 3) * 3 + 1
        val thisQuarterStart = LocalDate.of(today.year, qStartMonth, 1)
        val prevQuarterStart = thisQuarterStart.minusMonths(3)
        val prevQuarterEnd = thisQuarterStart.minusDays(1)
        listOf(
            Triple("近 7 天", today.minusDays(6), today),
            Triple("近 30 天", today.minusDays(29), today),
            Triple("近 90 天", today.minusDays(89), today),
            Triple("本季度", thisQuarterStart, today),
            Triple("上季度", prevQuarterStart, prevQuarterEnd),
            Triple("今年以来", LocalDate.of(today.year, 1, 1), today),
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.canvas,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "选择统计时间区间",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.inkPrimary,
            )
            EditorialCard(cornerRadius = 20.dp) {
                presets.forEachIndexed { idx, (label, start, end) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPickRange(start, end) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(text = label, style = MaterialTheme.typography.bodyLarge, color = colors.inkPrimary)
                        Text(
                            text = "${start.year}/${start.monthValue}/${start.dayOfMonth} - ${end.monthValue}/${end.dayOfMonth}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures),
                            color = colors.inkTertiary,
                        )
                    }
                    if (idx < presets.lastIndex) HairlineDivider(startIndent = 16.dp)
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

private fun formatCompactYuan(money: Money): String {
    val yuan = abs(money.minor) / Money.SCALE
    return when {
        yuan >= 10_000 -> "${yuan / 10000}w"
        yuan >= 1_000 -> String.format("%.1fk", yuan / 1000.0)
        else -> "$yuan"
    }
}

package app.folio.ui.analytics

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.*
import app.folio.ui.components.*
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import kotlin.math.*

private val MASKED_BAR_HEIGHTS = listOf(0.52f, 0.60f, 0.46f, 0.56f, 0.50f, 0.62f, 0.48f)
private val MASKED_LINE_OFFSETS = listOf(0.42f, 0.50f, 0.45f, 0.53f, 0.47f, 0.52f, 0.44f)

@Composable
internal fun InteractiveDonutAndRanking(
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
                        selectedItem != null -> SoftActionButton("明细 (${selectedItem.txCount}笔)", { onDrilldown(selectedItem) }, height = 30.dp)
                        hasMergedTail -> SoftActionButton(if (showAllSlices) "合并小项" else "全部(${fullSlices.size})", { showAllSlices = !showAllSlices }, secondary = true, height = 30.dp)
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
                            AmountText(selectedItem?.amount ?: totalMoney, style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold), color = colors.inkPrimary, masked = masked)
                            selectedItem?.let { Text("${it.percentInt}% · ${it.txCount}笔", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures), color = colors.categoryColor(it.iconKey)) }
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
                        val animatedRatio by animateFloatAsState(cat.exactRatio.toFloat().coerceAtLeast(0.03f), spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow), label = "bar_${cat.categoryId}")
                        Column(
                            modifier = Modifier.fillMaxWidth().background(if (isSel) colors.softButtonBg.copy(alpha = 0.65f) else Color.Transparent).rowPressClickable(haptic = FolioHaptic.TICK) { if (isSel) onDrilldown(cat) else selectedIdx = idx }.padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
                        ) {
                            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.md), Alignment.CenterVertically) {
                                CategoryBadge(cat.iconKey, selected = isSel, size = 38.dp, iconSize = 18.dp)
                                Column(Modifier.weight(1f)) {
                                    Text(cat.categoryName, style = MaterialTheme.typography.bodyLarge, color = colors.inkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${cat.txCount} 笔${if (isSel) " · 再点查看明细" else ""}", style = MaterialTheme.typography.labelSmall, color = if (isSel) colors.accent else colors.inkTertiary)
                                }
                                Text("${cat.percentInt}%", style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures), color = colors.inkTertiary)
                                AmountText(cat.amount, style = MaterialTheme.typography.titleSmall, color = colors.inkPrimary, masked = masked)
                                Icon(FolioIcons.ChevronRight, null, Modifier.size(16.dp), colors.inkTertiary)
                            }
                            BudgetProgressPill(animatedRatio, catColor, Modifier.padding(start = 50.dp), height = 6.dp)
                        }
                        if (idx < displaySlices.lastIndex) HairlineDivider(startIndent = ANALYTICS_DIVIDER_INDENT)
                    }
                }
            }
        }
    }
}

@Composable
internal fun CashflowTrendCard(report: AnalyticsReport, masked: Boolean) {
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
                    GroupedBarChart(buckets, colors.accent, colors.income, masked)
                }
                else -> InteractiveLineChart(netPoints, colors.accent, masked)
            }
        }
    }
}

@Composable
private fun GroupedBarChart(buckets: List<TrendBucket>, expColor: Color, incColor: Color, masked: Boolean = false) {
    val colors = LocalFolioColors.current
    val maxMinor = remember(buckets) { buckets.maxOfOrNull { maxOf(it.expense.minor, it.income.minor) }?.coerceAtLeast(1L) ?: 1L }
    val expDrawColor = if (masked) expColor.copy(alpha = 0.45f) else expColor
    val incDrawColor = if (masked) incColor.copy(alpha = 0.45f) else incColor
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
                val expH = if (masked) {
                    usableH * MASKED_BAR_HEIGHTS[idx % MASKED_BAR_HEIGHTS.size]
                } else {
                    ((b.expense.minor.coerceAtLeast(0L).toFloat() / maxMinor.toFloat()) * usableH).coerceIn(0f, usableH)
                }
                val incH = if (masked) {
                    usableH * MASKED_BAR_HEIGHTS[(idx + 3) % MASKED_BAR_HEIGHTS.size] * 0.72f
                } else {
                    ((b.income.minor.coerceAtLeast(0L).toFloat() / maxMinor.toFloat()) * usableH).coerceIn(0f, usableH)
                }
                if (expH > 0f) drawRoundRect(expDrawColor, Offset(cx - barW - gap / 2f, baseY - expH), Size(barW, expH), radius)
                if (incH > 0f) drawRoundRect(incDrawColor, Offset(cx + gap / 2f, baseY - incH), Size(barW, incH), radius)
            }
        }
        val step = (buckets.size / 6).coerceAtLeast(1)
        Row(Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.xs), Arrangement.SpaceBetween) {
            buckets.forEachIndexed { idx, b ->
                if (idx % step == 0 || idx == buckets.lastIndex) {
                    Text(b.label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontFeatureSettings = FolioTabularFeatures), color = colors.inkTertiary)
                }
            }
        }
    }
}

@Composable
internal fun NetWorthTrendCard(series: List<NetWorthPoint>, monthsBack: Int, masked: Boolean, onSelectMonths: (Int) -> Unit) {
    val colors = LocalFolioColors.current
    val latest = series.lastOrNull()
    val first = series.firstOrNull()
    val diff = if (latest != null && first != null) latest.netWorth - first.netWorth else Money.ZERO
    val points = remember(series) { series.map { it.label to it.netWorth } }

    FolioCard {
        Column(Modifier.fillMaxWidth().padding(FolioSpacing.xl), Arrangement.spacedBy(FolioSpacing.md)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("净资产走势", style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                    if (latest != null) {
                        TrendDeltaPill(
                            text = "近${monthsBack}月 ${if (masked) "••••" else "${if (diff.isPositive) "+" else ""}${diff.format()}"}",
                            positive = !masked && !diff.isNegative,
                            neutral = masked || diff.isZero,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(3 to "3月", 6 to "6月", 12 to "1年").forEach { (m, label) ->
                        val active = monthsBack == m
                        Text(
                            label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium),
                            color = if (active) colors.softButtonText else colors.inkSecondary,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) colors.softButtonBg else colors.surfaceSubtle)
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
    val plotValues = remember(values, masked) {
        if (masked) List(values.size) { idx -> MASKED_LINE_OFFSETS[idx % MASKED_LINE_OFFSETS.size] } else values
    }
    val minVal = remember(plotValues) { plotValues.minOrNull() ?: 0f }
    val maxVal = remember(plotValues) { plotValues.maxOrNull() ?: 0f }
    val span = if (masked) 0.16f else (maxVal - minVal).coerceAtLeast(1f)
    val curveColor = if (masked) colors.inkTertiary else lineColor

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
            val coords = plotValues.mapIndexed { idx, v -> Offset(padX + idx * stepX, padY + usableH * (1f - ((v - minVal) / span).coerceIn(0f, 1f))) }
            drawSmoothAreaLine(coords, padY + usableH, curveColor, listOf(curveColor.copy(alpha = if (masked) 0.08f else 0.22f), Color.Transparent), 2.5.dp.toPx())
            val sel = coords[clampedIdx]
            drawLine(curveColor.copy(alpha = 0.28f), Offset(sel.x, padY), Offset(sel.x, padY + usableH), 1.dp.toPx())
            drawCircle(colors.surface, 6.dp.toPx(), sel)
            drawCircle(curveColor, 4.dp.toPx(), sel)
        }
        val step = (points.size / 6).coerceAtLeast(1)
        Row(Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.sm), Arrangement.SpaceBetween) {
            points.forEachIndexed { idx, (label, _) ->
                if (idx % step == 0 || idx == points.lastIndex) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = if (idx == clampedIdx) FontWeight.SemiBold else FontWeight.Normal, fontFeatureSettings = FolioTabularFeatures),
                        color = if (idx == clampedIdx) curveColor else colors.inkTertiary,
                    )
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

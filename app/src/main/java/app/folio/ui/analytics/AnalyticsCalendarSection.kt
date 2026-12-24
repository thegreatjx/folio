package app.folio.ui.analytics

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.folio.core.ledger.AnalyticsEngine
import app.folio.core.ledger.Money
import app.folio.core.ledger.TransactionKind
import app.folio.data.repo.TransactionItem
import app.folio.ui.FolioUiState
import app.folio.ui.components.*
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
import kotlin.math.abs

@Composable
internal fun HeatmapCalendarSection(
    state: FolioUiState,
    masked: Boolean,
    onSelectMonth: (YearMonth) -> Unit,
    onClickTx: (TransactionItem) -> Unit,
    onQuickAddForDate: (LocalDate) -> Unit,
) {
    val colors = LocalFolioColors.current
    var today by remember { mutableStateOf(LocalDate.now()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) today = LocalDate.now()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val earliestTxMonth = remember(state.allTransactions) {
        state.allTransactions.minOfOrNull { it.localDate }?.let(YearMonth::from)
    }
    val startMonth = remember(earliestTxMonth) {
        val defaultStart = YearMonth.now().minusMonths(24)
        if (earliestTxMonth != null) minOf(defaultStart, earliestTxMonth) else defaultStart
    }
    val endMonth = remember(today) { YearMonth.from(today).plusMonths(6) }
    val calendarState = rememberCalendarState(startMonth, endMonth, state.selectedMonth, firstDayOfWeek = DayOfWeek.MONDAY)
    var selectedDate by remember(state.selectedMonth, today) {
        mutableStateOf(if (state.selectedMonth == YearMonth.from(today)) today else state.selectedMonth.atDay(1))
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
        HeroSurfaceCard {
            Row(Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.xl, vertical = FolioSpacing.lg), Arrangement.spacedBy(FolioSpacing.sm)) {
                MetricCol("月支出", state.monthly.expense, colors.inkPrimary, masked, modifier = Modifier.weight(1f), align = Alignment.Start)
                MetricCol("月收入", state.monthly.income, colors.income, masked, modifier = Modifier.weight(1f), align = Alignment.CenterHorizontally)
                MetricCol("月结余", state.monthly.net, if (state.monthly.net.isNegative) colors.danger else colors.inkPrimary, masked, modifier = Modifier.weight(1f), align = Alignment.End)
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
                                    if (masked) "••••" else "-${formatCompactYuan(exp)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, lineHeight = 10.sp, fontFeatureSettings = FolioTabularFeatures),
                                    color = if (isSelected) colors.onAccent.copy(alpha = 0.9f) else if (masked) colors.maskInk else colors.inkSecondary,
                                    maxLines = 1,
                                )
                            }
                            if (isMonth && inc.isPositive) {
                                Text(
                                    if (masked) "••••" else "+${formatCompactYuan(inc)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, lineHeight = 10.sp, fontFeatureSettings = FolioTabularFeatures),
                                    color = if (isSelected) colors.onAccent else if (masked) colors.maskInk else colors.income,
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

        val dayTx = remember(state.monthly.transactions, selectedDate) { state.monthly.transactions.filter { it.localDate == selectedDate && it.kind != TransactionKind.ADJUST } }
        Row(Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.xs), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("${selectedDate.monthValue}月${selectedDate.dayOfMonth}日 明细（${dayTx.size} 笔）", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
            SoftActionButton("补记这一天", { onQuickAddForDate(selectedDate) }, icon = FolioIcons.Plus, height = 30.dp)
        }

        if (dayTx.isEmpty()) {
            FolioCard {
                Box(Modifier.fillMaxWidth().pressScaleClickable(pressedScale = 0.985f) { onQuickAddForDate(selectedDate) }.padding(vertical = FolioSpacing.xxl), Alignment.Center) {
                    Text("当日无收支记录，点此补记一笔", style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
                }
            }
        } else {
            FolioCard {
                dayTx.forEachIndexed { idx, item ->
                    TransactionRow(item, masked, onClick = { onClickTx(item) })
                    if (idx < dayTx.lastIndex) HairlineDivider(startIndent = ANALYTICS_DIVIDER_INDENT)
                }
            }
        }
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

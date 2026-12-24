package app.folio.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import app.folio.ui.components.*
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

private val WEEKDAY_HEADERS = listOf("一", "二", "三", "四", "五", "六", "日")

@Composable
fun DateTimePickerSheet(
    initial: LocalDateTime,
    onDismiss: () -> Unit,
    onConfirm: (LocalDateTime) -> Unit,
) {
    val colors = LocalFolioColors.current
    val today = remember { LocalDate.now() }
    var selectedDate by remember(initial) { mutableStateOf(initial.toLocalDate()) }
    var displayMonth by remember(initial) { mutableStateOf(YearMonth.from(initial)) }
    var hour by remember(initial) { mutableIntStateOf(initial.hour) }
    var minute by remember(initial) { mutableIntStateOf(initial.minute) }

    FolioBottomSheet(onDismiss, scrollable = true) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("选择日期与时间", style = MaterialTheme.typography.headlineSmall, color = colors.inkPrimary)
            SoftActionButton("此刻", {
                val now = LocalDateTime.now()
                selectedDate = now.toLocalDate()
                displayMonth = YearMonth.from(now)
                hour = now.hour
                minute = now.minute
            }, height = 32.dp)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
            listOf("今天" to today, "昨天" to today.minusDays(1), "前天" to today.minusDays(2)).forEach { (lbl, d) ->
                FilterPill(lbl, selectedDate == d, { selectedDate = d; displayMonth = YearMonth.from(d) })
            }
        }

        FolioCard {
            Column(Modifier.fillMaxWidth().padding(FolioSpacing.md), Arrangement.spacedBy(FolioSpacing.sm)) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    HeaderIconButton(FolioIcons.ChevronLeft, { displayMonth = displayMonth.minusMonths(1) }, "上月")
                    Text(
                        "${displayMonth.year}年${displayMonth.monthValue}月",
                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                        color = colors.inkPrimary,
                    )
                    HeaderIconButton(FolioIcons.ChevronRight, { displayMonth = displayMonth.plusMonths(1) }, "下月")
                }
                Row(Modifier.fillMaxWidth()) {
                    WEEKDAY_HEADERS.forEach { wd ->
                        Text(wd, style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    }
                }
                val firstDayOffset = displayMonth.atDay(1).dayOfWeek.value - 1
                val daysInMonth = displayMonth.lengthOfMonth()
                val totalCells = ((firstDayOffset + daysInMonth + 6) / 7) * 7
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (rowStart in 0 until totalCells step 7) {
                        Row(Modifier.fillMaxWidth()) {
                            for (col in 0 until 7) {
                                val dayNum = rowStart + col - firstDayOffset + 1
                                if (dayNum !in 1..daysInMonth) {
                                    Spacer(Modifier.weight(1f).height(34.dp))
                                } else {
                                    val cellDate = displayMonth.atDay(dayNum)
                                    val isSel = cellDate == selectedDate
                                    val isToday = cellDate == today
                                    Box(
                                        modifier = Modifier
                                            .weight(1f).height(34.dp).padding(horizontal = 2.dp)
                                            .clip(CircleShape)
                                            .background(when { isSel -> colors.accent; isToday -> colors.softButtonBg; else -> Color.Transparent })
                                            .pressScaleClickable(pressedScale = 0.92f, haptic = FolioHaptic.TICK) { selectedDate = cellDate },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            dayNum.toString(),
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = if (isSel || isToday) FontWeight.SemiBold else FontWeight.Normal,
                                                fontFeatureSettings = FolioTabularFeatures,
                                            ),
                                            color = when { isSel -> colors.onAccent; isToday -> colors.softButtonText; else -> colors.inkPrimary },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
            FolioCard {
                Row(Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(FolioIcons.Clock, null, Modifier.size(16.dp), colors.accent)
                        Text("时间", style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.xs)) {
                        TimeUnitStepper(hour, { hour = (hour + 23) % 24 }, { hour = (hour + 1) % 24 })
                        Text(":", style = MaterialTheme.typography.titleMedium, color = colors.inkTertiary)
                        TimeUnitStepper(minute, { minute = (minute + 59) % 60 }, { minute = (minute + 1) % 60 })
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                listOf(0, 15, 30, 45).forEach { m ->
                    FilterPill("%02d分".format(m), minute == m, { minute = m })
                }
            }
        }

        PrimaryActionButton("确定", { onConfirm(selectedDate.atTime(hour, minute)) }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(FolioSpacing.sm))
    }
}

@Composable
private fun TimeUnitStepper(value: Int, onDec: () -> Unit, onInc: () -> Unit) {
    val colors = LocalFolioColors.current
    Row(
        modifier = Modifier.clip(RoundedCornerShape(FolioRadii.chip)).background(colors.surfaceSubtle).padding(horizontal = 2.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(
            modifier = Modifier.defaultMinSize(minWidth = 38.dp, minHeight = 36.dp).pressScaleClickable(haptic = FolioHaptic.TICK, onClick = onDec),
            contentAlignment = Alignment.Center,
        ) {
            Text("－", style = MaterialTheme.typography.titleSmall, color = colors.inkSecondary)
        }
        Text("%02d".format(value), style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = FolioTabularFeatures), color = colors.inkPrimary)
        Box(
            modifier = Modifier.defaultMinSize(minWidth = 38.dp, minHeight = 36.dp).pressScaleClickable(haptic = FolioHaptic.TICK, onClick = onInc),
            contentAlignment = Alignment.Center,
        ) {
            Text("＋", style = MaterialTheme.typography.titleSmall, color = colors.accent)
        }
    }
}

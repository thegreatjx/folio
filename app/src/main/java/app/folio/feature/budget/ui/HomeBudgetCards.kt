package app.folio.feature.budget.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.folio.core.ledger.BudgetMonthSnapshot
import app.folio.core.ledger.MonthlyRecurringSummary
import app.folio.core.ledger.RecurringOccurrence
import app.folio.core.ledger.RecurringStatus
import app.folio.ui.components.FilterPill
import app.folio.ui.components.FolioCard
import app.folio.ui.components.FolioHaptic
import app.folio.ui.components.pressScaleClickable
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors

@Composable
fun HomeBudgetPaceCard(
    snapshot: BudgetMonthSnapshot,
    masked: Boolean,
    onOpenBudgetHub: () -> Unit,
) {
    val colors = LocalFolioColors.current
    val total = snapshot.totalBudget

    FolioCard {
        if (total == null || !total.effectiveLimit.isPositive) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .pressScaleClickable(pressedScale = 0.985f, haptic = FolioHaptic.TICK, onClick = onOpenBudgetHub)
                    .padding(horizontal = FolioSpacing.xl, vertical = FolioSpacing.lg),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(FolioIcons.Sliders, null, Modifier.size(18.dp), colors.accent)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("预算节奏与固定支出", style = MaterialTheme.typography.titleSmall, color = colors.inkPrimary)
                        Text("设置月度预算，实时追踪真实可自由支配余额", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
                    }
                }
                Icon(FolioIcons.ChevronRight, null, Modifier.size(16.dp), colors.inkTertiary)
            }
            return@FolioCard
        }

        val over = total.remaining.isNegative
        val disposable = snapshot.disposableBalance
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .pressScaleClickable(pressedScale = 0.985f, haptic = FolioHaptic.TICK, onClick = onOpenBudgetHub)
                .padding(horizontal = FolioSpacing.xl, vertical = FolioSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                    Text(
                        "月度预算 ${if (masked) "••••" else total.effectiveLimit.format()}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures),
                        color = colors.inkSecondary,
                    )
                    BudgetPaceBadge(total.status)
                }
                Text(
                    if (over) "超支 ${if (masked) "••••" else total.remaining.absolute.format()}"
                    else "剩余 ${if (masked) "••••" else total.remaining.format()}",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = FolioTabularFeatures,
                    ),
                    color = paceColor(total.status, colors),
                )
            }

            BudgetPaceProgressBar(
                ratio = total.ratio,
                timeProgress = snapshot.timeProgress,
                status = total.status,
                height = 8.dp,
                showTodayMarker = snapshot.timeProgress in 0.01f..0.99f,
            )

            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                val disposableText = if (disposable != null) {
                    "真实可支配 ${if (masked) "••••" else disposable.format()}"
                } else ""
                Text(
                    disposableText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = FolioTabularFeatures,
                    ),
                    color = when {
                        disposable != null && disposable.isNegative -> colors.danger
                        else -> colors.inkSecondary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (snapshot.pendingRecurringTotal.isPositive) {
                        Text(
                            "待扣 ${if (masked) "••" else snapshot.pendingRecurringTotal.format()}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                            color = colors.warning,
                        )
                        Spacer(Modifier.width(FolioSpacing.xs))
                    } else if (total.hasRolloverDelta) {
                        Text(
                            "结转 ${if (masked) "••" else total.rolloverCarryIn.format(showSign = true)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                            color = colors.inkTertiary,
                        )
                        Spacer(Modifier.width(FolioSpacing.xs))
                    }
                    Icon(FolioIcons.ChevronRight, null, Modifier.size(14.dp), colors.inkTertiary)
                }
            }
        }
    }
}

@Composable
fun HomePendingRecurringCard(
    summary: MonthlyRecurringSummary,
    masked: Boolean,
    onConfirmOne: (RecurringOccurrence) -> Unit,
    onOpenRecurring: () -> Unit,
) {
    val next = summary.pending.firstOrNull() ?: return
    val colors = LocalFolioColors.current
    val urgencyColor = when (next.status) {
        RecurringStatus.OVERDUE -> colors.danger
        RecurringStatus.DUE_TODAY -> colors.warning
        else -> colors.accent
    }
    val urgencySoft = when (next.status) {
        RecurringStatus.OVERDUE -> colors.dangerSoft
        RecurringStatus.DUE_TODAY -> colors.warningSoft
        else -> colors.accentSoft
    }
    val dueHint = when (next.status) {
        RecurringStatus.OVERDUE -> "已过 ${-next.daysUntilDue} 天"
        RecurringStatus.DUE_TODAY -> "今日待扣"
        else -> "${next.dueDate.monthValue}月${next.dueDate.dayOfMonth}日"
    }

    FolioCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pressScaleClickable(pressedScale = 0.985f, haptic = FolioHaptic.TICK, onClick = onOpenRecurring)
                .padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(FolioIcons.Repeat, null, Modifier.size(18.dp), urgencyColor)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "待扣 ${summary.pending.size} 笔 · ${if (masked) "••••" else summary.pendingTotal.format()}",
                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                    color = colors.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        dueHint,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = urgencyColor,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(urgencySoft)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                    Text(
                        "${next.rule.name} ${if (masked) "••••" else next.rule.amount.format()}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                        color = colors.inkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
            FilterPill(
                label = "确认入账",
                selected = true,
                onClick = { onConfirmOne(next) },
                accentColor = colors.accent,
            )
        }
    }
}

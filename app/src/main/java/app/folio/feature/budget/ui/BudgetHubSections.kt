package app.folio.feature.budget.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.BudgetLineProgress
import app.folio.core.ledger.BudgetMonthSnapshot
import app.folio.core.ledger.BudgetPaceStatus
import app.folio.core.ledger.RecurringOccurrence
import app.folio.core.ledger.RecurringStatus
import app.folio.data.repo.AccountModel
import app.folio.ui.components.AmountText
import app.folio.ui.components.CategoryBadge
import app.folio.ui.components.FilterPill
import app.folio.ui.components.FolioHaptic
import app.folio.ui.components.HeroAmountText
import app.folio.ui.components.HeroSurfaceCard
import app.folio.ui.components.SoftActionButton
import app.folio.ui.components.rowPressClickable
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import kotlin.math.roundToInt

@Composable
internal fun TotalBudgetHeroCard(snapshot: BudgetMonthSnapshot, masked: Boolean, onEdit: () -> Unit) {
    val colors = LocalFolioColors.current
    val total = snapshot.totalBudget
    val disposable = snapshot.disposableBalance
    HeroSurfaceCard {
        Column(Modifier.fillMaxWidth().padding(FolioSpacing.xl), Arrangement.spacedBy(FolioSpacing.md)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                    Text(
                        if (total == null) "月度总预算（未开启）" else "真实可自由支配余额",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.inkSecondary,
                    )
                    total?.let { BudgetPaceBadge(it.status) }
                }
                FilterPill(if (total == null) "开启预算" else "调整", true, onEdit)
            }
            if (total == null || disposable == null) {
                Text("不设预算完全不影响正常记账与收支统计；如需控制月度支出上限，可随时开启。", style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
            } else {
                HeroAmountText(disposable, color = if (disposable.isNegative) colors.danger else colors.inkPrimary, masked = masked)
                BudgetPaceProgressBar(total.ratio, snapshot.timeProgress, total.status, height = 8.dp, showTodayMarker = snapshot.timeProgress in 0.01f..0.99f)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(FolioSpacing.xs)) {
                    Text(
                        "有效预算 ${if (masked) "••••" else total.effectiveLimit.format()}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                        color = colors.inkSecondary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "已花净支出 ${if (masked) "••••" else total.spent.format()}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                        color = colors.inkSecondary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "待扣 ${if (masked) "••••" else snapshot.pendingRecurringTotal.format()}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                        color = if (masked) colors.maskInk else if (snapshot.pendingRecurringTotal.isPositive) colors.warning else colors.inkTertiary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (total.hasRolloverDelta) {
                    Text(
                        "含上月滚入 ${if (masked) "••••" else total.rolloverCarryIn.format(showSign = true)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                        color = colors.inkTertiary,
                    )
                }
            }
        }
    }
}

@Composable
internal fun CategoryBudgetRow(
    line: BudgetLineProgress,
    timeProgress: Float,
    masked: Boolean,
    onRebalance: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val colors = LocalFolioColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .rowPressClickable(haptic = FolioHaptic.TICK, onClick = onClick)
            .padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
        verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.md), Alignment.CenterVertically) {
            CategoryBadge(line.iconKey, size = 38.dp, iconSize = 18.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(line.name, style = MaterialTheme.typography.bodyLarge, color = colors.inkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BudgetPaceBadge(line.status)
                    if (line.rolloverEnabled) {
                        Text(
                            "滚入下月",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkSecondary,
                            modifier = Modifier.clip(CircleShape).background(colors.surfaceSubtle).padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                }
                val sub = buildString {
                    append(if (masked) "•••• / ••••" else "${line.spent.format()} / ${line.effectiveLimit.format()}")
                    if (line.hasRolloverDelta && !masked) append("（上月滚入 ${line.rolloverCarryIn.format(showSign = true)}）")
                }
                Text(sub, style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures), color = if (masked) colors.maskInk else colors.inkSecondary)
            }
            Text(
                if (line.remaining.isNegative) "超 ${if (masked) "••••" else line.remaining.absolute.format()}"
                else "余 ${if (masked) "••••" else line.remaining.format()}",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = FolioTabularFeatures),
                color = if (masked) colors.maskInk else paceColor(line.status, colors),
            )
        }
        BudgetPaceProgressBar(line.ratio, timeProgress, line.status, Modifier.padding(start = 50.dp), height = 8.dp, showTodayMarker = timeProgress in 0.01f..0.99f)
        if ((line.status == BudgetPaceStatus.FAST || line.status == BudgetPaceStatus.OVER) && line.topSubcategorySpends.isNotEmpty()) {
            val topSubs = line.topSubcategorySpends.take(2)
            val insight = if (masked) {
                topSubs.joinToString(" · ") { "${it.name} ••••" }
            } else {
                topSubs.joinToString(" · ") { "${it.name} ${it.spent.format()}（${(it.ratioOfParent * 100).roundToInt()}%）" }
            }
            Text(
                text = insight,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp, fontFeatureSettings = FolioTabularFeatures),
                color = if (masked) colors.maskInk else colors.inkSecondary,
                modifier = Modifier.padding(start = 50.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onRebalance != null && (line.status == BudgetPaceStatus.OVER || line.status == BudgetPaceStatus.FAST)) {
            Row(Modifier.fillMaxWidth().padding(start = 50.dp), Arrangement.End) {
                SoftActionButton(
                    label = "调整预算分配",
                    icon = FolioIcons.Scales,
                    onClick = onRebalance,
                    height = 32.dp,
                )
            }
        }
    }
}

@Composable
internal fun RecurringRow(
    occ: RecurringOccurrence,
    accountMap: Map<String, AccountModel>,
    masked: Boolean,
    onConfirm: (() -> Unit)?,
    onEdit: () -> Unit,
) {
    val colors = LocalFolioColors.current
    val cat = accountMap[occ.rule.categoryId]
    val payAcc = accountMap[occ.rule.accountId]
    val badgeColor = when (occ.status) {
        RecurringStatus.PAID -> colors.income
        RecurringStatus.OVERDUE -> colors.danger
        RecurringStatus.DUE_TODAY -> colors.warning
        RecurringStatus.UPCOMING -> colors.accent
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .rowPressClickable(haptic = FolioHaptic.TICK, onClick = onEdit)
            .padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryBadge(cat?.iconKey ?: "repeat", size = 38.dp, iconSize = 18.dp, tintOverride = if (occ.isPaid) colors.income else null)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(occ.rule.name, style = MaterialTheme.typography.bodyLarge, color = colors.inkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (occ.rule.autoPost) {
                    Text("自动", style = MaterialTheme.typography.labelSmall, color = colors.accent, modifier = Modifier.clip(CircleShape).background(colors.accentSoft).padding(horizontal = 6.dp, vertical = 1.dp))
                }
            }
            val dueText = "${occ.dueDate.monthValue}月${occ.dueDate.dayOfMonth}日 · ${payAcc?.displayName ?: "账户"}"
            val endText = occ.rule.endYearMonth?.let { " · 至 $it" }.orEmpty()
            Text(dueText + endText, style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures), color = colors.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AmountText(if (occ.isPaid) occ.effectiveAmount else occ.rule.amount, style = MaterialTheme.typography.titleSmall, color = if (occ.isPaid) colors.inkSecondary else colors.inkPrimary, masked = masked)
            if (onConfirm != null) {
                FilterPill("确认入账", true, onConfirm, accentColor = badgeColor)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Icon(FolioIcons.CheckCircle, null, Modifier.size(12.dp), colors.income)
                    Text("已扣", style = MaterialTheme.typography.labelSmall, color = colors.income)
                }
            }
        }
    }
}

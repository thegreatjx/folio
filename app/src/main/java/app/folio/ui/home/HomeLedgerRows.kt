package app.folio.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.LinkedRefundState
import app.folio.core.ledger.Money
import app.folio.core.ledger.ReimburseStatus
import app.folio.core.ledger.TransactionKind
import app.folio.data.repo.TransactionItem
import app.folio.ui.components.*
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private val LEDGER_DIVIDER_INDENT = 66.dp

@Composable
internal fun DayLedgerSection(
    dateLabel: String,
    dayIncome: Money,
    dayExpense: Money,
    items: List<TransactionItem>,
    masked: Boolean,
    highlightTxId: String?,
    refundStates: Map<String, LinkedRefundState>,
    onInspect: (TransactionItem) -> Unit,
    onDelete: (String, String?) -> Unit,
) {
    val colors = LocalFolioColors.current
    Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.xs), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(dateLabel, style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md)) {
                if (dayIncome.isPositive) {
                    Text("收 ${if (masked) "••••" else dayIncome.format()}", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures), color = colors.income)
                }
                if (dayExpense.isPositive) {
                    Text("支 ${if (masked) "••••" else dayExpense.format()}", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures), color = colors.inkSecondary)
                }
            }
        }
        FolioCard {
            items.forEachIndexed { idx, item ->
                key(item.id) {
                    SwipeableTransactionRow(item, masked, item.id == highlightTxId, refundStates[item.id], { onInspect(item) }, { onDelete(item.id, item.title) })
                }
                if (idx < items.lastIndex) HairlineDivider(startIndent = LEDGER_DIVIDER_INDENT)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableTransactionRow(
    item: TransactionItem,
    masked: Boolean,
    highlighted: Boolean,
    refundState: LinkedRefundState?,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LocalFolioColors.current
    val dismissState = rememberSwipeToDismissBoxState(confirmValueChange = { if (it == SwipeToDismissBoxValue.EndToStart) { onDelete(); true } else false })
    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(Modifier.fillMaxSize().background(colors.danger).padding(horizontal = FolioSpacing.xxl), Alignment.CenterEnd) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(FolioIcons.Delete, "删除", Modifier.size(18.dp), colors.onAccent)
                    Text("删除", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.onAccent)
                }
            }
        },
    ) {
        val rowBg by animateColorAsState(if (highlighted) colors.softButtonBg else colors.surface, tween(500), label = "row_flash")
        TransactionRow(item, masked, onClick, rowBg, refundState)
    }
}

@Composable
fun TransactionRow(
    item: TransactionItem,
    masked: Boolean,
    onClick: () -> Unit,
    backgroundColor: Color = LocalFolioColors.current.surface,
    refundState: LinkedRefundState? = null,
) {
    val colors = LocalFolioColors.current
    val isTransferOrRepay = item.kind == TransactionKind.TRANSFER || item.kind == TransactionKind.REPAYMENT
    val badgeTint = when {
        item.isIncomeDisplay -> colors.income
        isTransferOrRepay -> colors.transfer
        item.kind == TransactionKind.REIMBURSE_ADVANCE && (item.reimburseStatus == ReimburseStatus.PENDING || item.reimburseStatus == ReimburseStatus.PARTIAL) -> colors.warning
        else -> null
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .background(backgroundColor)
            .pressScaleClickable(pressedScale = 0.985f, pressedAlpha = 0.86f, onClick = onClick)
            .padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md),
    ) {
        CategoryBadge(item.iconKey, size = 38.dp, iconSize = 19.dp, tintOverride = badgeTint)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(item.title, style = MaterialTheme.typography.bodyLarge, color = colors.inkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (item.excludeFromStats && !isTransferOrRepay && item.kind != TransactionKind.ADJUST) {
                    Text(
                        "不计收支",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkTertiary,
                        modifier = Modifier.clip(RoundedCornerShape(FolioRadii.tag)).background(colors.surfaceSubtle).padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                if (item.reimburseStatus == ReimburseStatus.PENDING || item.reimburseStatus == ReimburseStatus.PARTIAL) {
                    Text(item.reimburseStatus.label, style = MaterialTheme.typography.labelSmall, color = colors.warning, modifier = Modifier.clip(RoundedCornerShape(FolioRadii.tag)).background(colors.warningSoft).padding(horizontal = 6.dp, vertical = 2.dp))
                }
                if (refundState != null && !masked) {
                    Text(
                        if (refundState.isFullyRefunded) "已全退" else "已退 ${refundState.refundedAmount.format()}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                        color = colors.income,
                        modifier = Modifier.clip(RoundedCornerShape(FolioRadii.tag)).background(colors.incomeSoft).padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            if (item.subtitle.isNotBlank()) {
                Text(item.subtitle, style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp), color = colors.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (item.tags.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 2.dp),
                ) {
                    item.tags.take(3).forEach { tag ->
                        ColoredTagChip(name = tag.name, colorHex = tag.colorHex, compact = true)
                    }
                }
            }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val amountColor = when {
                item.excludeFromStats && !isTransferOrRepay -> colors.inkSecondary
                item.isIncomeDisplay -> colors.income
                isTransferOrRepay -> colors.transfer
                else -> colors.inkPrimary
            }
            AmountText(item.displayAmount, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold), color = amountColor, showSign = item.isIncomeDisplay || item.kind == TransactionKind.ADJUST, masked = masked)
            if (item.discount.isPositive) {
                Text("省 ${if (masked) "••" else item.discount.format()}", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures), color = colors.accent)
            }
        }
    }
}

internal fun formatDayHeader(date: LocalDate, today: LocalDate): String {
    val md = "${date.monthValue}月${date.dayOfMonth}日"
    return when (date) {
        today -> "今天 · $md"
        today.minusDays(1) -> "昨天 · $md"
        today.minusDays(2) -> "前天 · $md"
        else -> "$md · ${date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.CHINA)}"
    }
}

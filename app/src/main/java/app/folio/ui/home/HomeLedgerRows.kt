package app.folio.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.LinkedRefundState
import app.folio.core.ledger.Money
import app.folio.core.ledger.ReimburseStatus
import app.folio.core.ledger.TransactionKind
import app.folio.data.repo.TransactionItem
import app.folio.ui.components.*
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private val LEDGER_DIVIDER_INDENT = 66.dp

@Composable
internal fun DayLedgerHeaderRow(
    dateLabel: String,
    dayIncome: Money,
    dayExpense: Money,
    masked: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = FolioSpacing.xs),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(dateLabel, style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary, maxLines = 1)
        Row(horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md)) {
            if (dayIncome.isPositive) {
                Text("收 ${if (masked) "••••" else dayIncome.format()}", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures), color = if (masked) colors.maskInk else colors.income, maxLines = 1)
            }
            if (dayExpense.isPositive) {
                Text("支 ${if (masked) "••••" else dayExpense.format()}", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures), color = if (masked) colors.maskInk else colors.inkSecondary, maxLines = 1)
            }
        }
    }
}

@Composable
internal fun GroupedLedgerRowCard(
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    dividerIndent: Dp = LEDGER_DIVIDER_INDENT,
    content: @Composable () -> Unit,
) {
    val colors = LocalFolioColors.current
    val topRadius = if (isFirst) FolioRadii.card else 0.dp
    val bottomRadius = if (isLast) FolioRadii.card else 0.dp
    val shape = RoundedCornerShape(topStart = topRadius, topEnd = topRadius, bottomStart = bottomRadius, bottomEnd = bottomRadius)
    val borderColor = if (colors.isDark) colors.rimLight else colors.hairline

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .drawWithContent {
                drawContent()
                val strokePx = Dp.Hairline.toPx().coerceAtLeast(1f)
                val inset = strokePx / 2f
                val arcStroke = Stroke(width = strokePx)
                val topR = if (isFirst) FolioRadii.card.toPx().coerceAtMost(size.width / 2f) else 0f
                val bottomR = if (isLast) FolioRadii.card.toPx().coerceAtMost(size.width / 2f) else 0f

                drawLine(color = borderColor, start = Offset(inset, topR), end = Offset(inset, size.height - bottomR), strokeWidth = strokePx)
                drawLine(color = borderColor, start = Offset(size.width - inset, topR), end = Offset(size.width - inset, size.height - bottomR), strokeWidth = strokePx)
                if (isFirst) {
                    val r = (topR - inset).coerceAtLeast(0f)
                    drawLine(color = borderColor, start = Offset(topR, inset), end = Offset(size.width - topR, inset), strokeWidth = strokePx)
                    drawArc(color = borderColor, startAngle = 180f, sweepAngle = 90f, useCenter = false, topLeft = Offset(inset, inset), size = Size(2f * r, 2f * r), style = arcStroke)
                    drawArc(color = borderColor, startAngle = 270f, sweepAngle = 90f, useCenter = false, topLeft = Offset(size.width - inset - 2f * r, inset), size = Size(2f * r, 2f * r), style = arcStroke)
                }
                if (isLast) {
                    val r = (bottomR - inset).coerceAtLeast(0f)
                    drawLine(color = borderColor, start = Offset(bottomR, size.height - inset), end = Offset(size.width - bottomR, size.height - inset), strokeWidth = strokePx)
                    drawArc(color = borderColor, startAngle = 0f, sweepAngle = 90f, useCenter = false, topLeft = Offset(size.width - inset - 2f * r, size.height - inset - 2f * r), size = Size(2f * r, 2f * r), style = arcStroke)
                    drawArc(color = borderColor, startAngle = 90f, sweepAngle = 90f, useCenter = false, topLeft = Offset(inset, size.height - inset - 2f * r), size = Size(2f * r, 2f * r), style = arcStroke)
                }
            },
    ) {
        content()
        if (!isLast) {
            HairlineDivider(
                modifier = Modifier.align(Alignment.BottomCenter),
                startIndent = dividerIndent,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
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
    val showExcludeBadge = item.excludeFromStats && !isTransferOrRepay && item.kind != TransactionKind.ADJUST
    val showReimburseBadge = item.reimburseStatus == ReimburseStatus.PENDING || item.reimburseStatus == ReimburseStatus.PARTIAL
    val showRefundBadge = refundState != null
    val subtitleText = if (masked) item.maskedSubtitle else item.subtitle
    val hasMetaLine = subtitleText.isNotBlank() || showExcludeBadge || showReimburseBadge || showRefundBadge || item.discount.isPositive

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .background(backgroundColor)
            .rowPressClickable(onClick = onClick)
            .padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md),
    ) {
        CategoryBadge(item.iconKey, size = 38.dp, iconSize = 19.dp, tintOverride = badgeTint, tintKey = item.effectiveCategoryTintKey)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                val amountColor = when {
                    item.excludeFromStats && !isTransferOrRepay -> colors.inkSecondary
                    item.isIncomeDisplay -> colors.income
                    isTransferOrRepay -> colors.transfer
                    else -> colors.inkPrimary
                }
                AmountText(
                    money = item.displayAmount,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                    color = amountColor,
                    showSign = item.isIncomeDisplay || item.kind == TransactionKind.ADJUST,
                    masked = masked,
                )
            }
            if (hasMetaLine) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(FolioSpacing.xs),
                ) {
                    if (subtitleText.isNotBlank()) {
                        Text(
                            subtitleText,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp, lineHeight = 15.sp),
                            color = colors.inkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(vertical = 2.dp),
                        )
                    }
                    if (showExcludeBadge) {
                        TransactionMetaBadge("不计收支", colors.inkTertiary, colors.surfaceSubtle)
                    }
                    if (showReimburseBadge) {
                        TransactionMetaBadge(item.reimburseStatus.label, colors.warning, colors.warningSoft)
                    }
                    if (showRefundBadge) {
                        refundState?.let { refund ->
                            TransactionMetaBadge(
                                text = when {
                                    refund.isFullyRefunded -> "已全退"
                                    masked -> "已退 ••••"
                                    else -> "已退 ${refund.refundedAmount.format()}"
                                },
                                color = if (masked) colors.maskInk else colors.income,
                                background = if (masked) colors.surfaceSubtle else colors.incomeSoft,
                                tabular = true,
                            )
                        }
                    }
                    if (item.discount.isPositive) {
                        TransactionMetaBadge("省 ${if (masked) "••••" else item.discount.format()}", if (masked) colors.maskInk else colors.accent, if (masked) colors.surfaceSubtle else colors.accentSoft, tabular = true)
                    }
                }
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
    }
}

@Composable
private fun TransactionMetaBadge(text: String, color: Color, background: Color, tabular: Boolean = false) {
    val baseStyle = MaterialTheme.typography.labelSmall
    Text(
        text = text,
        style = if (tabular) baseStyle.copy(fontFeatureSettings = FolioTabularFeatures) else baseStyle,
        color = color,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(FolioRadii.tag))
            .background(background)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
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

package app.folio.feature.quickentry.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.ParsedEntry
import app.folio.core.ledger.ParsedEntryKind
import app.folio.core.ledger.ParsedField
import app.folio.data.repo.AccountModel
import app.folio.ui.components.*
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.LocalFolioColors
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ParsedEntryCard(
    entry: ParsedEntry,
    accountMap: Map<String, AccountModel>,
    today: LocalDate,
    isSingle: Boolean,
    expanded: Boolean,
    onExpand: () -> Unit,
    onRemove: (() -> Unit)?,
    onEditField: (String) -> Unit,
    onSwitchToAa: () -> Unit,
) {
    val colors = LocalFolioColors.current
    val catAccount = accountMap[entry.categoryId]
    val catIcon = if (entry.kind == ParsedEntryKind.REFUND) "arrow_u_up_left" else (catAccount?.iconKey ?: "dots_three")
    val parentIconKey = catAccount?.parentId?.let { accountMap[it]?.iconKey }
    val accName = accountMap[entry.accountId]?.displayName ?: "默认账户"
    val kindBadge = when (entry.kind) {
        ParsedEntryKind.EXPENSE -> "支出"
        ParsedEntryKind.INCOME -> "收入"
        ParsedEntryKind.TRANSFER -> "转账"
        ParsedEntryKind.REPAYMENT -> "还信用卡"
        ParsedEntryKind.REFUND -> "退款"
        ParsedEntryKind.REIMBURSE -> "待报销"
        ParsedEntryKind.LEND -> "借出"
        ParsedEntryKind.BORROW -> "借入"
        ParsedEntryKind.AA -> "AA 分摊"
    }
    FolioCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (!isSingle) Modifier.pressScaleClickable(pressedScale = 0.985f, onClick = onExpand) else Modifier)
                .padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.md),
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.md), Alignment.CenterVertically) {
                CategoryBadge(
                    iconKey = catIcon,
                    size = if (isSingle) 40.dp else 36.dp,
                    iconSize = if (isSingle) 19.dp else 17.dp,
                    tintOverride = if (entry.kind == ParsedEntryKind.REFUND) colors.income else null,
                    tintKey = parentIconKey ?: catIcon,
                )
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            entry.note.ifBlank { entry.categoryName ?: kindBadge },
                            style = if (isSingle) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                            color = colors.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isSingle) {
                            Text(
                                kindBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (entry.kind == ParsedEntryKind.REFUND) colors.income else colors.onAccentSoft,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(FolioRadii.tag))
                                    .background(if (entry.kind == ParsedEntryKind.REFUND) colors.incomeSoft else colors.accentSoft)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    val missingTarget = (entry.kind == ParsedEntryKind.TRANSFER || entry.kind == ParsedEntryKind.REPAYMENT) &&
                        (entry.toAccountId == null || accountMap[entry.toAccountId] == null)
                    Text(
                        when {
                            missingTarget -> "请点击下方「${if (entry.kind == ParsedEntryKind.TRANSFER) "转入" else "还入"}」胶囊选择目标账户"
                            entry.kind == ParsedEntryKind.REFUND -> "退款将扣减「${entry.categoryName ?: "支出"}」，不计入收入"
                            isSingle -> "点下方胶囊可微调任意字段（改分类自动记忆）"
                            else -> "${entry.categoryName ?: "未分类"} · $accName"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (missingTarget) colors.danger else if (isSingle) colors.inkTertiary else colors.inkSecondary,
                    )
                }
                val amt = entry.amount
                if (amt != null && amt.isPositive) {
                    AmountText(
                        money = if (entry.kind == ParsedEntryKind.EXPENSE) -amt else amt,
                        style = if (isSingle) MaterialTheme.typography.headlineMedium.copy(fontSize = 22.sp) else MaterialTheme.typography.titleMedium,
                        color = when (entry.kind) {
                            ParsedEntryKind.INCOME, ParsedEntryKind.REFUND -> colors.income
                            ParsedEntryKind.EXPENSE -> colors.inkPrimary
                            else -> colors.transfer
                        },
                        showSign = true,
                        masked = false,
                    )
                } else if (isSingle) {
                    Text("待填金额", style = MaterialTheme.typography.labelMedium, color = colors.inkTertiary)
                }
                if (onRemove != null) {
                    Box(
                        modifier = Modifier.size(40.dp).pressScaleClickable(haptic = FolioHaptic.TICK, onClick = onRemove),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(FolioIcons.Close, "移除此笔", Modifier.size(16.dp), colors.inkTertiary)
                    }
                }
            }
            if (expanded) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm), verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                    if (!isSingle || entry.kind == ParsedEntryKind.EXPENSE || entry.kind == ParsedEntryKind.INCOME || entry.kind == ParsedEntryKind.REFUND) {
                        val catPrefix = if (entry.kind == ParsedEntryKind.REFUND) "退回 " else ""
                        FilterPill("$catPrefix${entry.categoryName ?: if (isSingle) "选分类" else "分类"} ▾", true, { onEditField("cat") }, lowConfidence = entry.isLowConfidence(ParsedField.CATEGORY))
                    }
                    val fromPrefix = when (entry.kind) {
                        ParsedEntryKind.TRANSFER -> "转出："
                        ParsedEntryKind.REPAYMENT -> "付款："
                        else -> ""
                    }
                    FilterPill("$fromPrefix$accName ▾", false, { onEditField("acc") }, lowConfidence = entry.isLowConfidence(ParsedField.ACCOUNT))
                    if (entry.kind == ParsedEntryKind.TRANSFER || entry.kind == ParsedEntryKind.REPAYMENT) {
                        val toName = entry.toAccountId?.let { accountMap[it]?.displayName }
                        FilterPill(
                            label = "${if (entry.kind == ParsedEntryKind.TRANSFER) "转入" else "还入"}：${toName ?: "请选择账户"} ▾",
                            selected = toName != null,
                            onClick = { onEditField("toAcc") },
                            lowConfidence = toName == null,
                        )
                    }
                    FilterPill("${formatQuickDate(entry.date, today)} ▾", false, { onEditField("date") })
                    if (isSingle && entry.suggestAa) FilterPill("AA 分摊?", true, onSwitchToAa, accentColor = colors.transfer)
                }
            }
        }
    }
}

private fun formatQuickDate(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "今天"
    today.minusDays(1) -> "昨天"
    today.minusDays(2) -> "前天"
    else -> "${date.monthValue}月${date.dayOfMonth}日"
}

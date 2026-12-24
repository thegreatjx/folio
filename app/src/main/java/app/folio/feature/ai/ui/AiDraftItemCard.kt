package app.folio.feature.ai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import app.folio.core.ledger.ai.AiActionType
import app.folio.core.ledger.ai.AiDraftItem
import app.folio.core.ledger.ai.RefundCandidate
import app.folio.data.repo.AccountModel
import app.folio.ui.components.AmountText
import app.folio.ui.components.CategoryBadge
import app.folio.ui.components.FilterPill
import app.folio.ui.components.FolioCard
import app.folio.ui.components.FolioHaptic
import app.folio.ui.components.HairlineDivider
import app.folio.ui.components.pressScaleClickable
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import java.time.LocalDate

@Composable
internal fun DraftWarningBanner(text: String) {
    val colors = LocalFolioColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(FolioRadii.control))
            .background(colors.warningSoft)
            .padding(horizontal = FolioSpacing.md, vertical = FolioSpacing.sm),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
    ) {
        Icon(FolioIcons.Warning, null, Modifier.size(16.dp).padding(top = 1.dp), colors.warning)
        Text(text, style = MaterialTheme.typography.labelMedium, color = colors.warning)
    }
}

@Composable
internal fun DraftItemCard(
    item: AiDraftItem,
    accountMap: Map<String, AccountModel>,
    today: LocalDate,
    expanded: Boolean,
    refundCandidates: List<RefundCandidate>,
    fundingAccounts: List<AccountModel>,
    expenseCategories: List<AccountModel>,
    incomeCategories: List<AccountModel>,
    onToggleEdit: () -> Unit,
    onUpdate: (AiDraftItem) -> Unit,
    onRemove: () -> Unit,
    subcategoriesByParent: Map<String, List<AccountModel>> = emptyMap(),
) {
    val colors = LocalFolioColors.current
    val catIcon = when (item.action) {
        AiActionType.REFUND -> "arrow_u_up_left"
        AiActionType.REIMBURSEMENT -> "receipt"
        AiActionType.TRANSFER -> "arrows_left_right"
        else -> accountMap[item.categoryId]?.iconKey ?: "dots_three"
    }
    val parentIconKey = accountMap[item.categoryId]?.parentId?.let { accountMap[it]?.iconKey }
    val badgeTintKey = if (item.action == AiActionType.EXPENSE || item.action == AiActionType.INCOME) (parentIconKey ?: catIcon) else catIcon
    val accLabel = when (item.action) {
        AiActionType.TRANSFER -> "${item.accountName ?: "转出"} → ${item.toAccountName ?: "转入"}"
        else -> item.accountName ?: accountMap[item.accountId]?.name ?: "默认账户"
    }
    val (badgeBg, badgeFg, amtColor, displayMoney) = when (item.action) {
        AiActionType.INCOME, AiActionType.REFUND -> DraftVisualQuad(colors.incomeSoft, colors.income, colors.income, item.amount)
        AiActionType.TRANSFER -> DraftVisualQuad(colors.transferSoft, colors.transfer, colors.transfer, item.amount)
        AiActionType.REIMBURSEMENT -> DraftVisualQuad(colors.warningSoft, colors.warning, colors.warning, item.amount)
        AiActionType.EXPENSE -> DraftVisualQuad(colors.accentSoft, colors.onAccentSoft, colors.inkPrimary, -item.amount)
    }

    FolioCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .pressScaleClickable(pressedScale = 0.99f, haptic = FolioHaptic.TICK, onClick = onToggleEdit)
                .padding(FolioSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.md), Alignment.CenterVertically) {
                CategoryBadge(
                    iconKey = catIcon,
                    size = 40.dp,
                    iconSize = 19.dp,
                    tintOverride = if (item.action == AiActionType.REFUND) colors.income else null,
                    tintKey = badgeTintKey,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        item.note.ifBlank { item.categoryName ?: item.action.label },
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            item.action.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = badgeFg,
                            modifier = Modifier
                                .clip(RoundedCornerShape(FolioRadii.tag))
                                .background(badgeBg)
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                        Text(
                            "${item.categoryName ?: item.action.label} · $accLabel · ${formatDraftDate(item.date, today)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                }
                AmountText(
                    money = displayMoney,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                    color = if (item.amount.isPositive) amtColor else colors.danger,
                    showSign = item.action != AiActionType.REIMBURSEMENT,
                    masked = false,
                )
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(FolioRadii.tag))
                        .pressScaleClickable(haptic = FolioHaptic.TICK, onClick = onRemove),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(FolioIcons.Delete, "删除草稿", Modifier.size(16.dp), colors.inkTertiary)
                }
            }

            item.amountExpr?.let { expr ->
                Text(
                    "算式：$expr = ${item.amount.format()}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                    color = colors.accent,
                )
            }

            if (item.action == AiActionType.REFUND && refundCandidates.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("关联原消费（可选）", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        refundCandidates.forEach { cand ->
                            val selected = item.linkedTxId == cand.txId
                            FilterPill(
                                label = "${cand.title.take(8)} ${cand.amount.format()}",
                                selected = selected,
                                onClick = {
                                    onUpdate(
                                        item.copy(
                                            linkedTxId = if (selected) null else cand.txId,
                                            categoryId = if (!selected && cand.categoryId != null) cand.categoryId else item.categoryId,
                                            categoryName = if (!selected && cand.categoryName != null) cand.categoryName else item.categoryName,
                                        ),
                                    )
                                },
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                    }
                }
            }

            item.warning?.let { DraftWarningBanner(it) }
            if (!item.amount.isPositive) {
                Text(
                    "金额无效（需大于 0），请轻点卡片修改金额或删除该草稿",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.danger,
                )
            }

            if (expanded) {
                HairlineDivider()
                DraftItemInlineEditor(
                    item = item,
                    today = today,
                    fundingAccounts = fundingAccounts,
                    expenseCategories = expenseCategories,
                    incomeCategories = incomeCategories,
                    accountMap = accountMap,
                    subcategoriesByParent = subcategoriesByParent,
                    onUpdate = onUpdate,
                )
            } else {
                Text(
                    "轻点此卡片可微调金额、分类、账户与类型",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.inkTertiary,
                )
            }
        }
    }
}

private fun formatDraftDate(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "今天"
    today.minusDays(1) -> "昨天"
    today.minusDays(2) -> "前天"
    else -> "${date.monthValue}月${date.dayOfMonth}日"
}

private data class DraftVisualQuad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

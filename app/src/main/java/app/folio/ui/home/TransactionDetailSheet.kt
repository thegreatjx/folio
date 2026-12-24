package app.folio.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.*
import app.folio.data.repo.AccountModel
import app.folio.data.repo.TagModel
import app.folio.data.repo.TransactionItem
import app.folio.feature.ledger.ui.RefundActionCard
import app.folio.feature.ledger.ui.RefundSummaryBanner
import app.folio.feature.ledger.ui.ReimburseSettleActionCard
import app.folio.feature.ledger.ui.ReimburseSummaryBanner
import app.folio.ui.components.*
import app.folio.ui.editor.EditTransactionSheet
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.LocalFolioColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val RECEIPT_TIME_FMT = DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm")

@Composable
fun TransactionDetailSheet(
    tx: TransactionItem,
    accounts: List<AccountModel>,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onRefund: (Money, String) -> Unit,
    onSettleReimburse: (Money, String, String?) -> Unit,
    refundState: LinkedRefundState? = null,
    reimburseState: LinkedReimburseState? = null,
    onRefundWithNote: ((Money, String, String) -> Unit)? = null,
    onSettleReimbursePartial: ((Money, String) -> Unit)? = null,
    tags: List<TagModel> = emptyList(),
    onUpdateTx: ((DraftTransaction, List<String>, () -> Unit) -> Unit)? = null,
    masked: Boolean = false,
    onCreateTag: (suspend (String, String) -> Result<TagModel>)? = null,
) {
    var actionMode by remember(tx.id) { mutableStateOf<String?>(null) }
    var actionError by remember(tx.id) { mutableStateOf<String?>(null) }
    var confirmDelete by remember(tx.id) { mutableStateOf(false) }
    var showPostings by remember(tx.id) { mutableStateOf(false) }
    var proAccountingMode by remember(tx.id) { mutableStateOf(false) }
    var showEditSheet by remember(tx.id) { mutableStateOf(false) }
    var revealTemporarily by remember(tx.id) { mutableStateOf(false) }
    val effectiveMasked = masked && !revealTemporarily

    if (showEditSheet) {
        EditTransactionSheet(
            tx = tx,
            accounts = accounts,
            tags = tags,
            refundState = refundState,
            onDismiss = { showEditSheet = false },
            onSave = { draft, tagIds -> onUpdateTx?.invoke(draft, tagIds) { showEditSheet = false; onDismiss() } },
            onCreateTag = onCreateTag,
            hideAmounts = effectiveMasked,
        )
        return
    }

    val fundingAccounts = remember(accounts) {
        accounts.filter { (it.type == AccountType.ASSET || it.type == AccountType.LIABILITY) && it.subType != AccountSubType.RECEIVABLE && it.subType != AccountSubType.PAYABLE }
    }
    val assetAccounts = remember(accounts) { accounts.filter { it.type == AccountType.ASSET && it.subType != AccountSubType.RECEIVABLE } }
    val expenseCategories = remember(accounts) { accounts.filter { it.type == AccountType.EXPENSE && it.parentId == null } }
    val timeStr = remember(tx.occurredAt) { Instant.ofEpochMilli(tx.occurredAt).atZone(ZoneId.systemDefault()).format(RECEIPT_TIME_FMT) }
    val canRefund = tx.kind == TransactionKind.EXPENSE && tx.primaryCategoryId != null &&
        (refundState == null || !refundState.isFullyRefunded) && onRefundWithNote != null
    val canSettle = tx.kind == TransactionKind.REIMBURSE_ADVANCE &&
        (tx.reimburseStatus == ReimburseStatus.PENDING || tx.reimburseStatus == ReimburseStatus.PARTIAL) &&
        (reimburseState == null || reimburseState.remainingReceivable.isPositive)
    val canEdit = onUpdateTx != null && (tx.kind == TransactionKind.EXPENSE || tx.kind == TransactionKind.INCOME)

    FolioBottomSheet(onDismiss, scrollable = true) {
        DetailReceiptCard(
            tx = tx, timeStr = timeStr, refundState = refundState, reimburseState = reimburseState,
            masked = effectiveMasked, onToggleReveal = { revealTemporarily = !revealTemporarily },
        )
        if (canSettle && actionMode == null) {
            val remaining = reimburseState?.remainingReceivable ?: tx.displayAmount.absolute
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(FolioRadii.control)).background(LocalFolioColors.current.softButtonBg)
                    .pressScaleClickable(haptic = FolioHaptic.TICK) { actionMode = "settle" }.padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (effectiveMasked) "待报销 •••• · 点此登记报销入账" else "待报销 ${remaining.format()} · 点此登记报销入账",
                    style = MaterialTheme.typography.titleSmall, color = LocalFolioColors.current.softButtonText,
                )
                Icon(FolioIcons.ChevronRight, null, Modifier.size(18.dp), LocalFolioColors.current.softButtonText)
            }
        }
        if (actionMode == "refund") {
            RefundActionCard(
                tx = tx, refundState = refundState, fundingAccounts = fundingAccounts,
                onConfirm = { m, accId, note ->
                    val callback = onRefundWithNote
                    if (callback != null) {
                        actionError = null
                        callback(m, accId, note)
                    } else {
                        actionError = "当前入口不支持带备注退款，请前往明细或资产页操作"
                    }
                },
                onCancel = { actionMode = null; actionError = null },
                masked = effectiveMasked,
            )
        } else if (actionMode == "settle") {
            ReimburseSettleActionCard(
                tx = tx, reimburseState = reimburseState, assetAccounts = assetAccounts, expenseCategories = expenseCategories,
                onSettleFullWithShortfall = { m, accId, catId -> actionError = null; onSettleReimburse(m, accId, catId) },
                onSettlePartial = { m, accId ->
                    val callback = onSettleReimbursePartial
                    if (callback != null) {
                        actionError = null
                        callback(m, accId)
                    } else {
                        actionError = "当前入口不支持保留待报销余额，请改选「结清差额转支出」或前往明细页操作"
                    }
                },
                onCancel = { actionMode = null; actionError = null },
                masked = effectiveMasked,
            )
        }
        actionError?.let { message ->
            Text(message, style = MaterialTheme.typography.bodySmall, color = LocalFolioColors.current.danger)
        }
        DetailBottomActions(tx, canEdit, canRefund, confirmDelete, refundState, effectiveMasked, { confirmDelete = it }, { showEditSheet = true }, { actionMode = "refund" }, onDelete)
        PostingsDisclosureCard(tx, showPostings, proAccountingMode, effectiveMasked, { showPostings = !showPostings }, { proAccountingMode = it })
        Spacer(Modifier.height(FolioSpacing.sm))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailReceiptCard(
    tx: TransactionItem,
    timeStr: String,
    refundState: LinkedRefundState?,
    reimburseState: LinkedReimburseState?,
    masked: Boolean,
    onToggleReveal: () -> Unit,
) {
    val colors = LocalFolioColors.current
    FolioCard(cornerRadius = FolioRadii.hero) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(FolioSpacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
        ) {
            CategoryBadge(tx.iconKey, size = 52.dp, iconSize = 24.dp, tintKey = tx.effectiveCategoryTintKey)
            Text(tx.title, style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
                modifier = Modifier.pressScaleClickable(pressedScale = 0.97f, haptic = FolioHaptic.TICK, onClick = onToggleReveal),
            ) {
                AmountText(
                    money = tx.displayAmount,
                    style = MaterialTheme.typography.displaySmall.copy(fontSize = 32.sp),
                    color = when { tx.isIncomeDisplay -> colors.income; tx.isExpenseDisplay -> colors.inkPrimary; else -> colors.transfer },
                    showSign = tx.isIncomeDisplay, masked = masked,
                    maskDots = 6,
                )
                if (masked) Icon(FolioIcons.Eye, "临时查看金额", Modifier.size(20.dp), colors.inkTertiary)
            }
            refundState?.let { RefundSummaryBanner(it, masked) }
            if (tx.kind == TransactionKind.REIMBURSE_ADVANCE && reimburseState != null) {
                ReimburseSummaryBanner(reimburseState, masked)
            } else if (tx.reimburseStatus != ReimburseStatus.NONE) {
                val settled = tx.reimburseStatus == ReimburseStatus.SETTLED
                Text(
                    tx.reimburseStatus.label, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (settled) colors.income else colors.warning,
                    modifier = Modifier.clip(CircleShape).background(if (settled) colors.incomeSoft else colors.warningSoft).padding(horizontal = FolioSpacing.md, vertical = FolioSpacing.xs),
                )
            }
        }
        HairlineDivider(startIndent = FolioSpacing.xl)
        Column(modifier = Modifier.fillMaxWidth().padding(FolioSpacing.xl), verticalArrangement = Arrangement.spacedBy(FolioSpacing.md)) {
            ReceiptMetaRow("类型", tx.kind.label)
            tx.primaryAccountName?.let { ReceiptMetaRow("账户", it) }
            ReceiptMetaRow("分类", tx.categoryFullPath ?: tx.primaryCategoryName ?: "-")
            ReceiptMetaRow("时间", timeStr)
            if (!tx.note.isNullOrBlank()) ReceiptMetaRow("备注", tx.note)
            if (tx.discount.isPositive) {
                ReceiptMetaRow(
                    "优惠明细",
                    if (masked) "原价 •••• · 已享优惠 ••••" else "原价 ${(tx.displayAmount.absolute + tx.discount).format()} · 已享优惠 ${tx.discount.format()}",
                )
            }
            if (tx.tags.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Top) {
                    Text("标签", style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
                    Spacer(Modifier.width(FolioSpacing.lg))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f, fill = false)) {
                        tx.tags.forEach { tag -> ColoredTagChip(name = tag.name, colorHex = tag.colorHex, compact = true) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailBottomActions(
    tx: TransactionItem, canEdit: Boolean, canRefund: Boolean, confirmDelete: Boolean, refundState: LinkedRefundState?, masked: Boolean,
    onConfirmDeleteChange: (Boolean) -> Unit, onEdit: () -> Unit, onRefund: () -> Unit, onDelete: () -> Unit,
) {
    val colors = LocalFolioColors.current
    if (confirmDelete) {
        val accName = tx.primaryAccountName ?: "对应账户"
        val amt = if (masked) "••••" else tx.displayAmount.absolute.format()
        val body = when (tx.kind) {
            TransactionKind.EXPENSE -> "删除后，实付金额 $amt 将退回「$accName」，本月支出同步减少。删除后可在底部提示中点「撤销」恢复。"
            TransactionKind.INCOME -> "删除后，「$accName」将扣减 $amt，本月收入同步减少。删除后可在底部提示中点「撤销」恢复。"
            else -> "删除后该笔记录将从明细中移除，相关账户余额与统计会自动回退。删除后可在底部提示中点「撤销」恢复。"
        }
        FolioCard {
            Column(modifier = Modifier.fillMaxWidth().padding(FolioSpacing.lg), verticalArrangement = Arrangement.spacedBy(FolioSpacing.md)) {
                Text("确认删除这条记录？", style = MaterialTheme.typography.titleSmall, color = colors.danger)
                Text(body, style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary)
                if (refundState != null && refundState.refundCount > 0) {
                    Text(
                        "注意：该账单已关联 ${refundState.refundCount} 笔退款（共 ${if (masked) "••••" else refundState.refundedAmount.format()}），删除时将一并删除这些退款记录，撤销时可一并恢复。",
                        style = MaterialTheme.typography.bodySmall, color = colors.warning,
                    )
                }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.sm)) {
                    SoftActionButton("取消", { onConfirmDeleteChange(false) }, Modifier.weight(1f), secondary = true, height = 42.dp)
                    SoftActionButton("确认删除", onDelete, Modifier.weight(1f), destructive = true, height = 42.dp)
                }
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.sm)) {
                if (canEdit) SoftActionButton("编辑", onEdit, Modifier.weight(1f), icon = FolioIcons.Edit, height = 48.dp)
                if (canRefund) SoftActionButton("记录退款", onRefund, Modifier.weight(1f), icon = FolioIcons.Refund, height = 48.dp)
            }
            SoftActionButton("删除记录", { onConfirmDeleteChange(true) }, Modifier.fillMaxWidth(), icon = FolioIcons.Delete, destructive = true, height = 44.dp)
        }
    }
}

@Composable
private fun PostingsDisclosureCard(tx: TransactionItem, expanded: Boolean, proMode: Boolean, masked: Boolean, onToggleExpand: () -> Unit, onTogglePro: (Boolean) -> Unit) {
    val colors = LocalFolioColors.current
    FolioCard {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().pressScaleClickable(pressedScale = 0.985f, haptic = FolioHaptic.TICK, onClick = onToggleExpand).padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
                Arrangement.SpaceBetween, Alignment.CenterVertically,
            ) {
                Text("查看资金流向", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                Icon(if (expanded) FolioIcons.ChevronUp else FolioIcons.ChevronDown, null, Modifier.size(16.dp), colors.inkTertiary)
            }
            AnimatedVisibility(visible = expanded) {
                Column(Modifier.fillMaxWidth().padding(start = FolioSpacing.lg, end = FolioSpacing.lg, bottom = FolioSpacing.lg), Arrangement.spacedBy(FolioSpacing.sm)) {
                    HairlineDivider()
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Text(if (proMode) "借 / 贷明细" else "资金流向明细", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                            Text("专业视图", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
                            Switch(proMode, onTogglePro)
                        }
                    }
                    tx.postings.forEach { p ->
                        val sideLabel = if (proMode) (if (p.amount.isPositive) "借" else "贷") else (if (p.amount.isPositive) "流入" else "流出")
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Row(Modifier.weight(1f), Arrangement.spacedBy(FolioSpacing.sm), Alignment.CenterVertically) {
                                Text(
                                    sideLabel, style = MaterialTheme.typography.labelSmall,
                                    color = if (p.amount.isPositive) colors.income else colors.inkSecondary,
                                    modifier = Modifier.clip(RoundedCornerShape(FolioRadii.tag)).background(if (p.amount.isPositive) colors.incomeSoft else colors.surfaceSubtle).padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                                Text(p.accountName, style = MaterialTheme.typography.bodyMedium, color = colors.inkPrimary)
                            }
                            AmountText(p.amount, style = MaterialTheme.typography.titleSmall, color = if (p.amount.isPositive) colors.income else colors.inkPrimary, showSign = true, masked = masked)
                        }
                    }
                    Text(if (proMode) "借贷平衡 ✓" else "资金已核对 ✓", style = MaterialTheme.typography.labelSmall, color = colors.income, modifier = Modifier.align(Alignment.End))
                }
            }
        }
    }
}

@Composable
private fun ReceiptMetaRow(label: String, value: String) {
    val colors = LocalFolioColors.current
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Top) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
        Spacer(Modifier.width(FolioSpacing.lg))
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = colors.inkPrimary, textAlign = TextAlign.End, modifier = Modifier.weight(1f, fill = false))
    }
}

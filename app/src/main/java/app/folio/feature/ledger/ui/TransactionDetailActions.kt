package app.folio.feature.ledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.folio.core.ledger.LinkedReimburseState
import app.folio.core.ledger.LinkedRefundState
import app.folio.core.ledger.Money
import app.folio.data.repo.AccountModel
import app.folio.data.repo.TransactionItem
import app.folio.ui.components.EditorialSegmentedBar
import app.folio.ui.components.FilterPill
import app.folio.ui.components.FolioCard
import app.folio.ui.components.LabeledFieldRow
import app.folio.ui.components.MaskedAmountFieldRow
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import app.folio.ui.theme.LocalPrivacyMode

private enum class RefundInputError { INVALID, EXCEEDS }

private enum class SettleInputError { INVALID, EXCEEDS }

@Composable
fun RefundSummaryBanner(refundState: LinkedRefundState, masked: Boolean = false) {
    val colors = LocalFolioColors.current
    val text = if (masked) {
        if (refundState.isFullyRefunded) "已全额退款 •••• · 净支出 ••••"
        else "原支出 •••• · 已退 •••• · 净支出 ••••"
    } else if (refundState.isFullyRefunded) {
        "已全额退款 ${refundState.refundedAmount.format()} · 净支出 ¥0.00"
    } else {
        "原支出 ${refundState.originalAmount.format()} · 已退 ${refundState.refundedAmount.format()} · 净支出 ${refundState.netAmount.format()}"
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.SemiBold,
            fontFeatureSettings = FolioTabularFeatures,
        ),
        color = if (masked) colors.maskInk else colors.income,
        modifier = Modifier
            .clip(RoundedCornerShape(FolioRadii.tag))
            .background(if (masked) colors.surfaceSubtle else colors.incomeSoft)
            .padding(horizontal = FolioSpacing.md, vertical = 5.dp),
    )
}

@Composable
fun ReimburseSummaryBanner(reimburseState: LinkedReimburseState, masked: Boolean = false) {
    val colors = LocalFolioColors.current
    Text(
        text = if (masked) "垫付 •••• · 已回款 •••• · 待收 ••••" else "垫付 ${reimburseState.advancedAmount.format()} · 已回款 ${reimburseState.settledAmount.format()} · 待收 ${reimburseState.remainingReceivable.format()}",
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.SemiBold,
            fontFeatureSettings = FolioTabularFeatures,
        ),
        color = if (masked) colors.maskInk else if (reimburseState.remainingReceivable.isZero) colors.income else colors.warning,
        modifier = Modifier
            .clip(RoundedCornerShape(FolioRadii.tag))
            .background(if (masked) colors.surfaceSubtle else if (reimburseState.remainingReceivable.isZero) colors.incomeSoft else colors.warningSoft)
            .padding(horizontal = FolioSpacing.md, vertical = 5.dp),
    )
}

@Composable
fun RefundActionCard(
    tx: TransactionItem,
    refundState: LinkedRefundState?,
    fundingAccounts: List<AccountModel>,
    onConfirm: (Money, String, String) -> Unit,
    onCancel: () -> Unit,
    masked: Boolean = LocalPrivacyMode.current,
) {
    val colors = LocalFolioColors.current
    val maxRefundable = refundState?.remainingRefundable ?: tx.displayAmount.absolute
    var amountInput by remember(tx.id, maxRefundable) { mutableStateOf(maxRefundable.formatPlainInput()) }
    var refundNote by remember(tx.id) { mutableStateOf("") }
    var accountId by remember(tx.id, fundingAccounts) {
        mutableStateOf(tx.primaryAccountId ?: fundingAccounts.firstOrNull()?.id ?: "")
    }
    var revealAmount by remember(tx.id) { mutableStateOf(false) }
    val inputMasked = masked && !revealAmount
    var errorKind by remember(tx.id) { mutableStateOf<RefundInputError?>(null) }

    FolioCard {
        Column(Modifier.padding(FolioSpacing.lg), Arrangement.spacedBy(FolioSpacing.md)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("记录退款", style = MaterialTheme.typography.titleSmall, color = colors.inkPrimary)
                Text(
                    if (inputMasked) "可退 ••••" else "可退 ${maxRefundable.format()}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                    color = colors.inkSecondary,
                )
            }
            Text("仅记账：将退款金额加回所选账户并冲减支出，不会自动向商家发起退款。", style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary)
            MaskedAmountFieldRow(
                label = "退款金额",
                value = amountInput,
                onValueChange = { amountInput = it; errorKind = null },
                placeholder = "0.00",
                prefix = "¥",
                masked = inputMasked,
            )
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                FilterPill("全额退", false, { amountInput = maxRefundable.formatPlainInput(); errorKind = null })
                FilterPill("退一半", false, { amountInput = Money(maxRefundable.minor / 2).formatPlainInput(); errorKind = null })
                if (masked) {
                    FilterPill(if (inputMasked) "显示金额" else "隐藏金额", !inputMasked, { revealAmount = !revealAmount })
                }
            }
            LabeledFieldRow("退款备注", refundNote, { refundNote = it }, "选填，如部分退货")
            Text("退款到账户", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(FolioSpacing.sm)) {
                fundingAccounts.forEach { acc ->
                    FilterPill(acc.displayName, acc.id == accountId, { accountId = acc.id })
                }
            }
            errorKind?.let { kind ->
                val message = when (kind) {
                    RefundInputError.INVALID -> "请输入大于 0 的退款金额"
                    RefundInputError.EXCEEDS -> if (inputMasked) "退款金额不能超过可退余额 ••••" else "退款金额不能超过可退余额 ${maxRefundable.format()}"
                }
                Text(message, style = MaterialTheme.typography.labelSmall, color = colors.danger)
            }
            Row(Modifier.fillMaxWidth(), Arrangement.End, Alignment.CenterVertically) {
                FilterPill("取消", false, onCancel)
                Spacer(Modifier.width(FolioSpacing.sm))
                FilterPill("确认退款", true, {
                    val m = Money.parse(amountInput)
                    if (m == null || !m.isPositive) {
                        errorKind = RefundInputError.INVALID
                    } else if (m > maxRefundable) {
                        errorKind = RefundInputError.EXCEEDS
                    } else {
                        onConfirm(m, accountId, refundNote.trim())
                    }
                }, accentColor = colors.accent)
            }
        }
    }
}

@Composable
fun ReimburseSettleActionCard(
    tx: TransactionItem,
    reimburseState: LinkedReimburseState?,
    assetAccounts: List<AccountModel>,
    expenseCategories: List<AccountModel>,
    onSettleFullWithShortfall: (Money, String, String?) -> Unit,
    onSettlePartial: (Money, String) -> Unit,
    onCancel: () -> Unit,
    masked: Boolean = LocalPrivacyMode.current,
) {
    val colors = LocalFolioColors.current
    val remaining = reimburseState?.remainingReceivable ?: tx.displayAmount.absolute
    var amountInput by remember(tx.id, remaining) { mutableStateOf(remaining.formatPlainInput()) }
    var accountId by remember(assetAccounts) { mutableStateOf(assetAccounts.firstOrNull()?.id ?: "") }
    var shortfallCatId by remember(expenseCategories) { mutableStateOf(expenseCategories.firstOrNull()?.id ?: "") }
    var settleModeIdx by remember { mutableIntStateOf(0) } // 0=结清(差额转支出), 1=分次部分回款
    var revealAmount by remember(tx.id) { mutableStateOf(false) }
    val inputMasked = masked && !revealAmount
    var errorKind by remember(tx.id) { mutableStateOf<SettleInputError?>(null) }
    val parsed = Money.parse(amountInput)
    val hasShortfall = parsed != null && parsed.isPositive && parsed < remaining

    FolioCard {
        Column(Modifier.padding(FolioSpacing.lg), Arrangement.spacedBy(FolioSpacing.md)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("报销入账", style = MaterialTheme.typography.titleSmall, color = colors.inkPrimary)
                Text(
                    if (inputMasked) "待收 ••••" else "待收 ${remaining.format()}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                    color = colors.inkSecondary,
                )
            }
            MaskedAmountFieldRow(
                label = "到账金额",
                value = amountInput,
                onValueChange = { amountInput = it; errorKind = null },
                placeholder = "0.00",
                prefix = "¥",
                masked = inputMasked,
            )
            if (masked) {
                Row(Modifier.fillMaxWidth(), Arrangement.End) {
                    FilterPill(if (inputMasked) "显示金额" else "隐藏金额", !inputMasked, { revealAmount = !revealAmount })
                }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(FolioSpacing.sm)) {
                assetAccounts.forEach { acc ->
                    FilterPill(acc.displayName, acc.id == accountId, { accountId = acc.id })
                }
            }
            if (hasShortfall) {
                EditorialSegmentedBar(
                    options = listOf("结清差额转支出", "保留待报销余额"),
                    selectedIndex = settleModeIdx,
                    onSelect = { settleModeIdx = it },
                )
                if (settleModeIdx == 0) {
                    Text(
                        if (inputMasked) "未报销差额 •••• 计入个人支出：" else "未报销差额 ${(remaining - parsed!!).format()} 计入个人支出：",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                        color = colors.warning,
                    )
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(FolioSpacing.sm)) {
                        expenseCategories.take(10).forEach { cat ->
                            FilterPill(cat.name, cat.id == shortfallCatId, { shortfallCatId = cat.id })
                        }
                    }
                }
            }
            errorKind?.let { kind ->
                val message = when (kind) {
                    SettleInputError.INVALID -> "请输入大于 0 的到账金额"
                    SettleInputError.EXCEEDS -> if (inputMasked) "到账金额不能超过待收 ••••" else "到账金额不能超过待收 ${remaining.format()}"
                }
                Text(message, style = MaterialTheme.typography.labelSmall, color = colors.danger)
            }
            Row(Modifier.fillMaxWidth(), Arrangement.End, Alignment.CenterVertically) {
                FilterPill("取消", false, onCancel)
                Spacer(Modifier.width(FolioSpacing.sm))
                FilterPill("确认入账", true, {
                    val m = parsed
                    if (m == null || !m.isPositive) {
                        errorKind = SettleInputError.INVALID
                    } else if (m > remaining) {
                        errorKind = SettleInputError.EXCEEDS
                    } else if (hasShortfall && settleModeIdx == 1) {
                        onSettlePartial(m, accountId)
                    } else {
                        onSettleFullWithShortfall(m, accountId, shortfallCatId)
                    }
                }, accentColor = colors.accent)
            }
        }
    }
}

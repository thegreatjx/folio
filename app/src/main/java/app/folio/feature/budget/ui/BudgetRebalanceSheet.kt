package app.folio.feature.budget.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.folio.core.ledger.BudgetMonthSnapshot
import app.folio.core.ledger.BudgetRebalanceAllocation
import app.folio.core.ledger.BudgetRebalanceCandidate
import app.folio.core.ledger.BudgetRebalanceEngine
import app.folio.core.ledger.Money
import app.folio.ui.components.*
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import app.folio.ui.theme.LocalPrivacyMode

private sealed interface RebalanceInputError {
    data object InvalidAmount : RebalanceInputError
    data class Allocation(val detail: String) : RebalanceInputError
}

@Composable
fun BudgetRebalanceSheet(
    snapshot: BudgetMonthSnapshot,
    targetCategoryId: String,
    onDismiss: () -> Unit,
    onConfirm: (BudgetRebalanceAllocation) -> Unit,
) {
    val colors = LocalFolioColors.current
    val plan = remember(snapshot, targetCategoryId) {
        BudgetRebalanceEngine.buildPlan(snapshot, targetCategoryId)
    }
    LaunchedEffect(plan) {
        if (plan == null) onDismiss()
    }
    if (plan == null) return

    var selectedSourceId by remember(plan) { mutableStateOf(plan.candidates.firstOrNull()?.accountId ?: "") }
    val selectedSource = remember(plan, selectedSourceId) {
        plan.candidates.firstOrNull { it.accountId == selectedSourceId } ?: plan.candidates.firstOrNull()
    }
    var amountText by remember(plan, selectedSourceId) {
        val suggested = selectedSource?.let { src ->
            Money(minOf(plan.deficitAmount.minor, src.availableSurplus.minor))
        }
        mutableStateOf(suggested?.takeIf { it.isPositive }?.formatPlainInput() ?: "")
    }
    var errorState by remember(plan) { mutableStateOf<RebalanceInputError?>(null) }

    val parsedAmount = remember(amountText) { Money.parse(amountText) }
    val previewAllocation = remember(snapshot, selectedSource, parsedAmount) {
        if (selectedSource == null || parsedAmount == null || !parsedAmount.isPositive) null
        else runCatching {
            BudgetRebalanceEngine.computeAllocation(snapshot, selectedSource.accountId, plan.targetAccountId, parsedAmount)
        }.getOrNull()
    }

    val masked = LocalPrivacyMode.current
    var revealAmounts by remember(plan) { mutableStateOf(false) }
    val effectiveMasked = masked && !revealAmounts
    FolioBottomSheet(onDismiss, scrollable = true) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("调整「${plan.targetName}」预算分配", style = MaterialTheme.typography.headlineSmall, color = colors.inkPrimary)
                Text(
                    "从有结余的分类划转额度，本月总预算保持不变",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.inkSecondary,
                )
            }
            Icon(FolioIcons.Scales, null, Modifier.size(22.dp), colors.accent)
        }

        if (!plan.canRebalance) {
            FolioCard {
                Column(Modifier.fillMaxWidth().padding(FolioSpacing.xl), Arrangement.spacedBy(FolioSpacing.xs)) {
                    Text("暂无可调整的结余分类", style = MaterialTheme.typography.titleSmall, color = colors.inkPrimary)
                    Text("其他分类预算均已用满或尚未设置，你可以直接调高本月总预算。", style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
                }
            }
            SoftActionButton("知道了", onDismiss, Modifier.fillMaxWidth())
            Spacer(Modifier.height(FolioSpacing.sm))
            return@FolioBottomSheet
        }

        Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
            Text("选择调出分类", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
            plan.candidates.forEach { candidate ->
                RebalanceCandidateRow(
                    candidate = candidate,
                    selected = candidate.accountId == selectedSource?.accountId,
                    masked = effectiveMasked,
                    onClick = {
                        selectedSourceId = candidate.accountId
                        errorState = null
                    },
                )
            }
        }

        MaskedAmountFieldRow(
            label = "调整金额",
            value = amountText,
            onValueChange = { amountText = it; errorState = null },
            placeholder = "输入调整金额",
            prefix = "¥",
            masked = effectiveMasked,
        )

        selectedSource?.let { src ->
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                val fillGap = Money(minOf(plan.deficitAmount.minor, src.availableSurplus.minor))
                if (fillGap.isPositive) {
                    FilterPill(if (effectiveMasked) "补齐建议 ••••" else "补齐建议 ${fillGap.format()}", false, { amountText = fillGap.formatPlainInput(); errorState = null })
                }
                if (src.availableSurplus.minor > fillGap.minor) {
                    FilterPill(if (effectiveMasked) "全部余量 ••••" else "全部余量 ${src.availableSurplus.format()}", false, { amountText = src.availableSurplus.formatPlainInput(); errorState = null })
                }
                if (masked) {
                    FilterPill(if (revealAmounts) "隐藏金额" else "显示金额", revealAmounts, { revealAmounts = !revealAmounts })
                }
            }
        }

        previewAllocation?.let { alloc ->
            val srcName = selectedSource?.name ?: ""
            FolioCard {
                Column(Modifier.fillMaxWidth().padding(FolioSpacing.lg), Arrangement.spacedBy(6.dp)) {
                    PreviewDeltaLine(srcName, alloc.fromOldBaseLimit, alloc.fromNewBaseLimit, isTarget = false, masked = effectiveMasked)
                    PreviewDeltaLine(plan.targetName, alloc.toOldBaseLimit, alloc.toNewBaseLimit, isTarget = true, masked = effectiveMasked)
                    Text("月度总预算恒定 ✓", style = MaterialTheme.typography.labelSmall, color = colors.income)
                }
            }
        }

        errorState?.let { err ->
            val message = when (err) {
                RebalanceInputError.InvalidAmount -> "请输入有效金额"
                is RebalanceInputError.Allocation -> if (effectiveMasked) "调拨金额超出所选分类可调余量 ••••" else err.detail
            }
            Text(message, style = MaterialTheme.typography.labelSmall, color = colors.danger)
        }

        PrimaryActionButton(
            label = "确认调整",
            onClick = {
                val src = selectedSource ?: return@PrimaryActionButton
                val amt = parsedAmount ?: run { errorState = RebalanceInputError.InvalidAmount; return@PrimaryActionButton }
                runCatching {
                    BudgetRebalanceEngine.computeAllocation(snapshot, src.accountId, plan.targetAccountId, amt)
                }.onSuccess { alloc ->
                    onConfirm(alloc)
                    onDismiss()
                }.onFailure { err ->
                    errorState = RebalanceInputError.Allocation(err.message ?: "无法完成预算调整")
                }
            },
            enabled = previewAllocation != null,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(FolioSpacing.sm))
    }
}

@Composable
private fun RebalanceCandidateRow(
    candidate: BudgetRebalanceCandidate,
    selected: Boolean,
    masked: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalFolioColors.current
    val shape = RoundedCornerShape(FolioRadii.control)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) colors.softButtonBg else colors.surfaceSubtle)
            .then(if (selected) Modifier.border(1.dp, colors.accent, shape) else Modifier)
            .pressScaleClickable(pressedScale = 0.985f, haptic = FolioHaptic.TICK, onClick = onClick)
            .padding(horizontal = FolioSpacing.md, vertical = FolioSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryBadge(candidate.iconKey, selected = selected, size = 34.dp, iconSize = 17.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(candidate.name, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.inkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (masked) "预算 •••• · 已花 ••••" else "预算 ${candidate.currentBaseLimit.format()} · 已花 ${candidate.spent.format()}",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                color = colors.inkSecondary,
            )
        }
        Text(
            if (masked) "可调 ••••" else "可调 ${candidate.availableSurplus.format()}",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = FolioTabularFeatures),
            color = if (masked) colors.maskInk else colors.income,
        )
    }
}

@Composable
private fun PreviewDeltaLine(name: String, oldLimit: Money, newLimit: Money, isTarget: Boolean, masked: Boolean) {
    val colors = LocalFolioColors.current
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(name, style = MaterialTheme.typography.bodyMedium, color = colors.inkPrimary)
        Text(
            if (masked) "•••• → ••••" else "${oldLimit.format()} → ${newLimit.format()}",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = FolioTabularFeatures),
            color = if (isTarget) colors.accent else colors.inkSecondary,
        )
    }
}

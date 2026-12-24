package app.folio.feature.quickentry.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.folio.core.ledger.Money
import app.folio.data.repo.AccountModel
import app.folio.feature.quickentry.data.QuickTemplateModel
import app.folio.ui.components.*
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QuickTemplateStrip(
    templates: List<QuickTemplateModel>,
    accountMap: Map<String, AccountModel>,
    onApplyTemplate: (QuickTemplateModel) -> Unit,
    onAddTemplate: () -> Unit,
    onEditTemplate: (QuickTemplateModel) -> Unit,
) {
    val colors = LocalFolioColors.current
    Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("常用模板 · 点一下直记 / 长按编辑", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
            Text(
                "+ 新增",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.accent,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.accentSoft)
                    .pressScaleClickable(haptic = FolioHaptic.TICK, onClick = onAddTemplate)
                    .padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            templates.forEach { tpl ->
                val iconKey = accountMap[tpl.categoryId]?.iconKey ?: "sparkle"
                QuickTemplatePill(
                    template = tpl,
                    iconKey = iconKey,
                    onClick = { onApplyTemplate(tpl) },
                    onLongClick = { onEditTemplate(tpl) },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QuickTemplatePill(
    template: QuickTemplateModel,
    iconKey: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val colors = LocalFolioColors.current
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
        label = "tpl_scale",
    )
    val shape = RoundedCornerShape(FolioRadii.chip)
    Row(
        modifier = Modifier
            .scale(scale)
            .clip(shape)
            .background(colors.surface)
            .border(Dp.Hairline, colors.hairline, shape)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
                    else HapticFeedbackConstants.KEYBOARD_TAP
                    view.performHapticFeedback(code)
                    onClick()
                },
                onLongClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    onLongClick()
                },
            )
            .padding(horizontal = FolioSpacing.md, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(FolioIcons.forKey(iconKey), null, Modifier.size(14.dp), colors.categoryColor(iconKey))
        Text(template.label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium), color = colors.inkPrimary)
        Text(
            template.amount.format(withGrouping = false),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = FolioTabularFeatures),
            color = colors.accent,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickTemplateEditorSheet(
    editing: QuickTemplateModel?,
    expenseCategories: List<AccountModel>,
    fundingAccounts: List<AccountModel>,
    onDismiss: () -> Unit,
    onSave: (label: String, amount: Money, categoryId: String, accountId: String?, existingId: String?) -> Unit,
    onDelete: ((String) -> Unit)? = null,
    subcategoriesByParent: Map<String, List<AccountModel>> = emptyMap(),
) {
    val colors = LocalFolioColors.current
    var label by remember(editing) { mutableStateOf(editing?.label ?: "") }
    var amountText by remember(editing) { mutableStateOf(editing?.amount?.formatPlainInput() ?: "") }
    var categoryId by remember(editing, expenseCategories, subcategoriesByParent) {
        mutableStateOf(
            editing?.categoryId?.takeIf { existing ->
                expenseCategories.any { it.id == existing } || subcategoriesByParent.values.any { subs -> subs.any { it.id == existing } }
            } ?: expenseCategories.firstOrNull()?.id ?: "",
        )
    }
    var activeParentId by remember(editing, expenseCategories, subcategoriesByParent) {
        mutableStateOf(
            expenseCategories.firstOrNull { it.id == categoryId }?.id
                ?: subcategoriesByParent.entries.firstOrNull { (_, subs) -> subs.any { it.id == categoryId } }?.key
                ?: expenseCategories.firstOrNull()?.id.orEmpty(),
        )
    }
    var accountId by remember(editing) { mutableStateOf(editing?.accountId) }
    val parsedAmount = Money.parse(amountText)
    val canSave = label.trim().isNotEmpty() && parsedAmount != null && parsedAmount.isPositive && categoryId.isNotEmpty()
    var confirmDelete by remember(editing) { mutableStateOf(false) }

    FolioBottomSheet(onDismiss, scrollable = true) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(if (editing == null) "新增常用模板" else "编辑常用模板", style = MaterialTheme.typography.headlineSmall, color = colors.inkPrimary)
            if (editing != null && onDelete != null) {
                Text(
                    "删除",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.danger,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.dangerSoft)
                        .pressScaleClickable(haptic = FolioHaptic.TICK) { confirmDelete = true }
                        .padding(horizontal = FolioSpacing.md, vertical = 5.dp),
                )
            }
        }
        LabeledFieldRow("名称", label, { label = it }, "如：地铁 / 咖啡 / 早餐")
        LabeledFieldRow("金额", amountText, { amountText = it }, "0.00", prefix = "¥", numericOnly = true)
        Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.xs)) {
            Text("支出分类", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                expenseCategories.forEach { cat ->
                    FilterPill(cat.name, activeParentId == cat.id, { activeParentId = cat.id; categoryId = cat.id })
                }
            }
            val activeParent = expenseCategories.firstOrNull { it.id == activeParentId }
            val activeSubs = activeParent?.let { subcategoriesByParent[it.id] }.orEmpty()
            if (activeParent != null && activeSubs.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterPill("全部${activeParent.name}", categoryId == activeParent.id, { categoryId = activeParent.id })
                    activeSubs.forEach { sub ->
                        FilterPill(
                            label = sub.name,
                            selected = categoryId == sub.id,
                            onClick = { categoryId = sub.id },
                            leadingIcon = FolioIcons.forKey(sub.iconKey),
                        )
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.xs)) {
            Text("默认账户（选填）", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                FilterPill("跟随默认", accountId == null, { accountId = null })
                fundingAccounts.forEach { acc ->
                    FilterPill(acc.displayName, acc.id == accountId, { accountId = acc.id })
                }
            }
        }
        PrimaryActionButton(
            label = "保存模板",
            enabled = canSave,
            onClick = { parsedAmount?.let { onSave(label.trim(), it, categoryId, accountId, editing?.id); onDismiss() } },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(FolioSpacing.sm))
    }

    if (confirmDelete && editing != null && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("确认删除模板「${editing.label}」？") },
            text = { Text("删除后该常用模板不再出现在快捷记账栏，已记录的账单不受影响。") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete(editing.id); onDismiss() }) {
                    Text("确认删除", color = colors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("取消") }
            },
            containerColor = colors.surface,
            titleContentColor = colors.inkPrimary,
            textContentColor = colors.inkSecondary,
        )
    }
}

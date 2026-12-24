package app.folio.feature.budget.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import app.folio.core.ledger.Money
import app.folio.data.repo.AccountModel
import app.folio.ui.components.FilterPill
import app.folio.ui.components.FolioBottomSheet
import app.folio.ui.components.FolioCard
import app.folio.ui.components.LabeledSwitchRow
import app.folio.ui.components.PrimaryActionButton
import app.folio.ui.components.SoftActionButton
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import app.folio.ui.theme.LocalPrivacyMode

@Composable
fun BudgetRuleEditorSheet(
    isTotalBudget: Boolean,
    initialCategoryId: String?,
    initialLimit: Money?,
    initialRollover: Boolean,
    expenseCategories: List<AccountModel>,
    existingCategoryBudgetIds: Set<String>,
    onDismiss: () -> Unit,
    onSave: (categoryId: String?, limit: Money, rolloverEnabled: Boolean) -> Unit,
    onDeleteTotal: (() -> Unit)? = null,
    onDeleteCategory: ((String) -> Unit)? = null,
) {
    val colors = LocalFolioColors.current
    val availableCats = remember(expenseCategories, existingCategoryBudgetIds, initialCategoryId) {
        if (initialCategoryId != null) expenseCategories.filter { it.id == initialCategoryId }
        else expenseCategories.filter { it.id !in existingCategoryBudgetIds }.ifEmpty { expenseCategories }
    }
    var selectedCatId by remember(initialCategoryId, availableCats) {
        mutableStateOf(initialCategoryId ?: availableCats.firstOrNull()?.id ?: "")
    }
    var input by remember(initialLimit) {
        mutableStateOf(initialLimit?.formatPlainInput() ?: if (isTotalBudget) "5000" else "1000")
    }
    var rolloverEnabled by remember(initialRollover) { mutableStateOf(initialRollover) }
    val parsed = Money.parse(input)
    val canSave = parsed != null && parsed.isPositive && (isTotalBudget || selectedCatId.isNotBlank())
    val focusManager = LocalFocusManager.current
    var confirmDelete by remember { mutableStateOf(false) }
    val masked = LocalPrivacyMode.current
    var revealAmount by remember(initialLimit) { mutableStateOf(false) }
    val amountMasked = masked && !revealAmount

    FolioBottomSheet(onDismiss, scrollable = true) {
        Text(
            when {
                isTotalBudget -> "月度总预算"
                initialCategoryId != null -> "编辑分类预算"
                else -> "新增分类预算"
            },
            style = MaterialTheme.typography.headlineSmall,
            color = colors.inkPrimary,
        )

        if (!isTotalBudget && initialCategoryId == null && availableCats.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.xs)) {
                Text("选择分类", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
                ) {
                    availableCats.forEach { cat ->
                        FilterPill(cat.name, cat.id == selectedCatId, { selectedCatId = cat.id })
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("预算金额", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
            if (masked) {
                FilterPill(if (amountMasked) "显示金额" else "隐藏金额", !amountMasked, { revealAmount = !revealAmount })
            }
        }
        val fieldShape = RoundedCornerShape(FolioRadii.control)
        Row(
            Modifier
                .fillMaxWidth()
                .clip(fieldShape)
                .background(colors.surface)
                .border(Dp.Hairline, colors.hairline, fieldShape)
                .padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
            Arrangement.spacedBy(FolioSpacing.sm),
            Alignment.CenterVertically,
        ) {
            Text("¥", style = MaterialTheme.typography.headlineMedium, color = colors.inkSecondary)
            BasicTextField(
                value = input,
                onValueChange = { if (it.all { ch -> ch.isDigit() || ch == '.' }) input = it },
                singleLine = true,
                cursorBrush = SolidColor(colors.accent),
                visualTransformation = if (amountMasked) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                modifier = Modifier.weight(1f),
                textStyle = MaterialTheme.typography.headlineMedium.copy(
                    color = colors.inkPrimary,
                    fontFeatureSettings = FolioTabularFeatures,
                ),
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
            val presets = if (isTotalBudget) listOf(500L, 1000L, 3000L, 5000L) else listOf(200L, 500L, 1000L, 2000L)
            presets.forEach { delta ->
                FilterPill("+$delta", false, {
                    input = ((Money.parse(input) ?: Money.ZERO) + Money.ofYuan(delta)).formatPlainInput()
                })
            }
        }

        if (parsed == null || !parsed.isPositive) {
            Text(
                if (isTotalBudget) "预算金额需大于 0；不设月度预算可直接关闭，不会影响记账统计。"
                else "预算金额需大于 0；不需要限制该分类可直接删除预算。",
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkSecondary,
            )
        }

        FolioCard {
            LabeledSwitchRow(
                title = "结余/超支滚入下月",
                subtitle = "上月剩余或超支的额度自动计入本月可用预算",
                checked = rolloverEnabled,
                onCheckedChange = { rolloverEnabled = it },
            )
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md)) {
            if (isTotalBudget && initialLimit != null && onDeleteTotal != null) {
                SoftActionButton(
                    label = "关闭预算",
                    onClick = { confirmDelete = true },
                    modifier = Modifier.weight(1f),
                    destructive = true,
                    height = 44.dp,
                )
            } else if (!isTotalBudget && initialCategoryId != null && onDeleteCategory != null) {
                SoftActionButton(
                    label = "删除预算",
                    onClick = { confirmDelete = true },
                    modifier = Modifier.weight(1f),
                    destructive = true,
                    height = 44.dp,
                )
            }
            PrimaryActionButton(
                label = "保存预算",
                enabled = canSave,
                onClick = {
                    parsed?.let {
                        onSave(if (isTotalBudget) null else selectedCatId, it, rolloverEnabled)
                        onDismiss()
                    }
                },
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(FolioSpacing.sm))
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(if (isTotalBudget) "确认关闭月度预算？" else "确认删除该分类预算？") },
            text = {
                Text(
                    if (isTotalBudget) "关闭后将不再统计月度总预算额度，已记录的账单不受影响，之后可重新开启。"
                    else "删除后该分类将不再设置预算上限，已有流水与统计不受影响。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        if (isTotalBudget) onDeleteTotal?.invoke() else initialCategoryId?.let { onDeleteCategory?.invoke(it) }
                        onDismiss()
                    },
                ) {
                    Text(if (isTotalBudget) "确认关闭" else "确认删除", color = colors.danger)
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

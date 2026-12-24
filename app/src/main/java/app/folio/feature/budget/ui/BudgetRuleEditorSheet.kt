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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors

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

    FolioBottomSheet(onDismiss) {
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

        val fieldShape = RoundedCornerShape(FolioRadii.control)
        Row(
            Modifier
                .fillMaxWidth()
                .clip(fieldShape)
                .background(colors.surface)
                .border(0.5.dp, colors.hairline, fieldShape)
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
                FilterPill(
                    label = "关闭预算",
                    selected = false,
                    onClick = { onDeleteTotal(); onDismiss() },
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            } else if (!isTotalBudget && initialCategoryId != null && onDeleteCategory != null) {
                FilterPill(
                    label = "删除预算",
                    selected = false,
                    onClick = { onDeleteCategory(initialCategoryId); onDismiss() },
                    modifier = Modifier.align(Alignment.CenterVertically),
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
}

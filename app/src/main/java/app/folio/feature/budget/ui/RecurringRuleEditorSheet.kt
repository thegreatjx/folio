package app.folio.feature.budget.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.folio.core.ledger.Money
import app.folio.core.ledger.RecurringRuleSpec
import app.folio.data.repo.AccountModel
import app.folio.feature.budget.data.SaveRecurringRuleInput
import app.folio.ui.components.FilterPill
import app.folio.ui.components.FolioBottomSheet
import app.folio.ui.components.FolioCard
import app.folio.ui.components.HairlineDivider
import app.folio.ui.components.LabeledFieldRow
import app.folio.ui.components.LabeledSwitchRow
import app.folio.ui.components.PrimaryActionButton
import app.folio.ui.components.SoftActionButton
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.LocalFolioColors
import java.time.YearMonth

@Composable
fun RecurringRuleEditorSheet(
    editing: RecurringRuleSpec?,
    expenseCategories: List<AccountModel>,
    fundingAccounts: List<AccountModel>,
    defaultYearMonth: YearMonth,
    onDismiss: () -> Unit,
    onSave: (SaveRecurringRuleInput) -> Unit,
    onDelete: (String) -> Unit,
    subcategoriesByParent: Map<String, List<AccountModel>> = emptyMap(),
) {
    val colors = LocalFolioColors.current
    var name by remember(editing) { mutableStateOf(editing?.name.orEmpty()) }
    var amountText by remember(editing) { mutableStateOf(editing?.amount?.formatPlainInput().orEmpty()) }
    var categoryId by remember(editing, expenseCategories) {
        mutableStateOf(editing?.categoryId ?: expenseCategories.firstOrNull()?.id ?: "")
    }
    var activeParentId by remember(editing, expenseCategories, subcategoriesByParent) {
        val cid = editing?.categoryId
        mutableStateOf(
            expenseCategories.firstOrNull { it.id == cid }?.id
                ?: subcategoriesByParent.entries.firstOrNull { (_, subs) -> subs.any { it.id == cid } }?.key
                ?: expenseCategories.firstOrNull()?.id.orEmpty(),
        )
    }
    var accountId by remember(editing, fundingAccounts) {
        mutableStateOf(editing?.accountId ?: fundingAccounts.firstOrNull()?.id ?: "")
    }
    var dayText by remember(editing) { mutableStateOf((editing?.dayOfMonth ?: 1).toString()) }
    var endMonthText by remember(editing) { mutableStateOf(editing?.endYearMonth?.toString().orEmpty()) }
    var autoPost by remember(editing) { mutableStateOf(editing?.autoPost ?: false) }
    var enabled by remember(editing) { mutableStateOf(editing?.enabled ?: true) }
    var note by remember(editing) { mutableStateOf(editing?.note.orEmpty()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember(editing) { mutableStateOf(false) }

    val parsedAmount = Money.parse(amountText)
    val parsedDay = dayText.toIntOrNull()?.takeIf { it in 1..31 }

    FolioBottomSheet(onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.md),
        ) {
            Text(
                if (editing == null) "新增周期固定支出" else "编辑周期固定支出",
                style = MaterialTheme.typography.headlineSmall,
                color = colors.inkPrimary,
            )

            Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                LabeledFieldRow("名称", name, { name = it; errorMsg = null }, "如：房租 / 话费 / 手机分期")
                LabeledFieldRow("金额", amountText, { amountText = it; errorMsg = null }, "0.00", prefix = "¥", numericOnly = true)
                LabeledFieldRow("扣款日", dayText, { if (it.length <= 2) { dayText = it; errorMsg = null } }, "1-31", integerOnly = true)
                if (parsedDay == null) {
                    Text("扣款日需为 1-31 的整数", style = MaterialTheme.typography.labelSmall, color = colors.danger)
                }
                LabeledFieldRow("截止月(选填)", endMonthText, { endMonthText = it; errorMsg = null }, "如 2027-06（分期用）")
                LabeledFieldRow("备注(选填)", note, { note = it }, "补充说明")
            }

            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(FolioSpacing.sm)) {
                Text("快捷扣款日", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary, modifier = Modifier.align(Alignment.CenterVertically))
                listOf(1, 5, 10, 15, 20, 28).forEach { d ->
                    FilterPill("${d}日", parsedDay == d, { dayText = d.toString(); errorMsg = null })
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.xs)) {
                Text("归属分类", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(FolioSpacing.sm)) {
                    expenseCategories.forEach { cat ->
                        FilterPill(cat.name, activeParentId == cat.id, { activeParentId = cat.id; categoryId = cat.id; errorMsg = null })
                    }
                }
                val activeParent = expenseCategories.firstOrNull { it.id == activeParentId }
                val activeSubs = activeParent?.let { subcategoriesByParent[it.id] }.orEmpty()
                if (activeParent != null && activeSubs.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(FolioSpacing.sm)) {
                        FilterPill("全部${activeParent.name}", categoryId == activeParent.id, { categoryId = activeParent.id; errorMsg = null })
                        activeSubs.forEach { sub ->
                            FilterPill(sub.name, categoryId == sub.id, { categoryId = sub.id; errorMsg = null })
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.xs)) {
                Text("扣款账户", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(FolioSpacing.sm)) {
                    fundingAccounts.forEach { acc ->
                        FilterPill(acc.displayName, acc.id == accountId, { accountId = acc.id })
                    }
                }
            }

            FolioCard {
                LabeledSwitchRow(
                    title = "到日自动入账",
                    subtitle = "开启后在扣款日打开应用自动记账",
                    checked = autoPost,
                    onCheckedChange = { autoPost = it },
                )
                HairlineDivider(startIndent = FolioSpacing.lg)
                LabeledSwitchRow(
                    title = "启用此规则",
                    subtitle = "关闭后不再计入待扣固定支出",
                    checked = enabled,
                    onCheckedChange = { enabled = it },
                )
            }

            errorMsg?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = colors.danger) }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md)) {
                if (editing != null) {
                    SoftActionButton(
                        label = "删除",
                        onClick = { confirmDelete = true },
                        destructive = true,
                        height = 44.dp,
                    )
                }
                PrimaryActionButton(
                    label = "保存规则",
                    enabled = name.isNotBlank() && parsedAmount != null && parsedAmount.isPositive,
                    onClick = {
                        val amt = parsedAmount ?: return@PrimaryActionButton
                        val day = dayText.toIntOrNull()
                        if (day == null || day !in 1..31) {
                            errorMsg = "扣款日必须在 1-31 之间，请修改后再保存"
                            return@PrimaryActionButton
                        }
                        if (categoryId.isBlank()) {
                            errorMsg = "请选择归属分类"
                            return@PrimaryActionButton
                        }
                        if (accountId.isBlank() || fundingAccounts.none { it.id == accountId }) {
                            errorMsg = "请选择有效的扣款账户"
                            return@PrimaryActionButton
                        }
                        val startYm = editing?.startYearMonth ?: defaultYearMonth
                        val parsedEnd = if (endMonthText.isBlank()) null else {
                            runCatching { YearMonth.parse(endMonthText.trim()) }.getOrNull() ?: run {
                                errorMsg = "截止月份格式请填写 YYYY-MM（如 2027-06）"
                                return@PrimaryActionButton
                            }
                        }
                        if (parsedEnd != null && parsedEnd.isBefore(startYm)) {
                            errorMsg = "截止月份不能早于开始月份 $startYm"
                            return@PrimaryActionButton
                        }
                        onSave(
                            SaveRecurringRuleInput(
                                id = editing?.id,
                                name = name.trim(),
                                amount = amt,
                                categoryId = categoryId,
                                accountId = accountId,
                                dayOfMonth = day,
                                enabled = enabled,
                                autoPost = autoPost,
                                startYearMonth = startYm,
                                endYearMonth = parsedEnd,
                                note = note.trim().ifEmpty { null },
                            ),
                        )
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(FolioSpacing.md))
        }
    }

    if (confirmDelete && editing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("确认删除固定支出「${editing.name}」？") },
            text = { Text("删除后该周期扣款规则与后续待扣提醒将被移除且不可恢复，已入账的历史账单不受影响。") },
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

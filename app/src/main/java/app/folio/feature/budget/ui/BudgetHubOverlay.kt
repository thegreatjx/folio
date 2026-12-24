package app.folio.feature.budget.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.BudgetMonthSnapshot
import app.folio.core.ledger.BudgetRebalanceAllocation
import app.folio.core.ledger.BudgetRebalanceEngine
import app.folio.core.ledger.Money
import app.folio.core.ledger.MonthlyRecurringSummary
import app.folio.core.ledger.RecurringEngine
import app.folio.core.ledger.RecurringOccurrence
import app.folio.core.ledger.RecurringRuleSpec
import app.folio.data.repo.AccountModel
import app.folio.feature.budget.data.SaveRecurringRuleInput
import app.folio.ui.components.AmountText
import app.folio.ui.components.EditorialSegmentedBar
import app.folio.ui.components.FolioCard
import app.folio.ui.components.HeaderIconButton
import app.folio.ui.components.HeroSurfaceCard
import app.folio.ui.components.MinimalEmptyState
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import java.time.YearMonth

private data class BudgetEditTarget(
    val isTotal: Boolean,
    val categoryId: String?,
    val limit: Money?,
    val rolloverEnabled: Boolean,
)

@Composable
fun BudgetHubOverlay(
    selectedMonth: YearMonth,
    initialTab: Int,
    snapshot: BudgetMonthSnapshot,
    recurringSummary: MonthlyRecurringSummary,
    accounts: List<AccountModel>,
    masked: Boolean,
    onDismiss: () -> Unit,
    onSaveTotalBudget: (Money, Boolean) -> Unit,
    onDeleteTotalBudget: () -> Unit = {},
    onSaveCategoryBudget: (String, Money, Boolean) -> Unit,
    onDeleteCategoryBudget: (String) -> Unit,
    onRebalanceBudget: (BudgetRebalanceAllocation) -> Unit = {},
    onSaveRecurringRule: (SaveRecurringRuleInput) -> Unit,
    onDeleteRecurringRule: (String) -> Unit,
    onConfirmRecurring: (RecurringOccurrence) -> Unit,
    postedTxAmounts: Map<String, Money> = emptyMap(),
) {
    BackHandler(enabled = true, onBack = onDismiss)
    val colors = LocalFolioColors.current
    var tabIdx by remember(initialTab) { mutableIntStateOf(initialTab) }
    var budgetEditor by remember { mutableStateOf<BudgetEditTarget?>(null) }
    var rebalanceTargetCatId by remember { mutableStateOf<String?>(null) }
    var showRecurringEditor by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<RecurringRuleSpec?>(null) }

    val expenseCategories = remember(accounts) { accounts.filter { it.type == AccountType.EXPENSE && it.parentId == null } }
    val expenseSubcategories = remember(accounts) {
        accounts.filter { it.type == AccountType.EXPENSE && it.parentId != null }
            .sortedBy { it.sortOrder }
            .groupBy { it.parentId.orEmpty() }
    }
    val resolvedRecurringSummary = remember(recurringSummary, postedTxAmounts) {
        RecurringEngine.reconcilePaidAmounts(recurringSummary, postedTxAmounts)
    }
    val fundingAccounts = remember(accounts) {
        accounts.filter {
            (it.type == AccountType.ASSET || it.type == AccountType.LIABILITY) &&
                it.subType != AccountSubType.RECEIVABLE && it.subType != AccountSubType.PAYABLE
        }
    }
    val accountMap = remember(accounts) { accounts.associateBy { it.id } }
    val existingCatIds = remember(snapshot.categoryBudgets) {
        snapshot.categoryBudgets.mapNotNull { it.accountId }.toSet()
    }

    Column(Modifier.fillMaxSize().background(colors.canvas).statusBarsPadding().navigationBarsPadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = FolioSpacing.md),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HeaderIconButton(FolioIcons.Close, onDismiss, "关闭")
            Text(
                "${selectedMonth.year}年${selectedMonth.monthValue}月",
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = FolioTabularFeatures),
                color = colors.inkPrimary,
            )
            HeaderIconButton(
                icon = FolioIcons.Plus,
                contentDescription = if (tabIdx == 0) "新增分类预算" else "新增固定支出",
                onClick = {
                    if (tabIdx == 0) budgetEditor = BudgetEditTarget(false, null, null, false)
                    else { editingRule = null; showRecurringEditor = true }
                },
            )
        }

        Box(Modifier.padding(horizontal = FolioSpacing.screenHorizontal, vertical = FolioSpacing.xs)) {
            EditorialSegmentedBar(listOf("预算节奏", "固定支出"), tabIdx, { tabIdx = it })
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = FolioSpacing.screenHorizontal, vertical = FolioSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.md),
        ) {
            if (tabIdx == 0) {
                item(key = "total_budget_hero", contentType = "budget_hero") {
                    TotalBudgetHeroCard(snapshot, masked) {
                        val tb = snapshot.totalBudget
                        budgetEditor = BudgetEditTarget(true, null, tb?.baseLimit, tb?.rolloverEnabled ?: false)
                    }
                }
                item(key = "cat_header", contentType = "section_header") {
                    Row(Modifier.fillMaxWidth().padding(top = FolioSpacing.xs), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Text("分类预算 (${snapshot.categoryBudgets.size})", style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                    }
                }
                if (snapshot.categoryBudgets.isEmpty()) {
                    item(key = "cat_empty", contentType = "empty_state") {
                        MinimalEmptyState(
                            title = "尚未设置分类预算",
                            subtitle = "为餐饮、购物等分类设置预算，结余或超支可自动滚入下月",
                            icon = FolioIcons.Sliders,
                            actionLabel = "添加分类预算",
                            onAction = { budgetEditor = BudgetEditTarget(false, null, null, false) },
                        )
                    }
                } else {
                    itemsIndexed(
                        items = snapshot.categoryBudgets,
                        key = { idx, line -> "cat_budget_${line.accountId ?: idx}" },
                        contentType = { _, _ -> "category_budget_row" },
                    ) { _, line ->
                        FolioCard {
                            val catId = line.accountId
                            val canRebalance = catId != null &&
                                BudgetRebalanceEngine.hasRebalanceableSurplus(snapshot, catId)
                            CategoryBudgetRow(
                                line = line,
                                timeProgress = snapshot.timeProgress,
                                masked = masked,
                                onRebalance = if (canRebalance) ({ rebalanceTargetCatId = catId }) else null,
                            ) {
                                budgetEditor = BudgetEditTarget(false, catId, line.baseLimit, line.rolloverEnabled)
                            }
                        }
                    }
                }
            } else {
                item(key = "rec_summary", contentType = "recurring_summary") {
                    HeroSurfaceCard {
                        Row(Modifier.fillMaxWidth().padding(FolioSpacing.xl), Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f), Arrangement.spacedBy(FolioSpacing.xs)) {
                                Text("本月待扣 · ${resolvedRecurringSummary.pending.size} 笔", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                                AmountText(
                                    resolvedRecurringSummary.pendingTotal,
                                    style = MaterialTheme.typography.headlineMedium.copy(fontSize = 24.sp),
                                    color = if (resolvedRecurringSummary.pendingTotal.isPositive) colors.warning else colors.inkPrimary,
                                    masked = masked,
                                )
                            }
                            Column(Modifier.weight(1f), Arrangement.spacedBy(FolioSpacing.xs), Alignment.End) {
                                Text("本月已扣 · ${resolvedRecurringSummary.paid.size} 笔", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                                AmountText(
                                    resolvedRecurringSummary.paidTotal,
                                    style = MaterialTheme.typography.headlineMedium.copy(fontSize = 24.sp),
                                    color = colors.income,
                                    masked = masked,
                                )
                            }
                        }
                    }
                }
                if (resolvedRecurringSummary.totalCount == 0) {
                    item(key = "rec_empty", contentType = "empty_state") {
                        MinimalEmptyState(
                            title = "暂无周期固定支出",
                            subtitle = "添加房租、话费、订阅会员或分期，系统将提前预警并扣除可支配余额",
                            icon = FolioIcons.Repeat,
                            actionLabel = "添加固定支出",
                            onAction = { editingRule = null; showRecurringEditor = true },
                        )
                    }
                } else {
                    if (resolvedRecurringSummary.pending.isNotEmpty()) {
                        item(key = "pending_header", contentType = "section_header") {
                            Text(
                                "即将待扣",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.inkSecondary,
                                modifier = Modifier.padding(top = FolioSpacing.xs),
                            )
                        }
                        items(
                            items = resolvedRecurringSummary.pending,
                            key = { occ -> "pending_${occ.rule.id}_${occ.dueDate}" },
                            contentType = { "pending_recurring_row" },
                        ) { occ ->
                            FolioCard {
                                RecurringRow(occ, accountMap, masked, { onConfirmRecurring(occ) }) {
                                    editingRule = occ.rule; showRecurringEditor = true
                                }
                            }
                        }
                    }
                    if (resolvedRecurringSummary.paid.isNotEmpty()) {
                        item(key = "paid_header", contentType = "section_header") {
                            Text(
                                "本月已扣",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.inkSecondary,
                                modifier = Modifier.padding(top = FolioSpacing.xs),
                            )
                        }
                        items(
                            items = resolvedRecurringSummary.paid,
                            key = { occ -> "paid_${occ.rule.id}_${occ.dueDate}" },
                            contentType = { "paid_recurring_row" },
                        ) { occ ->
                            FolioCard {
                                RecurringRow(occ, accountMap, masked, null) {
                                    editingRule = occ.rule; showRecurringEditor = true
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    budgetEditor?.let { target ->
        BudgetRuleEditorSheet(
            isTotalBudget = target.isTotal,
            initialCategoryId = target.categoryId,
            initialLimit = target.limit,
            initialRollover = target.rolloverEnabled,
            expenseCategories = expenseCategories,
            existingCategoryBudgetIds = existingCatIds,
            onDismiss = { budgetEditor = null },
            onSave = { catId, limit, rollover ->
                if (catId == null) onSaveTotalBudget(limit, rollover)
                else onSaveCategoryBudget(catId, limit, rollover)
            },
            onDeleteTotal = onDeleteTotalBudget,
            onDeleteCategory = onDeleteCategoryBudget,
        )
    }

    rebalanceTargetCatId?.let { targetId ->
        BudgetRebalanceSheet(
            snapshot = snapshot,
            targetCategoryId = targetId,
            onDismiss = { rebalanceTargetCatId = null },
            onConfirm = { alloc ->
                onRebalanceBudget(alloc)
                rebalanceTargetCatId = null
            },
        )
    }

    if (showRecurringEditor) {
        RecurringRuleEditorSheet(
            editing = editingRule,
            expenseCategories = expenseCategories,
            fundingAccounts = fundingAccounts,
            defaultYearMonth = selectedMonth,
            onDismiss = { showRecurringEditor = false; editingRule = null },
            onSave = onSaveRecurringRule,
            onDelete = onDeleteRecurringRule,
            subcategoriesByParent = expenseSubcategories,
        )
    }
}

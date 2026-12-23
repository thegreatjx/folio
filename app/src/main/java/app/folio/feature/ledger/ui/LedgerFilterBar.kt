package app.folio.feature.ledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.DateRange
import app.folio.core.ledger.LedgerFilterState
import app.folio.core.ledger.RunningTotals
import app.folio.core.ledger.TxFlowFilter
import app.folio.core.ledger.TxTimeFilter
import app.folio.data.repo.AccountModel
import app.folio.ui.components.FilterPill
import app.folio.ui.components.FolioBottomSheet
import app.folio.ui.components.LabeledFieldRow
import app.folio.ui.components.PrimaryActionButton
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import java.time.LocalDate

@Composable
fun RunningTotalsBar(
    totals: RunningTotals,
    masked: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    val expStr = if (masked) "••••" else totals.expense.format()
    val incStr = if (masked) "••••" else totals.income.format()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(FolioRadii.control))
            .background(colors.accentSoft)
            .padding(horizontal = FolioSpacing.lg, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "共 ${totals.count} 笔 · 支出 $expStr · 收入 $incStr",
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = FolioTabularFeatures,
            ),
            color = colors.onAccentSoft,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun LedgerFilterPanel(
    filter: LedgerFilterState,
    accounts: List<AccountModel>,
    onFilterChange: (LedgerFilterState) -> Unit,
    onReset: () -> Unit,
) {
    var showCatSheet by remember { mutableStateOf(false) }
    var showAccSheet by remember { mutableStateOf(false) }
    var showRangeSheet by remember { mutableStateOf(false) }

    val selectedAccName = remember(filter.accountId, accounts) {
        accounts.firstOrNull { it.id == filter.accountId }?.name
    }
    val catLabel = if (filter.categoryIds.isEmpty()) "分类" else "分类(${filter.categoryIds.size})"
    val accLabel = selectedAccName ?: "账户"

    Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TxFlowFilter.entries.forEach { flow ->
                FilterPill(
                    label = flow.label,
                    selected = filter.flowFilter == flow,
                    onClick = { onFilterChange(filter.copy(flowFilter = flow)) },
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TxTimeFilter.entries.forEach { tf ->
                val label = if (tf == TxTimeFilter.CUSTOM && filter.customRange != null && filter.timeFilter == tf) {
                    val r = filter.customRange!!
                    "${r.start.monthValue}/${r.start.dayOfMonth}-${r.endInclusive.monthValue}/${r.endInclusive.dayOfMonth}"
                } else tf.label
                FilterPill(
                    label = label,
                    selected = filter.timeFilter == tf,
                    onClick = {
                        if (tf == TxTimeFilter.CUSTOM) showRangeSheet = true
                        else onFilterChange(filter.copy(timeFilter = tf))
                    },
                )
            }
            FilterPill(catLabel, filter.categoryIds.isNotEmpty(), { showCatSheet = true })
            FilterPill(accLabel, filter.accountId != null, { showAccSheet = true })
            if (filter.isActive) {
                FilterPill("重置", false, onReset)
            }
        }
    }

    if (showCatSheet) {
        CategoryFilterSheet(
            accounts = accounts,
            selectedIds = filter.categoryIds,
            onDismiss = { showCatSheet = false },
            onApply = { ids -> onFilterChange(filter.copy(categoryIds = ids)); showCatSheet = false },
        )
    }

    if (showAccSheet) {
        AccountFilterSheet(
            accounts = accounts,
            selectedId = filter.accountId,
            onDismiss = { showAccSheet = false },
            onSelect = { id -> onFilterChange(filter.copy(accountId = id)); showAccSheet = false },
        )
    }

    if (showRangeSheet) {
        FilterDateRangeSheet(
            initial = filter.customRange,
            onDismiss = { showRangeSheet = false },
            onApply = { range ->
                onFilterChange(filter.copy(timeFilter = TxTimeFilter.CUSTOM, customRange = range))
                showRangeSheet = false
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryFilterSheet(
    accounts: List<AccountModel>,
    selectedIds: Set<String>,
    onDismiss: () -> Unit,
    onApply: (Set<String>) -> Unit,
) {
    val colors = LocalFolioColors.current
    val categories = remember(accounts) {
        accounts.filter { it.type == AccountType.EXPENSE || it.type == AccountType.INCOME }
    }
    var draft by remember(selectedIds) { mutableStateOf(selectedIds) }

    FolioBottomSheet(onDismiss) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("筛选分类", style = MaterialTheme.typography.headlineSmall, color = colors.inkPrimary)
            FilterPill("清空", false, { draft = emptySet() })
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm), verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
            categories.forEach { cat ->
                val checked = cat.id in draft
                FilterPill(cat.name, checked, {
                    draft = if (checked) draft - cat.id else draft + cat.id
                })
            }
        }
        PrimaryActionButton("应用筛选", { onApply(draft) }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(FolioSpacing.sm))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountFilterSheet(
    accounts: List<AccountModel>,
    selectedId: String?,
    onDismiss: () -> Unit,
    onSelect: (String?) -> Unit,
) {
    val colors = LocalFolioColors.current
    val funding = remember(accounts) {
        accounts.filter {
            (it.type == AccountType.ASSET || it.type == AccountType.LIABILITY) &&
                it.subType != AccountSubType.EQUITY_ADJUST && it.subType != AccountSubType.EQUITY_OPENING
        }
    }
    FolioBottomSheet(onDismiss) {
        Text("筛选账户", style = MaterialTheme.typography.headlineSmall, color = colors.inkPrimary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm), verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
            FilterPill("全部账户", selectedId == null, { onSelect(null) })
            funding.forEach { acc ->
                FilterPill(acc.displayName, acc.id == selectedId, { onSelect(acc.id) })
            }
        }
        Spacer(Modifier.height(FolioSpacing.sm))
    }
}

@Composable
private fun FilterDateRangeSheet(
    initial: DateRange?,
    onDismiss: () -> Unit,
    onApply: (DateRange) -> Unit,
) {
    val colors = LocalFolioColors.current
    val today = remember { LocalDate.now() }
    var startStr by remember(initial) { mutableStateOf((initial?.start ?: today.minusDays(29)).toString()) }
    var endStr by remember(initial) { mutableStateOf((initial?.endInclusive ?: today).toString()) }
    var err by remember { mutableStateOf<String?>(null) }

    FolioBottomSheet(onDismiss) {
        Text("自定义日期范围", style = MaterialTheme.typography.headlineSmall, color = colors.inkPrimary)
        Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
            LabeledFieldRow("开始日期", startStr, { startStr = it; err = null }, "YYYY-MM-DD")
            LabeledFieldRow("结束日期", endStr, { endStr = it; err = null }, "YYYY-MM-DD")
        }
        err?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = colors.danger) }
        PrimaryActionButton("应用日期范围", {
            val s = runCatching { LocalDate.parse(startStr.trim()) }.getOrNull()
            val e = runCatching { LocalDate.parse(endStr.trim()) }.getOrNull()
            if (s == null || e == null) {
                err = "日期格式请填写 YYYY-MM-DD"
                return@PrimaryActionButton
            }
            onApply(if (e.isBefore(s)) DateRange(e, s) else DateRange(s, e))
        }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(FolioSpacing.sm))
    }
}

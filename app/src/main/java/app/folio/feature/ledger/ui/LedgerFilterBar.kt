package app.folio.feature.ledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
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
import app.folio.data.repo.TagModel
import app.folio.ui.components.ColoredTagChip
import app.folio.ui.components.FilterPill
import app.folio.ui.components.FolioBottomSheet
import app.folio.ui.components.LabeledFieldRow
import app.folio.ui.components.PrimaryActionButton
import app.folio.ui.icons.FolioIcons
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
    val netStr = if (masked) "••••" else totals.net.format(showSign = true)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(FolioRadii.control))
            .background(colors.softButtonBg)
            .padding(horizontal = FolioSpacing.lg, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "共 ${totals.count} 笔 · 支出 $expStr",
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = FolioTabularFeatures,
            ),
            color = colors.softButtonText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "净额 $netStr",
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = FolioTabularFeatures,
            ),
            color = if (masked) colors.maskInk else if (totals.net.isNegative) colors.danger else colors.income,
            maxLines = 1,
        )
    }
}

@Composable
fun LedgerFilterPanel(
    filter: LedgerFilterState,
    accounts: List<AccountModel>,
    tags: List<TagModel> = emptyList(),
    onFilterChange: (LedgerFilterState) -> Unit,
    onReset: () -> Unit,
) {
    var showCatSheet by remember { mutableStateOf(false) }
    var showAccSheet by remember { mutableStateOf(false) }
    var showRangeSheet by remember { mutableStateOf(false) }
    var showTagSheet by remember { mutableStateOf(false) }

    val selectedAccName = remember(filter.accountId, accounts) {
        accounts.firstOrNull { it.id == filter.accountId }?.name
    }
    val catLabel = when {
        filter.categoryIds.isEmpty() -> "分类"
        filter.categoryIds.size == 1 -> accounts.firstOrNull { it.id == filter.categoryIds.first() }?.name ?: "分类(1)"
        else -> "分类(${filter.categoryIds.size})"
    }
    val tagLabel = if (filter.tagIds.isEmpty()) "标签" else "标签(${filter.tagIds.size})"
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
            if (tags.isNotEmpty()) {
                FilterPill(tagLabel, filter.tagIds.isNotEmpty(), { showTagSheet = true }, leadingIcon = FolioIcons.Tag)
            }
            FilterPill(accLabel, filter.accountId != null, { showAccSheet = true })
            if (filter.isActive) {
                FilterPill("重置", false, onReset)
            }
        }
    }

    if (showCatSheet) {
        CategoryFilterSheet(accounts, filter.categoryIds, { showCatSheet = false }) { ids ->
            onFilterChange(filter.copy(categoryIds = ids)); showCatSheet = false
        }
    }
    if (showTagSheet) {
        TagFilterSheet(tags, filter.tagIds, { showTagSheet = false }) { ids ->
            onFilterChange(filter.copy(tagIds = ids)); showTagSheet = false
        }
    }
    if (showAccSheet) {
        AccountFilterSheet(accounts, filter.accountId, { showAccSheet = false }) { id ->
            onFilterChange(filter.copy(accountId = id)); showAccSheet = false
        }
    }
    if (showRangeSheet) {
        FilterDateRangeSheet(filter.customRange, { showRangeSheet = false }) { range ->
            onFilterChange(filter.copy(timeFilter = TxTimeFilter.CUSTOM, customRange = range))
            showRangeSheet = false
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagFilterSheet(
    tags: List<TagModel>,
    selectedIds: Set<String>,
    onDismiss: () -> Unit,
    onApply: (Set<String>) -> Unit,
) {
    val colors = LocalFolioColors.current
    var draft by remember(selectedIds) { mutableStateOf(selectedIds) }

    FolioBottomSheet(onDismiss) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("按标签筛选", style = MaterialTheme.typography.headlineSmall, color = colors.inkPrimary)
            FilterPill("清空", false, { draft = emptySet() })
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm), verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
            tags.forEach { tag ->
                val checked = tag.id in draft
                ColoredTagChip(
                    name = tag.name,
                    colorHex = tag.colorHex,
                    selected = checked,
                    onClick = { draft = if (checked) draft - tag.id else draft + tag.id },
                )
            }
        }
        PrimaryActionButton("应用标签筛选", { onApply(draft) }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(FolioSpacing.sm))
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
    val categories = remember(accounts) { accounts.filter { (it.type == AccountType.EXPENSE || it.type == AccountType.INCOME) && it.parentId == null } }
    val subsByParent = remember(accounts) {
        accounts.filter { (it.type == AccountType.EXPENSE || it.type == AccountType.INCOME) && it.parentId != null }
            .sortedBy { it.sortOrder }
            .groupBy { it.parentId.orEmpty() }
    }
    var draft by remember(selectedIds) { mutableStateOf(selectedIds) }

    FolioBottomSheet(onDismiss, scrollable = true) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("筛选分类", style = MaterialTheme.typography.headlineSmall, color = colors.inkPrimary)
            FilterPill("清空", false, { draft = emptySet() })
        }
        Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
            categories.forEach { cat ->
                val checked = cat.id in draft
                val subs = subsByParent[cat.id].orEmpty()
                Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.xs)) {
                    FilterPill(cat.name, checked, { draft = if (checked) draft - cat.id else draft + cat.id })
                    if (subs.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(start = FolioSpacing.md),
                        ) {
                            subs.forEach { sub ->
                                val subChecked = sub.id in draft
                                FilterPill(sub.name, subChecked, { draft = if (subChecked) draft - sub.id else draft + sub.id })
                            }
                        }
                    }
                }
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
            funding.forEach { acc -> FilterPill(acc.displayName, acc.id == selectedId, { onSelect(acc.id) }) }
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
            if (s == null || e == null) { err = "日期格式请填写 YYYY-MM-DD"; return@PrimaryActionButton }
            onApply(if (e.isBefore(s)) DateRange(e, s) else DateRange(s, e))
        }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(FolioSpacing.sm))
    }
}

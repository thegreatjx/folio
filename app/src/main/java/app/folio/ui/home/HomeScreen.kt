package app.folio.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.folio.core.ledger.DraftTransaction
import app.folio.core.ledger.LedgerFilterState
import app.folio.core.ledger.Money
import app.folio.core.ledger.RecurringOccurrence
import app.folio.core.ledger.TransactionKind
import app.folio.data.repo.TransactionItem
import app.folio.feature.budget.ui.HomeBudgetPaceCard
import app.folio.feature.budget.ui.HomePendingRecurringCard
import app.folio.feature.ledger.ui.LedgerFilterPanel
import app.folio.feature.ledger.ui.RunningTotalsBar
import app.folio.ui.FolioUiState
import app.folio.ui.components.*
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.LocalFolioColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate

@Composable
fun HomeScreen(
    state: FolioUiState,
    isActiveTab: Boolean,
    lastInsertedTxIdFlow: StateFlow<String?>,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSearchChange: (String) -> Unit,
    onFilterChange: (LedgerFilterState) -> Unit,
    onResetFilter: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenLedgerManager: () -> Unit,
    onOpenBudgetHub: (Int) -> Unit,
    onConfirmRecurring: (RecurringOccurrence) -> Unit,
    onOpenQuickAdd: () -> Unit,
    onDeleteTx: (String, String?) -> Unit,
    onUpdateTx: (DraftTransaction, List<String>, () -> Unit) -> Unit,
    onRefundTx: (TransactionItem, Money, String, String) -> Unit,
    onSettleReimburse: (TransactionItem, Money, String, String?) -> Unit,
    onSettleReimbursePartial: (TransactionItem, Money, String) -> Unit,
    onClearHighlight: () -> Unit,
) {
    val colors = LocalFolioColors.current
    val listState = rememberLazyListState()
    var showSearch by remember { mutableStateOf(false) }
    var tempHideOverride by remember { mutableStateOf<Boolean?>(null) }
    var inspectingTx by remember { mutableStateOf<TransactionItem?>(null) }
    val masked = tempHideOverride ?: state.prefs.hideAmounts
    val today = remember { LocalDate.now() }
    val filterActive = state.ledgerFilter.isActive
    val lastInsertedTxId by lastInsertedTxIdFlow.collectAsStateWithLifecycle()

    BackHandler(enabled = isActiveTab && (showSearch || filterActive)) {
        showSearch = false
        onResetFilter()
    }

    LaunchedEffect(lastInsertedTxId) {
        if (lastInsertedTxId != null) {
            delay(1300L)
            onClearHighlight()
        }
    }

    val displayedTransactions = remember(filterActive, state.filteredTransactions, state.monthly.transactions) {
        if (filterActive) state.filteredTransactions
        else state.monthly.transactions.filter { it.kind != TransactionKind.ADJUST }
    }
    val groupedByDate = remember(displayedTransactions) {
        displayedTransactions.groupBy { it.localDate }.entries.sortedByDescending { it.key }
    }

    Box(Modifier.fillMaxSize().background(colors.canvas)) {
        CopilotImmersionHeader(listState = listState, backdropHeight = 264.dp)
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(
                start = FolioSpacing.screenHorizontal,
                end = FolioSpacing.screenHorizontal,
                bottom = FolioSpacing.dockBottomClearance,
            ),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.sectionGap),
        ) {
            item(key = "header") {
                ImmersionPeriodHeaderRow(
                    title = "${state.selectedMonth.year}年${state.selectedMonth.monthValue}月",
                    onPrev = onPrevMonth,
                    onNext = onNextMonth,
                ) {
                    ImmersionIconButton(
                        icon = FolioIcons.Ledger,
                        onClick = onOpenLedgerManager,
                        contentDescription = "切换账本",
                        active = state.ledgers.size > 1,
                    )
                    ImmersionIconButton(FolioIcons.Calendar, onOpenCalendar, "账单日历")
                    ImmersionIconButton(
                        icon = FolioIcons.Search,
                        onClick = { showSearch = !showSearch; if (!showSearch) onResetFilter() },
                        contentDescription = "搜索与筛选",
                        active = showSearch || filterActive,
                    )
                }
            }

            if (showSearch || filterActive) {
                item(key = "search_and_filter") {
                    Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                        SearchBarBox(state.ledgerFilter.query, onSearchChange, "搜索备注、分类、标签或银行卡...")
                        LedgerFilterPanel(state.ledgerFilter, state.accounts, state.tags, onFilterChange, onResetFilter)
                    }
                }
            }

            if (filterActive) {
                item(key = "running_totals") { RunningTotalsBar(totals = state.runningTotals, masked = masked) }
            }

            if (!filterActive) item(key = "hero") {
                HomeBalanceHeroCard(state = state, masked = masked, onToggleHide = { tempHideOverride = !masked })
            }

            if (!filterActive && state.budgetSnapshot.totalBudget != null) item(key = "budget_strip") {
                HomeBudgetPaceCard(snapshot = state.budgetSnapshot, masked = masked, onOpenBudgetHub = { onOpenBudgetHub(0) })
            }

            if (!filterActive && state.recurringSummary.pending.isNotEmpty()) {
                item(key = "recurring_pending_card") {
                    HomePendingRecurringCard(
                        summary = state.recurringSummary,
                        masked = masked,
                        onConfirmOne = onConfirmRecurring,
                        onOpenRecurring = { onOpenBudgetHub(1) },
                    )
                }
            }

            if (groupedByDate.isEmpty()) {
                item(key = "empty") {
                    if (filterActive) {
                        MinimalEmptyState("没找到符合条件的账单", "换个关键词或清空筛选条件再看看", FolioIcons.Search, "重置筛选", onResetFilter)
                    } else {
                        MinimalEmptyState("本月还没有账单", "记一笔开销或收入，开始掌控现金流", FolioIcons.Ledger, "记一笔", onOpenQuickAdd)
                    }
                }
            } else {
                groupedByDate.forEach { (date, dayItems) ->
                    item(key = "day_$date") {
                        val (dayExp, dayInc) = if (filterActive) (Money.ZERO to Money.ZERO) else (state.monthly.dailyTotals[date] ?: (Money.ZERO to Money.ZERO))
                        DayLedgerSection(
                            dateLabel = formatDayHeader(date, today),
                            dayIncome = dayInc,
                            dayExpense = dayExp,
                            items = dayItems,
                            masked = masked,
                            highlightTxId = lastInsertedTxId,
                            refundStates = state.refundStates,
                            onInspect = { inspectingTx = it },
                            onDelete = onDeleteTx,
                        )
                    }
                }
            }
        }
    }

    inspectingTx?.let { tx ->
        TransactionDetailSheet(
            tx = tx,
            accounts = state.accounts,
            tags = state.tags,
            refundState = state.refundStates[tx.id],
            reimburseState = state.reimburseStates[tx.id],
            onUpdateTx = onUpdateTx,
            onDismiss = { inspectingTx = null },
            onDelete = { onDeleteTx(tx.id, tx.title); inspectingTx = null },
            onRefund = { amount, accId -> onRefundTx(tx, amount, accId, ""); inspectingTx = null },
            onRefundWithNote = { amount, accId, note -> onRefundTx(tx, amount, accId, note); inspectingTx = null },
            onSettleReimburse = { amt, accId, catId -> onSettleReimburse(tx, amt, accId, catId); inspectingTx = null },
            onSettleReimbursePartial = { amt, accId -> onSettleReimbursePartial(tx, amt, accId); inspectingTx = null },
        )
    }
}

@Composable
private fun HomeBalanceHeroCard(state: FolioUiState, masked: Boolean, onToggleHide: () -> Unit) {
    val colors = LocalFolioColors.current
    HeroSurfaceCard {
        Column(modifier = Modifier.fillMaxWidth().padding(FolioSpacing.xl)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                    Text("本月结余", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                    if (state.monthly.net.isNegative && !masked) TrendDeltaPill("透支", positive = false)
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(colors.softSecondaryBg)
                        .pressScaleClickable(pressedScale = 0.92f, haptic = FolioHaptic.TICK, onClick = onToggleHide),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(if (masked) FolioIcons.EyeOff else FolioIcons.Eye, if (masked) "显示金额" else "隐藏金额", Modifier.size(16.dp), colors.inkSecondary)
                }
            }
            Spacer(Modifier.height(FolioSpacing.xs))
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
                HeroAmountText(
                    money = state.monthly.net,
                    modifier = Modifier.weight(1f),
                    color = if (state.monthly.net.isNegative) colors.danger else colors.inkPrimary,
                    masked = masked,
                )
                if (state.monthly.last7DaysExpense.any { it > 0f }) {
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(FolioSpacing.xs)) {
                        HeroSparkline(state.monthly.last7DaysExpense, Modifier.width(84.dp).height(34.dp), colors.accent)
                        Text("近7日支出", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
                    }
                }
            }
            Spacer(Modifier.height(FolioSpacing.xl))
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.md)) {
                HeroSubMetricTile("本月收入", state.monthly.income, colors.income, colors.income, masked, Modifier.weight(1f))
                HeroSubMetricTile("本月支出", state.monthly.expense, colors.inkPrimary, colors.inkTertiary, masked, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun HeroSubMetricTile(label: String, money: Money, amountColor: Color, dotColor: Color, masked: Boolean, modifier: Modifier = Modifier) {
    val colors = LocalFolioColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(FolioRadii.heroInner))
            .background(colors.surfaceSubtle)
            .padding(horizontal = FolioSpacing.md, vertical = FolioSpacing.md),
        verticalArrangement = Arrangement.spacedBy(FolioSpacing.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
            Text(label, style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
        }
        AmountText(money, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold), color = amountColor, masked = masked)
    }
}

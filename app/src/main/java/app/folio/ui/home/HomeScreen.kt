package app.folio.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.Money
import app.folio.core.ledger.ReimburseStatus
import app.folio.core.ledger.TransactionKind
import app.folio.data.repo.AccountModel
import app.folio.data.repo.TransactionItem
import app.folio.ui.FolioUiState
import app.folio.ui.components.*
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val RECEIPT_TIME_FMT = DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm")
private val LEDGER_DIVIDER_INDENT = 66.dp

@Composable
fun HomeScreen(
    state: FolioUiState,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSearchChange: (String) -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenQuickAdd: () -> Unit,
    onDeleteTx: (String, String?) -> Unit,
    onRefundTx: (TransactionItem, Money, String) -> Unit,
    onSettleReimburse: (TransactionItem, Money, String, String?) -> Unit,
    onClearHighlight: () -> Unit,
) {
    val colors = LocalFolioColors.current
    var showSearch by remember { mutableStateOf(false) }
    var tempHideOverride by remember { mutableStateOf<Boolean?>(null) }
    var inspectingTx by remember { mutableStateOf<TransactionItem?>(null) }
    val masked = tempHideOverride ?: state.prefs.hideAmounts
    val today = remember { LocalDate.now() }

    LaunchedEffect(state.lastInsertedTxId) {
        if (state.lastInsertedTxId != null) {
            delay(1300L)
            onClearHighlight()
        }
    }

    val filteredTransactions = remember(state.monthly.transactions, state.searchQuery) {
        val q = state.searchQuery.trim()
        if (q.isEmpty()) state.monthly.transactions else state.monthly.transactions.filter { tx ->
            tx.title.contains(q, true) || tx.subtitle.contains(q, true) || (tx.note?.contains(q, true) == true)
        }
    }
    val groupedByDate = remember(filteredTransactions) {
        filteredTransactions.groupBy { it.localDate }.entries.sortedByDescending { it.key }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(colors.canvas).navigationBarsPadding(),
        contentPadding = PaddingValues(
            start = FolioSpacing.screenHorizontal,
            end = FolioSpacing.screenHorizontal,
            top = FolioSpacing.sm,
            bottom = FolioSpacing.dockBottomClearance,
        ),
        verticalArrangement = Arrangement.spacedBy(FolioSpacing.sectionGap),
    ) {
        item(key = "header") {
            PeriodSwitcherHeader(
                title = "${state.selectedMonth.year}年${state.selectedMonth.monthValue}月",
                onPrev = onPrevMonth,
                onNext = onNextMonth,
            ) {
                HeaderIconButton(FolioIcons.Calendar, onOpenCalendar, "账单日历")
                HeaderIconButton(
                    icon = FolioIcons.Search,
                    onClick = { showSearch = !showSearch; if (!showSearch) onSearchChange("") },
                    contentDescription = "搜索账单",
                    active = showSearch || state.searchQuery.isNotEmpty(),
                )
            }
        }

        if (showSearch) {
            item(key = "search") {
                SearchBarBox(state.searchQuery, onSearchChange, "搜索分类、银行卡、商户或备注...")
            }
        }

        item(key = "hero") {
            HeroSurfaceCard {
                Column(modifier = Modifier.fillMaxWidth().padding(FolioSpacing.xl)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                            Text("本月结余", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                            if (state.monthly.net.isNegative && !masked) {
                                Text(
                                    "透支",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.danger,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(colors.dangerSoft)
                                        .padding(horizontal = FolioSpacing.sm, vertical = 2.dp),
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(colors.surfaceSubtle)
                                .pressScaleClickable(pressedScale = 0.92f, haptic = FolioHaptic.TICK) { tempHideOverride = !masked },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (masked) FolioIcons.EyeOff else FolioIcons.Eye,
                                if (masked) "显示金额" else "隐藏金额",
                                Modifier.size(16.dp),
                                colors.inkSecondary,
                            )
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
                        HeroSubMetricTile(
                            label = "本月收入",
                            money = state.monthly.income,
                            amountColor = colors.income,
                            dotColor = colors.income,
                            masked = masked,
                            modifier = Modifier.weight(1f),
                        )
                        HeroSubMetricTile(
                            label = "本月支出",
                            money = state.monthly.expense,
                            amountColor = colors.inkPrimary,
                            dotColor = colors.inkTertiary,
                            masked = masked,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        val budget = state.monthlyBudget
        if (budget != null && budget.isPositive) {
            item(key = "budget_strip") {
                val warnThreshold = (state.prefs.budgetWarnPercent / 100f).coerceIn(0.5f, 0.95f)
                val rawRatio = (state.monthly.expense.minor.toDouble() / budget.minor.toDouble()).toFloat()
                val over = state.monthly.expense > budget
                val remaining = budget - state.monthly.expense
                val barColor = when {
                    over -> colors.danger
                    rawRatio >= warnThreshold -> lerp(colors.accent, colors.danger, ((rawRatio - warnThreshold) / (1f - warnThreshold)).coerceIn(0f, 1f))
                    else -> colors.accent
                }
                FolioCard {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.xl, vertical = FolioSpacing.lg),
                        verticalArrangement = Arrangement.spacedBy(FolioSpacing.md),
                    ) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Text(
                                "月度预算 ${if (masked) "••••" else budget.format()}",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.inkSecondary,
                            )
                            Text(
                                if (over) "已超支 ${if (masked) "••••" else remaining.absolute.format()}"
                                else "剩余 ${if (masked) "••••" else remaining.format()}",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = FolioTabularFeatures,
                                ),
                                color = if (over) colors.danger else colors.inkPrimary,
                            )
                        }
                        BudgetProgressPill(progress = rawRatio, fillColor = barColor, height = 8.dp)
                    }
                }
            }
        }

        if (groupedByDate.isEmpty()) {
            item(key = "empty") {
                if (state.searchQuery.isNotEmpty()) {
                    MinimalEmptyState(
                        title = "没找到相关账单",
                        subtitle = "换个关键词或清空筛选再看看",
                        icon = FolioIcons.Search,
                        actionLabel = "清除筛选",
                        onAction = { onSearchChange("") },
                    )
                } else {
                    MinimalEmptyState(
                        title = "本月还没有账单",
                        subtitle = "记一笔开销或收入，开始掌控现金流",
                        icon = FolioIcons.Ledger,
                        actionLabel = "记一笔",
                        onAction = onOpenQuickAdd,
                    )
                }
            }
        } else {
            groupedByDate.forEach { (date, dayItems) ->
                item(key = "day_$date") {
                    val (dayExp, dayInc) = state.monthly.dailyTotals[date] ?: (Money.ZERO to Money.ZERO)
                    Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.xs),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(formatDayHeader(date, today), style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                            Row(horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md)) {
                                if (dayInc.isPositive) {
                                    Text(
                                        "收 ${if (masked) "••••" else dayInc.format()}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                                        color = colors.income,
                                    )
                                }
                                if (dayExp.isPositive) {
                                    Text(
                                        "支 ${if (masked) "••••" else dayExp.format()}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                                        color = colors.inkSecondary,
                                    )
                                }
                            }
                        }
                        FolioCard {
                            dayItems.forEachIndexed { idx, item ->
                                key(item.id) {
                                    SwipeableTransactionRow(
                                        item = item,
                                        masked = masked,
                                        highlighted = item.id == state.lastInsertedTxId,
                                        onClick = { inspectingTx = item },
                                        onDelete = { onDeleteTx(item.id, item.title) },
                                    )
                                }
                                if (idx < dayItems.lastIndex) HairlineDivider(startIndent = LEDGER_DIVIDER_INDENT)
                            }
                        }
                    }
                }
            }
        }
    }

    inspectingTx?.let { tx ->
        TransactionDetailSheet(
            tx = tx,
            accounts = state.accounts,
            onDismiss = { inspectingTx = null },
            onDelete = { onDeleteTx(tx.id, tx.title); inspectingTx = null },
            onRefund = { amount, accId -> onRefundTx(tx, amount, accId); inspectingTx = null },
            onSettleReimburse = { amt, accId, catId -> onSettleReimburse(tx, amt, accId, catId); inspectingTx = null },
        )
    }
}

@Composable
private fun HeroSubMetricTile(
    label: String,
    money: Money,
    amountColor: Color,
    dotColor: Color,
    masked: Boolean,
    modifier: Modifier = Modifier,
) {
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
        AmountText(
            money = money,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
            color = amountColor,
            masked = masked,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableTransactionRow(
    item: TransactionItem,
    masked: Boolean,
    highlighted: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LocalFolioColors.current
    val dismissState = rememberSwipeToDismissBoxState(confirmValueChange = {
        if (it == SwipeToDismissBoxValue.EndToStart) {
            onDelete()
            true
        } else false
    })
    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(Modifier.fillMaxSize().background(colors.danger).padding(horizontal = FolioSpacing.xxl), Alignment.CenterEnd) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(FolioIcons.Delete, "删除", Modifier.size(18.dp), colors.onAccent)
                    Text("删除", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.onAccent)
                }
            }
        },
    ) {
        val rowBg by animateColorAsState(
            if (highlighted) colors.accentSoft.copy(alpha = 0.45f) else colors.surface,
            tween(500),
            label = "row_flash",
        )
        TransactionRow(item, masked, onClick, rowBg)
    }
}

@Composable
fun TransactionRow(
    item: TransactionItem,
    masked: Boolean,
    onClick: () -> Unit,
    backgroundColor: Color = LocalFolioColors.current.surface,
) {
    val colors = LocalFolioColors.current
    val isTransferOrRepay = item.kind == TransactionKind.TRANSFER || item.kind == TransactionKind.REPAYMENT
    val badgeTint = when {
        item.isIncomeDisplay -> colors.income
        isTransferOrRepay -> colors.transfer
        item.kind == TransactionKind.REIMBURSE_ADVANCE && item.reimburseStatus == ReimburseStatus.PENDING -> colors.warning
        else -> null
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .background(backgroundColor)
            .pressScaleClickable(pressedScale = 0.985f, pressedAlpha = 0.86f, onClick = onClick)
            .padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md),
    ) {
        CategoryBadge(item.iconKey, size = 38.dp, iconSize = 19.dp, tintOverride = badgeTint)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.reimburseStatus == ReimburseStatus.PENDING) {
                    Text(
                        "待报销",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.warning,
                        modifier = Modifier
                            .clip(RoundedCornerShape(FolioRadii.tag))
                            .background(colors.warningSoft)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            if (item.subtitle.isNotBlank()) {
                Text(
                    item.subtitle,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                    color = colors.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val amountColor = when {
                item.isIncomeDisplay -> colors.income
                isTransferOrRepay -> colors.transfer
                else -> colors.inkPrimary
            }
            AmountText(
                money = item.displayAmount,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                color = amountColor,
                showSign = item.isIncomeDisplay || item.kind == TransactionKind.ADJUST,
                masked = masked,
            )
            if (item.discount.isPositive) {
                Text(
                    "省 ${if (masked) "••" else item.discount.format()}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                    color = colors.accent,
                )
            }
        }
    }
}

@Composable
fun TransactionDetailSheet(
    tx: TransactionItem,
    accounts: List<AccountModel>,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onRefund: (Money, String) -> Unit,
    onSettleReimburse: (Money, String, String?) -> Unit,
) {
    val colors = LocalFolioColors.current
    var actionMode by remember { mutableStateOf<String?>(null) }
    var showPostings by remember { mutableStateOf(false) }
    var proAccountingMode by remember { mutableStateOf(false) }

    val defaultRefundAmt = remember(tx) { tx.displayAmount.absolute.formatPlainInput() }
    var actionAmountInput by remember(tx) { mutableStateOf(defaultRefundAmt) }
    val fundingAccounts = remember(accounts) {
        accounts.filter {
            (it.type == AccountType.ASSET || it.type == AccountType.LIABILITY) &&
                it.subType != AccountSubType.RECEIVABLE && it.subType != AccountSubType.PAYABLE
        }
    }
    val assetAccounts = remember(accounts) { accounts.filter { it.type == AccountType.ASSET && it.subType != AccountSubType.RECEIVABLE } }
    val expenseCategories = remember(accounts) { accounts.filter { it.type == AccountType.EXPENSE } }
    var chosenAccountId by remember(tx, fundingAccounts) { mutableStateOf(tx.primaryAccountId ?: fundingAccounts.firstOrNull()?.id ?: "") }
    var chosenShortfallCatId by remember(expenseCategories) { mutableStateOf(expenseCategories.firstOrNull()?.id ?: "") }
    val timeStr = remember(tx.occurredAt) { Instant.ofEpochMilli(tx.occurredAt).atZone(ZoneId.systemDefault()).format(RECEIPT_TIME_FMT) }

    FolioBottomSheet(onDismiss) {
        FolioCard(cornerRadius = FolioRadii.hero) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(FolioSpacing.xl),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
            ) {
                CategoryBadge(tx.iconKey, size = 52.dp, iconSize = 24.dp)
                Text(tx.title, style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                AmountText(
                    money = tx.displayAmount,
                    style = MaterialTheme.typography.displaySmall.copy(fontSize = 34.sp),
                    color = when {
                        tx.isIncomeDisplay -> colors.income
                        tx.isExpenseDisplay -> colors.inkPrimary
                        else -> colors.transfer
                    },
                    showSign = tx.isIncomeDisplay,
                    masked = false,
                )
                if (tx.reimburseStatus != ReimburseStatus.NONE) {
                    val settled = tx.reimburseStatus == ReimburseStatus.SETTLED
                    Text(
                        if (settled) "已核销" else "待报销",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (settled) colors.income else colors.warning,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (settled) colors.incomeSoft else colors.warningSoft)
                            .padding(horizontal = FolioSpacing.md, vertical = FolioSpacing.xs),
                    )
                }
            }
            HairlineDivider(startIndent = FolioSpacing.xl)
            Column(
                modifier = Modifier.fillMaxWidth().padding(FolioSpacing.xl),
                verticalArrangement = Arrangement.spacedBy(FolioSpacing.md),
            ) {
                ReceiptMetaRow("类型", tx.kind.label)
                tx.primaryAccountName?.let { ReceiptMetaRow("账户", it) }
                tx.primaryCategoryName?.let { ReceiptMetaRow("分类", it) }
                ReceiptMetaRow("时间", timeStr)
                if (!tx.note.isNullOrBlank()) ReceiptMetaRow("备注", tx.note)
                if (tx.discount.isPositive) ReceiptMetaRow("已享优惠", tx.discount.format())
            }
        }

        if (tx.kind == TransactionKind.REIMBURSE_ADVANCE && tx.reimburseStatus == ReimburseStatus.PENDING) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(FolioRadii.control))
                    .background(colors.accentSoft)
                    .pressScaleClickable(haptic = FolioHaptic.TICK) {
                        actionMode = "settle"
                        actionAmountInput = defaultRefundAmt
                        chosenAccountId = assetAccounts.firstOrNull()?.id ?: chosenAccountId
                    }
                    .padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "待报销 ${tx.displayAmount.absolute.format()} · 点此核销",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onAccentSoft,
                )
                Icon(FolioIcons.ChevronRight, null, Modifier.size(18.dp), colors.onAccentSoft)
            }
        }

        if (actionMode == "refund" || actionMode == "settle") {
            FolioCard {
                Column(Modifier.padding(FolioSpacing.lg), Arrangement.spacedBy(FolioSpacing.md)) {
                    Text(
                        if (actionMode == "refund") "记一笔退款（自动回冲原支出分类）" else "核销报销入账",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.inkPrimary,
                    )
                    LabeledFieldRow(
                        if (actionMode == "refund") "退款金额" else "实际到账",
                        actionAmountInput,
                        { actionAmountInput = it },
                        "0.00",
                        prefix = "¥",
                        numericOnly = true,
                    )
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(FolioSpacing.sm)) {
                        (if (actionMode == "settle") assetAccounts else fundingAccounts).forEach { acc ->
                            FilterPill(acc.displayName, acc.id == chosenAccountId, { chosenAccountId = acc.id })
                        }
                    }
                    if (actionMode == "settle") {
                        val parsed = Money.parse(actionAmountInput)
                        if (parsed != null && parsed < tx.displayAmount.absolute) {
                            Text("未报销差额将转为个人支出：", style = MaterialTheme.typography.labelSmall, color = colors.warning)
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(FolioSpacing.sm)) {
                                expenseCategories.take(8).forEach { cat ->
                                    FilterPill(cat.name, cat.id == chosenShortfallCatId, { chosenShortfallCatId = cat.id })
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), Arrangement.End, Alignment.CenterVertically) {
                        FilterPill("取消", false, { actionMode = null })
                        Spacer(Modifier.width(FolioSpacing.sm))
                        FilterPill("确认提交", true, {
                            val m = Money.parse(actionAmountInput) ?: return@FilterPill
                            if (actionMode == "refund") onRefund(m, chosenAccountId) else onSettleReimburse(m, chosenAccountId, chosenShortfallCatId)
                        }, accentColor = colors.accent)
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.md)) {
            if (tx.kind == TransactionKind.EXPENSE && tx.primaryCategoryId != null) {
                ActionTile("退款", FolioIcons.Refund, { actionMode = "refund"; actionAmountInput = defaultRefundAmt }, Modifier.weight(1f))
            }
            ActionTile("删除记录", FolioIcons.Delete, onDelete, Modifier.weight(1f), isDestructive = true)
        }

        FolioCard {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .pressScaleClickable(pressedScale = 0.985f, haptic = FolioHaptic.TICK) { showPostings = !showPostings }
                        .padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
                    Arrangement.SpaceBetween,
                    Alignment.CenterVertically,
                ) {
                    Text("查看资金流向", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                    Icon(if (showPostings) FolioIcons.ChevronUp else FolioIcons.ChevronDown, null, Modifier.size(16.dp), colors.inkTertiary)
                }
                AnimatedVisibility(visible = showPostings) {
                    Column(
                        Modifier.fillMaxWidth().padding(start = FolioSpacing.lg, end = FolioSpacing.lg, bottom = FolioSpacing.lg),
                        Arrangement.spacedBy(FolioSpacing.sm),
                    ) {
                        HairlineDivider()
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Text(
                                if (proAccountingMode) "借 / 贷分录明细" else "流出 / 流入明细",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.inkTertiary,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                                Text("专业视图", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
                                Switch(proAccountingMode, { proAccountingMode = it })
                            }
                        }
                        tx.postings.forEach { p ->
                            val sideLabel = if (proAccountingMode) (if (p.amount.isPositive) "借" else "贷") else (if (p.amount.isPositive) "流入" else "流出")
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                Row(Modifier.weight(1f), Arrangement.spacedBy(FolioSpacing.sm), Alignment.CenterVertically) {
                                    Text(
                                        sideLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (p.amount.isPositive) colors.income else colors.inkSecondary,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(FolioRadii.tag))
                                            .background(if (p.amount.isPositive) colors.incomeSoft else colors.surfaceSubtle)
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                    Text(p.accountName, style = MaterialTheme.typography.bodyMedium, color = colors.inkPrimary)
                                }
                                AmountText(
                                    p.amount,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (p.amount.isPositive) colors.income else colors.inkPrimary,
                                    showSign = true,
                                    masked = false,
                                )
                            }
                        }
                        Text("借贷平衡 ✓", style = MaterialTheme.typography.labelSmall, color = colors.income, modifier = Modifier.align(Alignment.End))
                    }
                }
            }
        }
        Spacer(Modifier.height(FolioSpacing.sm))
    }
}

@Composable
private fun ReceiptMetaRow(label: String, value: String) {
    val colors = LocalFolioColors.current
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Top) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
        Spacer(Modifier.width(FolioSpacing.lg))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = colors.inkPrimary,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

@Composable
private fun ActionTile(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isDestructive: Boolean = false,
) {
    val colors = LocalFolioColors.current
    val tint = if (isDestructive) colors.danger else colors.inkPrimary
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(FolioRadii.control))
            .background(if (isDestructive) colors.dangerSoft else colors.surface)
            .pressScaleClickable(pressedScale = 0.965f, haptic = FolioHaptic.TICK, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(17.dp), tint)
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = tint)
    }
}

private fun formatDayHeader(date: LocalDate, today: LocalDate): String {
    val md = "${date.monthValue}月${date.dayOfMonth}日"
    return when (date) {
        today -> "今天 · $md"
        today.minusDays(1) -> "昨天 · $md"
        today.minusDays(2) -> "前天 · $md"
        else -> "$md · ${date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.CHINA)}"
    }
}

package app.folio.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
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
        if (state.lastInsertedTxId != null) { delay(1300L); onClearHighlight() }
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
        modifier = Modifier.fillMaxSize().background(colors.canvas),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "header") {
            PeriodSwitcherHeader(
                title = "${state.selectedMonth.year}年${state.selectedMonth.monthValue}月",
                onPrev = onPrevMonth, onNext = onNextMonth,
            ) {
                SmallIconButton(FolioIcons.Calendar, onOpenCalendar, "账单日历")
                SmallIconButton(FolioIcons.Search, { showSearch = !showSearch; if (!showSearch) onSearchChange("") }, "搜索账单", active = showSearch || state.searchQuery.isNotEmpty())
            }
        }

        item(key = "search") {
            AnimatedVisibility(visible = showSearch) {
                SearchBarBox(state.searchQuery, onSearchChange, "搜索分类、银行卡、商户或备注...")
            }
        }

        item(key = "hero") {
            val heroText = if (colors.isDark) Color.White.copy(alpha = 0.94f) else Color.White
            val heroSub = Color.White.copy(alpha = 0.74f)
            HeroGradientCard {
                Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 20.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("本月结余", style = MaterialTheme.typography.labelMedium, color = heroSub)
                            if (state.monthly.net.isNegative && !masked) {
                                Text(
                                    "透支", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color(0xFFD93A50),
                                    modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.92f)).padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Box(
                            Modifier.size(34.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f)).clickable { tempHideOverride = !masked },
                            Alignment.Center,
                        ) {
                            Icon(if (masked) FolioIcons.EyeOff else FolioIcons.Eye, if (masked) "显示金额" else "隐藏金额", Modifier.size(16.dp), heroText)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        HeroAmountText(state.monthly.net, Modifier.weight(1f), heroText, masked)
                        if (state.monthly.last7DaysExpense.any { it > 0f }) {
                            Column(horizontalAlignment = Alignment.End) {
                                HeroSparkline(state.monthly.last7DaysExpense, Modifier.width(86.dp).height(38.dp))
                                Text("近7日支出", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp), color = heroSub)
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Box(Modifier.fillMaxWidth().height(0.5.dp).background(Color.White.copy(alpha = 0.20f)))
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
                        HeroSubMetric("本月收入", state.monthly.income, Color(0xFF7AF2CE), heroText, heroSub, masked, Modifier.weight(1f))
                        HeroSubMetric("本月支出", state.monthly.expense, Color(0xFFFFA3B1), heroText, heroSub, masked, Modifier.weight(1f))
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
                    over -> colors.expense
                    rawRatio >= warnThreshold -> lerp(colors.accent, colors.expense, ((rawRatio - warnThreshold) / (1f - warnThreshold)).coerceIn(0f, 1f))
                    else -> colors.accent
                }
                EditorialCard(cornerRadius = 18.dp) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Text("月度预算 ${if (masked) "••••" else budget.format()}", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                            Text(
                                if (over) "已超支 ${if (masked) "••••" else remaining.absolute.format()}" else "剩余 ${if (masked) "••••" else remaining.format()}",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = FolioTabularFeatures),
                                color = if (over) colors.expense else colors.accent,
                            )
                        }
                        ProgressBarTrack(
                            progress = rawRatio,
                            fillBrush = if (!over && rawRatio < warnThreshold) Brush.horizontalGradient(listOf(colors.heroStart, colors.heroMid))
                            else Brush.horizontalGradient(listOf(barColor, barColor)),
                        )
                    }
                }
            }
        }

        if (groupedByDate.isEmpty()) {
            item(key = "empty") {
                if (state.searchQuery.isNotEmpty()) {
                    CloudEmptyState("没找到相关账单", "清除筛选", { onSearchChange("") })
                } else {
                    CloudEmptyState("今天还没有账单，说一句试试？", "说一句试试", onOpenQuickAdd)
                }
            }
        } else {
            groupedByDate.forEach { (date, dayItems) ->
                item(key = "day_$date") {
                    val (dayExp, dayInc) = state.monthly.dailyTotals[date] ?: (Money.ZERO to Money.ZERO)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Text(formatDayHeader(date, today), style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (dayInc.isPositive) Text("收 ${if (masked) "••••" else dayInc.format()}", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures), color = colors.income)
                                if (dayExp.isPositive) Text("支 ${if (masked) "••••" else dayExp.format()}", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures), color = colors.inkSecondary)
                            }
                        }
                        EditorialCard {
                            dayItems.forEachIndexed { idx, item ->
                                key(item.id) {
                                    SwipeableTransactionRow(
                                        item = item, masked = masked, highlighted = item.id == state.lastInsertedTxId,
                                        onClick = { inspectingTx = item }, onDelete = { onDeleteTx(item.id, item.title) },
                                    )
                                }
                                if (idx < dayItems.lastIndex) HairlineDivider(startIndent = 68.dp)
                            }
                        }
                    }
                }
            }
        }
    }

    inspectingTx?.let { tx ->
        TransactionDetailSheet(
            tx = tx, accounts = state.accounts, onDismiss = { inspectingTx = null },
            onDelete = { onDeleteTx(tx.id, tx.title); inspectingTx = null },
            onRefund = { amount, accId -> onRefundTx(tx, amount, accId); inspectingTx = null },
            onSettleReimburse = { amt, accId, catId -> onSettleReimburse(tx, amt, accId, catId); inspectingTx = null },
        )
    }
}

@Composable
private fun HeroSubMetric(
    label: String, money: Money, dotColor: Color, textColor: Color, subColor: Color, masked: Boolean, modifier: Modifier,
) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
            Text(label, style = MaterialTheme.typography.labelSmall, color = subColor)
        }
        Spacer(Modifier.height(3.dp))
        AmountText(money, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = textColor, masked = masked)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableTransactionRow(
    item: TransactionItem, masked: Boolean, highlighted: Boolean, onClick: () -> Unit, onDelete: () -> Unit,
) {
    val colors = LocalFolioColors.current
    val dismissState = rememberSwipeToDismissBoxState(confirmValueChange = {
        if (it == SwipeToDismissBoxValue.EndToStart) { onDelete(); true } else false
    })
    SwipeToDismissBox(
        state = dismissState, enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(Modifier.fillMaxSize().background(colors.expense).padding(horizontal = 24.dp), Alignment.CenterEnd) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(FolioIcons.Delete, "删除", Modifier.size(18.dp), Color.White)
                    Text("删除", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
                }
            }
        },
    ) {
        val rowBg by animateColorAsState(if (highlighted) colors.accentSoft.copy(alpha = 0.45f) else colors.surface, tween(600), label = "row_flash")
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
        modifier = Modifier.fillMaxWidth().height(64.dp).background(backgroundColor).clickable(onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CategoryBadge(item.iconKey, size = 40.dp, iconSize = 20.dp, tintOverride = badgeTint)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(item.title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = colors.inkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (item.reimburseStatus == ReimburseStatus.PENDING) {
                    Text(
                        "待报销", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium), color = colors.warning,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(colors.warningSoft).padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
            if (item.subtitle.isNotBlank()) {
                Text(item.subtitle, style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp), color = colors.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            val amountColor = when { item.isIncomeDisplay -> colors.income; isTransferOrRepay -> colors.transfer; else -> colors.inkPrimary }
            AmountText(
                item.displayAmount, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium),
                color = amountColor, showSign = item.isIncomeDisplay || item.kind == TransactionKind.ADJUST, masked = masked,
            )
            if (item.discount.isPositive) {
                Text("省 ${if (masked) "••" else item.discount.format()}", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures), color = colors.accent)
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
        accounts.filter { (it.type == AccountType.ASSET || it.type == AccountType.LIABILITY) && it.subType != AccountSubType.RECEIVABLE && it.subType != AccountSubType.PAYABLE }
    }
    val assetAccounts = remember(accounts) { accounts.filter { it.type == AccountType.ASSET && it.subType != AccountSubType.RECEIVABLE } }
    val expenseCategories = remember(accounts) { accounts.filter { it.type == AccountType.EXPENSE } }
    var chosenAccountId by remember(tx, fundingAccounts) { mutableStateOf(tx.primaryAccountId ?: fundingAccounts.firstOrNull()?.id ?: "") }
    var chosenShortfallCatId by remember(expenseCategories) { mutableStateOf(expenseCategories.firstOrNull()?.id ?: "") }
    val timeStr = remember(tx.occurredAt) { Instant.ofEpochMilli(tx.occurredAt).atZone(ZoneId.systemDefault()).format(RECEIPT_TIME_FMT) }
    val catColor = colors.categoryColor(tx.iconKey)

    FolioBottomSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(colors.surface).border(0.5.dp, colors.border, RoundedCornerShape(24.dp))) {
            Column(
                modifier = Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(catColor.copy(alpha = if (colors.isDark) 0.16f else 0.11f), colors.surface)))
                    .padding(top = 22.dp, bottom = 16.dp, start = 20.dp, end = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CategoryBadge(tx.iconKey, size = 56.dp, iconSize = 26.dp)
                Text(tx.title, style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                AmountText(
                    tx.displayAmount, style = MaterialTheme.typography.displaySmall.copy(fontSize = 34.sp),
                    color = when { tx.isIncomeDisplay -> colors.income; tx.isExpenseDisplay -> colors.expense; else -> colors.transfer },
                    showSign = tx.isIncomeDisplay, masked = false,
                )
                if (tx.reimburseStatus != ReimburseStatus.NONE) {
                    val settled = tx.reimburseStatus == ReimburseStatus.SETTLED
                    Text(
                        if (settled) "已核销" else "待报销", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (settled) colors.income else colors.warning,
                        modifier = Modifier.clip(CircleShape).background(if (settled) colors.incomeSoft else colors.warningSoft).padding(horizontal = 10.dp, vertical = 3.dp),
                    )
                }
            }

            val cutoutColor = colors.canvas; val dashColor = colors.border
            Canvas(Modifier.fillMaxWidth().height(18.dp)) {
                val cy = size.height / 2f; val r = 9.dp.toPx()
                drawLine(dashColor, Offset(r + 6.dp.toPx(), cy), Offset(size.width - r - 6.dp.toPx(), cy), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)))
                drawCircle(cutoutColor, r, Offset(0f, cy)); drawCircle(cutoutColor, r, Offset(size.width, cy))
            }

            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp)) {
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
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.accentSoft)
                    .clickable { actionMode = "settle"; actionAmountInput = defaultRefundAmt; chosenAccountId = assetAccounts.firstOrNull()?.id ?: chosenAccountId }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("待报销 ${tx.displayAmount.absolute.format()} · 点此核销", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = colors.onAccentSoft)
                Icon(FolioIcons.ChevronRight, null, Modifier.size(18.dp), colors.onAccentSoft)
            }
        }

        if (actionMode == "refund" || actionMode == "settle") {
            EditorialCard(cornerRadius = 18.dp) {
                Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp)) {
                    Text(if (actionMode == "refund") "记一笔退款（自动回冲原支出分类）" else "核销报销入账", style = MaterialTheme.typography.titleSmall, color = colors.inkPrimary)
                    LabeledFieldRow(if (actionMode == "refund") "退款金额" else "实际到账", actionAmountInput, { actionAmountInput = it }, "0.00", prefix = "¥", numericOnly = true)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                        (if (actionMode == "settle") assetAccounts else fundingAccounts).forEach { acc ->
                            FilterPill(acc.displayName, acc.id == chosenAccountId, { chosenAccountId = acc.id })
                        }
                    }
                    if (actionMode == "settle") {
                        val parsed = Money.parse(actionAmountInput)
                        if (parsed != null && parsed < tx.displayAmount.absolute) {
                            Text("未报销差额将转为个人支出：", style = MaterialTheme.typography.labelSmall, color = colors.warning)
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                                expenseCategories.take(8).forEach { cat -> FilterPill(cat.name, cat.id == chosenShortfallCatId, { chosenShortfallCatId = cat.id }) }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), Arrangement.End, Alignment.CenterVertically) {
                        FilterPill("取消", false, { actionMode = null })
                        Spacer(Modifier.width(8.dp))
                        FilterPill("确认提交", true, {
                            val m = Money.parse(actionAmountInput) ?: return@FilterPill
                            if (actionMode == "refund") onRefund(m, chosenAccountId) else onSettleReimburse(m, chosenAccountId, chosenShortfallCatId)
                        }, accentColor = colors.accent)
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            if (tx.kind == TransactionKind.EXPENSE && tx.primaryCategoryId != null) {
                ActionTile("退款", FolioIcons.Refund, { actionMode = "refund"; actionAmountInput = defaultRefundAmt }, Modifier.weight(1f))
            }
            ActionTile("删除记录", FolioIcons.Delete, onDelete, Modifier.weight(1f), isDestructive = true)
        }

        EditorialCard(cornerRadius = 18.dp) {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().clickable { showPostings = !showPostings }.padding(horizontal = 16.dp, vertical = 14.dp),
                    Arrangement.SpaceBetween, Alignment.CenterVertically,
                ) {
                    Text("查看资金流向", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                    Icon(if (showPostings) FolioIcons.ChevronUp else FolioIcons.ChevronDown, null, Modifier.size(16.dp), colors.inkTertiary)
                }
                AnimatedVisibility(visible = showPostings) {
                    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp), Arrangement.spacedBy(8.dp)) {
                        HairlineDivider()
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Text(if (proAccountingMode) "借 / 贷分录明细" else "流出 / 流入明细", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("专业视图", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
                                Switch(proAccountingMode, { proAccountingMode = it })
                            }
                        }
                        tx.postings.forEach { p ->
                            val sideLabel = if (proAccountingMode) (if (p.amount.isPositive) "借" else "贷") else (if (p.amount.isPositive) "流入" else "流出")
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                                    Text(
                                        sideLabel, style = MaterialTheme.typography.labelSmall,
                                        color = if (p.amount.isPositive) colors.income else colors.inkSecondary,
                                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (p.amount.isPositive) colors.incomeSoft else colors.surfaceSubtle).padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                    Text(p.accountName, style = MaterialTheme.typography.bodyMedium, color = colors.inkPrimary)
                                }
                                AmountText(p.amount, style = MaterialTheme.typography.titleSmall, color = if (p.amount.isPositive) colors.income else colors.inkPrimary, showSign = true, masked = false)
                            }
                        }
                        Text("借贷平衡 ✓", style = MaterialTheme.typography.labelSmall, color = colors.income, modifier = Modifier.align(Alignment.End))
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun ReceiptMetaRow(label: String, value: String) {
    val colors = LocalFolioColors.current
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Top) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
        Spacer(Modifier.width(16.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = colors.inkPrimary, modifier = Modifier.weight(1f, fill = false))
    }
}

@Composable
private fun ActionTile(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, isDestructive: Boolean = false) {
    val colors = LocalFolioColors.current
    val tint = if (isDestructive) colors.expense else colors.inkPrimary
    Row(
        modifier = modifier.height(48.dp).clip(RoundedCornerShape(14.dp))
            .background(if (isDestructive) colors.expenseSoft else colors.surface)
            .border(0.5.dp, if (isDestructive) colors.expense.copy(alpha = 0.25f) else colors.border, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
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

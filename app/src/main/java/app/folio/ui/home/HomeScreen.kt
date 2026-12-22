package app.folio.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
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
import app.folio.ui.components.AmountText
import app.folio.ui.components.CategoryBadge
import app.folio.ui.components.CloudEmptyState
import app.folio.ui.components.EditorialCard
import app.folio.ui.components.FilterPill
import app.folio.ui.components.HairlineDivider
import app.folio.ui.components.HeroAmountText
import app.folio.ui.components.HeroGradientCard
import app.folio.ui.components.HeroSparkline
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

    LaunchedEffect(state.lastInsertedTxId) {
        if (state.lastInsertedTxId != null) {
            delay(1300L)
            onClearHighlight()
        }
    }

    val filteredTransactions = remember(state.monthly.transactions, state.searchQuery) {
        val q = state.searchQuery.trim()
        if (q.isEmpty()) {
            state.monthly.transactions
        } else {
            state.monthly.transactions.filter { tx ->
                tx.title.contains(q, ignoreCase = true) ||
                    tx.subtitle.contains(q, ignoreCase = true) ||
                    (tx.note?.contains(q, ignoreCase = true) == true)
            }
        }
    }

    val groupedByDate = remember(filteredTransactions) {
        filteredTransactions.groupBy { it.localDate }
            .entries
            .sortedByDescending { it.key }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Top header bar: large month selector + search
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SmallIconButton(icon = FolioIcons.ChevronLeft, contentDescription = "上个月", onClick = onPrevMonth)
                    Text(
                        text = "${state.selectedMonth.year}年${state.selectedMonth.monthValue}月",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 22.sp,
                            fontFeatureSettings = FolioTabularFeatures,
                        ),
                        color = colors.inkPrimary,
                    )
                    SmallIconButton(icon = FolioIcons.ChevronRight, contentDescription = "下个月", onClick = onNextMonth)
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SmallIconButton(
                        icon = FolioIcons.Calendar,
                        contentDescription = "账单日历",
                        onClick = onOpenCalendar,
                    )
                    SmallIconButton(
                        icon = FolioIcons.Search,
                        contentDescription = "搜索账单",
                        active = showSearch || state.searchQuery.isNotEmpty(),
                        onClick = {
                            showSearch = !showSearch
                            if (!showSearch) onSearchChange("")
                        },
                    )
                }
            }
        }

        // Expandable search bar
        item(key = "search") {
            AnimatedVisibility(visible = showSearch) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surface)
                        .border(0.5.dp, colors.border, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = FolioIcons.Search,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = colors.inkTertiary,
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        if (state.searchQuery.isEmpty()) {
                            Text(
                                text = "搜索分类、银行卡、商户或备注...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.inkTertiary,
                            )
                        }
                        BasicTextField(
                            value = state.searchQuery,
                            onValueChange = onSearchChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.inkPrimary),
                            cursorBrush = SolidColor(colors.accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (state.searchQuery.isNotEmpty()) {
                        Icon(
                            imageVector = FolioIcons.Close,
                            contentDescription = "清除搜索",
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { onSearchChange("") },
                            tint = colors.inkSecondary,
                        )
                    }
                }
            }
        }

        // Hero sky-blue gradient summary card
        item(key = "hero") {
            val heroText = if (colors.isDark) Color.White.copy(alpha = 0.94f) else Color.White
            val heroSub = Color.White.copy(alpha = 0.74f)
            val isDeficit = state.monthly.net.isNegative

            HeroGradientCard(cornerRadius = 28.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 20.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "本月结余",
                                style = MaterialTheme.typography.labelMedium,
                                color = heroSub,
                            )
                            if (isDeficit && !masked) {
                                Text(
                                    text = "透支",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color(0xFFD93A50),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.92f))
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.16f))
                                .clickable { tempHideOverride = !masked },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (masked) FolioIcons.EyeOff else FolioIcons.Eye,
                                contentDescription = if (masked) "显示金额" else "隐藏金额",
                                modifier = Modifier.size(16.dp),
                                tint = heroText,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        HeroAmountText(
                            money = state.monthly.net,
                            color = heroText,
                            masked = masked,
                            modifier = Modifier.weight(1f),
                        )
                        if (state.monthly.last7DaysExpense.any { it > 0f }) {
                            Column(horizontalAlignment = Alignment.End) {
                                HeroSparkline(
                                    values = state.monthly.last7DaysExpense,
                                    modifier = Modifier
                                        .width(86.dp)
                                        .height(38.dp),
                                )
                                Text(
                                    text = "近7日支出",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                    color = heroSub,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(0.5.dp)
                            .background(Color.White.copy(alpha = 0.20f)),
                    )
                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF7AF2CE)),
                                )
                                Text(
                                    text = "本月收入",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = heroSub,
                                )
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            AmountText(
                                money = state.monthly.income,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = heroText,
                                masked = masked,
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFFFA3B1)),
                                )
                                Text(
                                    text = "本月支出",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = heroSub,
                                )
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            AmountText(
                                money = state.monthly.expense,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = heroText,
                                masked = masked,
                            )
                        }
                    }
                }
            }
        }

        // Optional Budget progress strip below Hero
        val budget = state.monthlyBudget
        if (budget != null && budget.isPositive) {
            item(key = "budget_strip") {
                val rawRatio = (state.monthly.expense.minor.toDouble() / budget.minor.toDouble()).toFloat()
                val clamped = rawRatio.coerceIn(0f, 1f)
                val over = state.monthly.expense > budget
                val remaining = budget - state.monthly.expense
                val barColor = when {
                    over -> colors.expense
                    rawRatio >= 0.80f -> lerp(colors.accent, colors.expense, ((rawRatio - 0.80f) / 0.20f).coerceIn(0f, 1f))
                    else -> colors.accent
                }

                EditorialCard(cornerRadius = 18.dp) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "月度预算 ${if (masked) "••••" else budget.format()}",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.inkSecondary,
                            )
                            Text(
                                text = if (over) {
                                    "已超支 ${if (masked) "••••" else remaining.absolute.format()}"
                                } else {
                                    "剩余 ${if (masked) "••••" else remaining.format()}"
                                },
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = FolioTabularFeatures,
                                ),
                                color = if (over) colors.expense else colors.accent,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(colors.surfaceSubtle),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(clamped)
                                    .height(6.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (!over && rawRatio < 0.80f) {
                                            Brush.horizontalGradient(listOf(colors.heroStart, colors.heroMid))
                                        } else {
                                            Brush.horizontalGradient(listOf(barColor, barColor))
                                        }
                                    ),
                            )
                        }
                    }
                }
            }
        }

        // Transactions or empty state
        if (groupedByDate.isEmpty()) {
            item(key = "empty") {
                if (state.searchQuery.isNotEmpty()) {
                    CloudEmptyState(
                        title = "没找到相关账单",
                        actionLabel = "清除筛选",
                        onAction = { onSearchChange("") },
                    )
                } else {
                    CloudEmptyState(
                        title = "今天还没有账单，说一句试试？",
                        actionLabel = "说一句试试",
                        onAction = onOpenQuickAdd,
                    )
                }
            }
        } else {
            groupedByDate.forEach { (date, dayItems) ->
                item(key = "day_$date") {
                    val dayTotals = state.monthly.dailyTotals[date]
                    val dayExp = dayTotals?.first ?: Money.ZERO
                    val dayInc = dayTotals?.second ?: Money.ZERO
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = formatDayHeader(date),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.inkSecondary,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (dayInc.isPositive) {
                                    Text(
                                        text = "收 ${if (masked) "••••" else dayInc.format()}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFeatureSettings = FolioTabularFeatures,
                                        ),
                                        color = colors.income,
                                    )
                                }
                                if (dayExp.isPositive) {
                                    Text(
                                        text = "支 ${if (masked) "••••" else dayExp.format()}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFeatureSettings = FolioTabularFeatures,
                                        ),
                                        color = colors.inkSecondary,
                                    )
                                }
                            }
                        }

                        EditorialCard(cornerRadius = 20.dp) {
                            dayItems.forEachIndexed { idx, item ->
                                SwipeableTransactionRow(
                                    item = item,
                                    masked = masked,
                                    highlighted = item.id == state.lastInsertedTxId,
                                    onClick = { inspectingTx = item },
                                    onDelete = { onDeleteTx(item.id, item.title) },
                                )
                                if (idx < dayItems.lastIndex) {
                                    HairlineDivider(startIndent = 68.dp)
                                }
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
            onDelete = {
                onDeleteTx(tx.id, tx.title)
                inspectingTx = null
            },
            onRefund = { amount, targetAccId ->
                onRefundTx(tx, amount, targetAccId)
                inspectingTx = null
            },
            onSettleReimburse = { settledAmount, targetAccId, shortfallCatId ->
                onSettleReimburse(tx, settledAmount, targetAccId, shortfallCatId)
                inspectingTx = null
            },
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
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onDelete()
                true
            } else {
                false
            }
        },
    )

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.expense)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = FolioIcons.Delete,
                        contentDescription = "删除",
                        modifier = Modifier.size(18.dp),
                        tint = Color.White,
                    )
                    Text(
                        text = "删除",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                    )
                }
            }
        },
    ) {
        val rowBg by animateColorAsState(
            targetValue = if (highlighted) colors.accentSoft.copy(alpha = 0.45f) else colors.surface,
            animationSpec = tween(durationMillis = 600),
            label = "row_flash",
        )
        TransactionRow(
            item = item,
            masked = masked,
            backgroundColor = rowBg,
            onClick = onClick,
        )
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
    val badgeTint = when {
        item.isIncomeDisplay -> colors.income
        item.kind == TransactionKind.TRANSFER || item.kind == TransactionKind.REPAYMENT -> colors.transfer
        item.kind == TransactionKind.REIMBURSE_ADVANCE && item.reimburseStatus == ReimburseStatus.PENDING -> colors.warning
        else -> null
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .background(backgroundColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CategoryBadge(
            iconKey = item.iconKey,
            size = 40.dp,
            iconSize = 20.dp,
            tintOverride = badgeTint,
        )

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = colors.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.reimburseStatus == ReimburseStatus.PENDING) {
                    Text(
                        text = "待报销",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = colors.warning,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.warningSoft)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
            if (item.subtitle.isNotBlank()) {
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                    color = colors.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Column(horizontalAlignment = Alignment.End) {
            val amountColor = when {
                item.isIncomeDisplay -> colors.income
                item.kind == TransactionKind.TRANSFER || item.kind == TransactionKind.REPAYMENT -> colors.transfer
                else -> colors.inkPrimary
            }
            AmountText(
                money = item.displayAmount,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = amountColor,
                showSign = item.isIncomeDisplay || item.kind == TransactionKind.ADJUST,
                masked = masked,
            )
            if (item.discount.isPositive) {
                Text(
                    text = "省 ${if (masked) "••" else item.discount.format()}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFeatureSettings = FolioTabularFeatures,
                    ),
                    color = colors.accent,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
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
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var actionMode by remember { mutableStateOf<String?>(null) }
    var showPostings by remember { mutableStateOf(false) }
    var proAccountingMode by remember { mutableStateOf(false) }

    val defaultRefundAmt = remember(tx) { tx.displayAmount.absolute.formatPlainInput() }
    var actionAmountInput by remember(tx) { mutableStateOf(defaultRefundAmt) }
    val fundingAccounts = remember(accounts) {
        accounts.filter {
            (it.type == AccountType.ASSET || it.type == AccountType.LIABILITY) &&
                it.subType != AccountSubType.RECEIVABLE &&
                it.subType != AccountSubType.PAYABLE
        }
    }
    val assetAccounts = remember(accounts) {
        accounts.filter { it.type == AccountType.ASSET && it.subType != AccountSubType.RECEIVABLE }
    }
    val expenseCategories = remember(accounts) {
        accounts.filter { it.type == AccountType.EXPENSE }
    }
    var chosenAccountId by remember(tx, fundingAccounts) {
        mutableStateOf(tx.primaryAccountId ?: fundingAccounts.firstOrNull()?.id ?: "")
    }
    var chosenShortfallCatId by remember(expenseCategories) {
        mutableStateOf(expenseCategories.firstOrNull()?.id ?: "")
    }

    val timeStr = remember(tx.occurredAt) {
        Instant.ofEpochMilli(tx.occurredAt)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm"))
    }
    val catColor = colors.categoryColor(tx.iconKey)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.canvas,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Receipt ticket card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.surface)
                    .border(0.5.dp, colors.border, RoundedCornerShape(24.dp)),
            ) {
                // Gradient receipt header
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(catColor.copy(alpha = if (colors.isDark) 0.16f else 0.11f), colors.surface)
                            )
                        )
                        .padding(top = 22.dp, bottom = 16.dp, start = 20.dp, end = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CategoryBadge(
                        iconKey = tx.iconKey,
                        size = 56.dp,
                        iconSize = 26.dp,
                    )
                    Text(
                        text = tx.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.inkPrimary,
                    )
                    AmountText(
                        money = tx.displayAmount,
                        style = MaterialTheme.typography.displaySmall.copy(fontSize = 34.sp),
                        color = when {
                            tx.isIncomeDisplay -> colors.income
                            tx.isExpenseDisplay -> colors.expense
                            else -> colors.transfer
                        },
                        showSign = tx.isIncomeDisplay,
                        masked = false,
                    )
                    if (tx.reimburseStatus != ReimburseStatus.NONE) {
                        val settled = tx.reimburseStatus == ReimburseStatus.SETTLED
                        Text(
                            text = if (settled) "已核销" else "待报销",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (settled) colors.income else colors.warning,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (settled) colors.incomeSoft else colors.warningSoft)
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                    }
                }

                // Paper receipt tear line with side cutouts
                val cutoutColor = colors.canvas
                val dashColor = colors.border
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(18.dp),
                ) {
                    val cy = size.height / 2f
                    val r = 9.dp.toPx()
                    drawLine(
                        color = dashColor,
                        start = Offset(r + 6.dp.toPx(), cy),
                        end = Offset(size.width - r - 6.dp.toPx(), cy),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
                    )
                    drawCircle(color = cutoutColor, radius = r, center = Offset(0f, cy))
                    drawCircle(color = cutoutColor, radius = r, center = Offset(size.width, cy))
                }

                // Receipt detail info rows
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ReceiptMetaRow("类型", tx.kind.label)
                    tx.primaryAccountName?.let { ReceiptMetaRow("账户", it) }
                    tx.primaryCategoryName?.let { ReceiptMetaRow("分类", it) }
                    ReceiptMetaRow("时间", timeStr)
                    if (!tx.note.isNullOrBlank()) {
                        ReceiptMetaRow("备注", tx.note)
                    }
                    if (tx.discount.isPositive) {
                        ReceiptMetaRow("已享优惠", tx.discount.format())
                    }
                }
            }

            // Pending reimbursement quick banner
            if (tx.kind == TransactionKind.REIMBURSE_ADVANCE && tx.reimburseStatus == ReimburseStatus.PENDING) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.accentSoft)
                        .clickable {
                            actionMode = "settle"
                            actionAmountInput = defaultRefundAmt
                            chosenAccountId = assetAccounts.firstOrNull()?.id ?: chosenAccountId
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "待报销 ${tx.displayAmount.absolute.format()} · 点此核销",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onAccentSoft,
                    )
                    Icon(
                        imageVector = FolioIcons.ChevronRight,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = colors.onAccentSoft,
                    )
                }
            }

            // Refund / Settle inline panel
            if (actionMode == "refund" || actionMode == "settle") {
                EditorialCard(cornerRadius = 18.dp) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = if (actionMode == "refund") "记一笔退款（自动回冲原支出分类）" else "核销报销入账",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.inkPrimary,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surfaceSubtle)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (actionMode == "refund") "退款金额" else "实际到账",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.inkSecondary,
                            )
                            BasicTextField(
                                value = actionAmountInput,
                                onValueChange = { if (it.all { ch -> ch.isDigit() || ch == '.' }) actionAmountInput = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.titleMedium.copy(
                                    color = colors.inkPrimary,
                                    fontFeatureSettings = FolioTabularFeatures,
                                ),
                                cursorBrush = SolidColor(colors.accent),
                            )
                        }

                        val candidateAccounts = if (actionMode == "settle") assetAccounts else fundingAccounts
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            candidateAccounts.forEach { acc ->
                                FilterPill(
                                    label = acc.displayName,
                                    selected = acc.id == chosenAccountId,
                                    onClick = { chosenAccountId = acc.id },
                                )
                            }
                        }

                        if (actionMode == "settle") {
                            val parsed = Money.parse(actionAmountInput)
                            if (parsed != null && parsed < tx.displayAmount.absolute) {
                                Text(
                                    text = "未报销差额将转为个人支出：",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.warning,
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    expenseCategories.take(8).forEach { cat ->
                                        FilterPill(
                                            label = cat.name,
                                            selected = cat.id == chosenShortfallCatId,
                                            onClick = { chosenShortfallCatId = cat.id },
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            FilterPill(label = "取消", selected = false, onClick = { actionMode = null })
                            Spacer(modifier = Modifier.width(8.dp))
                            FilterPill(
                                label = "确认提交",
                                selected = true,
                                accentColor = colors.accent,
                                onClick = {
                                    val m = Money.parse(actionAmountInput) ?: return@FilterPill
                                    if (actionMode == "refund") {
                                        onRefund(m, chosenAccountId)
                                    } else {
                                        onSettleReimburse(m, chosenAccountId, chosenShortfallCatId)
                                    }
                                },
                            )
                        }
                    }
                }
            }

            // Action row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (tx.kind == TransactionKind.EXPENSE && tx.primaryCategoryId != null) {
                    ActionTile(
                        label = "退款",
                        icon = FolioIcons.Refund,
                        onClick = {
                            actionMode = "refund"
                            actionAmountInput = defaultRefundAmt
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                ActionTile(
                    label = "删除记录",
                    icon = FolioIcons.Delete,
                    isDestructive = true,
                    onClick = onDelete,
                    modifier = Modifier.weight(1f),
                )
            }

            // Collapsible double-entry postings audit view
            EditorialCard(cornerRadius = 18.dp) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showPostings = !showPostings }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "查看资金流向",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.inkSecondary,
                        )
                        Icon(
                            imageVector = if (showPostings) FolioIcons.ChevronUp else FolioIcons.ChevronDown,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = colors.inkTertiary,
                        )
                    }

                    AnimatedVisibility(visible = showPostings) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HairlineDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (proAccountingMode) "借 / 贷分录明细" else "流出 / 流入明细",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.inkTertiary,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "专业视图",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.inkSecondary,
                                    )
                                    Switch(
                                        checked = proAccountingMode,
                                        onCheckedChange = { proAccountingMode = it },
                                    )
                                }
                            }
                            tx.postings.forEach { p ->
                                val sideLabel = if (proAccountingMode) {
                                    if (p.amount.isPositive) "借" else "贷"
                                } else {
                                    if (p.amount.isPositive) "流入" else "流出"
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text(
                                            text = sideLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (p.amount.isPositive) colors.income else colors.inkSecondary,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(if (p.amount.isPositive) colors.incomeSoft else colors.surfaceSubtle)
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                        Text(
                                            text = p.accountName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.inkPrimary,
                                        )
                                    }
                                    AmountText(
                                        money = p.amount,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (p.amount.isPositive) colors.income else colors.inkPrimary,
                                        showSign = true,
                                        masked = false,
                                    )
                                }
                            }
                            Text(
                                text = "借贷平衡 ✓",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.income,
                                modifier = Modifier.align(Alignment.End),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun ReceiptMetaRow(label: String, value: String) {
    val colors = LocalFolioColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkSecondary,
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = value,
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
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (isDestructive) colors.expenseSoft else colors.surface)
            .border(
                0.5.dp,
                if (isDestructive) colors.expense.copy(alpha = 0.25f) else colors.border,
                RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(17.dp),
            tint = if (isDestructive) colors.expense else colors.inkPrimary,
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (isDestructive) colors.expense else colors.inkPrimary,
        )
    }
}

@Composable
fun SmallIconButton(
    icon: ImageVector,
    onClick: () -> Unit,
    contentDescription: String? = null,
    active: Boolean = false,
) {
    val colors = LocalFolioColors.current
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (active) colors.accentSoft else colors.surface)
            .border(0.5.dp, if (active) colors.accent.copy(alpha = 0.35f) else colors.border, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(18.dp),
            tint = if (active) colors.accent else colors.inkSecondary,
        )
    }
}

private fun formatDayHeader(date: LocalDate): String {
    val today = LocalDate.now()
    val md = "${date.monthValue}月${date.dayOfMonth}日"
    return when (date) {
        today -> "今天 · $md"
        today.minusDays(1) -> "昨天 · $md"
        today.minusDays(2) -> "前天 · $md"
        else -> {
            val dow = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.CHINA)
            "$md · $dow"
        }
    }
}

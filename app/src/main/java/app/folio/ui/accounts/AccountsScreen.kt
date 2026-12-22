package app.folio.ui.accounts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.Money
import app.folio.data.bank.BankCatalog
import app.folio.data.bank.BankLogos
import app.folio.data.bank.BankPreset
import app.folio.data.bank.InstitutionGroup
import app.folio.data.bank.parseHexColor
import app.folio.data.repo.AccountModel
import app.folio.data.repo.TransactionItem
import app.folio.ui.FolioUiState
import app.folio.ui.components.AmountText
import app.folio.ui.components.BankBadge
import app.folio.ui.components.EditorialCard
import app.folio.ui.components.EditorialSegmentedBar
import app.folio.ui.components.FilterPill
import app.folio.ui.components.HairlineDivider
import app.folio.ui.components.HeroAmountText
import app.folio.ui.components.HeroGradientCard
import app.folio.ui.home.SmallIconButton
import app.folio.ui.home.TransactionRow
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import java.time.LocalDate

@Composable
fun AccountsScreen(
    state: FolioUiState,
    onToggleListView: (Boolean) -> Unit,
    onReconcile: (String, Money, String) -> Unit,
    onCreateAccount: (
        name: String,
        subType: AccountSubType,
        initialBalance: Money,
        cardLast4: String?,
        creditLimit: Money?,
        billingDay: Int?,
        repaymentDay: Int?,
        includeInNetWorth: Boolean,
        iconKey: String,
        bankCode: String?,
        bankName: String?,
        brandColorHex: String?,
        accountNote: String?,
        setAsDefault: Boolean,
    ) -> Unit,
    onQuickTransfer: (AccountModel) -> Unit,
    onQuickRepay: (AccountModel) -> Unit,
) {
    val colors = LocalFolioColors.current
    val masked = state.prefs.hideAmounts
    val listView = state.prefs.assetsListView

    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var cardFilter by remember { mutableIntStateOf(0) } // 0=全部, 1=储蓄卡, 2=信用卡
    var reconcilingAccount by remember { mutableStateOf<AccountModel?>(null) }
    var detailAccount by remember { mutableStateOf<AccountModel?>(null) }
    var showAddFlow by remember { mutableStateOf(false) }

    val q = searchQuery.trim()
    fun matches(acc: AccountModel): Boolean = q.isEmpty() ||
        acc.name.contains(q, ignoreCase = true) ||
        (acc.bankName?.contains(q, ignoreCase = true) == true) ||
        (acc.cardLast4?.contains(q) == true)

    val allBankCards = remember(state.accounts, q) {
        state.accounts.filter {
            (it.subType == AccountSubType.DEBIT_CARD || it.subType == AccountSubType.CREDIT_CARD) && matches(it)
        }
    }
    val visibleBankCards = remember(allBankCards, cardFilter) {
        when (cardFilter) {
            1 -> allBankCards.filter { it.subType == AccountSubType.DEBIT_CARD }
            2 -> allBankCards.filter { it.subType == AccountSubType.CREDIT_CARD }
            else -> allBankCards
        }
    }
    val walletAccounts = remember(state.accounts, q) {
        state.accounts.filter {
            it.subType in setOf(
                AccountSubType.WECHAT_WALLET,
                AccountSubType.ALIPAY_BALANCE,
                AccountSubType.ALIPAY_YUEBAO,
                AccountSubType.WECHAT_LINGQIANTONG,
                AccountSubType.ALIPAY_HUABEI,
                AccountSubType.JD_BAITIAO,
                AccountSubType.CASH,
                AccountSubType.PREPAID,
                AccountSubType.INVESTMENT,
            ) && matches(it)
        }
    }
    val receivables = remember(state.accounts) {
        state.accounts.filter { it.subType == AccountSubType.RECEIVABLE }
    }
    val payables = remember(state.accounts) {
        state.accounts.filter { it.subType == AccountSubType.PAYABLE }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.canvas),
            contentPadding = PaddingValues(top = 10.dp, bottom = 108.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Header
            item(key = "header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "资产",
                        style = MaterialTheme.typography.headlineMedium,
                        color = colors.inkPrimary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        SmallIconButton(
                            icon = FolioIcons.Search,
                            contentDescription = "搜索账户",
                            active = showSearch || searchQuery.isNotEmpty(),
                            onClick = {
                                showSearch = !showSearch
                                if (!showSearch) searchQuery = ""
                            },
                        )
                        SmallIconButton(
                            icon = if (listView) FolioIcons.Grid else FolioIcons.Ledger,
                            contentDescription = if (listView) "切换卡片视图" else "切换列表视图",
                            onClick = { onToggleListView(!listView) },
                        )
                        FilterPill(
                            label = "添加",
                            selected = true,
                            leadingIcon = FolioIcons.Plus,
                            onClick = { showAddFlow = true },
                        )
                    }
                }
            }

            // Search bar
            item(key = "search") {
                AnimatedVisibility(visible = showSearch) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surface)
                            .border(0.5.dp, colors.border, RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 11.dp),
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
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "按银行名、卡别名或尾号搜索...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.inkTertiary,
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.inkPrimary),
                                cursorBrush = SolidColor(colors.accent),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // Net Worth Hero Card
            item(key = "networth") {
                val heroText = if (colors.isDark) Color.White.copy(alpha = 0.94f) else Color.White
                val heroSub = Color.White.copy(alpha = 0.74f)
                Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                    HeroGradientCard(cornerRadius = 28.dp) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 22.dp, vertical = 20.dp),
                        ) {
                            Text(
                                text = "净资产",
                                style = MaterialTheme.typography.labelMedium,
                                color = heroSub,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            HeroAmountText(
                                money = state.netWorth.netWorth,
                                color = heroText,
                                masked = masked,
                            )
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
                                    Text("总资产", style = MaterialTheme.typography.labelSmall, color = heroSub)
                                    Spacer(modifier = Modifier.height(3.dp))
                                    AmountText(
                                        money = state.netWorth.totalAssets,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = heroText,
                                        masked = masked,
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("总负债", style = MaterialTheme.typography.labelSmall, color = heroSub)
                                    Spacer(modifier = Modifier.height(3.dp))
                                    AmountText(
                                        money = state.netWorth.totalLiabilities,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = heroText,
                                        masked = masked,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Bank Cards Section
            item(key = "bank_cards") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "银行卡 · ${allBankCards.size}",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.inkPrimary,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("全部", "储蓄卡", "信用卡").forEachIndexed { idx, label ->
                                FilterPill(
                                    label = label,
                                    selected = cardFilter == idx,
                                    onClick = { cardFilter = idx },
                                )
                            }
                        }
                    }

                    if (visibleBankCards.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                                .aspectRatio(1.6f)
                                .clip(RoundedCornerShape(22.dp))
                                .background(colors.surface)
                                .drawBehind {
                                    drawRoundRect(
                                        color = colors.accent.copy(alpha = 0.45f),
                                        style = Stroke(
                                            width = 1.5.dp.toPx(),
                                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)),
                                        ),
                                        cornerRadius = CornerRadius(22.dp.toPx()),
                                    )
                                }
                                .clickable { showAddFlow = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = FolioIcons.Plus,
                                    contentDescription = null,
                                    modifier = Modifier.size(28.dp),
                                    tint = colors.accent,
                                )
                                Text(
                                    text = "添加银行卡（支持 30+ 家国内银行）",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.accent,
                                )
                            }
                        }
                    } else if (listView) {
                        Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                            EditorialCard(cornerRadius = 20.dp) {
                                visibleBankCards.forEachIndexed { idx, acc ->
                                    BankAccountListRow(
                                        account = acc,
                                        masked = masked,
                                        onClick = { detailAccount = acc },
                                    )
                                    if (idx < visibleBankCards.lastIndex) {
                                        HairlineDivider(startIndent = 68.dp)
                                    }
                                }
                            }
                        }
                    } else {
                        val pagerState = rememberPagerState(pageCount = { visibleBankCards.size })
                        HorizontalPager(
                            state = pagerState,
                            contentPadding = PaddingValues(horizontal = 24.dp),
                            pageSpacing = 12.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) { page ->
                            val acc = visibleBankCards[page]
                            BankCardFace(
                                account = acc,
                                masked = masked,
                                onClick = { detailAccount = acc },
                            )
                        }

                        // Page indicator dots
                        if (visibleBankCards.size > 1) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                visibleBankCards.take(8).forEachIndexed { idx, _ ->
                                    val active = idx == pagerState.currentPage
                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = 3.dp)
                                            .height(6.dp)
                                            .width(if (active) 18.dp else 6.dp)
                                            .clip(CircleShape)
                                            .background(if (active) colors.accent else colors.borderStrong),
                                    )
                                }
                            }
                        }

                        // 4 focused quick actions for current card
                        val focused = visibleBankCards.getOrNull(pagerState.currentPage)
                        if (focused != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CardQuickAction(
                                    label = "对账",
                                    icon = FolioIcons.Sliders,
                                    onClick = { reconcilingAccount = focused },
                                    modifier = Modifier.weight(1f),
                                )
                                CardQuickAction(
                                    label = "流水",
                                    icon = FolioIcons.Ledger,
                                    onClick = { detailAccount = focused },
                                    modifier = Modifier.weight(1f),
                                )
                                CardQuickAction(
                                    label = "转账",
                                    icon = FolioIcons.Transfer,
                                    onClick = { onQuickTransfer(focused) },
                                    modifier = Modifier.weight(1f),
                                )
                                if (focused.type == AccountType.LIABILITY) {
                                    CardQuickAction(
                                        label = "还款",
                                        icon = FolioIcons.CreditCard,
                                        onClick = { onQuickRepay(focused) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Wallets & Cash 2-column tile grid
            if (walletAccounts.isNotEmpty()) {
                item(key = "wallets") {
                    Column(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "钱包与储蓄",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.inkPrimary,
                        )
                        walletAccounts.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                pair.forEach { acc ->
                                    WalletTile(
                                        account = acc,
                                        masked = masked,
                                        onClick = { detailAccount = acc },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (pair.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            // Receivables & Payables 2-column summary
            if (receivables.isNotEmpty() || payables.isNotEmpty()) {
                item(key = "contacts") {
                    val recTotal = Money(receivables.sumOf { it.balance.minor })
                    val payTotal = Money(payables.sumOf { it.balance.minor }).absolute
                    Column(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "往来账目",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.inkPrimary,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            EditorialCard(
                                cornerRadius = 18.dp,
                                modifier = Modifier.weight(1f),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { receivables.firstOrNull()?.let { detailAccount = it } }
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text("应收 / 待报销", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                                    AmountText(
                                        money = recTotal,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.income,
                                        masked = masked,
                                    )
                                }
                            }
                            EditorialCard(
                                cornerRadius = 18.dp,
                                modifier = Modifier.weight(1f),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { payables.firstOrNull()?.let { detailAccount = it } }
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text("应付 / 借入", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                                    AmountText(
                                        money = payTotal,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (payTotal.isPositive) colors.warning else colors.inkPrimary,
                                        masked = masked,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Fullscreen 2-step Add Account flow
        if (showAddFlow) {
            AddAccountOverlay(
                onDismiss = { showAddFlow = false },
                onSave = { name, sub, initBal, last4, limit, bill, repay, includeNw, iconKey, bankCode, bankName, colorHex, note, setDefault ->
                    onCreateAccount(name, sub, initBal, last4, limit, bill, repay, includeNw, iconKey, bankCode, bankName, colorHex, note, setDefault)
                    showAddFlow = false
                },
            )
        }
    }

    detailAccount?.let { acc ->
        val cardTx = remember(state.allTransactions, acc.id) {
            state.allTransactions.filter { tx -> tx.postings.any { it.accountId == acc.id } }
        }
        AccountDetailSheet(
            account = acc,
            transactions = cardTx,
            masked = masked,
            onDismiss = { detailAccount = null },
            onReconcile = {
                detailAccount = null
                reconcilingAccount = acc
            },
            onTransfer = {
                detailAccount = null
                onQuickTransfer(acc)
            },
            onRepay = {
                detailAccount = null
                onQuickRepay(acc)
            },
        )
    }

    reconcilingAccount?.let { acc ->
        ReconcileAccountSheet(
            account = acc,
            onDismiss = { reconcilingAccount = null },
            onConfirm = { actual, note ->
                onReconcile(acc.id, actual, note)
                reconcilingAccount = null
            },
        )
    }
}

@Composable
fun BankCardFace(
    account: AccountModel,
    masked: Boolean,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    val preset = account.resolvedBank
    val resolvedCode = account.bankCode ?: preset?.code
    val logoRes = remember(resolvedCode) { BankLogos.drawableRes(resolvedCode) }
    val rawBrand = parseHexColor(account.brandColorHex) ?: preset?.brandColor ?: colors.accent
    val (gradStart, gradEnd) = preset?.cardGradient
        ?: (lerp(rawBrand, Color(0xFF18202B), 0.42f) to lerp(rawBrand, Color(0xFF0B0F15), 0.74f))
    val baseColor = if (colors.isDark) lerp(gradStart, Color(0xFF0A0E14), 0.18f) else gradStart
    val darkEnd = if (colors.isDark) lerp(gradEnd, Color.Black, 0.20f) else gradEnd
    val monogram = preset?.monogram ?: account.bankName?.take(1) ?: account.name.take(1)
    val isCredit = account.type == AccountType.LIABILITY
    val owed = if (isCredit && account.balance.isNegative) account.balance.absolute else Money.ZERO
    val limit = account.creditLimit
    val available = if (limit != null) (limit - owed).let { if (it.isNegative) Money.ZERO else it } else null

    val daysToRepay = remember(account.repaymentDay) {
        val rd = account.repaymentDay ?: return@remember null
        val today = LocalDate.now()
        val safeDay = rd.coerceAtMost(today.lengthOfMonth())
        var target = today.withDayOfMonth(safeDay)
        if (target.isBefore(today)) {
            val nextMonth = today.plusMonths(1)
            target = nextMonth.withDayOfMonth(rd.coerceAtMost(nextMonth.lengthOfMonth()))
        }
        java.time.temporal.ChronoUnit.DAYS.between(today, target).toInt()
    }

    val shape = RoundedCornerShape(22.dp)
    val cardBrush = remember(baseColor, darkEnd) {
        Brush.linearGradient(
            colors = listOf(baseColor, lerp(baseColor, darkEnd, 0.55f), darkEnd),
            start = Offset(0f, 0f),
            end = Offset(960f, 620f),
        )
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1.6f)
            .clip(shape)
            .background(cardBrush)
            .drawBehind {
                // Soft top-left metallic sheen
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.14f), Color.Transparent),
                        center = Offset(size.width * 0.16f, size.height * 0.08f),
                        radius = size.width * 0.65f,
                    ),
                    radius = size.width * 0.65f,
                    center = Offset(size.width * 0.16f, size.height * 0.08f),
                )
                // Subtle diagonal metallic ribbon
                drawCircle(
                    color = Color.White.copy(alpha = 0.05f),
                    radius = size.height * 0.92f,
                    center = Offset(size.width * 0.94f, size.height * 0.85f),
                )
            }
            .border(0.75.dp, Color.White.copy(alpha = 0.14f), shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        // Large translucent bank emblem watermark in bottom-right
        if (logoRes != null) {
            Image(
                painter = painterResource(id = logoRes),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                colorFilter = ColorFilter.tint(Color.White.copy(alpha = 0.08f)),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 10.dp, bottom = 6.dp)
                    .size(116.dp),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top row: Real bank emblem + name + type glass pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    BankBadge(
                        monogram = monogram,
                        brandColor = rawBrand,
                        bankCode = resolvedCode,
                        size = 36.dp,
                        fontSize = 15.sp,
                        onDarkSurface = true,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = account.name,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!account.bankName.isNullOrBlank() && !account.name.contains(account.bankName)) {
                            Text(
                                text = account.bankName,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.72f),
                                maxLines = 1,
                            )
                        }
                    }
                }
                Text(
                    text = if (isCredit) "信用卡" else "储蓄卡",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .border(0.5.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }

            // Middle: Balance or Credit Owed
            Column {
                Text(
                    text = if (isCredit) "本期待还" else "当前余额",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.76f),
                )
                Spacer(modifier = Modifier.height(2.dp))
                AmountText(
                    money = if (isCredit) owed else account.balance,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 26.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = Color.White,
                    masked = masked,
                )
                if (isCredit && available != null) {
                    Text(
                        text = "可用额度 ${if (masked) "••••" else available.format()}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                        color = Color.White.copy(alpha = 0.80f),
                    )
                }
            }

            // Bottom row: Card last4 + Repayment countdown badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (!account.cardLast4.isNullOrBlank()) "••••  ${account.cardLast4}" else "未设尾号",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFeatureSettings = FolioTabularFeatures,
                        letterSpacing = 1.sp,
                    ),
                    color = Color.White.copy(alpha = 0.88f),
                )
                if (isCredit && daysToRepay != null && daysToRepay <= 3) {
                    Text(
                        text = if (daysToRepay == 0) "今日还款" else "还款 ${daysToRepay} 天",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color(0xFFD93A50),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.94f))
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                    )
                } else if (isCredit && account.billingDay != null && account.repaymentDay != null) {
                    Text(
                        text = "${account.billingDay}日账单 · ${account.repaymentDay}日还款",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.76f),
                    )
                } else if (!account.accountNote.isNullOrBlank()) {
                    Text(
                        text = account.accountNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.76f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun CardQuickAction(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .border(0.5.dp, colors.border, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            modifier = Modifier.size(18.dp),
            tint = colors.accent,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.inkPrimary,
        )
    }
}

@Composable
private fun WalletTile(
    account: AccountModel,
    masked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    val preset = account.resolvedBank
    val brand = parseHexColor(account.brandColorHex) ?: preset?.brandColor ?: colors.accent
    val monogram = preset?.monogram ?: account.name.take(1)
    val isLiability = account.type == AccountType.LIABILITY
    val displayMoney = if (isLiability && account.balance.isNegative) account.balance.absolute else account.balance

    EditorialCard(cornerRadius = 18.dp, modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(74.dp)
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BankBadge(
                monogram = monogram,
                brandColor = brand,
                bankCode = account.bankCode ?: preset?.code,
                size = 38.dp,
                fontSize = 15.sp,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = account.name,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                AmountText(
                    money = displayMoney,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isLiability && displayMoney.isPositive) colors.warning else colors.inkPrimary,
                    masked = masked,
                )
            }
        }
    }
}

@Composable
private fun BankAccountListRow(
    account: AccountModel,
    masked: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalFolioColors.current
    val preset = account.resolvedBank
    val brand = parseHexColor(account.brandColorHex) ?: preset?.brandColor ?: colors.accent
    val monogram = preset?.monogram ?: account.name.take(1)
    val isLiability = account.type == AccountType.LIABILITY
    val owed = if (isLiability && account.balance.isNegative) account.balance.absolute else Money.ZERO

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BankBadge(
            monogram = monogram,
            brandColor = brand,
            bankCode = account.bankCode ?: preset?.code,
            size = 40.dp,
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = account.name,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = colors.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (!account.cardLast4.isNullOrBlank()) {
                    Text(
                        text = "•••• ${account.cardLast4}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                        color = colors.inkTertiary,
                    )
                }
            }
            Text(
                text = buildString {
                    append(account.bankName ?: account.subType.displayName)
                    if (isLiability && account.repaymentDay != null) {
                        append(" · ${account.repaymentDay}日还款")
                    }
                },
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkSecondary,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            AmountText(
                money = if (isLiability) owed else account.balance,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                color = if (isLiability && owed.isPositive) colors.warning else colors.inkPrimary,
                masked = masked,
            )
            if (isLiability) {
                Text("待还", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
            }
        }
    }
}

@Composable
private fun AddAccountOverlay(
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        subType: AccountSubType,
        initialBalance: Money,
        cardLast4: String?,
        creditLimit: Money?,
        billingDay: Int?,
        repaymentDay: Int?,
        includeInNetWorth: Boolean,
        iconKey: String,
        bankCode: String?,
        bankName: String?,
        brandColorHex: String?,
        accountNote: String?,
        setAsDefault: Boolean,
    ) -> Unit,
) {
    val colors = LocalFolioColors.current
    var step by remember { mutableIntStateOf(1) }
    var search by remember { mutableStateOf("") }
    var groupIdx by remember { mutableIntStateOf(0) }
    var chosenPreset by remember { mutableStateOf<BankPreset?>(null) }

    // Step 2 form state
    var isCreditCard by remember { mutableStateOf(false) }
    var alias by remember { mutableStateOf("") }
    var cardLast4 by remember { mutableStateOf("") }
    var balanceInput by remember { mutableStateOf("") }
    var limitInput by remember { mutableStateOf("") }
    var billingDay by remember { mutableStateOf("10") }
    var repaymentDay by remember { mutableStateOf("28") }
    var includeInNetWorth by remember { mutableStateOf(true) }
    var setAsDefault by remember { mutableStateOf(false) }
    var accountNote by remember { mutableStateOf("") }

    fun pickPreset(preset: BankPreset) {
        chosenPreset = preset
        isCreditCard = preset.code == "HUABEI" || preset.code == "BAITIAO"
        alias = when (preset.group) {
            InstitutionGroup.BANK -> "${preset.shortName}储蓄卡"
            else -> preset.shortName
        }
        step = 2
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar with 2-dot step indicator
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                SmallIconButton(
                    icon = if (step == 1) FolioIcons.Close else FolioIcons.ChevronLeft,
                    contentDescription = if (step == 1) "关闭" else "上一步",
                    onClick = { if (step == 1) onDismiss() else step = 1 },
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (step == 1) "选择开户行或账户" else "填写账户信息",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.inkPrimary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .size(width = if (step == 1) 16.dp else 6.dp, height = 4.dp)
                                .clip(CircleShape)
                                .background(if (step == 1) colors.accent else colors.borderStrong),
                        )
                        Box(
                            modifier = Modifier
                                .size(width = if (step == 2) 16.dp else 6.dp, height = 4.dp)
                                .clip(CircleShape)
                                .background(if (step == 2) colors.accent else colors.borderStrong),
                        )
                    }
                }
                Spacer(modifier = Modifier.width(40.dp))
            }

            if (step == 1) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Search box (supports pinyin initials e.g. zs -> 招商)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surface)
                            .border(0.5.dp, colors.border, RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = FolioIcons.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = colors.inkTertiary,
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            if (search.isEmpty()) {
                                Text(
                                    text = "搜索银行或拼音首字母（如 zs 招商、js 建设）",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.inkTertiary,
                                )
                            }
                            BasicTextField(
                                value = search,
                                onValueChange = { search = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.inkPrimary),
                                cursorBrush = SolidColor(colors.accent),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    EditorialSegmentedBar(
                        options = InstitutionGroup.entries.map { it.label },
                        selectedIndex = groupIdx,
                        onSelect = { groupIdx = it },
                    )

                    val selectedGroup = InstitutionGroup.entries[groupIdx]
                    if (search.isNotBlank()) {
                        val matches = BankCatalog.search(search)
                        EditorialCard(cornerRadius = 20.dp) {
                            if (matches.isEmpty()) {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("未找到匹配银行，可点「现金与其他」自定义", style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
                                }
                            } else {
                                matches.forEachIndexed { idx, bank ->
                                    BankPickRow(bank = bank, onClick = { pickPreset(bank) })
                                    if (idx < matches.lastIndex) HairlineDivider(startIndent = 64.dp)
                                }
                            }
                        }
                    } else if (selectedGroup == InstitutionGroup.BANK) {
                        Text("常用银行", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                        EditorialCard(cornerRadius = 20.dp) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                BankCatalog.popularBanks.chunked(3).forEach { rowBanks ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceEvenly,
                                    ) {
                                        rowBanks.forEach { bank ->
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .clickable { pickPreset(bank) }
                                                    .padding(vertical = 6.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                BankBadge(
                                                    monogram = bank.monogram,
                                                    brandColor = bank.brandColor,
                                                    bankCode = bank.code,
                                                    size = 48.dp,
                                                    fontSize = 18.sp,
                                                )
                                                Text(
                                                    text = bank.shortName,
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                                                    color = colors.inkPrimary,
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Text("更多国内银行", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                        EditorialCard(cornerRadius = 20.dp) {
                            BankCatalog.moreBanks.forEachIndexed { idx, bank ->
                                BankPickRow(bank = bank, onClick = { pickPreset(bank) })
                                if (idx < BankCatalog.moreBanks.lastIndex) HairlineDivider(startIndent = 64.dp)
                            }
                        }
                    } else {
                        val pool = if (selectedGroup == InstitutionGroup.WALLET) BankCatalog.wallets else BankCatalog.others
                        EditorialCard(cornerRadius = 20.dp) {
                            pool.forEachIndexed { idx, item ->
                                BankPickRow(bank = item, onClick = { pickPreset(item) })
                                if (idx < pool.lastIndex) HairlineDivider(startIndent = 64.dp)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
            } else {
                // Step 2: Live 16:10 preview card + clean form
                val preset = chosenPreset ?: BankCatalog.popularBanks.first()
                val resolvedSubType = when (preset.group) {
                    InstitutionGroup.BANK -> if (isCreditCard) AccountSubType.CREDIT_CARD else AccountSubType.DEBIT_CARD
                    InstitutionGroup.WALLET -> when (preset.code) {
                        "WECHAT" -> AccountSubType.WECHAT_WALLET
                        "ALIPAY" -> AccountSubType.ALIPAY_BALANCE
                        "YUEBAO" -> AccountSubType.ALIPAY_YUEBAO
                        "LINGQIANTONG" -> AccountSubType.WECHAT_LINGQIANTONG
                        "HUABEI" -> AccountSubType.ALIPAY_HUABEI
                        "BAITIAO" -> AccountSubType.JD_BAITIAO
                        else -> AccountSubType.PREPAID
                    }
                    InstitutionGroup.OTHER -> if (preset.code == "CASH") AccountSubType.CASH else AccountSubType.PREPAID
                }
                val isLiabilityForm = resolvedSubType.defaultType == AccountType.LIABILITY
                val previewBal = Money.parse(balanceInput) ?: Money.ZERO
                val previewModel = AccountModel(
                    id = "preview",
                    name = alias.ifBlank { preset.shortName },
                    type = resolvedSubType.defaultType,
                    subType = resolvedSubType,
                    balance = if (isLiabilityForm && previewBal.isPositive) -previewBal else previewBal,
                    cardLast4 = cardLast4.ifBlank { null },
                    creditLimit = Money.parse(limitInput),
                    billingDay = billingDay.toIntOrNull(),
                    repaymentDay = repaymentDay.toIntOrNull(),
                    bankCode = preset.code,
                    bankName = preset.shortName,
                    brandColorHex = preset.brandColorHex,
                    accountNote = accountNote.ifBlank { null },
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                        BankCardFace(account = previewModel, masked = false)
                    }

                    if (preset.group == InstitutionGroup.BANK) {
                        EditorialSegmentedBar(
                            options = listOf("储蓄卡", "信用卡"),
                            selectedIndex = if (isCreditCard) 1 else 0,
                            onSelect = { idx ->
                                isCreditCard = idx == 1
                                val expectedDebit = "${preset.shortName}储蓄卡"
                                val expectedCredit = "${preset.shortName}信用卡"
                                if (alias == expectedDebit || alias == expectedCredit || alias.isBlank()) {
                                    alias = if (isCreditCard) expectedCredit else expectedDebit
                                }
                            },
                        )
                    }

                    EditorialCard(cornerRadius = 20.dp) {
                        FormFieldRow(
                            label = "账户名称",
                            value = alias,
                            placeholder = "如：招行工资卡",
                            numeric = false,
                            onValueChange = { alias = it },
                        )
                        HairlineDivider(startIndent = 16.dp)
                        FormFieldRow(
                            label = "卡号尾号(选填)",
                            value = cardLast4,
                            placeholder = "4位数字，如 6228",
                            numeric = true,
                            onValueChange = { if (it.length <= 4) cardLast4 = it },
                        )
                        HairlineDivider(startIndent = 16.dp)
                        FormFieldRow(
                            label = if (isLiabilityForm) "当前已用待还" else "当前余额",
                            value = balanceInput,
                            placeholder = "0.00",
                            numeric = true,
                            onValueChange = { balanceInput = it },
                        )
                        if (isLiabilityForm) {
                            HairlineDivider(startIndent = 16.dp)
                            FormFieldRow(
                                label = "信用总额度",
                                value = limitInput,
                                placeholder = "30000",
                                numeric = true,
                                onValueChange = { limitInput = it },
                            )
                            HairlineDivider(startIndent = 16.dp)
                            FormFieldRow(
                                label = "每月账单日",
                                value = billingDay,
                                placeholder = "1-28",
                                numeric = true,
                                onValueChange = { if (it.length <= 2) billingDay = it },
                            )
                            HairlineDivider(startIndent = 16.dp)
                            FormFieldRow(
                                label = "每月还款日",
                                value = repaymentDay,
                                placeholder = "1-28",
                                numeric = true,
                                onValueChange = { if (it.length <= 2) repaymentDay = it },
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                FilterPill(
                                    label = "还款日 = 账单日 + 20 天",
                                    selected = false,
                                    onClick = {
                                        val bd = billingDay.toIntOrNull()?.coerceIn(1, 28) ?: 10
                                        val rd = ((bd + 19) % 28) + 1
                                        repaymentDay = rd.toString()
                                    },
                                )
                            }
                        }
                    }

                    EditorialCard(cornerRadius = 20.dp) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text("计入总净资产", style = MaterialTheme.typography.titleSmall, color = colors.inkPrimary)
                                Text("公积金或代管卡可关闭", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
                            }
                            Switch(checked = includeInNetWorth, onCheckedChange = { includeInNetWorth = it })
                        }
                        HairlineDivider(startIndent = 16.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text("设为默认支付账户", style = MaterialTheme.typography.titleSmall, color = colors.inkPrimary)
                                Text("一句话记账未指定卡时默认使用", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
                            }
                            Switch(checked = setAsDefault, onCheckedChange = { setAsDefault = it })
                        }
                        HairlineDivider(startIndent = 16.dp)
                        FormFieldRow(
                            label = "备注(选填)",
                            value = accountNote,
                            placeholder = "如：工资卡 / 开户网点",
                            numeric = false,
                            onValueChange = { accountNote = it },
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                // Bottom Save CTA
                val canSave = alias.isNotBlank()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(
                                if (canSave) {
                                    Brush.horizontalGradient(listOf(colors.heroStart, colors.heroMid, colors.heroEnd))
                                } else {
                                    Brush.horizontalGradient(listOf(colors.surfaceSubtle, colors.surfaceSubtle))
                                }
                            )
                            .clickable(enabled = canSave) {
                                val iconKey = if (isLiabilityForm) "credit_card" else if (preset.group == InstitutionGroup.BANK) "bank" else "wallet"
                                onSave(
                                    alias.trim(),
                                    resolvedSubType,
                                    Money.parse(balanceInput) ?: Money.ZERO,
                                    cardLast4.ifBlank { null },
                                    Money.parse(limitInput),
                                    billingDay.toIntOrNull()?.coerceIn(1, 31),
                                    repaymentDay.toIntOrNull()?.coerceIn(1, 31),
                                    includeInNetWorth,
                                    iconKey,
                                    preset.code,
                                    preset.shortName,
                                    preset.brandColorHex,
                                    accountNote.ifBlank { null },
                                    setAsDefault,
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "保存账户",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (canSave) Color.White else colors.inkTertiary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BankPickRow(
    bank: BankPreset,
    onClick: () -> Unit,
) {
    val colors = LocalFolioColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BankBadge(
            monogram = bank.monogram,
            brandColor = bank.brandColor,
            bankCode = bank.code,
            size = 36.dp,
            fontSize = 15.sp,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = bank.shortName, style = MaterialTheme.typography.bodyLarge, color = colors.inkPrimary)
            if (bank.fullName != bank.shortName) {
                Text(text = bank.fullName, style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
            }
        }
        Icon(
            imageVector = FolioIcons.ChevronRight,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = colors.inkTertiary,
        )
    }
}

@Composable
private fun FormFieldRow(
    label: String,
    value: String,
    placeholder: String,
    numeric: Boolean,
    onValueChange: (String) -> Unit,
) {
    val colors = LocalFolioColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkSecondary,
        )
        Box(
            modifier = Modifier.width(180.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            if (value.isEmpty()) {
                Text(text = placeholder, style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
            }
            BasicTextField(
                value = value,
                onValueChange = { input ->
                    if (!numeric || input.all { it.isDigit() || it == '.' }) {
                        onValueChange(input)
                    }
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = colors.inkPrimary,
                    fontFeatureSettings = FolioTabularFeatures,
                ),
                cursorBrush = SolidColor(colors.accent),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountDetailSheet(
    account: AccountModel,
    transactions: List<TransactionItem>,
    masked: Boolean,
    onDismiss: () -> Unit,
    onReconcile: () -> Unit,
    onTransfer: () -> Unit,
    onRepay: () -> Unit,
) {
    val colors = LocalFolioColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
            BankCardFace(account = account, masked = masked)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CardQuickAction(label = "对账校准", icon = FolioIcons.Sliders, onClick = onReconcile, modifier = Modifier.weight(1f))
                CardQuickAction(label = "转账", icon = FolioIcons.Transfer, onClick = onTransfer, modifier = Modifier.weight(1f))
                if (account.type == AccountType.LIABILITY) {
                    CardQuickAction(label = "去还款", icon = FolioIcons.CreditCard, onClick = onRepay, modifier = Modifier.weight(1f))
                }
            }

            Text(
                text = "本账户近期流水（${transactions.size} 笔）",
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkSecondary,
            )

            if (transactions.isEmpty()) {
                EditorialCard(cornerRadius = 18.dp) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("该账户暂无交易流水", style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
                    }
                }
            } else {
                EditorialCard(cornerRadius = 20.dp) {
                    transactions.take(8).forEachIndexed { idx, tx ->
                        TransactionRow(item = tx, masked = masked, onClick = {})
                        if (idx < transactions.take(8).lastIndex) HairlineDivider(startIndent = 68.dp)
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReconcileAccountSheet(
    account: AccountModel,
    onDismiss: () -> Unit,
    onConfirm: (Money, String) -> Unit,
) {
    val colors = LocalFolioColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isLiability = account.type == AccountType.LIABILITY
    val initialInput = remember(account) {
        if (isLiability && account.balance.isNegative) {
            account.balance.absolute.formatPlainInput()
        } else {
            account.balance.formatPlainInput()
        }
    }
    var actualInput by remember { mutableStateOf(initialInput) }
    var note by remember { mutableStateOf("") }

    val parsedActual = remember(actualInput, isLiability) {
        val m = Money.parse(actualInput) ?: return@remember null
        if (isLiability && m.isPositive) -m else m
    }
    val delta = remember(parsedActual, account.balance) {
        parsedActual?.let { it - account.balance }
    }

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
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "对账校准 · ${account.displayName}",
                style = MaterialTheme.typography.headlineSmall,
                color = colors.inkPrimary,
            )
            Text(
                text = "当前账面${if (isLiability) "待还" else "余额"} ${if (isLiability) account.balance.absolute.format() else account.balance.format()}，核对银行 App 填写实际金额即可自动生成平账分录（不污染收支统计）。",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkSecondary,
            )

            EditorialCard(cornerRadius = 18.dp) {
                FormFieldRow(
                    label = if (isLiability) "实际待还(正数)" else "当前实际余额",
                    value = actualInput,
                    placeholder = "0.00",
                    numeric = true,
                    onValueChange = { actualInput = it },
                )
                HairlineDivider(startIndent = 16.dp)
                FormFieldRow(
                    label = "校准说明(选填)",
                    value = note,
                    placeholder = "如：与招行 App 核对",
                    numeric = false,
                    onValueChange = { note = it },
                )
            }

            if (delta != null) {
                Text(
                    text = when {
                        delta.isZero -> "已与账面一致 ✓"
                        delta.isPositive -> "差额 +${delta.format()}（将生成平账记录）"
                        else -> "差额 ${delta.format()}（将生成平账记录）"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = FolioTabularFeatures,
                    ),
                    color = when {
                        delta.isZero -> colors.income
                        delta.isPositive -> colors.income
                        else -> colors.expense
                    },
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        if (parsedActual != null) {
                            Brush.horizontalGradient(listOf(colors.heroStart, colors.heroMid, colors.heroEnd))
                        } else {
                            Brush.horizontalGradient(listOf(colors.surfaceSubtle, colors.surfaceSubtle))
                        }
                    )
                    .clickable(enabled = parsedActual != null) {
                        parsedActual?.let { onConfirm(it, note) }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (parsedActual != null) "校准为 ${parsedActual.absolute.format()}" else "确认校准",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (parsedActual != null) Color.White else colors.inkTertiary,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

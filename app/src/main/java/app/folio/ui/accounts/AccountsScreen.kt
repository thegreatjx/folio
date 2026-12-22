package app.folio.ui.accounts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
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
import app.folio.data.bank.*
import app.folio.data.repo.AccountModel
import app.folio.data.repo.CreateAccountInput
import app.folio.data.repo.TransactionItem
import app.folio.ui.FolioUiState
import app.folio.ui.components.*
import app.folio.ui.home.TransactionRow
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private val WALLET_SUBTYPES = setOf(
    AccountSubType.WECHAT_WALLET, AccountSubType.ALIPAY_BALANCE, AccountSubType.ALIPAY_YUEBAO,
    AccountSubType.WECHAT_LINGQIANTONG, AccountSubType.ALIPAY_HUABEI, AccountSubType.JD_BAITIAO,
    AccountSubType.CASH, AccountSubType.PREPAID, AccountSubType.INVESTMENT,
)

@Composable
fun AccountsScreen(
    state: FolioUiState,
    onToggleListView: (Boolean) -> Unit,
    onReconcile: (String, Money, String) -> Unit,
    onCreateAccount: (CreateAccountInput) -> Unit,
    onQuickTransfer: (AccountModel) -> Unit,
    onQuickRepay: (AccountModel) -> Unit,
) {
    val colors = LocalFolioColors.current
    val masked = state.prefs.hideAmounts
    val listView = state.prefs.assetsListView

    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var cardFilter by remember { mutableIntStateOf(0) }
    var reconcilingAccount by remember { mutableStateOf<AccountModel?>(null) }
    var detailAccount by remember { mutableStateOf<AccountModel?>(null) }
    var showAddFlow by remember { mutableStateOf(false) }

    val q = searchQuery.trim()
    fun matches(acc: AccountModel) = q.isEmpty() || acc.name.contains(q, true) ||
        (acc.bankName?.contains(q, true) == true) || (acc.cardLast4?.contains(q) == true)

    val allBankCards = remember(state.accounts, q) {
        state.accounts.filter { (it.subType == AccountSubType.DEBIT_CARD || it.subType == AccountSubType.CREDIT_CARD) && matches(it) }
    }
    val visibleBankCards = remember(allBankCards, cardFilter) {
        when (cardFilter) {
            1 -> allBankCards.filter { it.subType == AccountSubType.DEBIT_CARD }
            2 -> allBankCards.filter { it.subType == AccountSubType.CREDIT_CARD }
            else -> allBankCards
        }
    }
    val walletAccounts = remember(state.accounts, q) { state.accounts.filter { it.subType in WALLET_SUBTYPES && matches(it) } }
    val receivables = remember(state.accounts) { state.accounts.filter { it.subType == AccountSubType.RECEIVABLE } }
    val payables = remember(state.accounts) { state.accounts.filter { it.subType == AccountSubType.PAYABLE } }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().background(colors.canvas),
            contentPadding = PaddingValues(top = 10.dp, bottom = 108.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item(key = "header") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text("资产", style = MaterialTheme.typography.headlineMedium, color = colors.inkPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        SmallIconButton(FolioIcons.Search, { showSearch = !showSearch; if (!showSearch) searchQuery = "" }, "搜索账户", showSearch || searchQuery.isNotEmpty())
                        SmallIconButton(if (listView) FolioIcons.Grid else FolioIcons.Ledger, { onToggleListView(!listView) }, if (listView) "切换卡片视图" else "切换列表视图")
                        FilterPill("添加", true, { showAddFlow = true }, leadingIcon = FolioIcons.Plus)
                    }
                }
            }

            item(key = "search") {
                AnimatedVisibility(visible = showSearch) {
                    SearchBarBox(searchQuery, { searchQuery = it }, "按银行名、卡别名或尾号搜索...", Modifier.padding(horizontal = 20.dp))
                }
            }

            item(key = "networth") {
                val heroText = if (colors.isDark) Color.White.copy(alpha = 0.94f) else Color.White
                val heroSub = Color.White.copy(alpha = 0.74f)
                Box(Modifier.padding(horizontal = 20.dp)) {
                    HeroGradientCard {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 20.dp)) {
                            Text("净资产", style = MaterialTheme.typography.labelMedium, color = heroSub)
                            Spacer(Modifier.height(6.dp))
                            HeroAmountText(state.netWorth.netWorth, color = heroText, masked = masked)
                            Spacer(Modifier.height(16.dp))
                            Box(Modifier.fillMaxWidth().height(0.5.dp).background(Color.White.copy(alpha = 0.20f)))
                            Spacer(Modifier.height(14.dp))
                            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
                                listOf("总资产" to state.netWorth.totalAssets, "总负债" to state.netWorth.totalLiabilities).forEach { (lbl, amt) ->
                                    Column(Modifier.weight(1f)) {
                                        Text(lbl, style = MaterialTheme.typography.labelSmall, color = heroSub)
                                        Spacer(Modifier.height(3.dp))
                                        AmountText(amt, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = heroText, masked = masked)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "bank_cards") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Text("银行卡 · ${allBankCards.size}", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.inkPrimary)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("全部", "储蓄卡", "信用卡").forEachIndexed { idx, label ->
                                FilterPill(label, cardFilter == idx, { cardFilter = idx })
                            }
                        }
                    }

                    if (visibleBankCards.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).aspectRatio(1.6f)
                                .clip(RoundedCornerShape(22.dp)).background(colors.surface)
                                .drawBehind {
                                    drawRoundRect(
                                        colors.accent.copy(alpha = 0.45f),
                                        style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))),
                                        cornerRadius = CornerRadius(22.dp.toPx()),
                                    )
                                }
                                .clickable { showAddFlow = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(FolioIcons.Plus, null, Modifier.size(28.dp), colors.accent)
                                Text("添加银行卡（支持 30+ 家国内银行）", style = MaterialTheme.typography.titleSmall, color = colors.accent)
                            }
                        }
                    } else if (listView) {
                        Box(Modifier.padding(horizontal = 20.dp)) {
                            EditorialCard {
                                visibleBankCards.forEachIndexed { idx, acc ->
                                    BankAccountListRow(acc, masked) { detailAccount = acc }
                                    if (idx < visibleBankCards.lastIndex) HairlineDivider(startIndent = 68.dp)
                                }
                            }
                        }
                    } else {
                        val pagerState = rememberPagerState(pageCount = { visibleBankCards.size })
                        LaunchedEffect(visibleBankCards.size) {
                            if (pagerState.currentPage >= visibleBankCards.size && visibleBankCards.isNotEmpty()) {
                                pagerState.scrollToPage(visibleBankCards.lastIndex)
                            }
                        }
                        HorizontalPager(
                            state = pagerState, contentPadding = PaddingValues(horizontal = 24.dp),
                            pageSpacing = 12.dp, modifier = Modifier.fillMaxWidth(),
                        ) { page ->
                            visibleBankCards.getOrNull(page)?.let { acc -> BankCardFace(acc, masked, { detailAccount = acc }) }
                        }
                        if (visibleBankCards.size > 1) {
                            Row(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) {
                                visibleBankCards.take(8).forEachIndexed { idx, _ ->
                                    val active = idx == pagerState.currentPage
                                    Box(Modifier.padding(horizontal = 3.dp).height(6.dp).width(if (active) 18.dp else 6.dp).clip(CircleShape).background(if (active) colors.accent else colors.borderStrong))
                                }
                            }
                        }
                        visibleBankCards.getOrNull(pagerState.currentPage.coerceAtMost(visibleBankCards.lastIndex))?.let { focused ->
                            AccountActionBar(
                                account = focused, includeLedger = true,
                                onReconcile = { reconcilingAccount = focused },
                                onLedger = { detailAccount = focused },
                                onTransfer = { onQuickTransfer(focused) },
                                onRepay = { onQuickRepay(focused) },
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )
                        }
                    }
                }
            }

            if (walletAccounts.isNotEmpty()) {
                item(key = "wallets") {
                    Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(10.dp)) {
                        Text("钱包与储蓄", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.inkPrimary)
                        walletAccounts.chunked(2).forEach { pair ->
                            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                                pair.forEach { acc -> WalletTile(acc, masked, { detailAccount = acc }, Modifier.weight(1f)) }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            if (receivables.isNotEmpty() || payables.isNotEmpty()) {
                item(key = "contacts") {
                    val recTotal = Money(receivables.sumOf { it.balance.minor })
                    val payTotal = Money(payables.sumOf { it.balance.minor }).absolute
                    Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(10.dp)) {
                        Text("往来账目", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.inkPrimary)
                        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                            listOf(
                                Triple("应收 / 待报销", recTotal, colors.income) to receivables.firstOrNull(),
                                Triple("应付 / 借入", payTotal, if (payTotal.isPositive) colors.warning else colors.inkPrimary) to payables.firstOrNull(),
                            ).forEach { (meta, target) ->
                                EditorialCard(Modifier.weight(1f), cornerRadius = 18.dp) {
                                    Column(
                                        Modifier.fillMaxWidth().clickable { target?.let { detailAccount = it } }.padding(16.dp),
                                        Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(meta.first, style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                                        AmountText(meta.second, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = meta.third, masked = masked)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showAddFlow) {
            AddAccountOverlay(
                onDismiss = { showAddFlow = false },
                onSave = { onCreateAccount(it); showAddFlow = false },
            )
        }
    }

    detailAccount?.let { acc ->
        val cardTx = remember(state.allTransactions, acc.id) {
            state.allTransactions.filter { tx -> tx.postings.any { it.accountId == acc.id } }
        }
        AccountDetailSheet(
            account = acc, transactions = cardTx, masked = masked, onDismiss = { detailAccount = null },
            onReconcile = { detailAccount = null; reconcilingAccount = acc },
            onTransfer = { detailAccount = null; onQuickTransfer(acc) },
            onRepay = { detailAccount = null; onQuickRepay(acc) },
        )
    }

    reconcilingAccount?.let { acc ->
        ReconcileAccountSheet(
            account = acc, onDismiss = { reconcilingAccount = null },
            onConfirm = { actual, note -> onReconcile(acc.id, actual, note); reconcilingAccount = null },
        )
    }
}

private fun resolveBrandVisual(account: AccountModel, fallbackAccent: Color): Triple<String?, Color, String> {
    val preset = account.resolvedBank
    val code = account.bankCode ?: preset?.code
    val brand = parseHexColor(account.brandColorHex) ?: preset?.brandColor ?: fallbackAccent
    val monogram = preset?.monogram ?: account.bankName?.take(1) ?: account.name.take(1)
    return Triple(code, brand, monogram)
}

@Composable
private fun AccountActionBar(
    account: AccountModel,
    includeLedger: Boolean,
    onReconcile: () -> Unit,
    onLedger: () -> Unit = {},
    onTransfer: () -> Unit,
    onRepay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        CardQuickAction(if (includeLedger) "对账" else "对账校准", FolioIcons.Sliders, onReconcile, Modifier.weight(1f))
        if (includeLedger) CardQuickAction("流水", FolioIcons.Ledger, onLedger, Modifier.weight(1f))
        CardQuickAction("转账", FolioIcons.Transfer, onTransfer, Modifier.weight(1f))
        if (account.type == AccountType.LIABILITY) {
            CardQuickAction(if (includeLedger) "还款" else "去还款", FolioIcons.CreditCard, onRepay, Modifier.weight(1f))
        }
    }
}

@Composable
fun BankCardFace(account: AccountModel, masked: Boolean, onClick: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    val colors = LocalFolioColors.current
    val preset = account.resolvedBank
    val (resolvedCode, rawBrand, monogram) = resolveBrandVisual(account, colors.accent)
    val logoRes = remember(resolvedCode) { BankLogos.drawableRes(resolvedCode) }
    val (gradStart, gradEnd) = preset?.cardGradient ?: (lerp(rawBrand, Color(0xFF18202B), 0.42f) to lerp(rawBrand, Color(0xFF0B0F15), 0.74f))
    val baseColor = if (colors.isDark) lerp(gradStart, Color(0xFF0A0E14), 0.18f) else gradStart
    val darkEnd = if (colors.isDark) lerp(gradEnd, Color.Black, 0.20f) else gradEnd
    val isCredit = account.type == AccountType.LIABILITY
    val owed = if (isCredit) account.owedAmount else Money.ZERO
    val available = account.creditLimit?.let { (it - owed).let { d -> if (d.isNegative) Money.ZERO else d } }

    val daysToRepay = remember(account.repaymentDay) {
        val rd = account.repaymentDay ?: return@remember null
        val today = LocalDate.now()
        var target = today.withDayOfMonth(rd.coerceAtMost(today.lengthOfMonth()))
        if (target.isBefore(today)) {
            val next = today.plusMonths(1)
            target = next.withDayOfMonth(rd.coerceAtMost(next.lengthOfMonth()))
        }
        ChronoUnit.DAYS.between(today, target).toInt()
    }

    val shape = RoundedCornerShape(22.dp)
    val cardBrush = remember(baseColor, darkEnd) {
        Brush.linearGradient(listOf(baseColor, lerp(baseColor, darkEnd, 0.55f), darkEnd), Offset.Zero, Offset(960f, 620f))
    }
    Box(
        modifier = modifier.fillMaxWidth().aspectRatio(1.6f).clip(shape).background(cardBrush)
            .drawBehind {
                val c = Offset(size.width * 0.16f, size.height * 0.08f); val r = size.width * 0.65f
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.14f), Color.Transparent), c, r), r, c)
                drawCircle(Color.White.copy(alpha = 0.05f), size.height * 0.92f, Offset(size.width * 0.94f, size.height * 0.85f))
            }
            .border(0.75.dp, Color.White.copy(alpha = 0.14f), shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        if (logoRes != null) {
            Image(
                painterResource(logoRes), null,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 6.dp).size(116.dp),
                contentScale = ContentScale.Fit, colorFilter = ColorFilter.tint(Color.White.copy(alpha = 0.08f)),
            )
        }
        Column(Modifier.fillMaxSize().padding(20.dp), Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Row(Modifier.weight(1f), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    BankBadge(monogram, rawBrand, size = 36.dp, fontSize = 15.sp, bankCode = resolvedCode, onDarkSurface = true)
                    Column(Modifier.weight(1f)) {
                        Text(account.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (!account.bankName.isNullOrBlank() && !account.name.contains(account.bankName)) {
                            Text(account.bankName, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.72f), maxLines = 1)
                        }
                    }
                }
                Text(
                    if (isCredit) "信用卡" else "储蓄卡", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.14f))
                        .border(0.5.dp, Color.White.copy(alpha = 0.18f), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            Column {
                Text(if (isCredit) "本期待还" else "当前余额", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.76f))
                Spacer(Modifier.height(2.dp))
                AmountText(if (isCredit) owed else account.balance, style = MaterialTheme.typography.headlineMedium.copy(fontSize = 26.sp, fontWeight = FontWeight.SemiBold), color = Color.White, masked = masked)
                if (isCredit && available != null) {
                    Text("可用额度 ${if (masked) "••••" else available.format()}", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures), color = Color.White.copy(alpha = 0.80f))
                }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(
                    if (!account.cardLast4.isNullOrBlank()) "••••  ${account.cardLast4}" else "未设尾号",
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures, letterSpacing = 1.sp),
                    color = Color.White.copy(alpha = 0.88f),
                )
                when {
                    isCredit && daysToRepay != null && daysToRepay <= 3 -> Text(
                        if (daysToRepay == 0) "今日还款" else "还款 ${daysToRepay} 天",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = Color(0xFFD93A50),
                        modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.94f)).padding(horizontal = 9.dp, vertical = 3.dp),
                    )
                    isCredit && account.billingDay != null && account.repaymentDay != null -> Text(
                        "${account.billingDay}日账单 · ${account.repaymentDay}日还款",
                        style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.76f),
                    )
                    !account.accountNote.isNullOrBlank() -> Text(
                        account.accountNote, style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.76f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun CardQuickAction(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalFolioColors.current
    Column(
        modifier = modifier.clip(RoundedCornerShape(16.dp)).background(colors.surface)
            .border(0.5.dp, colors.border, RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, label, Modifier.size(18.dp), colors.accent)
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.inkPrimary)
    }
}

@Composable
private fun WalletTile(account: AccountModel, masked: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalFolioColors.current
    val (code, brand, monogram) = resolveBrandVisual(account, colors.accent)
    val isLiability = account.type == AccountType.LIABILITY
    val displayMoney = if (isLiability && account.balance.isNegative) account.balance.absolute else account.balance
    EditorialCard(modifier, cornerRadius = 18.dp) {
        Row(
            Modifier.fillMaxWidth().height(74.dp).clickable(onClick = onClick).padding(horizontal = 14.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
        ) {
            BankBadge(monogram, brand, size = 38.dp, fontSize = 15.sp, bankCode = code)
            Column(Modifier.weight(1f)) {
                Text(account.name, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium), color = colors.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                AmountText(displayMoney, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = if (isLiability && displayMoney.isPositive) colors.warning else colors.inkPrimary, masked = masked)
            }
        }
    }
}

@Composable
private fun BankAccountListRow(account: AccountModel, masked: Boolean, onClick: () -> Unit) {
    val colors = LocalFolioColors.current
    val (code, brand, monogram) = resolveBrandVisual(account, colors.accent)
    val isLiability = account.type == AccountType.LIABILITY
    val owed = if (isLiability) account.owedAmount else Money.ZERO
    Row(
        Modifier.fillMaxWidth().height(64.dp).clickable(onClick = onClick).padding(horizontal = 16.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        BankBadge(monogram, brand, size = 40.dp, bankCode = code)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(account.name, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = colors.inkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (!account.cardLast4.isNullOrBlank()) {
                    Text("•••• ${account.cardLast4}", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures), color = colors.inkTertiary)
                }
            }
            Text(
                (account.bankName ?: account.subType.displayName) + if (isLiability && account.repaymentDay != null) " · ${account.repaymentDay}日还款" else "",
                style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            AmountText(if (isLiability) owed else account.balance, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium), color = if (isLiability && owed.isPositive) colors.warning else colors.inkPrimary, masked = masked)
            if (isLiability) Text("待还", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
        }
    }
}

@Composable
private fun AddAccountOverlay(onDismiss: () -> Unit, onSave: (CreateAccountInput) -> Unit) {
    val colors = LocalFolioColors.current
    var step by remember { mutableIntStateOf(1) }
    var search by remember { mutableStateOf("") }
    var groupIdx by remember { mutableIntStateOf(0) }
    var chosenPreset by remember { mutableStateOf<BankPreset?>(null) }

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

    val groupLabels = remember { InstitutionGroup.entries.map { it.label } }
    val popularRows = remember { BankCatalog.popularBanks.chunked(3) }
    val searchMatches = remember(search) { if (search.isNotBlank()) BankCatalog.search(search) else emptyList() }

    fun pickPreset(preset: BankPreset) {
        chosenPreset = preset
        isCreditCard = preset.code == "HUABEI" || preset.code == "BAITIAO"
        alias = if (preset.group == InstitutionGroup.BANK) "${preset.shortName}储蓄卡" else preset.shortName
        step = 2
    }

    Column(Modifier.fillMaxSize().background(colors.canvas).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            SmallIconButton(if (step == 1) FolioIcons.Close else FolioIcons.ChevronLeft, { if (step == 1) onDismiss() else step = 1 }, if (step == 1) "关闭" else "上一步")
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (step == 1) "选择开户行或账户" else "填写账户信息", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.inkPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 2).forEach { s ->
                        Box(Modifier.size(if (step == s) 16.dp else 6.dp, 4.dp).clip(CircleShape).background(if (step == s) colors.accent else colors.borderStrong))
                    }
                }
            }
            Spacer(Modifier.width(40.dp))
        }

        if (step == 1) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 10.dp), Arrangement.spacedBy(14.dp)) {
                SearchBarBox(search, { search = it }, "搜索银行或拼音首字母（如 zs 招商、js 建设）")
                EditorialSegmentedBar(groupLabels, groupIdx, { groupIdx = it })

                val selectedGroup = InstitutionGroup.entries[groupIdx]
                when {
                    search.isNotBlank() -> EditorialCard {
                        if (searchMatches.isEmpty()) {
                            Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) {
                                Text("未找到匹配银行，可点「现金与其他」自定义", style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
                            }
                        } else {
                            searchMatches.forEachIndexed { idx, bank ->
                                BankPickRow(bank) { pickPreset(bank) }
                                if (idx < searchMatches.lastIndex) HairlineDivider(startIndent = 64.dp)
                            }
                        }
                    }
                    selectedGroup == InstitutionGroup.BANK -> {
                        Text("常用银行", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                        EditorialCard {
                            Column(Modifier.padding(14.dp), Arrangement.spacedBy(14.dp)) {
                                popularRows.forEach { rowBanks ->
                                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
                                        rowBanks.forEach { bank ->
                                            Column(
                                                Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable { pickPreset(bank) }.padding(vertical = 6.dp),
                                                Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
                                            ) {
                                                BankBadge(bank.monogram, bank.brandColor, size = 48.dp, fontSize = 18.sp, bankCode = bank.code)
                                                Text(bank.shortName, style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp), color = colors.inkPrimary, maxLines = 1)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        Text("更多国内银行", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                        EditorialCard {
                            BankCatalog.moreBanks.forEachIndexed { idx, bank ->
                                BankPickRow(bank) { pickPreset(bank) }
                                if (idx < BankCatalog.moreBanks.lastIndex) HairlineDivider(startIndent = 64.dp)
                            }
                        }
                    }
                    else -> {
                        val pool = if (selectedGroup == InstitutionGroup.WALLET) BankCatalog.wallets else BankCatalog.others
                        EditorialCard {
                            pool.forEachIndexed { idx, item ->
                                BankPickRow(item) { pickPreset(item) }
                                if (idx < pool.lastIndex) HairlineDivider(startIndent = 64.dp)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        } else {
            val preset = chosenPreset ?: BankCatalog.popularBanks.first()
            val resolvedSubType = when (preset.group) {
                InstitutionGroup.BANK -> if (isCreditCard) AccountSubType.CREDIT_CARD else AccountSubType.DEBIT_CARD
                InstitutionGroup.WALLET -> when (preset.code) {
                    "WECHAT" -> AccountSubType.WECHAT_WALLET; "ALIPAY" -> AccountSubType.ALIPAY_BALANCE
                    "YUEBAO" -> AccountSubType.ALIPAY_YUEBAO; "LINGQIANTONG" -> AccountSubType.WECHAT_LINGQIANTONG
                    "HUABEI" -> AccountSubType.ALIPAY_HUABEI; "BAITIAO" -> AccountSubType.JD_BAITIAO
                    else -> AccountSubType.PREPAID
                }
                InstitutionGroup.OTHER -> if (preset.code == "CASH") AccountSubType.CASH else AccountSubType.PREPAID
            }
            val isLiabilityForm = resolvedSubType.defaultType == AccountType.LIABILITY
            val previewBal = Money.parse(balanceInput) ?: Money.ZERO
            val previewModel = AccountModel(
                "preview", alias.ifBlank { preset.shortName }, resolvedSubType.defaultType, resolvedSubType,
                if (isLiabilityForm && previewBal.isPositive) -previewBal else previewBal,
                cardLast4.ifBlank { null }, Money.parse(limitInput), billingDay.toIntOrNull(), repaymentDay.toIntOrNull(),
                bankCode = preset.code, bankName = preset.shortName, brandColorHex = preset.brandColorHex, accountNote = accountNote.ifBlank { null },
            )

            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 10.dp), Arrangement.spacedBy(14.dp)) {
                Box(Modifier.padding(horizontal = 12.dp)) { BankCardFace(previewModel, masked = false) }
                if (preset.group == InstitutionGroup.BANK) {
                    EditorialSegmentedBar(listOf("储蓄卡", "信用卡"), if (isCreditCard) 1 else 0, { idx ->
                        isCreditCard = idx == 1
                        val expDebit = "${preset.shortName}储蓄卡"; val expCredit = "${preset.shortName}信用卡"
                        if (alias == expDebit || alias == expCredit || alias.isBlank()) alias = if (isCreditCard) expCredit else expDebit
                    })
                }
                EditorialCard {
                    FormFieldRow("账户名称", alias, "如：招行工资卡", false) { alias = it }
                    HairlineDivider(startIndent = 16.dp)
                    FormFieldRow("卡号尾号(选填)", cardLast4, "4位数字，如 6228", true) { if (it.length <= 4) cardLast4 = it }
                    HairlineDivider(startIndent = 16.dp)
                    FormFieldRow(if (isLiabilityForm) "当前已用待还" else "当前余额", balanceInput, "0.00", true) { balanceInput = it }
                    if (isLiabilityForm) {
                        HairlineDivider(startIndent = 16.dp)
                        FormFieldRow("信用总额度", limitInput, "30000", true) { limitInput = it }
                        HairlineDivider(startIndent = 16.dp)
                        FormFieldRow("每月账单日", billingDay, "1-28", true) { if (it.length <= 2) billingDay = it }
                        HairlineDivider(startIndent = 16.dp)
                        FormFieldRow("每月还款日", repaymentDay, "1-28", true) { if (it.length <= 2) repaymentDay = it }
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.End) {
                            FilterPill("还款日 = 账单日 + 20 天", false, {
                                val bd = billingDay.toIntOrNull()?.coerceIn(1, 28) ?: 10
                                repaymentDay = (((bd + 19) % 28) + 1).toString()
                            })
                        }
                    }
                }
                EditorialCard {
                    LabeledSwitchRow("计入总净资产", "公积金或代管卡可关闭", includeInNetWorth, { includeInNetWorth = it })
                    HairlineDivider(startIndent = 16.dp)
                    LabeledSwitchRow("设为默认支付账户", "一句话记账未指定卡时默认使用", setAsDefault, { setAsDefault = it })
                    HairlineDivider(startIndent = 16.dp)
                    FormFieldRow("备注(选填)", accountNote, "如：工资卡 / 开户网点", false) { accountNote = it }
                }
                Spacer(Modifier.height(12.dp))
            }

            Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                GradientCtaButton(
                    label = "保存账户", enabled = alias.isNotBlank(), height = 54.dp, cornerRadius = 20.dp,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val iconKey = if (isLiabilityForm) "credit_card" else if (preset.group == InstitutionGroup.BANK) "bank" else "wallet"
                        onSave(
                            CreateAccountInput(
                                name = alias.trim(), subType = resolvedSubType,
                                initialBalance = Money.parse(balanceInput) ?: Money.ZERO,
                                cardLast4 = cardLast4.ifBlank { null }, creditLimit = Money.parse(limitInput),
                                billingDay = billingDay.toIntOrNull()?.coerceIn(1, 31),
                                repaymentDay = repaymentDay.toIntOrNull()?.coerceIn(1, 31),
                                includeInNetWorth = includeInNetWorth, iconKey = iconKey,
                                bankCode = preset.code, bankName = preset.shortName,
                                brandColorHex = preset.brandColorHex, accountNote = accountNote.ifBlank { null },
                                setAsDefault = setAsDefault,
                            )
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun BankPickRow(bank: BankPreset, onClick: () -> Unit) {
    val colors = LocalFolioColors.current
    Row(
        Modifier.fillMaxWidth().height(56.dp).clickable(onClick = onClick).padding(horizontal = 16.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        BankBadge(bank.monogram, bank.brandColor, size = 36.dp, fontSize = 15.sp, bankCode = bank.code)
        Column(Modifier.weight(1f)) {
            Text(bank.shortName, style = MaterialTheme.typography.bodyLarge, color = colors.inkPrimary)
            if (bank.fullName != bank.shortName) Text(bank.fullName, style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
        }
        Icon(FolioIcons.ChevronRight, null, Modifier.size(16.dp), colors.inkTertiary)
    }
}

@Composable
private fun FormFieldRow(label: String, value: String, placeholder: String, numeric: Boolean, onValueChange: (String) -> Unit) {
    val colors = LocalFolioColors.current
    Row(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
        Box(Modifier.width(180.dp), Alignment.CenterEnd) {
            if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
            BasicTextField(
                value = value, onValueChange = { if (!numeric || it.all { c -> c.isDigit() || c == '.' }) onValueChange(it) },
                singleLine = true, cursorBrush = SolidColor(colors.accent),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.inkPrimary, fontFeatureSettings = FolioTabularFeatures),
            )
        }
    }
}

@Composable
private fun AccountDetailSheet(
    account: AccountModel, transactions: List<TransactionItem>, masked: Boolean,
    onDismiss: () -> Unit, onReconcile: () -> Unit, onTransfer: () -> Unit, onRepay: () -> Unit,
) {
    val colors = LocalFolioColors.current
    val recent = remember(transactions) { transactions.take(8) }
    FolioBottomSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), Arrangement.spacedBy(14.dp)) {
            BankCardFace(account, masked)
            AccountActionBar(account, includeLedger = false, onReconcile = onReconcile, onTransfer = onTransfer, onRepay = onRepay)
            Text("本账户近期流水（${transactions.size} 笔）", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
            if (recent.isEmpty()) {
                EditorialCard(cornerRadius = 18.dp) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), Alignment.Center) {
                        Text("该账户暂无交易流水", style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
                    }
                }
            } else {
                EditorialCard {
                    recent.forEachIndexed { idx, tx ->
                        TransactionRow(tx, masked, onClick = {})
                        if (idx < recent.lastIndex) HairlineDivider(startIndent = 68.dp)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ReconcileAccountSheet(account: AccountModel, onDismiss: () -> Unit, onConfirm: (Money, String) -> Unit) {
    val colors = LocalFolioColors.current
    val isLiability = account.type == AccountType.LIABILITY
    val initialInput = remember(account) {
        (if (isLiability && account.balance.isNegative) account.balance.absolute else account.balance).formatPlainInput()
    }
    var actualInput by remember { mutableStateOf(initialInput) }
    var note by remember { mutableStateOf("") }
    val parsedActual = remember(actualInput, isLiability) {
        val m = Money.parse(actualInput) ?: return@remember null
        if (isLiability && m.isPositive) -m else m
    }
    val delta = remember(parsedActual, account.balance) { parsedActual?.let { it - account.balance } }

    FolioBottomSheet(onDismiss) {
        Text("对账校准 · ${account.displayName}", style = MaterialTheme.typography.headlineSmall, color = colors.inkPrimary)
        Text(
            "当前账面${if (isLiability) "待还" else "余额"} ${if (isLiability) account.balance.absolute.format() else account.balance.format()}，核对银行 App 填写实际金额即可自动生成平账分录（不污染收支统计）。",
            style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary,
        )
        EditorialCard(cornerRadius = 18.dp) {
            FormFieldRow(if (isLiability) "实际待还(正数)" else "当前实际余额", actualInput, "0.00", true) { actualInput = it }
            HairlineDivider(startIndent = 16.dp)
            FormFieldRow("校准说明(选填)", note, "如：与招行 App 核对", false) { note = it }
        }
        delta?.let { d ->
            Text(
                when { d.isZero -> "已与账面一致 ✓"; d.isPositive -> "差额 +${d.format()}（将生成平账记录）"; else -> "差额 ${d.format()}（将生成平账记录）" },
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = FolioTabularFeatures),
                color = if (d.isNegative) colors.expense else colors.income,
            )
        }
        GradientCtaButton(
            label = parsedActual?.let { "校准为 ${it.absolute.format()}" } ?: "确认校准",
            enabled = parsedActual != null, modifier = Modifier.fillMaxWidth(),
            onClick = { parsedActual?.let { onConfirm(it, note) } },
        )
        Spacer(Modifier.height(10.dp))
    }
}

package app.folio.ui.accounts

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import app.folio.core.ledger.DraftTransaction
import app.folio.core.ledger.Money
import app.folio.core.ledger.TransactionKind
import app.folio.data.repo.AccountModel
import app.folio.data.repo.TransactionItem
import app.folio.ui.FolioUiState
import app.folio.ui.components.*
import app.folio.ui.home.TransactionDetailSheet
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors

internal val ACCOUNTS_DIVIDER_INDENT = 64.dp

@Composable
fun AccountsScreen(
    state: FolioUiState,
    isActiveTab: Boolean,
    onToggleHide: () -> Unit,
    onReconcile: (String, Money, String) -> Unit,
    onOpenAddAccount: () -> Unit,
    onQuickIncome: (AccountModel) -> Unit,
    onQuickTransfer: (AccountModel) -> Unit,
    onQuickRepay: (AccountModel) -> Unit,
    onArchiveAccount: (AccountModel) -> Unit,
    onUnarchiveAccount: (AccountModel) -> Unit,
    onRenameAccount: (String, String) -> Unit,
    onDeleteTx: (String, String?) -> Unit,
    onUpdateTx: (DraftTransaction, List<String>, () -> Unit) -> Unit,
    onRefundTx: (TransactionItem, Money, String, String) -> Unit,
    onSettleReimburse: (TransactionItem, Money, String, String?) -> Unit,
    onSettleReimbursePartial: (TransactionItem, Money, String) -> Unit,
) {
    val colors = LocalFolioColors.current
    val listState = rememberLazyListState()
    val masked = state.prefs.hideAmounts

    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showEmptyContacts by remember { mutableStateOf(false) }
    var showArchivedSheet by remember { mutableStateOf(false) }
    var detailAccountId by remember { mutableStateOf<String?>(null) }
    var inspectingTx by remember { mutableStateOf<TransactionItem?>(null) }
    var reconcilingAccount by remember { mutableStateOf<AccountModel?>(null) }
    var renamingAccount by remember { mutableStateOf<AccountModel?>(null) }

    BackHandler(enabled = isActiveTab && showSearch) {
        showSearch = false
        searchQuery = ""
    }

    val (sections, hiddenEmptyContactsCount) = remember(state.accounts, searchQuery, showEmptyContacts) {
        buildPfmAccountSections(state.accounts, searchQuery, showEmptyContacts)
    }

    val detailAccount = remember(state.accounts, detailAccountId) {
        detailAccountId?.let { id -> state.accounts.firstOrNull { it.id == id } }
    }

    Box(Modifier.fillMaxSize().background(colors.canvas)) {
        CopilotImmersionHeader(listState = listState, backdropHeight = 256.dp)
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = FolioSpacing.dockBottomClearance),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.lg),
        ) {
            item(key = "header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(start = FolioSpacing.screenHorizontal, end = FolioSpacing.md, top = FolioSpacing.xs)
                        .heightIn(min = 48.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("资产", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                        ImmersionIconButton(
                            icon = FolioIcons.Search,
                            onClick = { showSearch = !showSearch; if (!showSearch) searchQuery = "" },
                            contentDescription = "搜索账户",
                            active = showSearch || searchQuery.isNotEmpty(),
                        )
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .pressScaleClickable(pressedScale = 0.92f, haptic = FolioHaptic.TICK, onClick = onOpenAddAccount),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.96f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(FolioIcons.Plus, "添加账户", Modifier.size(19.dp), Color(0xFF0A4DA2))
                            }
                        }
                    }
                }
            }

            if (showSearch) {
                item(key = "search") {
                    SearchBarBox(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        placeholder = "按账户名、银行或尾号搜索...",
                        modifier = Modifier.padding(horizontal = FolioSpacing.screenHorizontal),
                    )
                }
            }

            item(key = "networth") {
                Box(Modifier.padding(horizontal = FolioSpacing.screenHorizontal)) {
                    HeroSurfaceCard {
                        Column(modifier = Modifier.fillMaxWidth().padding(FolioSpacing.xl)) {
                            Box(Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text("净资产", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                                    Spacer(Modifier.height(FolioSpacing.xs))
                                    HeroAmountText(
                                        money = state.netWorth.netWorth,
                                        color = if (state.netWorth.netWorth.isNegative) colors.danger else colors.inkPrimary,
                                        masked = masked,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(colors.softSecondaryBg)
                                        .pressScaleClickable(pressedScale = 0.92f, haptic = FolioHaptic.TICK, onClick = onToggleHide),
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
                            Spacer(Modifier.height(FolioSpacing.lg))
                            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.md)) {
                                NetWorthSubTile("总资产", state.netWorth.totalAssets, colors.inkPrimary, masked, Modifier.weight(1f))
                                NetWorthSubTile(
                                    "总负债",
                                    state.netWorth.totalLiabilities,
                                    if (state.netWorth.totalLiabilities.isPositive) colors.warning else colors.inkPrimary,
                                    masked,
                                    Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            if (sections.isEmpty()) {
                item(key = "empty_accounts") {
                    Box(Modifier.padding(horizontal = FolioSpacing.screenHorizontal)) {
                        FolioCard {
                            MinimalEmptyState(
                                title = if (searchQuery.isNotBlank()) "未找到匹配的账户" else "暂无展示中的账户",
                                subtitle = if (searchQuery.isNotBlank()) "试试换个关键词，或查看已隐藏账户" else "添加储蓄卡、微信零钱或信用卡开始管理资产",
                                icon = FolioIcons.Assets,
                                actionLabel = if (searchQuery.isBlank()) "添加账户" else null,
                                onAction = if (searchQuery.isBlank()) onOpenAddAccount else null,
                            )
                        }
                    }
                }
            } else {
                items(sections, key = { "group_${it.kind.name}" }) { section ->
                    AccountGroupCard(
                        section = section,
                        masked = masked,
                        onAccountClick = { detailAccountId = it.id },
                        modifier = Modifier.padding(horizontal = FolioSpacing.screenHorizontal),
                    )
                }
            }

            if (hiddenEmptyContactsCount > 0 || showEmptyContacts || state.archivedAccounts.isNotEmpty()) {
                item(key = "secondary_controls") {
                    Box(Modifier.padding(horizontal = FolioSpacing.screenHorizontal)) {
                        FolioCard {
                            val showContactsRow = hiddenEmptyContactsCount > 0 || showEmptyContacts
                            if (showContactsRow) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .pressScaleClickable(pressedScale = 0.985f, haptic = FolioHaptic.TICK) {
                                            showEmptyContacts = !showEmptyContacts
                                        }
                                        .padding(horizontal = FolioSpacing.lg),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        if (showEmptyContacts) "隐藏空余额的借贷与往来" else "借贷与往来",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.inkSecondary,
                                    )
                                    Text(
                                        if (showEmptyContacts) "收起" else "暂无余额 · 展开 ($hiddenEmptyContactsCount)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.inkTertiary,
                                    )
                                }
                            }
                            if (showContactsRow && state.archivedAccounts.isNotEmpty()) {
                                HairlineDivider(startIndent = FolioSpacing.lg)
                            }
                            if (state.archivedAccounts.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
                                        .pressScaleClickable(pressedScale = 0.985f, haptic = FolioHaptic.TICK) {
                                            showArchivedSheet = true
                                        }
                                        .padding(horizontal = FolioSpacing.lg),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
                                    ) {
                                        Icon(FolioIcons.EyeOff, null, Modifier.size(16.dp), colors.inkTertiary)
                                        Text("已隐藏账户", style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            "${state.archivedAccounts.size} 个",
                                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures),
                                            color = colors.inkTertiary,
                                        )
                                        Icon(FolioIcons.ChevronRight, null, Modifier.size(15.dp), colors.inkTertiary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    detailAccount?.let { acc ->
        val cardTx = remember(state.allTransactions, acc.id) {
            state.allTransactions.filter { tx -> tx.kind != TransactionKind.ADJUST && tx.postings.any { it.accountId == acc.id } }
        }
        AccountDetailSheet(
            account = acc,
            transactions = cardTx,
            masked = masked,
            onDismiss = { detailAccountId = null },
            onEditBalance = { detailAccountId = null; reconcilingAccount = acc },
            onRecordIncome = { detailAccountId = null; onQuickIncome(acc) },
            onTransfer = { detailAccountId = null; onQuickTransfer(acc) },
            onRepay = { detailAccountId = null; onQuickRepay(acc) },
            onRename = { detailAccountId = null; renamingAccount = acc },
            onArchive = { detailAccountId = null; onArchiveAccount(acc) },
            onInspectTx = { tx -> inspectingTx = tx },
        )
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

    reconcilingAccount?.let { acc ->
        ReconcileAccountSheet(
            account = acc,
            onDismiss = { reconcilingAccount = null },
            onConfirm = { actual, note -> onReconcile(acc.id, actual, note); reconcilingAccount = null },
        )
    }

    renamingAccount?.let { acc ->
        RenameAccountSheet(
            account = acc,
            onDismiss = { renamingAccount = null },
            onConfirm = { newName -> onRenameAccount(acc.id, newName); renamingAccount = null },
        )
    }

    if (showArchivedSheet) {
        ArchivedAccountsSheet(
            archivedAccounts = state.archivedAccounts,
            masked = masked,
            onDismiss = { showArchivedSheet = false },
            onUnarchive = onUnarchiveAccount,
        )
    }
}

@Composable
private fun AccountGroupCard(
    section: AccountGroupSection,
    masked: Boolean,
    onAccountClick: (AccountModel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                section.kind.title,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.inkSecondary,
            )
            AmountText(
                money = section.subtotal,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (section.isLiabilityGroup && section.subtotal.isPositive) colors.warning else colors.inkSecondary,
                masked = masked,
            )
        }
        FolioCard {
            section.accounts.forEachIndexed { idx, acc ->
                PfmAccountRow(acc, masked) { onAccountClick(acc) }
                if (idx < section.accounts.lastIndex) HairlineDivider(startIndent = ACCOUNTS_DIVIDER_INDENT)
            }
        }
    }
}

@Composable
private fun NetWorthSubTile(label: String, money: Money, color: Color, masked: Boolean, modifier: Modifier = Modifier) {
    val colors = LocalFolioColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(FolioRadii.heroInner))
            .background(colors.surfaceSubtle)
            .padding(horizontal = FolioSpacing.md, vertical = FolioSpacing.md),
        verticalArrangement = Arrangement.spacedBy(FolioSpacing.xs),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
        AmountText(money, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp), color = color, masked = masked)
    }
}

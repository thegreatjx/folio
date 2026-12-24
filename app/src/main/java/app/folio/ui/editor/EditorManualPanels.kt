package app.folio.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.DraftTransaction
import app.folio.core.ledger.LedgerEngine
import app.folio.core.ledger.Money
import app.folio.core.ledger.ParsedEntryKind
import app.folio.core.ledger.ParserAccountHint
import app.folio.core.ledger.ParserCategoryHint
import app.folio.data.db.SeedData
import app.folio.data.repo.AccountModel
import app.folio.data.repo.SystemAccountResolver
import app.folio.ui.components.CategoryBadge
import app.folio.ui.components.FilterPill
import app.folio.ui.components.FolioHaptic
import app.folio.ui.components.LabeledFieldRow
import app.folio.ui.components.pressScaleClickable
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.LocalFolioColors

internal enum class EditorTab(val label: String) { EXPENSE("支出"), INCOME("收入"), TRANSFER("转账"), SPECIAL("往来") }

internal enum class SpecialAction(val label: String, val iconKey: String, val entryKind: ParsedEntryKind) {
    REPAYMENT("还信用卡", "credit_card", ParsedEntryKind.REPAYMENT),
    REIMBURSE("报销垫付", "receipt", ParsedEntryKind.REIMBURSE),
    LEND("借出", "hand_coins", ParsedEntryKind.LEND),
    BORROW("借入", "arrows_left_right", ParsedEntryKind.BORROW),
    AA("AA 分摊", "users", ParsedEntryKind.AA),
}

@Immutable
internal class EditorCatalog(
    val ledgerId: String,
    val fundingAccounts: List<AccountModel>,
    val assetAccounts: List<AccountModel>,
    val liabilityAccounts: List<AccountModel>,
    val expenseCategories: List<AccountModel>,
    val incomeCategories: List<AccountModel>,
    val subcategoriesByParent: Map<String, List<AccountModel>>,
    val accountMap: Map<String, AccountModel>,
    val reimburseAccId: String?,
    val lendAccId: String?,
    val borrowAccId: String?,
    val feeCatId: String?,
    val parserAccountHints: List<ParserAccountHint>,
    val parserCategoryHints: List<ParserCategoryHint>,
)

internal fun buildEditorCatalog(
    accounts: List<AccountModel>,
    ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
): EditorCatalog {
    val funding = accounts.filter {
        (it.type == AccountType.ASSET || it.type == AccountType.LIABILITY) &&
            it.subType != AccountSubType.RECEIVABLE && it.subType != AccountSubType.PAYABLE
    }
    val assets = accounts.filter { it.type == AccountType.ASSET && it.subType != AccountSubType.RECEIVABLE }
    val liabilities = accounts.filter { it.type == AccountType.LIABILITY && it.subType != AccountSubType.PAYABLE }
    val expCatsAll = accounts.filter { it.type == AccountType.EXPENSE }
    val incCatsAll = accounts.filter { it.type == AccountType.INCOME }
    val expCats = expCatsAll.filter { it.parentId == null }.sortedBy { it.sortOrder }
    val incCats = incCatsAll.filter { it.parentId == null }.sortedBy { it.sortOrder }
    val subCats = (expCatsAll + incCatsAll).filter { it.parentId != null }.sortedBy { it.sortOrder }
    val expSubs = subCats.filter { it.type == AccountType.EXPENSE }
    val incSubs = subCats.filter { it.type == AccountType.INCOME }
    return EditorCatalog(
        ledgerId = ledgerId,
        fundingAccounts = funding,
        assetAccounts = assets,
        liabilityAccounts = liabilities,
        expenseCategories = expCats,
        incomeCategories = incCats,
        subcategoriesByParent = subCats.groupBy { it.parentId.orEmpty() },
        accountMap = accounts.associateBy { it.id },
        reimburseAccId = SystemAccountResolver.resolveReimburseAccountId(accounts, ledgerId),
        lendAccId = SystemAccountResolver.resolveLendAccountId(accounts, ledgerId),
        borrowAccId = SystemAccountResolver.resolveBorrowAccountId(accounts, ledgerId),
        feeCatId = SystemAccountResolver.resolveFeeCategoryId(accounts, ledgerId),
        parserAccountHints = funding.map { ParserAccountHint(it.id, it.name, it.bankName, it.cardLast4, it.type == AccountType.LIABILITY) },
        parserCategoryHints = expCats.map { ParserCategoryHint(it.id, it.name, false) } +
            incCats.map { ParserCategoryHint(it.id, it.name, true) } +
            expSubs.map { ParserCategoryHint(it.id, it.name, false) } +
            incSubs.map { ParserCategoryHint(it.id, it.name, true) },
    )
}

@Composable
internal fun EditorCategoryGrid(
    categories: List<AccountModel>,
    selectedCatId: String,
    accountMap: Map<String, AccountModel> = emptyMap(),
    onSelect: (String) -> Unit,
) {
    val colors = LocalFolioColors.current
    LazyVerticalGrid(
        columns = GridCells.Fixed(5),
        modifier = Modifier.fillMaxSize().padding(horizontal = FolioSpacing.md, vertical = FolioSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(FolioSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(FolioSpacing.md),
    ) {
        items(categories, key = { it.id }) { cat ->
            val isSel = cat.id == selectedCatId || accountMap[selectedCatId]?.parentId == cat.id
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(FolioRadii.control))
                    .pressScaleClickable(pressedScale = 0.94f, haptic = FolioHaptic.TICK) { onSelect(cat.id) }
                    .padding(vertical = FolioSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CategoryBadge(iconKey = cat.iconKey, selected = isSel, size = 44.dp, iconSize = 22.dp)
                Text(
                    text = cat.name,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal),
                    color = if (isSel) colors.inkPrimary else colors.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun EditorSubcategoryStrip(
    parent: AccountModel,
    subcategories: List<AccountModel>,
    selectedCatId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = FolioSpacing.md,
) {
    val colors = LocalFolioColors.current
    val parentColor = colors.categoryColor(parent.iconKey)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = horizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EditorSubChip("全部${parent.name}", parent.iconKey, selectedCatId == parent.id, parentColor) { onSelect(parent.id) }
        subcategories.forEach { sub ->
            EditorSubChip(sub.name, sub.iconKey, selectedCatId == sub.id, parentColor) { onSelect(sub.id) }
        }
    }
}

@Composable
private fun EditorSubChip(
    label: String,
    iconKey: String,
    selected: Boolean,
    parentColor: Color,
    onClick: () -> Unit,
) {
    val colors = LocalFolioColors.current
    Row(
        modifier = Modifier
            .height(32.dp)
            .clip(CircleShape)
            .background(if (selected) parentColor.copy(alpha = if (colors.isDark) 0.22f else 0.12f) else colors.surfaceSubtle)
            .border(1.dp, if (selected) parentColor.copy(alpha = 0.6f) else colors.hairline, CircleShape)
            .pressScaleClickable(pressedScale = 0.95f, haptic = FolioHaptic.TICK, onClick = onClick)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(FolioIcons.forKey(iconKey), null, Modifier.size(14.dp), tint = if (selected) parentColor else parentColor.copy(alpha = 0.85f))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.5.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
            color = if (selected) parentColor else colors.inkSecondary,
            maxLines = 1,
        )
    }
}

@Composable
internal fun EditorTransferPanel(
    fundingAccounts: List<AccountModel>,
    primaryAccountId: String,
    targetAccountId: String,
    extraFeeInput: String,
    onPrimaryChange: (String) -> Unit,
    onTargetChange: (String) -> Unit,
    onSwap: () -> Unit,
    onExtraFeeChange: (String) -> Unit,
) {
    val toCandidates = remember(fundingAccounts, primaryAccountId) { fundingAccounts.filter { it.id != primaryAccountId } }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
        Arrangement.spacedBy(FolioSpacing.md),
    ) {
        AccountPickerRow("转出", fundingAccounts, primaryAccountId, onPrimaryChange)
        Box(Modifier.fillMaxWidth(), Alignment.Center) {
            FilterPill("交换账户", true, onSwap, leadingIcon = FolioIcons.Swap)
        }
        AccountPickerRow("转入", toCandidates, targetAccountId, onTargetChange)
        LabeledFieldRow("手续费(选填)", extraFeeInput, onExtraFeeChange, "如微信提现 1.00", numericOnly = true)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EditorSpecialPanel(
    specialAction: SpecialAction,
    fundingAccounts: List<AccountModel>,
    assetAccounts: List<AccountModel>,
    liabilityAccounts: List<AccountModel>,
    primaryAccountId: String,
    targetAccountId: String,
    exprProvider: () -> String,
    aaPeopleCount: Int,
    onSelectAction: (SpecialAction) -> Unit,
    onPrimaryChange: (String) -> Unit,
    onTargetChange: (String) -> Unit,
    onFillRepayment: (Money) -> Unit,
    onAaPeopleChange: (Int) -> Unit,
    expenseCategories: List<AccountModel> = emptyList(),
    subcategoriesByParent: Map<String, List<AccountModel>> = emptyMap(),
    selectedExpenseCatId: String = "",
    onExpenseCatChange: (String) -> Unit = {},
) {
    val initialAaParentId = selectedExpenseCatId.takeIf { id -> expenseCategories.any { it.id == id } }
        ?: subcategoriesByParent.entries.firstOrNull { (_, subs) -> subs.any { it.id == selectedExpenseCatId } }?.key
        ?: expenseCategories.firstOrNull()?.id.orEmpty()
    var activeAaParentId by remember(selectedExpenseCatId, expenseCategories) { mutableStateOf(initialAaParentId) }
    val colors = LocalFolioColors.current
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
        Arrangement.spacedBy(FolioSpacing.md),
    ) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(FolioSpacing.sm)) {
            SpecialAction.entries.forEach { act ->
                FilterPill(act.label, specialAction == act, { onSelectAction(act) }, leadingIcon = FolioIcons.forKey(act.iconKey))
            }
        }
        when (specialAction) {
            SpecialAction.REPAYMENT -> {
                val dest = liabilityAccounts.firstOrNull { it.id == targetAccountId }
                val owed = dest?.owedAmount ?: Money.ZERO
                AccountPickerRow("付款卡", assetAccounts, primaryAccountId, onPrimaryChange)
                AccountPickerRow("还入", liabilityAccounts, targetAccountId, onTargetChange)
                if (liabilityAccounts.isEmpty()) {
                    Text("暂无信用卡或负债账户，请先在资产页添加后再还款。", style = MaterialTheme.typography.labelSmall, color = colors.danger)
                }
                if (owed.isPositive) FilterPill("一键填入本期应还 ${owed.format()}", true, { onFillRepayment(owed) })
            }
            SpecialAction.REIMBURSE -> {
                AccountPickerRow("垫付账户", fundingAccounts, primaryAccountId, onPrimaryChange)
                Text("垫付金额暂记在「待报销」中，报销入账前不计入个人日常支出。", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
            }
            SpecialAction.LEND -> {
                AccountPickerRow("借出账户", assetAccounts, primaryAccountId, onPrimaryChange)
                Text("在下方备注填写对方姓名，收回时支持跨卡入账。", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
            }
            SpecialAction.BORROW -> AccountPickerRow("入账账户", assetAccounts, primaryAccountId, onPrimaryChange)
            SpecialAction.AA -> {
                AccountPickerRow("付款账户", fundingAccounts, primaryAccountId, onPrimaryChange)
                Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.xs)) {
                    Text("支出分类", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        expenseCategories.forEach { cat ->
                            FilterPill(cat.name, activeAaParentId == cat.id, {
                                activeAaParentId = cat.id
                                onExpenseCatChange(cat.id)
                            })
                        }
                    }
                    val activeParent = expenseCategories.firstOrNull { it.id == activeAaParentId }
                    val activeSubs = activeParent?.let { subcategoriesByParent[it.id] }.orEmpty()
                    if (activeParent != null && activeSubs.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterPill("全部${activeParent.name}", selectedExpenseCatId == activeParent.id, { onExpenseCatChange(activeParent.id) })
                            activeSubs.forEach { sub ->
                                FilterPill(sub.name, selectedExpenseCatId == sub.id, { onExpenseCatChange(sub.id) })
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    val expr = exprProvider()
                    val evaluated = remember(expr) { app.folio.core.ledger.CalculatorEvaluator.evaluate(expr) }
                    val sharePreview = evaluated?.let { Money(it.minor / aaPeopleCount.coerceAtLeast(2)) }
                    Column {
                        Text("平摊人数：$aaPeopleCount 人", style = MaterialTheme.typography.titleSmall, color = colors.inkPrimary)
                        if (sharePreview != null && sharePreview.isPositive) {
                            Text("我承担 ${sharePreview.format()}，其余自动挂应收", style = MaterialTheme.typography.labelSmall, color = colors.accent)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                        FilterPill("－", false, { if (aaPeopleCount > 2) onAaPeopleChange(aaPeopleCount - 1) })
                        FilterPill("＋", true, { if (aaPeopleCount < 20) onAaPeopleChange(aaPeopleCount + 1) })
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountPickerRow(label: String, accounts: List<AccountModel>, selectedId: String, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = LocalFolioColors.current.inkTertiary, modifier = Modifier.padding(end = 2.dp))
        accounts.forEach { acc -> FilterPill(acc.displayName, acc.id == selectedId, { onSelect(acc.id) }) }
    }
}

internal fun EditorCatalog.buildEditorDraft(
    kind: ParsedEntryKind,
    amount: Money,
    ts: Long,
    accId: String,
    toAccId: String?,
    catId: String?,
    selectedExpenseCatId: String,
    selectedIncomeCatId: String,
    entryNote: String,
    entryDiscount: Money = Money.ZERO,
    fee: Money = Money.ZERO,
    aaPeople: Int = 2,
): DraftTransaction {
    fun checkFunding(id: String, label: String) {
        if (fundingAccounts.none { it.id == id }) throw IllegalArgumentException("${label}无效或不存在，请重新选择账户")
    }
    fun expCategory(): String = (catId ?: selectedExpenseCatId).takeIf { id -> id.isNotBlank() && accountMap[id]?.type == AccountType.EXPENSE }
        ?: throw IllegalArgumentException("请选择有效的支出分类")
    val target = toAccId?.takeIf { it.isNotBlank() }
    return when (kind) {
        ParsedEntryKind.EXPENSE -> {
            checkFunding(accId, "付款账户")
            LedgerEngine.expense(ledgerId, ts, accId, expCategory(), amount, discount = entryDiscount, note = entryNote)
        }
        ParsedEntryKind.INCOME -> {
            checkFunding(accId, "入账账户")
            val incCat = (catId ?: selectedIncomeCatId).takeIf { id -> id.isNotBlank() && accountMap[id]?.type == AccountType.INCOME }
                ?: throw IllegalArgumentException("请选择有效的收入分类")
            LedgerEngine.income(ledgerId, ts, accId, incCat, amount, note = entryNote)
        }
        ParsedEntryKind.TRANSFER -> {
            checkFunding(accId, "转出账户")
            val dest = target?.takeIf { id -> id != accId && fundingAccounts.any { it.id == id } }
                ?: throw IllegalArgumentException("请选择转入账户（需与转出账户不同）")
            LedgerEngine.transfer(ledgerId, ts, accId, dest, amount, fee, feeCatId, true, note = entryNote)
        }
        ParsedEntryKind.REPAYMENT -> {
            if (assetAccounts.none { it.id == accId }) throw IllegalArgumentException("还款付款来源无效，请选择资产账户付款卡")
            val dest = target?.takeIf { id -> liabilityAccounts.any { it.id == id } }
                ?: throw IllegalArgumentException("请选择要还款的信用卡或负债账户")
            LedgerEngine.creditRepayment(ledgerId, ts, accId, dest, amount, note = entryNote)
        }
        ParsedEntryKind.REFUND -> {
            checkFunding(accId, "退款入账账户")
            LedgerEngine.refund(ledgerId, ts, accId, expCategory(), amount, note = entryNote.ifBlank { "消费退款" })
        }
        ParsedEntryKind.REIMBURSE -> {
            checkFunding(accId, "垫付账户")
            LedgerEngine.reimburseAdvance(ledgerId, ts, accId, reimburseAccId ?: error("缺少待报销账户"), amount, note = entryNote)
        }
        ParsedEntryKind.LEND -> {
            checkFunding(accId, "借出账户")
            LedgerEngine.debtLend(ledgerId, ts, accId, lendAccId ?: error("缺少借出应收账户"), amount, entryNote.ifBlank { null }, entryNote)
        }
        ParsedEntryKind.BORROW -> {
            checkFunding(accId, "入账账户")
            LedgerEngine.debtBorrow(ledgerId, ts, accId, borrowAccId ?: error("缺少借入应付账户"), amount, entryNote.ifBlank { null }, entryNote)
        }
        ParsedEntryKind.AA -> {
            checkFunding(accId, "付款账户")
            val rec = lendAccId ?: error("缺少应收账户")
            val cnt = aaPeople.coerceAtLeast(2)
            val myShare = Money(amount.minor / cnt)
            LedgerEngine.aaSplit(ledgerId, ts, accId, expCategory(), amount, myShare, listOf(rec to (amount - myShare)), note = entryNote.ifBlank { "${cnt}人AA分摊" })
        }
    }
}

package app.folio.ui.editor

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
    val fundingAccounts: List<AccountModel>,
    val assetAccounts: List<AccountModel>,
    val liabilityAccounts: List<AccountModel>,
    val expenseCategories: List<AccountModel>,
    val incomeCategories: List<AccountModel>,
    val accountMap: Map<String, AccountModel>,
    val reimburseAccId: String?,
    val lendAccId: String?,
    val borrowAccId: String?,
    val feeCatId: String?,
    val parserAccountHints: List<ParserAccountHint>,
    val parserCategoryHints: List<ParserCategoryHint>,
)

internal fun buildEditorCatalog(accounts: List<AccountModel>): EditorCatalog {
    val funding = accounts.filter {
        (it.type == AccountType.ASSET || it.type == AccountType.LIABILITY) &&
            it.subType != AccountSubType.RECEIVABLE && it.subType != AccountSubType.PAYABLE
    }
    val assets = accounts.filter { it.type == AccountType.ASSET && it.subType != AccountSubType.RECEIVABLE }
    val liabilities = accounts.filter { it.type == AccountType.LIABILITY && it.subType != AccountSubType.PAYABLE }
    val expCats = accounts.filter { it.type == AccountType.EXPENSE }
    val incCats = accounts.filter { it.type == AccountType.INCOME }
    return EditorCatalog(
        funding, assets, liabilities, expCats, incCats, accounts.associateBy { it.id },
        (accounts.firstOrNull { it.id == SeedData.ACC_REIMBURSE } ?: accounts.firstOrNull { it.subType == AccountSubType.RECEIVABLE })?.id,
        (accounts.firstOrNull { it.id == SeedData.ACC_LEND } ?: accounts.firstOrNull { it.subType == AccountSubType.RECEIVABLE })?.id,
        (accounts.firstOrNull { it.id == SeedData.ACC_BORROW } ?: accounts.firstOrNull { it.subType == AccountSubType.PAYABLE })?.id,
        (accounts.firstOrNull { it.id == SeedData.CAT_EXP_FEE } ?: expCats.lastOrNull())?.id,
        funding.map { ParserAccountHint(it.id, it.name, it.bankName, it.cardLast4, it.type == AccountType.LIABILITY) },
        expCats.map { ParserCategoryHint(it.id, it.name, false) } + incCats.map { ParserCategoryHint(it.id, it.name, true) },
    )
}

@Composable
internal fun EditorCategoryGrid(
    categories: List<AccountModel>,
    selectedCatId: String,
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
            val isSel = cat.id == selectedCatId
            val bgColor by animateColorAsState(if (isSel) colors.categoryColor(cat.iconKey) else colors.surfaceSubtle, label = "category_tile_bg")
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(FolioRadii.control))
                    .pressScaleClickable(pressedScale = 0.94f, haptic = FolioHaptic.TICK) { onSelect(cat.id) }
                    .padding(vertical = FolioSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(FolioRadii.cardInner)).background(bgColor),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(FolioIcons.forKey(cat.iconKey), null, Modifier.size(22.dp), tint = if (isSel) Color.White else colors.inkSecondary)
                }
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
) {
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
                val dest = liabilityAccounts.firstOrNull { it.id == targetAccountId } ?: liabilityAccounts.firstOrNull()
                val owed = dest?.owedAmount ?: Money.ZERO
                AccountPickerRow("付款卡", assetAccounts, primaryAccountId, onPrimaryChange)
                AccountPickerRow("还入", liabilityAccounts.ifEmpty { fundingAccounts }, targetAccountId, onTargetChange)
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
    fallbackTargetAccountId: String,
    entryNote: String,
    entryDiscount: Money = Money.ZERO,
    fee: Money = Money.ZERO,
    aaPeople: Int = 2,
): DraftTransaction = when (kind) {
    ParsedEntryKind.EXPENSE -> LedgerEngine.expense(SeedData.DEFAULT_LEDGER_ID, ts, accId, catId ?: selectedExpenseCatId, amount, discount = entryDiscount, note = entryNote)
    ParsedEntryKind.INCOME -> LedgerEngine.income(SeedData.DEFAULT_LEDGER_ID, ts, accId, catId ?: selectedIncomeCatId, amount, note = entryNote)
    ParsedEntryKind.TRANSFER -> LedgerEngine.transfer(SeedData.DEFAULT_LEDGER_ID, ts, accId, toAccId ?: fundingAccounts.firstOrNull { it.id != accId }?.id ?: accId, amount, fee, feeCatId, true, note = entryNote)
    ParsedEntryKind.REPAYMENT -> LedgerEngine.creditRepayment(SeedData.DEFAULT_LEDGER_ID, ts, assetAccounts.firstOrNull { it.id == accId }?.id ?: assetAccounts.firstOrNull()?.id ?: accId, toAccId ?: liabilityAccounts.firstOrNull()?.id ?: fallbackTargetAccountId, amount, note = entryNote)
    ParsedEntryKind.REFUND -> LedgerEngine.refund(SeedData.DEFAULT_LEDGER_ID, ts, accId, catId ?: selectedExpenseCatId, amount, note = entryNote.ifBlank { "消费退款" })
    ParsedEntryKind.REIMBURSE -> LedgerEngine.reimburseAdvance(SeedData.DEFAULT_LEDGER_ID, ts, accId, reimburseAccId ?: error("缺少待报销账户"), amount, note = entryNote)
    ParsedEntryKind.LEND -> LedgerEngine.debtLend(SeedData.DEFAULT_LEDGER_ID, ts, accId, lendAccId ?: error("缺少借出应收账户"), amount, entryNote.ifBlank { null }, entryNote)
    ParsedEntryKind.BORROW -> LedgerEngine.debtBorrow(SeedData.DEFAULT_LEDGER_ID, ts, accId, borrowAccId ?: error("缺少借入应付账户"), amount, entryNote.ifBlank { null }, entryNote)
    ParsedEntryKind.AA -> {
        val rec = lendAccId ?: error("缺少应收账户")
        val cnt = aaPeople.coerceAtLeast(2)
        val myShare = Money(amount.minor / cnt)
        LedgerEngine.aaSplit(SeedData.DEFAULT_LEDGER_ID, ts, accId, catId ?: selectedExpenseCatId, amount, myShare, listOf(rec to (amount - myShare)), note = entryNote.ifBlank { "${cnt}人AA分摊" })
    }
}

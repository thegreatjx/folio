package app.folio.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.CalculatorEvaluator
import app.folio.core.ledger.DraftTransaction
import app.folio.core.ledger.LedgerEngine
import app.folio.core.ledger.Money
import app.folio.core.ledger.ParsedEntry
import app.folio.core.ledger.ParsedEntryKind
import app.folio.core.ledger.ParsedField
import app.folio.core.ledger.ParserAccountHint
import app.folio.core.ledger.ParserCategoryHint
import app.folio.core.ledger.PaymentChannel
import app.folio.core.ledger.SmartInputParser
import app.folio.data.db.SeedData
import app.folio.data.prefs.ComposerMode
import app.folio.data.repo.AccountModel
import app.folio.ui.components.AmountText
import app.folio.ui.components.CalculatorKeypad
import app.folio.ui.components.CategoryBadge
import app.folio.ui.components.EditorialCard
import app.folio.ui.components.EditorialSegmentedBar
import app.folio.ui.components.FilterPill
import app.folio.ui.components.HairlineDivider
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private enum class EditorTab(val label: String) {
    EXPENSE("支出"),
    INCOME("收入"),
    TRANSFER("转账"),
    SPECIAL("往来"),
}

private enum class SpecialAction(val label: String, val subtitle: String, val iconKey: String) {
    REPAYMENT("还信用卡", "冲减欠款不重复算支出", "credit_card"),
    REIMBURSE("报销垫付", "挂账待报销不虚增支出", "receipt"),
    LEND("借出", "记录对方欠款随时回收", "hand_coins"),
    BORROW("借入", "记录应还借款清清楚楚", "arrows_left_right"),
    AA("AA 分摊", "按人数自动算自己那份", "users"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransactionEditorSheet(
    accounts: List<AccountModel>,
    defaultAccountId: String,
    defaultChannel: PaymentChannel,
    initialMode: ComposerMode,
    seenQuickSamples: Boolean,
    initialTabOverride: Int? = null,
    initialSpecialAction: String? = null,
    initialAccountOverride: String? = null,
    initialDateOverride: LocalDate? = null,
    onModeChanged: (ComposerMode) -> Unit,
    onQuickSampleUsed: () -> Unit,
    onDismiss: () -> Unit,
    onCommit: (
        drafts: List<DraftTransaction>,
        rememberAccountId: String?,
        rememberChannel: PaymentChannel?,
        summaryText: String,
        closeAfter: Boolean,
    ) -> Unit,
) {
    val colors = LocalFolioColors.current
    val haptic = LocalHapticFeedback.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val textFocusRequester = remember { FocusRequester() }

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
    val liabilityAccounts = remember(accounts) {
        accounts.filter { it.type == AccountType.LIABILITY && it.subType != AccountSubType.PAYABLE }
    }
    val expenseCategories = remember(accounts) {
        accounts.filter { it.type == AccountType.EXPENSE }
    }
    val incomeCategories = remember(accounts) {
        accounts.filter { it.type == AccountType.INCOME }
    }
    val reimburseAccount = remember(accounts) {
        accounts.firstOrNull { it.id == SeedData.ACC_REIMBURSE }
            ?: accounts.firstOrNull { it.subType == AccountSubType.RECEIVABLE }
    }
    val lendAccount = remember(accounts) {
        accounts.firstOrNull { it.id == SeedData.ACC_LEND }
            ?: accounts.firstOrNull { it.subType == AccountSubType.RECEIVABLE }
    }
    val borrowAccount = remember(accounts) {
        accounts.firstOrNull { it.id == SeedData.ACC_BORROW }
            ?: accounts.firstOrNull { it.subType == AccountSubType.PAYABLE }
    }
    val feeCategory = remember(accounts) {
        accounts.firstOrNull { it.id == SeedData.CAT_EXP_FEE } ?: expenseCategories.lastOrNull()
    }

    val parserAccountHints = remember(fundingAccounts) {
        fundingAccounts.map {
            ParserAccountHint(
                id = it.id,
                name = it.name,
                bankName = it.bankName,
                cardLast4 = it.cardLast4,
                isLiability = it.type == AccountType.LIABILITY,
            )
        }
    }
    val parserCategoryHints = remember(expenseCategories, incomeCategories) {
        expenseCategories.map { ParserCategoryHint(it.id, it.name, false) } +
            incomeCategories.map { ParserCategoryHint(it.id, it.name, true) }
    }

    var selectedTabIndex by remember { mutableIntStateOf(initialTabOverride ?: 0) }
    val currentTab = EditorTab.entries[selectedTabIndex]
    var composerMode by remember {
        mutableStateOf(
            if (initialTabOverride != null || initialDateOverride != null) ComposerMode.KEYPAD else initialMode
        )
    }
    var specialAction by remember {
        mutableStateOf(
            when (initialSpecialAction) {
                "REPAYMENT" -> SpecialAction.REPAYMENT
                "REIMBURSE" -> SpecialAction.REIMBURSE
                "LEND" -> SpecialAction.LEND
                "BORROW" -> SpecialAction.BORROW
                "AA" -> SpecialAction.AA
                else -> SpecialAction.REPAYMENT
            }
        )
    }

    // Smart text input state
    var smartText by remember { mutableStateOf("") }
    val parsedEntries = remember { mutableStateListOf<ParsedEntry>() }
    var expandedMultiIdx by remember { mutableIntStateOf(0) }
    var micHintVisible by remember { mutableStateOf(false) }
    var savedBannerText by remember { mutableStateOf<String?>(null) }
    var editingChipField by remember { mutableStateOf<Pair<Int, String>?>(null) } // (entryIdx, "cat"|"acc"|"date")

    // Classic keypad state
    var expr by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var extraFeeInput by remember { mutableStateOf("") }
    var discountInput by remember { mutableStateOf("") }
    var aaPeopleCount by remember { mutableIntStateOf(2) }
    val initialDayOffset = remember(initialDateOverride) {
        initialDateOverride?.let {
            java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), it).toInt()
        } ?: 0
    }
    var dayOffset by remember(initialDayOffset) { mutableIntStateOf(initialDayOffset) }
    var selectedExpenseCatId by remember(expenseCategories) {
        mutableStateOf(expenseCategories.firstOrNull()?.id ?: "")
    }
    var selectedIncomeCatId by remember(incomeCategories) {
        mutableStateOf(incomeCategories.firstOrNull()?.id ?: "")
    }
    var primaryAccountId by remember(fundingAccounts, defaultAccountId, initialAccountOverride) {
        mutableStateOf(
            initialAccountOverride?.takeIf { id -> fundingAccounts.any { it.id == id } }
                ?: fundingAccounts.firstOrNull { it.id == defaultAccountId }?.id
                ?: fundingAccounts.firstOrNull()?.id
                ?: ""
        )
    }
    var targetAccountId by remember(fundingAccounts, liabilityAccounts, initialAccountOverride) {
        mutableStateOf(
            if (initialSpecialAction == "REPAYMENT" && initialAccountOverride != null) {
                initialAccountOverride
            } else {
                liabilityAccounts.firstOrNull()?.id
                    ?: fundingAccounts.firstOrNull { it.id != primaryAccountId }?.id
                    ?: fundingAccounts.firstOrNull()?.id
                    ?: ""
            }
        )
    }
    var selectedChannel by remember(defaultChannel) { mutableStateOf(defaultChannel) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(composerMode) {
        if (composerMode == ComposerMode.TEXT) {
            delay(175L)
            runCatching { textFocusRequester.requestFocus() }
            keyboardController?.show()
        } else {
            keyboardController?.hide()
        }
    }

    // Fade out floating "saved" capsule for 再记一笔
    LaunchedEffect(savedBannerText) {
        if (savedBannerText != null) {
            delay(1300L)
            savedBannerText = null
        }
    }

    LaunchedEffect(micHintVisible) {
        if (micHintVisible) {
            delay(2500L)
            micHintVisible = false
        }
    }

    // 120ms debounced local NLP parsing
    LaunchedEffect(smartText, parserAccountHints, parserCategoryHints, primaryAccountId) {
        if (smartText.isBlank()) {
            parsedEntries.clear()
            return@LaunchedEffect
        }
        delay(120L)
        val parsed = withContext(Dispatchers.Default) {
            SmartInputParser.parse(
                input = smartText,
                accounts = parserAccountHints,
                categories = parserCategoryHints,
                defaultAccountId = primaryAccountId,
            )
        }
        parsedEntries.clear()
        parsedEntries.addAll(parsed)
        editingChipField = null
    }

    val evaluated = remember(expr) { CalculatorEvaluator.evaluate(expr) }
    val hasOperator = remember(expr) {
        expr.drop(1).any { it == '+' || it == '-' || it == '×' || it == '÷' }
    }
    val chosenDate = remember(dayOffset) { LocalDate.now().plusDays(dayOffset.toLong()) }

    fun localDateToMillis(d: LocalDate): Long =
        if (d == LocalDate.now()) {
            System.currentTimeMillis()
        } else {
            d.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }

    fun buildDraftFromParsed(entry: ParsedEntry): DraftTransaction? {
        val amt = entry.amount ?: return null
        if (!amt.isPositive) return null
        val ts = localDateToMillis(entry.date)
        val accId = entry.accountId ?: primaryAccountId
        return when (entry.kind) {
            ParsedEntryKind.EXPENSE -> LedgerEngine.expense(
                ledgerId = SeedData.DEFAULT_LEDGER_ID,
                occurredAt = ts,
                paymentAccountId = accId,
                expenseCategoryId = entry.categoryId ?: selectedExpenseCatId,
                amount = amt,
                paymentChannel = selectedChannel,
                note = entry.note,
            )
            ParsedEntryKind.INCOME -> LedgerEngine.income(
                ledgerId = SeedData.DEFAULT_LEDGER_ID,
                occurredAt = ts,
                targetAccountId = accId,
                incomeCategoryId = entry.categoryId ?: selectedIncomeCatId,
                amount = amt,
                paymentChannel = selectedChannel,
                note = entry.note,
            )
            ParsedEntryKind.TRANSFER -> {
                val dest = entry.toAccountId
                    ?: fundingAccounts.firstOrNull { it.id != accId }?.id
                    ?: accId
                LedgerEngine.transfer(
                    ledgerId = SeedData.DEFAULT_LEDGER_ID,
                    occurredAt = ts,
                    fromAccountId = accId,
                    toAccountId = dest,
                    amount = amt,
                    note = entry.note,
                )
            }
            ParsedEntryKind.REPAYMENT -> {
                val dest = entry.toAccountId
                    ?: liabilityAccounts.firstOrNull()?.id
                    ?: targetAccountId
                val src = assetAccounts.firstOrNull { it.id == accId }?.id
                    ?: assetAccounts.firstOrNull()?.id
                    ?: accId
                LedgerEngine.creditRepayment(
                    ledgerId = SeedData.DEFAULT_LEDGER_ID,
                    occurredAt = ts,
                    fromAssetId = src,
                    toLiabilityId = dest,
                    amount = amt,
                    note = entry.note,
                )
            }
            ParsedEntryKind.REIMBURSE -> {
                val rec = reimburseAccount?.id ?: return null
                LedgerEngine.reimburseAdvance(
                    ledgerId = SeedData.DEFAULT_LEDGER_ID,
                    occurredAt = ts,
                    payAccountId = accId,
                    receivableAccountId = rec,
                    amount = amt,
                    paymentChannel = selectedChannel,
                    note = entry.note,
                )
            }
            ParsedEntryKind.LEND -> {
                val rec = lendAccount?.id ?: return null
                LedgerEngine.debtLend(
                    ledgerId = SeedData.DEFAULT_LEDGER_ID,
                    occurredAt = ts,
                    fromAssetId = accId,
                    receivableAccountId = rec,
                    amount = amt,
                    payee = entry.note.ifBlank { null },
                    note = entry.note,
                )
            }
            ParsedEntryKind.BORROW -> {
                val pay = borrowAccount?.id ?: return null
                LedgerEngine.debtBorrow(
                    ledgerId = SeedData.DEFAULT_LEDGER_ID,
                    occurredAt = ts,
                    toAssetId = accId,
                    payableAccountId = pay,
                    amount = amt,
                    payee = entry.note.ifBlank { null },
                    note = entry.note,
                )
            }
            ParsedEntryKind.AA -> {
                val rec = lendAccount?.id ?: return null
                val myShare = Money(amt.minor / 2L)
                LedgerEngine.aaSplit(
                    ledgerId = SeedData.DEFAULT_LEDGER_ID,
                    occurredAt = ts,
                    payAccountId = accId,
                    expenseCategoryId = entry.categoryId ?: selectedExpenseCatId,
                    totalAmount = amt,
                    myShare = myShare,
                    receivableShares = listOf(rec to (amt - myShare)),
                    paymentChannel = selectedChannel,
                    note = entry.note,
                )
            }
        }
    }

    fun submitSmart(closeAfter: Boolean) {
        val valid = parsedEntries.mapNotNull { entry -> buildDraftFromParsed(entry)?.let { entry to it } }
        if (valid.isEmpty()) {
            errorMsg = "未识别到金额，请试试「打车 13 元」"
            return
        }
        errorMsg = null
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        val drafts = valid.map { it.second }
        val first = valid.first().first
        val summary = if (valid.size == 1) {
            "已记 ${first.note.ifBlank { first.categoryName ?: "账单" }} ${first.amount?.format().orEmpty()}"
        } else {
            val total = Money(valid.sumOf { it.first.amount?.minor ?: 0L })
            "已记 ${valid.size} 笔 · 合计 ${total.format()}"
        }
        onCommit(drafts, first.accountId, selectedChannel, summary, closeAfter)
        if (!closeAfter) {
            savedBannerText = "✓ $summary"
            smartText = ""
            parsedEntries.clear()
        }
    }

    fun submitKeypad(closeAfter: Boolean) {
        val amount = evaluated
        if (amount == null || !amount.isPositive) {
            errorMsg = "请输入大于 0 的金额"
            return
        }
        errorMsg = null
        val occurredAtMs = localDateToMillis(chosenDate)
        try {
            val draft = when (currentTab) {
                EditorTab.EXPENSE -> {
                    val discount = Money.parse(discountInput) ?: Money.ZERO
                    LedgerEngine.expense(
                        ledgerId = SeedData.DEFAULT_LEDGER_ID,
                        occurredAt = occurredAtMs,
                        paymentAccountId = primaryAccountId,
                        expenseCategoryId = selectedExpenseCatId,
                        amount = amount,
                        discount = discount,
                        paymentChannel = selectedChannel,
                        note = note,
                    )
                }
                EditorTab.INCOME -> LedgerEngine.income(
                    ledgerId = SeedData.DEFAULT_LEDGER_ID,
                    occurredAt = occurredAtMs,
                    targetAccountId = primaryAccountId,
                    incomeCategoryId = selectedIncomeCatId,
                    amount = amount,
                    paymentChannel = selectedChannel,
                    note = note,
                )
                EditorTab.TRANSFER -> {
                    val fee = Money.parse(extraFeeInput) ?: Money.ZERO
                    LedgerEngine.transfer(
                        ledgerId = SeedData.DEFAULT_LEDGER_ID,
                        occurredAt = occurredAtMs,
                        fromAccountId = primaryAccountId,
                        toAccountId = targetAccountId,
                        amount = amount,
                        fee = fee,
                        feeExpenseAccountId = feeCategory?.id,
                        feeDeductedFromTransfer = true,
                        note = note,
                    )
                }
                EditorTab.SPECIAL -> when (specialAction) {
                    SpecialAction.REPAYMENT -> {
                        val dest = liabilityAccounts.firstOrNull { it.id == targetAccountId }?.id
                            ?: liabilityAccounts.firstOrNull()?.id
                            ?: targetAccountId
                        val src = assetAccounts.firstOrNull { it.id == primaryAccountId }?.id
                            ?: assetAccounts.firstOrNull()?.id
                            ?: primaryAccountId
                        LedgerEngine.creditRepayment(
                            ledgerId = SeedData.DEFAULT_LEDGER_ID,
                            occurredAt = occurredAtMs,
                            fromAssetId = src,
                            toLiabilityId = dest,
                            amount = amount,
                            note = note,
                        )
                    }
                    SpecialAction.REIMBURSE -> {
                        val rec = reimburseAccount?.id ?: error("缺少待报销账户")
                        LedgerEngine.reimburseAdvance(
                            ledgerId = SeedData.DEFAULT_LEDGER_ID,
                            occurredAt = occurredAtMs,
                            payAccountId = primaryAccountId,
                            receivableAccountId = rec,
                            amount = amount,
                            paymentChannel = selectedChannel,
                            note = note,
                        )
                    }
                    SpecialAction.LEND -> {
                        val rec = lendAccount?.id ?: error("缺少借出应收账户")
                        LedgerEngine.debtLend(
                            ledgerId = SeedData.DEFAULT_LEDGER_ID,
                            occurredAt = occurredAtMs,
                            fromAssetId = primaryAccountId,
                            receivableAccountId = rec,
                            amount = amount,
                            payee = note.ifBlank { null },
                            note = note,
                        )
                    }
                    SpecialAction.BORROW -> {
                        val pay = borrowAccount?.id ?: error("缺少借入应付账户")
                        LedgerEngine.debtBorrow(
                            ledgerId = SeedData.DEFAULT_LEDGER_ID,
                            occurredAt = occurredAtMs,
                            toAssetId = primaryAccountId,
                            payableAccountId = pay,
                            amount = amount,
                            payee = note.ifBlank { null },
                            note = note,
                        )
                    }
                    SpecialAction.AA -> {
                        val rec = lendAccount?.id ?: error("缺少应收账户")
                        val count = aaPeopleCount.coerceAtLeast(2)
                        val myShare = Money(amount.minor / count)
                        val otherShare = amount - myShare
                        LedgerEngine.aaSplit(
                            ledgerId = SeedData.DEFAULT_LEDGER_ID,
                            occurredAt = occurredAtMs,
                            payAccountId = primaryAccountId,
                            expenseCategoryId = selectedExpenseCatId,
                            totalAmount = amount,
                            myShare = myShare,
                            receivableShares = listOf(rec to otherShare),
                            paymentChannel = selectedChannel,
                            note = note.ifBlank { "${count}人AA分摊" },
                        )
                    }
                }
            }
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            val catName = when (currentTab) {
                EditorTab.EXPENSE -> expenseCategories.firstOrNull { it.id == selectedExpenseCatId }?.name ?: "支出"
                EditorTab.INCOME -> incomeCategories.firstOrNull { it.id == selectedIncomeCatId }?.name ?: "收入"
                EditorTab.TRANSFER -> "转账"
                EditorTab.SPECIAL -> specialAction.label
            }
            val summary = "已记 $catName ${amount.format()}"
            val saveAcc = if (currentTab == EditorTab.EXPENSE || currentTab == EditorTab.INCOME) primaryAccountId else null
            val saveCh = if (currentTab == EditorTab.EXPENSE) selectedChannel else null
            onCommit(listOf(draft), saveAcc, saveCh, summary, closeAfter)
            if (!closeAfter) {
                savedBannerText = "✓ $summary"
                expr = ""
                note = ""
                discountInput = ""
                extraFeeInput = ""
            }
        } catch (e: Exception) {
            errorMsg = e.message ?: "无法保存该笔记录"
        }
    }

    val validSmartEntries = parsedEntries.filter { it.amount?.isPositive == true }
    val accountMap = remember(accounts) { accounts.associateBy { it.id } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Bar (56dp): Close + 4-way SegmentedControl + Mode quick badge
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colors.surface)
                        .border(0.5.dp, colors.border, CircleShape)
                        .clickable {
                            keyboardController?.hide()
                            onDismiss()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = FolioIcons.Close,
                        contentDescription = "关闭",
                        modifier = Modifier.size(18.dp),
                        tint = colors.inkSecondary,
                    )
                }

                EditorialSegmentedBar(
                    options = EditorTab.entries.map { it.label },
                    selectedIndex = selectedTabIndex,
                    onSelect = { idx ->
                        selectedTabIndex = idx
                        errorMsg = null
                        if (idx >= 2 && composerMode == ComposerMode.TEXT && smartText.isBlank()) {
                            composerMode = ComposerMode.KEYPAD
                            onModeChanged(ComposerMode.KEYPAD)
                        }
                    },
                    modifier = Modifier.weight(1f),
                )

                // Quick mode toggle: 一句话 / 计算器
                Box(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (composerMode == ComposerMode.TEXT) colors.accentSoft else colors.surface)
                        .border(0.5.dp, colors.border, RoundedCornerShape(12.dp))
                        .clickable {
                            val next = if (composerMode == ComposerMode.TEXT) ComposerMode.KEYPAD else ComposerMode.TEXT
                            composerMode = next
                            onModeChanged(next)
                        }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (composerMode == ComposerMode.TEXT) "123" else "快记",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (composerMode == ComposerMode.TEXT) colors.onAccentSoft else colors.inkSecondary,
                    )
                }
            }

            // Floating "Saved" banner for 再记一笔
            AnimatedVisibility(
                visible = savedBannerText != null,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = savedBannerText.orEmpty(),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onAccentSoft,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.accentSoft)
                            .padding(horizontal = 14.dp, vertical = 5.dp),
                    )
                }
            }

            if (composerMode == ComposerMode.TEXT) {
                // =========================================================
                // TEXT SMART INPUT MODE (一木记账风格一句话智能记账)
                // =========================================================
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Smart input field (min 56dp, up to 3 lines, rounded 20dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 58.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(colors.surface)
                            .border(1.dp, colors.accent.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = FolioIcons.Sparkle,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = colors.accent,
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            if (smartText.isEmpty()) {
                                Text(
                                    text = "说一句，如：打车 13 元 / 午饭 25 招行卡",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.inkTertiary,
                                )
                            }
                            BasicTextField(
                                value = smartText,
                                onValueChange = {
                                    smartText = it
                                    errorMsg = null
                                },
                                maxLines = 3,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = colors.inkPrimary,
                                    fontSize = 16.sp,
                                ),
                                cursorBrush = SolidColor(colors.accent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { submitSmart(closeAfter = true) }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(textFocusRequester),
                            )
                        }
                        if (smartText.isNotEmpty()) {
                            Icon(
                                imageVector = FolioIcons.Close,
                                contentDescription = "清空",
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable { smartText = "" },
                                tint = colors.inkTertiary,
                            )
                        } else {
                            Icon(
                                imageVector = FolioIcons.Microphone,
                                contentDescription = "语音输入提示",
                                modifier = Modifier
                                    .size(20.dp)
                                    .clickable {
                                        micHintVisible = true
                                        runCatching { textFocusRequester.requestFocus() }
                                        keyboardController?.show()
                                    },
                                tint = colors.accent,
                            )
                        }
                    }

                    AnimatedVisibility(visible = micHintVisible) {
                        Text(
                            text = "可直接点输入法自带的话筒说话，说完自动归类记账",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.accent,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }

                    // First-time sample chips
                    if (!seenQuickSamples && smartText.isBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "点一下试试看",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.inkTertiary,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf(
                                    "打车 13 元",
                                    "昨天和朋友吃火锅 268 用招行卡",
                                    "发工资 15000",
                                    "早餐 8 午饭 25 打车 13",
                                ).forEach { sample ->
                                    FilterPill(
                                        label = sample,
                                        selected = false,
                                        onClick = {
                                            smartText = sample
                                            onQuickSampleUsed()
                                        },
                                    )
                                }
                            }
                        }
                    }

                    if (errorMsg != null) {
                        Text(
                            text = errorMsg!!,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.expense,
                        )
                    }

                    // Preview area (reserved height so layout never jumps)
                    Box(modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp)) {
                        if (parsedEntries.isEmpty()) {
                            // Subtle placeholder skeleton
                            EditorialCard(cornerRadius = 20.dp) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "实时智能识别预览",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.inkSecondary,
                                    )
                                    Text(
                                        text = "支持单笔或多笔连续输入（如「早餐 8 午饭 25 打车 13」），自动匹配分类、金额、日期与银行卡。",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.inkTertiary,
                                    )
                                }
                            }
                        } else if (parsedEntries.size == 1) {
                            val entry = parsedEntries.first()
                            SingleParsedPreviewCard(
                                entry = entry,
                                accountMap = accountMap,
                                onEditCategory = { editingChipField = 0 to "cat" },
                                onEditAccount = { editingChipField = 0 to "acc" },
                                onEditDate = { editingChipField = 0 to "date" },
                                onSwitchToAa = {
                                    selectedTabIndex = EditorTab.SPECIAL.ordinal
                                    specialAction = SpecialAction.AA
                                    entry.amount?.let { expr = it.formatPlainInput() }
                                    note = entry.note
                                    composerMode = ComposerMode.KEYPAD
                                },
                            )
                        } else {
                            // Multi-entry stacked cards
                            val totalMoney = Money(parsedEntries.sumOf { it.amount?.minor ?: 0L })
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "识别到 ${parsedEntries.size} 笔",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.accent,
                                    )
                                    Text(
                                        text = "合计 ${totalMoney.format()}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures),
                                        color = colors.inkSecondary,
                                    )
                                }
                                parsedEntries.forEachIndexed { idx, entry ->
                                    val expanded = expandedMultiIdx == idx
                                    val catIcon = accountMap[entry.categoryId]?.iconKey ?: "dots_three"
                                    EditorialCard(cornerRadius = 18.dp) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { expandedMultiIdx = idx }
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                CategoryBadge(iconKey = catIcon, size = 36.dp, iconSize = 18.dp)
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = entry.note.ifBlank { entry.categoryName ?: "账单" },
                                                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                                        color = colors.inkPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Text(
                                                        text = "${entry.categoryName ?: "未分类"} · ${accountMap[entry.accountId]?.displayName ?: "默认账户"}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = colors.inkSecondary,
                                                    )
                                                }
                                                entry.amount?.let { amt ->
                                                    AmountText(
                                                        money = if (entry.kind == ParsedEntryKind.EXPENSE) -amt else amt,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        color = if (entry.kind == ParsedEntryKind.INCOME) colors.income else colors.expense,
                                                        showSign = true,
                                                        masked = false,
                                                    )
                                                }
                                                Icon(
                                                    imageVector = FolioIcons.Close,
                                                    contentDescription = "移除此笔",
                                                    modifier = Modifier
                                                        .size(16.dp)
                                                        .clickable { parsedEntries.removeAt(idx) },
                                                    tint = colors.inkTertiary,
                                                )
                                            }
                                            if (expanded) {
                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    FilterPill(
                                                        label = "${entry.categoryName ?: "分类"} ▾",
                                                        selected = true,
                                                        lowConfidence = entry.isLowConfidence(ParsedField.CATEGORY),
                                                        onClick = { editingChipField = idx to "cat" },
                                                    )
                                                    FilterPill(
                                                        label = "${accountMap[entry.accountId]?.displayName ?: "账户"} ▾",
                                                        selected = false,
                                                        lowConfidence = entry.isLowConfidence(ParsedField.ACCOUNT),
                                                        onClick = { editingChipField = idx to "acc" },
                                                    )
                                                    FilterPill(
                                                        label = "${formatShortDate(entry.date)} ▾",
                                                        selected = false,
                                                        onClick = { editingChipField = idx to "date" },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Inline chip quick-editor picker (category / account / date)
                    editingChipField?.let { (idx, field) ->
                        val target = parsedEntries.getOrNull(idx)
                        if (target != null) {
                            EditorialCard(cornerRadius = 18.dp) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = when (field) {
                                                "cat" -> "修改分类"
                                                "acc" -> "修改付款/入账账户"
                                                else -> "修改日期"
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colors.inkSecondary,
                                        )
                                        Text(
                                            text = "完成",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colors.accent,
                                            modifier = Modifier.clickable { editingChipField = null },
                                        )
                                    }
                                    when (field) {
                                        "cat" -> {
                                            val list = if (target.kind == ParsedEntryKind.INCOME) incomeCategories else expenseCategories
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                list.forEach { cat ->
                                                    FilterPill(
                                                        label = cat.name,
                                                        selected = target.categoryId == cat.id,
                                                        onClick = {
                                                            parsedEntries[idx] = target.copy(
                                                                categoryId = cat.id,
                                                                categoryName = cat.name,
                                                                confidence = target.confidence + (ParsedField.CATEGORY to 1f),
                                                            )
                                                            editingChipField = null
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                        "acc" -> {
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                fundingAccounts.forEach { acc ->
                                                    FilterPill(
                                                        label = acc.displayName,
                                                        selected = target.accountId == acc.id,
                                                        onClick = {
                                                            parsedEntries[idx] = target.copy(
                                                                accountId = acc.id,
                                                                confidence = target.confidence + (ParsedField.ACCOUNT to 1f),
                                                            )
                                                            editingChipField = null
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                        "date" -> {
                                            val today = LocalDate.now()
                                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                listOf(
                                                    "今天" to today,
                                                    "昨天" to today.minusDays(1),
                                                    "前天" to today.minusDays(2),
                                                    "3天前" to today.minusDays(3),
                                                ).forEach { (lbl, d) ->
                                                    FilterPill(
                                                        label = lbl,
                                                        selected = target.date == d,
                                                        onClick = {
                                                            parsedEntries[idx] = target.copy(date = d)
                                                            editingChipField = null
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom Attachment Bar pinned above IME (48dp+)
                HairlineDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surface)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterPill(
                        label = "123 键盘",
                        selected = false,
                        leadingIcon = FolioIcons.Keyboard,
                        onClick = {
                            composerMode = ComposerMode.KEYPAD
                            onModeChanged(ComposerMode.KEYPAD)
                        },
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    val canSaveSmart = validSmartEntries.isNotEmpty()
                    Box(
                        modifier = Modifier
                            .height(40.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (canSaveSmart) colors.accentSoft else colors.surfaceSubtle)
                            .clickable(enabled = canSaveSmart) { submitSmart(closeAfter = false) }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "再记一笔",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (canSaveSmart) colors.onAccentSoft else colors.inkTertiary,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .height(40.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (canSaveSmart) {
                                    Brush.horizontalGradient(listOf(colors.heroStart, colors.heroMid, colors.heroEnd))
                                } else {
                                    Brush.horizontalGradient(listOf(colors.surfaceSubtle, colors.surfaceSubtle))
                                }
                            )
                            .clickable(enabled = canSaveSmart) { submitSmart(closeAfter = true) }
                            .padding(horizontal = 18.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (validSmartEntries.size > 1) "记 ${validSmartEntries.size} 笔" else "记一笔",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (canSaveSmart) Color.White else colors.inkTertiary,
                        )
                    }
                }
            } else {
                // =========================================================
                // CLASSIC CATEGORY + CALCULATOR KEYPAD MODE
                // =========================================================
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            if (hasOperator && expr.isNotEmpty()) {
                                Text(
                                    text = expr,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFeatureSettings = FolioTabularFeatures,
                                    ),
                                    color = colors.inkTertiary,
                                    maxLines = 1,
                                )
                            }
                            Text(
                                text = when {
                                    expr.isEmpty() -> "¥0.00"
                                    evaluated != null -> evaluated.format()
                                    else -> "¥$expr"
                                },
                                style = MaterialTheme.typography.displaySmall.copy(
                                    fontSize = 36.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = when {
                                    expr.isEmpty() -> colors.inkTertiary
                                    currentTab == EditorTab.INCOME -> colors.income
                                    currentTab == EditorTab.TRANSFER -> colors.transfer
                                    else -> colors.expense
                                },
                                maxLines = 1,
                            )
                        }

                        val dateLabel = when (dayOffset) {
                            0 -> "今天"
                            -1 -> "昨天"
                            -2 -> "前天"
                            else -> chosenDate.format(DateTimeFormatter.ofPattern("M月d日"))
                        }
                        FilterPill(
                            label = dateLabel,
                            selected = dayOffset != 0,
                            leadingIcon = FolioIcons.Calendar,
                            onClick = { dayOffset = if (dayOffset <= -3) 0 else dayOffset - 1 },
                        )
                    }
                    if (errorMsg != null) {
                        Text(
                            text = errorMsg!!,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.expense,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }

                HairlineDivider()

                // Elastic middle area
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    when (currentTab) {
                        EditorTab.EXPENSE, EditorTab.INCOME -> {
                            val cats = if (currentTab == EditorTab.EXPENSE) expenseCategories else incomeCategories
                            val selectedCatId = if (currentTab == EditorTab.EXPENSE) selectedExpenseCatId else selectedIncomeCatId

                            LazyVerticalGrid(
                                columns = GridCells.Fixed(5),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(cats, key = { it.id }) { cat ->
                                    val isSelected = cat.id == selectedCatId
                                    Column(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable {
                                                if (currentTab == EditorTab.EXPENSE) {
                                                    selectedExpenseCatId = cat.id
                                                } else {
                                                    selectedIncomeCatId = cat.id
                                                }
                                            }
                                            .padding(vertical = 4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        CategoryBadge(
                                            iconKey = cat.iconKey,
                                            selected = isSelected,
                                            size = 42.dp,
                                            iconSize = 20.dp,
                                        )
                                        Text(
                                            text = cat.name,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                            ),
                                            color = if (isSelected) colors.inkPrimary else colors.inkSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }

                        EditorTab.TRANSFER -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                AccountPickerRow(
                                    label = "转出",
                                    accounts = fundingAccounts,
                                    selectedId = primaryAccountId,
                                    onSelect = { primaryAccountId = it },
                                )
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    FilterPill(
                                        label = "交换账户",
                                        selected = true,
                                        leadingIcon = FolioIcons.Swap,
                                        onClick = {
                                            val tmp = primaryAccountId
                                            primaryAccountId = targetAccountId
                                            targetAccountId = tmp
                                        },
                                    )
                                }
                                AccountPickerRow(
                                    label = "转入",
                                    accounts = fundingAccounts.filter { it.id != primaryAccountId },
                                    selectedId = targetAccountId,
                                    onSelect = { targetAccountId = it },
                                )
                                InlineFieldRow(
                                    label = "手续费(选填)",
                                    value = extraFeeInput,
                                    placeholder = "如微信提现 1.00",
                                    numeric = true,
                                    onValueChange = { extraFeeInput = it },
                                )
                            }
                        }

                        EditorTab.SPECIAL -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                // 2x2 + 1 compact scenario tiles
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    SpecialAction.entries.forEach { act ->
                                        FilterPill(
                                            label = act.label,
                                            selected = specialAction == act,
                                            leadingIcon = FolioIcons.forKey(act.iconKey),
                                            onClick = {
                                                specialAction = act
                                                if (act == SpecialAction.REPAYMENT) {
                                                    liabilityAccounts.firstOrNull()?.let { targetAccountId = it.id }
                                                }
                                            },
                                        )
                                    }
                                }

                                when (specialAction) {
                                    SpecialAction.REPAYMENT -> {
                                        val destLiability = liabilityAccounts.firstOrNull { it.id == targetAccountId }
                                            ?: liabilityAccounts.firstOrNull()
                                        val owed = if (destLiability != null && destLiability.balance.isNegative) {
                                            destLiability.balance.absolute
                                        } else {
                                            Money.ZERO
                                        }
                                        AccountPickerRow(
                                            label = "付款卡",
                                            accounts = assetAccounts,
                                            selectedId = primaryAccountId,
                                            onSelect = { primaryAccountId = it },
                                        )
                                        AccountPickerRow(
                                            label = "还入",
                                            accounts = liabilityAccounts.ifEmpty { fundingAccounts },
                                            selectedId = targetAccountId,
                                            onSelect = { targetAccountId = it },
                                        )
                                        if (owed.isPositive) {
                                            FilterPill(
                                                label = "一键填入本期应还 ${owed.format()}",
                                                selected = true,
                                                onClick = { expr = owed.formatPlainInput() },
                                            )
                                        }
                                    }
                                    SpecialAction.REIMBURSE -> {
                                        AccountPickerRow(
                                            label = "垫付账户",
                                            accounts = fundingAccounts,
                                            selectedId = primaryAccountId,
                                            onSelect = { primaryAccountId = it },
                                        )
                                        Text(
                                            text = "垫付挂账在「待报销」应收池，报销核销前不虚增个人日常支出。",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.inkSecondary,
                                        )
                                    }
                                    SpecialAction.LEND -> {
                                        AccountPickerRow(
                                            label = "借出账户",
                                            accounts = assetAccounts,
                                            selectedId = primaryAccountId,
                                            onSelect = { primaryAccountId = it },
                                        )
                                        Text(
                                            text = "在下方备注填写对方姓名，收回时支持跨卡入账。",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.inkSecondary,
                                        )
                                    }
                                    SpecialAction.BORROW -> {
                                        AccountPickerRow(
                                            label = "入账账户",
                                            accounts = assetAccounts,
                                            selectedId = primaryAccountId,
                                            onSelect = { primaryAccountId = it },
                                        )
                                    }
                                    SpecialAction.AA -> {
                                        AccountPickerRow(
                                            label = "付款账户",
                                            accounts = fundingAccounts,
                                            selectedId = primaryAccountId,
                                            onSelect = { primaryAccountId = it },
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            val sharePreview = evaluated?.let { Money(it.minor / aaPeopleCount.coerceAtLeast(2)) }
                                            Column {
                                                Text(
                                                    text = "平摊人数：$aaPeopleCount 人",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = colors.inkPrimary,
                                                )
                                                if (sharePreview != null && sharePreview.isPositive) {
                                                    Text(
                                                        text = "我承担 ${sharePreview.format()}，其余自动挂应收",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = colors.accent,
                                                    )
                                                }
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                FilterPill(
                                                    label = "－",
                                                    selected = false,
                                                    onClick = { if (aaPeopleCount > 2) aaPeopleCount-- },
                                                )
                                                FilterPill(
                                                    label = "＋",
                                                    selected = true,
                                                    onClick = { if (aaPeopleCount < 20) aaPeopleCount++ },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Account strip + Note strip above keypad
                HairlineDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surface)
                        .padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (currentTab == EditorTab.EXPENSE || currentTab == EditorTab.INCOME) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            fundingAccounts.forEach { acc ->
                                FilterPill(
                                    label = acc.displayName,
                                    selected = acc.id == primaryAccountId,
                                    onClick = { primaryAccountId = acc.id },
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surfaceSubtle)
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                        ) {
                            if (note.isEmpty()) {
                                Text(
                                    text = if (currentTab == EditorTab.SPECIAL && (specialAction == SpecialAction.LEND || specialAction == SpecialAction.BORROW)) {
                                        "填写对方姓名或事由..."
                                    } else {
                                        "添加备注或商户..."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.inkTertiary,
                                )
                            }
                            BasicTextField(
                                value = note,
                                onValueChange = { note = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.inkPrimary),
                                cursorBrush = SolidColor(colors.accent),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (currentTab == EditorTab.EXPENSE) {
                            FilterPill(
                                label = if (selectedChannel == PaymentChannel.NONE) "直付" else selectedChannel.label,
                                selected = selectedChannel != PaymentChannel.NONE,
                                onClick = {
                                    val cycle = listOf(
                                        PaymentChannel.WECHAT,
                                        PaymentChannel.ALIPAY,
                                        PaymentChannel.UNIONPAY,
                                        PaymentChannel.NONE,
                                    )
                                    val idx = cycle.indexOf(selectedChannel)
                                    selectedChannel = cycle[(idx + 1) % cycle.size]
                                },
                            )
                        }
                    }
                }

                CalculatorKeypad(
                    hasOperator = hasOperator,
                    confirmEnabled = evaluated != null && evaluated.isPositive,
                    onKey = { k ->
                        errorMsg = null
                        val ops = setOf('+', '-', '×', '÷')
                        if (k.length == 1 && k[0] in ops) {
                            if (expr.isEmpty()) return@CalculatorKeypad
                            if (expr.last() in ops) {
                                expr = expr.dropLast(1) + k
                                return@CalculatorKeypad
                            }
                        }
                        if (k == ".") {
                            val lastSeg = expr.takeLastWhile { it !in ops }
                            if ('.' in lastSeg) return@CalculatorKeypad
                        }
                        if (expr.length < 20) {
                            expr += k
                        }
                    },
                    onBackspace = { if (expr.isNotEmpty()) expr = expr.dropLast(1) },
                    onClear = {
                        expr = ""
                        errorMsg = null
                    },
                    onSaveAndMore = {
                        if (hasOperator) {
                            CalculatorEvaluator.evaluate(expr)?.let { expr = it.formatPlainInput() }
                        } else {
                            submitKeypad(closeAfter = false)
                        }
                    },
                    onEvaluateOrConfirm = {
                        if (hasOperator) {
                            val res = CalculatorEvaluator.evaluate(expr)
                            if (res != null) {
                                expr = res.formatPlainInput()
                            } else {
                                errorMsg = "表达式无法计算"
                            }
                        } else {
                            submitKeypad(closeAfter = true)
                        }
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SingleParsedPreviewCard(
    entry: ParsedEntry,
    accountMap: Map<String, AccountModel>,
    onEditCategory: () -> Unit,
    onEditAccount: () -> Unit,
    onEditDate: () -> Unit,
    onSwitchToAa: () -> Unit,
) {
    val colors = LocalFolioColors.current
    val catIcon = accountMap[entry.categoryId]?.iconKey ?: "dots_three"
    val accName = accountMap[entry.accountId]?.displayName ?: "默认账户"
    val kindBadge = when (entry.kind) {
        ParsedEntryKind.EXPENSE -> "支出"
        ParsedEntryKind.INCOME -> "收入"
        ParsedEntryKind.TRANSFER -> "转账"
        ParsedEntryKind.REPAYMENT -> "还信用卡"
        ParsedEntryKind.REIMBURSE -> "待报销"
        ParsedEntryKind.LEND -> "借出"
        ParsedEntryKind.BORROW -> "借入"
        ParsedEntryKind.AA -> "AA 分摊"
    }

    EditorialCard(cornerRadius = 20.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CategoryBadge(iconKey = catIcon, size = 42.dp, iconSize = 20.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = entry.note.ifBlank { entry.categoryName ?: kindBadge },
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = kindBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.accent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.accentSoft)
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                    Text(
                        text = "点下方胶囊可微调任意字段",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkTertiary,
                    )
                }
                val amt = entry.amount
                if (amt != null && amt.isPositive) {
                    AmountText(
                        money = if (entry.kind == ParsedEntryKind.EXPENSE) -amt else amt,
                        style = MaterialTheme.typography.headlineMedium.copy(fontSize = 22.sp),
                        color = when (entry.kind) {
                            ParsedEntryKind.INCOME -> colors.income
                            ParsedEntryKind.EXPENSE -> colors.expense
                            else -> colors.transfer
                        },
                        showSign = true,
                        masked = false,
                    )
                } else {
                    Text(
                        text = "待填金额",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.inkTertiary,
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (entry.kind == ParsedEntryKind.EXPENSE || entry.kind == ParsedEntryKind.INCOME) {
                    FilterPill(
                        label = "${entry.categoryName ?: "选分类"} ▾",
                        selected = true,
                        lowConfidence = entry.isLowConfidence(ParsedField.CATEGORY),
                        onClick = onEditCategory,
                    )
                }
                FilterPill(
                    label = "$accName ▾",
                    selected = false,
                    lowConfidence = entry.isLowConfidence(ParsedField.ACCOUNT),
                    onClick = onEditAccount,
                )
                FilterPill(
                    label = "${formatShortDate(entry.date)} ▾",
                    selected = false,
                    onClick = onEditDate,
                )
                if (entry.suggestAa) {
                    FilterPill(
                        label = "AA 分摊?",
                        selected = true,
                        accentColor = colors.secondary,
                        onClick = onSwitchToAa,
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountPickerRow(
    label: String,
    accounts: List<AccountModel>,
    selectedId: String,
    onSelect: (String) -> Unit,
) {
    val colors = LocalFolioColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.inkTertiary,
            modifier = Modifier.padding(end = 2.dp),
        )
        accounts.forEach { acc ->
            FilterPill(
                label = acc.displayName,
                selected = acc.id == selectedId,
                onClick = { onSelect(acc.id) },
            )
        }
    }
}

@Composable
private fun InlineFieldRow(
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
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surface)
            .border(0.5.dp, colors.border, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
        Box(modifier = Modifier.width(140.dp)) {
            if (value.isEmpty()) {
                Text(text = placeholder, style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
            }
            BasicTextField(
                value = value,
                onValueChange = { s ->
                    if (!numeric || s.all { it.isDigit() || it == '.' }) onValueChange(s)
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = colors.inkPrimary,
                    fontFeatureSettings = FolioTabularFeatures,
                ),
                cursorBrush = SolidColor(colors.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun formatShortDate(date: LocalDate): String {
    val today = LocalDate.now()
    return when (date) {
        today -> "今天"
        today.minusDays(1) -> "昨天"
        today.minusDays(2) -> "前天"
        else -> "${date.monthValue}月${date.dayOfMonth}日"
    }
}

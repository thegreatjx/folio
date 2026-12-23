package app.folio.ui.editor

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.*
import app.folio.core.ledger.ai.AiComplexityDetector
import app.folio.core.ledger.ai.AiParseResult
import app.folio.core.ledger.ai.AiRoutingTier
import app.folio.data.db.SeedData
import app.folio.data.prefs.ComposerMode
import app.folio.data.repo.AccountModel
import app.folio.feature.ai.ui.AiQuickEntryCapsule
import app.folio.feature.ai.ui.AiTakeoverHintCard
import app.folio.feature.quickentry.data.QuickTemplateModel
import app.folio.feature.quickentry.ui.ParsedEntryCard
import app.folio.feature.quickentry.ui.QuickTemplateEditorSheet
import app.folio.feature.quickentry.ui.QuickTemplateStrip
import app.folio.ui.components.*
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

private enum class EditorTab(val label: String) { EXPENSE("支出"), INCOME("收入"), TRANSFER("转账"), SPECIAL("往来") }

private enum class SpecialAction(val label: String, val iconKey: String, val entryKind: ParsedEntryKind) {
    REPAYMENT("还信用卡", "credit_card", ParsedEntryKind.REPAYMENT),
    REIMBURSE("报销垫付", "receipt", ParsedEntryKind.REIMBURSE),
    LEND("借出", "hand_coins", ParsedEntryKind.LEND),
    BORROW("借入", "arrows_left_right", ParsedEntryKind.BORROW),
    AA("AA 分摊", "users", ParsedEntryKind.AA),
}

private class EditorCatalog(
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

private fun buildEditorCatalog(accounts: List<AccountModel>): EditorCatalog {
    val funding = accounts.filter {
        (it.type == AccountType.ASSET || it.type == AccountType.LIABILITY) &&
            it.subType != AccountSubType.RECEIVABLE && it.subType != AccountSubType.PAYABLE
    }
    val assets = accounts.filter { it.type == AccountType.ASSET && it.subType != AccountSubType.RECEIVABLE }
    val liabilities = accounts.filter { it.type == AccountType.LIABILITY && it.subType != AccountSubType.PAYABLE }
    val expCats = accounts.filter { it.type == AccountType.EXPENSE }
    val incCats = accounts.filter { it.type == AccountType.INCOME }
    return EditorCatalog(
        fundingAccounts = funding,
        assetAccounts = assets,
        liabilityAccounts = liabilities,
        expenseCategories = expCats,
        incomeCategories = incCats,
        accountMap = accounts.associateBy { it.id },
        reimburseAccId = (accounts.firstOrNull { it.id == SeedData.ACC_REIMBURSE } ?: accounts.firstOrNull { it.subType == AccountSubType.RECEIVABLE })?.id,
        lendAccId = (accounts.firstOrNull { it.id == SeedData.ACC_LEND } ?: accounts.firstOrNull { it.subType == AccountSubType.RECEIVABLE })?.id,
        borrowAccId = (accounts.firstOrNull { it.id == SeedData.ACC_BORROW } ?: accounts.firstOrNull { it.subType == AccountSubType.PAYABLE })?.id,
        feeCatId = (accounts.firstOrNull { it.id == SeedData.CAT_EXP_FEE } ?: expCats.lastOrNull())?.id,
        parserAccountHints = funding.map { ParserAccountHint(it.id, it.name, it.bankName, it.cardLast4, it.type == AccountType.LIABILITY) },
        parserCategoryHints = expCats.map { ParserCategoryHint(it.id, it.name, false) } + incCats.map { ParserCategoryHint(it.id, it.name, true) },
    )
}

private val CALC_OPS = setOf('+', '-', '×', '÷')
private val CHANNEL_CYCLE = listOf(PaymentChannel.WECHAT, PaymentChannel.ALIPAY, PaymentChannel.UNIONPAY, PaymentChannel.NONE)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransactionEditorSheet(
    accounts: List<AccountModel>,
    categoryRules: List<ParserCategoryRule>,
    quickTemplates: List<QuickTemplateModel>,
    defaultAccountId: String,
    defaultChannel: PaymentChannel,
    initialMode: ComposerMode,
    initialTabOverride: Int? = null,
    initialSpecialAction: String? = null,
    initialAccountOverride: String? = null,
    initialDateOverride: LocalDate? = null,
    aiEnabled: Boolean = false,
    onParseWithAi: suspend (String) -> Result<AiParseResult> = { Result.failure(IllegalStateException("未配置 AI")) },
    onAiDraftsReady: (AiParseResult) -> Unit = {},
    onModeChanged: (ComposerMode) -> Unit,
    onLearnCategoryRule: (String, String) -> Unit,
    onSaveTemplate: (String, Money, String, String?, String?) -> Unit,
    onDeleteTemplate: (String) -> Unit,
    onDismiss: () -> Unit,
    onCommit: (List<DraftTransaction>, String?, PaymentChannel?, String, Boolean) -> Unit,
) {
    val colors = LocalFolioColors.current
    val view = LocalView.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val textFocusRequester = remember { FocusRequester() }
    val today = remember { LocalDate.now() }

    fun confirmHaptic() {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
        else HapticFeedbackConstants.KEYBOARD_TAP
        view.performHapticFeedback(code)
    }

    val catalog = remember(accounts) { buildEditorCatalog(accounts) }
    val fundingAccounts = catalog.fundingAccounts
    val assetAccounts = catalog.assetAccounts
    val liabilityAccounts = catalog.liabilityAccounts
    val expenseCategories = catalog.expenseCategories
    val incomeCategories = catalog.incomeCategories
    val accountMap = catalog.accountMap
    val reimburseAccId = catalog.reimburseAccId
    val lendAccId = catalog.lendAccId
    val borrowAccId = catalog.borrowAccId
    val feeCatId = catalog.feeCatId
    val parserAccountHints = catalog.parserAccountHints
    val parserCategoryHints = catalog.parserCategoryHints
    val tabLabels = remember { EditorTab.entries.map { it.label } }

    var selectedTabIndex by remember { mutableIntStateOf(initialTabOverride ?: 0) }
    val currentTab = EditorTab.entries[selectedTabIndex]
    var composerMode by remember { mutableStateOf(if (initialTabOverride != null || initialDateOverride != null) ComposerMode.KEYPAD else initialMode) }
    var specialAction by remember {
        mutableStateOf(SpecialAction.entries.firstOrNull { it.name == initialSpecialAction } ?: SpecialAction.REPAYMENT)
    }

    var smartText by remember { mutableStateOf("") }
    val parsedEntries = remember { mutableStateListOf<ParsedEntry>() }
    var parsedForText by remember { mutableStateOf("") }
    var expandedMultiIdx by remember { mutableIntStateOf(0) }
    var aiParsing by remember { mutableStateOf(false) }
    var forceLocalPreview by remember(smartText) { mutableStateOf(false) }
    var savedBannerText by remember { mutableStateOf<String?>(null) }
    var editingChipField by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var showTemplateEditor by remember { mutableStateOf(false) }
    var editingTemplate by remember { mutableStateOf<QuickTemplateModel?>(null) }

    var expr by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var extraFeeInput by remember { mutableStateOf("") }
    var aaPeopleCount by remember { mutableIntStateOf(2) }
    val initialDayOffset = remember(initialDateOverride) { initialDateOverride?.let { ChronoUnit.DAYS.between(today, it).toInt() } ?: 0 }
    var dayOffset by remember(initialDayOffset) { mutableIntStateOf(initialDayOffset) }
    var selectedExpenseCatId by remember(expenseCategories) { mutableStateOf(expenseCategories.firstOrNull()?.id ?: "") }
    var selectedIncomeCatId by remember(incomeCategories) { mutableStateOf(incomeCategories.firstOrNull()?.id ?: "") }
    var primaryAccountId by remember(fundingAccounts, assetAccounts, defaultAccountId, initialAccountOverride, initialSpecialAction) {
        mutableStateOf(
            if (initialSpecialAction == "REPAYMENT") {
                assetAccounts.firstOrNull { it.id == defaultAccountId }?.id ?: assetAccounts.firstOrNull()?.id ?: ""
            } else {
                initialAccountOverride?.takeIf { id -> fundingAccounts.any { it.id == id } }
                    ?: fundingAccounts.firstOrNull { it.id == defaultAccountId }?.id
                    ?: fundingAccounts.firstOrNull()?.id ?: ""
            },
        )
    }
    var targetAccountId by remember(fundingAccounts, liabilityAccounts, initialAccountOverride) {
        mutableStateOf(
            if (initialSpecialAction == "REPAYMENT" && initialAccountOverride != null) initialAccountOverride
            else liabilityAccounts.firstOrNull()?.id ?: fundingAccounts.firstOrNull { it.id != primaryAccountId }?.id ?: fundingAccounts.firstOrNull()?.id ?: "",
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
    LaunchedEffect(savedBannerText) { if (savedBannerText != null) { delay(1300L); savedBannerText = null } }
    val aiScope = rememberCoroutineScope()
    val aiSignal by remember(aiEnabled, smartText, parsedForText) {
        derivedStateOf {
            if (!aiEnabled || smartText.isBlank() || parsedForText != smartText) {
                app.folio.core.ledger.ai.AiComplexitySignal(AiRoutingTier.LOCAL_ONLY, emptyList())
            } else {
                AiComplexityDetector.evaluate(smartText, parsedEntries.toList())
            }
        }
    }
    val isTakeoverMode = aiSignal.tier == AiRoutingTier.TAKEOVER && !forceLocalPreview
    val showSoftReviewPill = aiSignal.tier == AiRoutingTier.SOFT_REVIEW || (aiSignal.tier == AiRoutingTier.TAKEOVER && forceLocalPreview)
    LaunchedEffect(smartText, parserAccountHints, parserCategoryHints, primaryAccountId, categoryRules) {
        if (smartText.isBlank()) {
            parsedEntries.clear()
            parsedForText = ""
            return@LaunchedEffect
        }
        delay(80L)
        val parsed = withContext(Dispatchers.Default) {
            SmartInputParser.parse(smartText, parserAccountHints, parserCategoryHints, primaryAccountId, today, categoryRules)
        }
        parsedEntries.clear()
        parsedEntries.addAll(parsed)
        parsedForText = smartText
        editingChipField = null
    }

    val evaluated = remember(expr) { CalculatorEvaluator.evaluate(expr) }
    val hasOperator = remember(expr) { expr.drop(1).any { it in CALC_OPS } }
    val chosenDate = remember(dayOffset, today) { today.plusDays(dayOffset.toLong()) }
    val validSmartCount by remember { derivedStateOf { parsedEntries.count { it.amount?.isPositive == true } } }

    fun toMillis(d: LocalDate): Long =
        if (d == today) System.currentTimeMillis() else d.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    fun buildDraft(
        kind: ParsedEntryKind, amount: Money, date: LocalDate, accId: String,
        toAccId: String?, catId: String?, entryNote: String, fee: Money = Money.ZERO, aaPeople: Int = 2,
    ): DraftTransaction {
        val ts = toMillis(date)
        return when (kind) {
            ParsedEntryKind.EXPENSE -> LedgerEngine.expense(SeedData.DEFAULT_LEDGER_ID, ts, accId, catId ?: selectedExpenseCatId, amount, paymentChannel = selectedChannel, note = entryNote)
            ParsedEntryKind.INCOME -> LedgerEngine.income(SeedData.DEFAULT_LEDGER_ID, ts, accId, catId ?: selectedIncomeCatId, amount, selectedChannel, note = entryNote)
            ParsedEntryKind.TRANSFER -> LedgerEngine.transfer(
                SeedData.DEFAULT_LEDGER_ID, ts, accId, toAccId ?: fundingAccounts.firstOrNull { it.id != accId }?.id ?: accId,
                amount, fee, feeCatId, feeDeductedFromTransfer = true, note = entryNote,
            )
            ParsedEntryKind.REPAYMENT -> LedgerEngine.creditRepayment(
                SeedData.DEFAULT_LEDGER_ID, ts,
                assetAccounts.firstOrNull { it.id == accId }?.id ?: assetAccounts.firstOrNull()?.id ?: accId,
                toAccId ?: liabilityAccounts.firstOrNull()?.id ?: targetAccountId, amount, note = entryNote,
            )
            ParsedEntryKind.REFUND -> LedgerEngine.refund(
                SeedData.DEFAULT_LEDGER_ID, ts, accId, catId ?: selectedExpenseCatId, amount, note = entryNote.ifBlank { "消费退款" },
            )
            ParsedEntryKind.REIMBURSE -> LedgerEngine.reimburseAdvance(
                SeedData.DEFAULT_LEDGER_ID, ts, accId, reimburseAccId ?: error("缺少待报销账户"), amount, selectedChannel, note = entryNote,
            )
            ParsedEntryKind.LEND -> LedgerEngine.debtLend(
                SeedData.DEFAULT_LEDGER_ID, ts, accId, lendAccId ?: error("缺少借出应收账户"), amount, entryNote.ifBlank { null }, entryNote,
            )
            ParsedEntryKind.BORROW -> LedgerEngine.debtBorrow(
                SeedData.DEFAULT_LEDGER_ID, ts, accId, borrowAccId ?: error("缺少借入应付账户"), amount, entryNote.ifBlank { null }, entryNote,
            )
            ParsedEntryKind.AA -> {
                val rec = lendAccId ?: error("缺少应收账户")
                val cnt = aaPeople.coerceAtLeast(2)
                val myShare = Money(amount.minor / cnt)
                LedgerEngine.aaSplit(
                    SeedData.DEFAULT_LEDGER_ID, ts, accId, catId ?: selectedExpenseCatId, amount, myShare,
                    listOf(rec to (amount - myShare)), selectedChannel, note = entryNote.ifBlank { "${cnt}人AA分摊" },
                )
            }
        }
    }

    fun submitLocalSmart(closeAfter: Boolean) {
        val valid = parsedEntries.mapNotNull { e ->
            val amt = e.amount?.takeIf { it.isPositive } ?: return@mapNotNull null
            runCatching { buildDraft(e.kind, amt, e.date, e.accountId ?: primaryAccountId, e.toAccountId, e.categoryId, e.note) }.getOrNull()?.let { e to it }
        }
        if (valid.isEmpty()) {
            errorMsg = "未识别到金额，请试试「打车 13 元」"
            return
        }
        errorMsg = null
        confirmHaptic()
        val first = valid.first().first
        val summary = if (valid.size == 1) "已记 ${first.note.ifBlank { first.categoryName ?: "账单" }} ${first.amount?.format().orEmpty()}"
        else "已记 ${valid.size} 笔 · 合计 ${Money(valid.sumOf { it.first.amount?.minor ?: 0L }).format()}"
        onCommit(valid.map { it.second }, first.accountId, selectedChannel, summary, closeAfter)
        if (!closeAfter) {
            savedBannerText = "✓ $summary"
            smartText = ""
            parsedEntries.clear()
        }
    }

    fun triggerAiParse(fallbackToLocal: Boolean, closeAfterOnFallback: Boolean) {
        if (!aiEnabled || smartText.isBlank() || aiParsing) return
        val inputSnapshot = smartText.trim()
        errorMsg = null
        aiParsing = true
        keyboardController?.hide()
        aiScope.launch {
            val res = onParseWithAi(inputSnapshot)
            aiParsing = false
            res.onSuccess { parsed ->
                if (parsed.items.isNotEmpty()) {
                    onAiDraftsReady(parsed)
                } else {
                    forceLocalPreview = true
                    errorMsg = parsed.globalWarning ?: "未能整理出账单，已为你切换为直接记账"
                    if (fallbackToLocal && parsedEntries.any { it.amount?.isPositive == true }) {
                        submitLocalSmart(closeAfterOnFallback)
                    }
                }
            }.onFailure { err ->
                forceLocalPreview = true
                errorMsg = when {
                    err.message?.contains("网络未连接") == true -> "网络未连接，已为你切换为直接记账"
                    else -> "${err.message ?: "服务暂不可用"}，已为你切换为直接记账"
                }
            }
        }
    }

    fun submitSmart(closeAfter: Boolean) {
        if (isTakeoverMode) {
            triggerAiParse(fallbackToLocal = false, closeAfterOnFallback = closeAfter)
            return
        }
        submitLocalSmart(closeAfter)
    }

    fun submitKeypad(closeAfter: Boolean) {
        val amount = evaluated?.takeIf { it.isPositive } ?: run { errorMsg = "请输入大于 0 的金额"; return }
        errorMsg = null
        runCatching {
            val (kind, catId, toAcc) = when (currentTab) {
                EditorTab.EXPENSE -> Triple(ParsedEntryKind.EXPENSE, selectedExpenseCatId, null)
                EditorTab.INCOME -> Triple(ParsedEntryKind.INCOME, selectedIncomeCatId, null)
                EditorTab.TRANSFER -> Triple(ParsedEntryKind.TRANSFER, null, targetAccountId)
                EditorTab.SPECIAL -> Triple(specialAction.entryKind, selectedExpenseCatId, if (specialAction == SpecialAction.REPAYMENT) targetAccountId else null)
            }
            val fee = if (currentTab == EditorTab.TRANSFER) Money.parse(extraFeeInput) ?: Money.ZERO else Money.ZERO
            val draft = buildDraft(kind, amount, chosenDate, primaryAccountId, toAcc, catId, note, fee, aaPeopleCount)
            confirmHaptic()
            val label = when (currentTab) {
                EditorTab.EXPENSE -> expenseCategories.firstOrNull { it.id == selectedExpenseCatId }?.name ?: "支出"
                EditorTab.INCOME -> incomeCategories.firstOrNull { it.id == selectedIncomeCatId }?.name ?: "收入"
                EditorTab.TRANSFER -> "转账"
                EditorTab.SPECIAL -> specialAction.label
            }
            val summary = "已记 $label ${amount.format()}"
            if (note.isNotBlank() && (currentTab == EditorTab.EXPENSE || currentTab == EditorTab.INCOME) && catId != null) {
                SmartInputParser.extractLearningKeyword(note)?.let { onLearnCategoryRule(it, catId) }
            }
            onCommit(
                listOf(draft),
                if (currentTab == EditorTab.EXPENSE || currentTab == EditorTab.INCOME) primaryAccountId else null,
                if (currentTab == EditorTab.EXPENSE) selectedChannel else null,
                summary,
                closeAfter,
            )
            if (!closeAfter) {
                savedBannerText = "✓ $summary"
                expr = ""
                note = ""
                extraFeeInput = ""
            }
        }.onFailure { errorMsg = it.message ?: "无法保存该笔记录" }
    }

    Column(Modifier.fillMaxSize().background(colors.canvas).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).padding(horizontal = FolioSpacing.md),
            Arrangement.spacedBy(FolioSpacing.sm),
            Alignment.CenterVertically,
        ) {
            HeaderIconButton(FolioIcons.Close, { keyboardController?.hide(); onDismiss() }, "关闭")
            EditorialSegmentedBar(tabLabels, selectedTabIndex, { idx ->
                selectedTabIndex = idx
                errorMsg = null
                if (idx >= 2 && composerMode == ComposerMode.TEXT && smartText.isBlank()) {
                    composerMode = ComposerMode.KEYPAD
                    onModeChanged(ComposerMode.KEYPAD)
                }
            }, Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .height(36.dp)
                    .clip(RoundedCornerShape(FolioRadii.chip))
                    .background(if (composerMode == ComposerMode.TEXT) colors.accentSoft else colors.surfaceSubtle)
                    .pressScaleClickable(pressedScale = 0.95f, haptic = FolioHaptic.TICK) {
                        val next = if (composerMode == ComposerMode.TEXT) ComposerMode.KEYPAD else ComposerMode.TEXT
                        composerMode = next
                        onModeChanged(next)
                    }
                    .padding(horizontal = FolioSpacing.md),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (composerMode == ComposerMode.TEXT) "123" else "快记",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (composerMode == ComposerMode.TEXT) colors.onAccentSoft else colors.inkSecondary,
                )
            }
        }

        AnimatedVisibility(savedBannerText != null, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.screenHorizontal, vertical = FolioSpacing.xs), Alignment.Center) {
                Text(
                    savedBannerText.orEmpty(),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onAccentSoft,
                    modifier = Modifier.clip(CircleShape).background(colors.accentSoft).padding(horizontal = FolioSpacing.lg, vertical = 5.dp),
                )
            }
        }

        if (composerMode == ComposerMode.TEXT) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = FolioSpacing.screenHorizontal, vertical = FolioSpacing.sm),
                Arrangement.spacedBy(FolioSpacing.lg),
            ) {
                FolioCard(cornerRadius = FolioRadii.card) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .border(0.5.dp, colors.accent.copy(alpha = 0.35f), RoundedCornerShape(FolioRadii.card))
                            .padding(horizontal = FolioSpacing.lg, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md),
                    ) {
                        Box(Modifier.weight(1f)) {
                            if (smartText.isEmpty()) Text("记一笔，如：奶茶 15 / 午饭 25 微信", style = MaterialTheme.typography.bodyLarge, color = colors.inkTertiary)
                            BasicTextField(
                                value = smartText,
                                onValueChange = { smartText = it; errorMsg = null },
                                minLines = 1,
                                maxLines = 4,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.inkPrimary, fontSize = 16.sp, lineHeight = 22.sp),
                                cursorBrush = SolidColor(colors.accent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { submitSmart(true) }),
                                modifier = Modifier.fillMaxWidth().focusRequester(textFocusRequester),
                            )
                        }
                        if (smartText.isNotEmpty()) {
                            Icon(
                                FolioIcons.Close,
                                "清空",
                                Modifier.size(18.dp).pressScaleClickable(haptic = FolioHaptic.TICK) { smartText = "" },
                                colors.inkTertiary,
                            )
                        }
                    }
                }

                AiQuickEntryCapsule(
                    visible = showSoftReviewPill,
                    loading = aiParsing,
                    label = "智能整理",
                    subtle = true,
                    onClick = { triggerAiParse(fallbackToLocal = false, closeAfterOnFallback = false) },
                )

                if (smartText.isBlank()) {
                    QuickTemplateStrip(
                        templates = quickTemplates,
                        accountMap = accountMap,
                        onApplyTemplate = { tpl ->
                            val accId = tpl.accountId ?: primaryAccountId
                            val draft = if (tpl.isIncome) {
                                LedgerEngine.income(SeedData.DEFAULT_LEDGER_ID, System.currentTimeMillis(), accId, tpl.categoryId, tpl.amount, selectedChannel, note = tpl.label)
                            } else {
                                LedgerEngine.expense(SeedData.DEFAULT_LEDGER_ID, System.currentTimeMillis(), accId, tpl.categoryId, tpl.amount, paymentChannel = selectedChannel, note = tpl.label)
                            }
                            onCommit(listOf(draft), accId, selectedChannel, "已记 ${tpl.label} ${tpl.amount.format()}", true)
                        },
                        onAddTemplate = { editingTemplate = null; showTemplateEditor = true },
                        onEditTemplate = { editingTemplate = it; showTemplateEditor = true },
                    )
                }

                errorMsg?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = colors.danger) }

                Box(Modifier.fillMaxWidth().heightIn(min = 96.dp)) {
                    when {
                        isTakeoverMode -> AiTakeoverHintCard(
                            loading = aiParsing,
                        )
                        parsedEntries.isEmpty() -> FolioCard {
                            Column(Modifier.fillMaxWidth().padding(FolioSpacing.xl), Arrangement.spacedBy(FolioSpacing.sm)) {
                                Text("实时智能识别预览", style = MaterialTheme.typography.titleSmall, color = colors.inkPrimary)
                                Text("支持单笔或多笔连续输入（如「早餐 8 午饭 25 打车 13」），自动匹配分类、金额、日期与银行卡。", style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
                            }
                        }
                        else -> Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                            if (parsedEntries.size > 1) {
                                val totalMoney = Money(parsedEntries.sumOf { it.amount?.minor ?: 0L })
                                Row(Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.xs), Arrangement.SpaceBetween) {
                                    Text("识别到 ${parsedEntries.size} 笔", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.accent)
                                    Text("合计 ${totalMoney.format()}", style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures), color = colors.inkSecondary)
                                }
                            }
                            parsedEntries.forEachIndexed { idx, entry ->
                                val isSingle = parsedEntries.size == 1
                                ParsedEntryCard(
                                    entry = entry,
                                    accountMap = accountMap,
                                    today = today,
                                    isSingle = isSingle,
                                    expanded = isSingle || expandedMultiIdx == idx,
                                    onExpand = { expandedMultiIdx = idx },
                                    onRemove = if (isSingle) null else ({ parsedEntries.removeAt(idx) }),
                                    onEditField = { field -> editingChipField = idx to field },
                                    onSwitchToAa = {
                                        selectedTabIndex = EditorTab.SPECIAL.ordinal
                                        specialAction = SpecialAction.AA
                                        entry.amount?.let { expr = it.formatPlainInput() }
                                        note = entry.note
                                        composerMode = ComposerMode.KEYPAD
                                    },
                                )
                            }
                        }
                    }
                }

                editingChipField?.let { (idx, field) ->
                    parsedEntries.getOrNull(idx)?.let { target ->
                        FolioCard {
                            Column(Modifier.padding(FolioSpacing.lg), Arrangement.spacedBy(FolioSpacing.md)) {
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Text(
                                        when (field) { "cat" -> "修改分类"; "acc" -> "修改付款/入账账户"; else -> "修改日期" },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.inkSecondary,
                                    )
                                    Text(
                                        "完成",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.accent,
                                        modifier = Modifier.pressScaleClickable(haptic = FolioHaptic.TICK) { editingChipField = null },
                                    )
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    when (field) {
                                        "cat" -> (if (target.kind == ParsedEntryKind.INCOME) incomeCategories else expenseCategories).forEach { cat ->
                                            FilterPill(cat.name, target.categoryId == cat.id, {
                                                parsedEntries[idx] = target.copy(categoryId = cat.id, categoryName = cat.name, confidence = target.confidence + (ParsedField.CATEGORY to 1f))
                                                SmartInputParser.extractLearningKeyword(target.note, target.rawSegment)?.let { kw ->
                                                    onLearnCategoryRule(kw, cat.id)
                                                }
                                                editingChipField = null
                                            })
                                        }
                                        "acc" -> fundingAccounts.forEach { acc ->
                                            FilterPill(acc.displayName, target.accountId == acc.id, {
                                                parsedEntries[idx] = target.copy(accountId = acc.id, confidence = target.confidence + (ParsedField.ACCOUNT to 1f))
                                                editingChipField = null
                                            })
                                        }
                                        else -> listOf("今天" to today, "昨天" to today.minusDays(1), "前天" to today.minusDays(2), "3天前" to today.minusDays(3)).forEach { (lbl, d) ->
                                            FilterPill(lbl, target.date == d, { parsedEntries[idx] = target.copy(date = d); editingChipField = null })
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HairlineDivider()
            Row(
                Modifier.fillMaxWidth().background(colors.surface).padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
                Arrangement.spacedBy(FolioSpacing.sm),
                Alignment.CenterVertically,
            ) {
                FilterPill("123 键盘", false, { composerMode = ComposerMode.KEYPAD; onModeChanged(ComposerMode.KEYPAD) }, leadingIcon = FolioIcons.Keyboard)
                Spacer(Modifier.weight(1f))
                val canSaveSmart = validSmartCount > 0
                if (isTakeoverMode) {
                    Box(
                        Modifier
                            .height(40.dp)
                            .clip(RoundedCornerShape(FolioRadii.control))
                            .background(colors.surfaceSubtle)
                            .pressScaleClickable(enabled = !aiParsing, haptic = FolioHaptic.TICK) {
                                forceLocalPreview = true
                            }
                            .padding(horizontal = FolioSpacing.md),
                        Alignment.Center,
                    ) {
                        Text(
                            "直接记",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                            color = colors.inkSecondary,
                        )
                    }
                    PrimaryActionButton(
                        label = if (aiParsing) "整理中..." else "智能记账",
                        icon = if (aiParsing) null else FolioIcons.Sparkle,
                        onClick = { triggerAiParse(fallbackToLocal = false, closeAfterOnFallback = false) },
                        enabled = !aiParsing,
                        height = 40.dp,
                        cornerRadius = FolioRadii.control,
                        modifier = Modifier.widthIn(min = 104.dp),
                    )
                } else {
                    Box(
                        Modifier
                            .height(40.dp)
                            .clip(RoundedCornerShape(FolioRadii.control))
                            .background(if (canSaveSmart) colors.accentSoft else colors.surfaceSubtle)
                            .pressScaleClickable(enabled = canSaveSmart, haptic = FolioHaptic.CONFIRM) { submitSmart(false) }
                            .padding(horizontal = FolioSpacing.md),
                        Alignment.Center,
                    ) {
                        Text(
                            "再记一笔",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (canSaveSmart) colors.onAccentSoft else colors.inkTertiary,
                        )
                    }
                    PrimaryActionButton(
                        label = if (validSmartCount > 1) "记 $validSmartCount 笔" else "记一笔",
                        onClick = { submitSmart(true) },
                        enabled = canSaveSmart,
                        height = 40.dp,
                        cornerRadius = FolioRadii.control,
                        modifier = Modifier.widthIn(min = 84.dp),
                    )
                }
            }
        } else {
            Column(Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.screenHorizontal, vertical = FolioSpacing.sm)) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        if (hasOperator && expr.isNotEmpty()) {
                            Text(expr, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = FolioTabularFeatures), color = colors.inkTertiary, maxLines = 1)
                        }
                        Text(
                            when {
                                expr.isEmpty() -> "¥0.00"
                                evaluated != null -> evaluated.format()
                                else -> "¥$expr"
                            },
                            style = MaterialTheme.typography.displaySmall.copy(fontSize = 36.sp),
                            color = when {
                                expr.isEmpty() -> colors.inkTertiary
                                currentTab == EditorTab.INCOME -> colors.income
                                currentTab == EditorTab.TRANSFER -> colors.transfer
                                else -> colors.inkPrimary
                            },
                            maxLines = 1,
                        )
                    }
                    FilterPill(
                        label = formatShortDate(chosenDate, today),
                        selected = dayOffset != 0,
                        leadingIcon = FolioIcons.Calendar,
                        onClick = { dayOffset = if (dayOffset <= -3) 0 else dayOffset - 1 },
                    )
                }
                errorMsg?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = colors.danger, modifier = Modifier.padding(top = FolioSpacing.xs)) }
            }

            HairlineDivider()

            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (currentTab) {
                    EditorTab.EXPENSE, EditorTab.INCOME -> {
                        val cats = if (currentTab == EditorTab.EXPENSE) expenseCategories else incomeCategories
                        val selectedCatId = if (currentTab == EditorTab.EXPENSE) selectedExpenseCatId else selectedIncomeCatId
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(5),
                            modifier = Modifier.fillMaxSize().padding(horizontal = FolioSpacing.md, vertical = FolioSpacing.md),
                            horizontalArrangement = Arrangement.spacedBy(FolioSpacing.xs),
                            verticalArrangement = Arrangement.spacedBy(FolioSpacing.md),
                        ) {
                            items(cats, key = { it.id }) { cat ->
                                val isSel = cat.id == selectedCatId
                                Column(
                                    Modifier
                                        .clip(RoundedCornerShape(FolioRadii.control))
                                        .pressScaleClickable(pressedScale = 0.94f, haptic = FolioHaptic.TICK) {
                                            if (currentTab == EditorTab.EXPENSE) selectedExpenseCatId = cat.id else selectedIncomeCatId = cat.id
                                        }
                                        .padding(vertical = FolioSpacing.xs),
                                    Arrangement.spacedBy(6.dp),
                                    Alignment.CenterHorizontally,
                                ) {
                                    CategoryBadge(cat.iconKey, selected = isSel, size = 42.dp, iconSize = 20.dp)
                                    Text(
                                        cat.name,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal),
                                        color = if (isSel) colors.inkPrimary else colors.inkSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                    EditorTab.TRANSFER -> {
                        val toCandidates = remember(fundingAccounts, primaryAccountId) { fundingAccounts.filter { it.id != primaryAccountId } }
                        Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
                            Arrangement.spacedBy(FolioSpacing.md),
                        ) {
                            AccountPickerRow("转出", fundingAccounts, primaryAccountId) { primaryAccountId = it }
                            Box(Modifier.fillMaxWidth(), Alignment.Center) {
                                FilterPill("交换账户", true, { val t = primaryAccountId; primaryAccountId = targetAccountId; targetAccountId = t }, leadingIcon = FolioIcons.Swap)
                            }
                            AccountPickerRow("转入", toCandidates, targetAccountId) { targetAccountId = it }
                            LabeledFieldRow("手续费(选填)", extraFeeInput, { extraFeeInput = it }, "如微信提现 1.00", numericOnly = true)
                        }
                    }
                    EditorTab.SPECIAL -> Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
                        Arrangement.spacedBy(FolioSpacing.md),
                    ) {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(FolioSpacing.sm)) {
                            SpecialAction.entries.forEach { act ->
                                FilterPill(act.label, specialAction == act, {
                                    specialAction = act
                                    if (act == SpecialAction.REPAYMENT) {
                                        liabilityAccounts.firstOrNull()?.let { targetAccountId = it.id }
                                        if (assetAccounts.none { it.id == primaryAccountId }) assetAccounts.firstOrNull()?.let { primaryAccountId = it.id }
                                    }
                                }, leadingIcon = FolioIcons.forKey(act.iconKey))
                            }
                        }
                        when (specialAction) {
                            SpecialAction.REPAYMENT -> {
                                val dest = liabilityAccounts.firstOrNull { it.id == targetAccountId } ?: liabilityAccounts.firstOrNull()
                                val owed = dest?.owedAmount ?: Money.ZERO
                                AccountPickerRow("付款卡", assetAccounts, primaryAccountId) { primaryAccountId = it }
                                AccountPickerRow("还入", liabilityAccounts.ifEmpty { fundingAccounts }, targetAccountId) { targetAccountId = it }
                                if (owed.isPositive) FilterPill("一键填入本期应还 ${owed.format()}", true, { expr = owed.formatPlainInput() })
                            }
                            SpecialAction.REIMBURSE -> {
                                AccountPickerRow("垫付账户", fundingAccounts, primaryAccountId) { primaryAccountId = it }
                                Text("垫付挂账在「待报销」应收池，报销核销前不虚增个人日常支出。", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
                            }
                            SpecialAction.LEND -> {
                                AccountPickerRow("借出账户", assetAccounts, primaryAccountId) { primaryAccountId = it }
                                Text("在下方备注填写对方姓名，收回时支持跨卡入账。", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
                            }
                            SpecialAction.BORROW -> AccountPickerRow("入账账户", assetAccounts, primaryAccountId) { primaryAccountId = it }
                            SpecialAction.AA -> {
                                AccountPickerRow("付款账户", fundingAccounts, primaryAccountId) { primaryAccountId = it }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    val sharePreview = evaluated?.let { Money(it.minor / aaPeopleCount.coerceAtLeast(2)) }
                                    Column {
                                        Text("平摊人数：$aaPeopleCount 人", style = MaterialTheme.typography.titleSmall, color = colors.inkPrimary)
                                        if (sharePreview != null && sharePreview.isPositive) {
                                            Text("我承担 ${sharePreview.format()}，其余自动挂应收", style = MaterialTheme.typography.labelSmall, color = colors.accent)
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                                        FilterPill("－", false, { if (aaPeopleCount > 2) aaPeopleCount-- })
                                        FilterPill("＋", true, { if (aaPeopleCount < 20) aaPeopleCount++ })
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HairlineDivider()
            Column(Modifier.fillMaxWidth().background(colors.surface).padding(top = FolioSpacing.sm), Arrangement.spacedBy(FolioSpacing.sm)) {
                if (currentTab == EditorTab.EXPENSE || currentTab == EditorTab.INCOME) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = FolioSpacing.md),
                        Arrangement.spacedBy(6.dp),
                        Alignment.CenterVertically,
                    ) {
                        fundingAccounts.forEach { acc -> FilterPill(acc.displayName, acc.id == primaryAccountId, { primaryAccountId = acc.id }) }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.md, vertical = 2.dp),
                    Arrangement.spacedBy(FolioSpacing.sm),
                    Alignment.CenterVertically,
                ) {
                    PlaceholderTextField(
                        value = note,
                        onValueChange = { note = it },
                        placeholder = if (currentTab == EditorTab.SPECIAL && (specialAction == SpecialAction.LEND || specialAction == SpecialAction.BORROW)) "填写对方姓名或事由..." else "添加备注或商户...",
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(FolioRadii.control))
                            .background(colors.surfaceSubtle)
                            .padding(horizontal = FolioSpacing.md, vertical = 10.dp),
                    )
                    if (currentTab == EditorTab.EXPENSE) {
                        FilterPill(
                            label = if (selectedChannel == PaymentChannel.NONE) "直付" else selectedChannel.label,
                            selected = selectedChannel != PaymentChannel.NONE,
                            onClick = { selectedChannel = CHANNEL_CYCLE[(CHANNEL_CYCLE.indexOf(selectedChannel) + 1) % CHANNEL_CYCLE.size] },
                        )
                    }
                }
            }

            CalculatorKeypad(
                hasOperator = hasOperator,
                confirmEnabled = evaluated != null && evaluated.isPositive,
                onKey = { k ->
                    errorMsg = null
                    if (k.length == 1 && k[0] in CALC_OPS) {
                        if (expr.isEmpty()) return@CalculatorKeypad
                        if (expr.last() in CALC_OPS) {
                            expr = expr.dropLast(1) + k
                            return@CalculatorKeypad
                        }
                    }
                    if (k == "." && '.' in expr.takeLastWhile { it !in CALC_OPS }) return@CalculatorKeypad
                    if (expr.length < 20) expr += k
                },
                onBackspace = { if (expr.isNotEmpty()) expr = expr.dropLast(1) },
                onClear = { expr = ""; errorMsg = null },
                onSaveAndMore = {
                    if (hasOperator) CalculatorEvaluator.evaluate(expr)?.let { expr = it.formatPlainInput() } else submitKeypad(false)
                },
                onEvaluateOrConfirm = {
                    if (hasOperator) {
                        CalculatorEvaluator.evaluate(expr)?.let { expr = it.formatPlainInput() } ?: run { errorMsg = "表达式无法计算" }
                    } else submitKeypad(true)
                },
            )
        }
    }

    if (showTemplateEditor) {
        QuickTemplateEditorSheet(
            editing = editingTemplate,
            expenseCategories = expenseCategories,
            fundingAccounts = fundingAccounts,
            onDismiss = { showTemplateEditor = false; editingTemplate = null },
            onSave = onSaveTemplate,
            onDelete = onDeleteTemplate,
        )
    }
}

@Composable
private fun AccountPickerRow(label: String, accounts: List<AccountModel>, selectedId: String, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = LocalFolioColors.current.inkTertiary, modifier = Modifier.padding(end = 2.dp))
        accounts.forEach { acc -> FilterPill(acc.displayName, acc.id == selectedId, { onSelect(acc.id) }) }
    }
}

private fun formatShortDate(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "今天"
    today.minusDays(1) -> "昨天"
    today.minusDays(2) -> "前天"
    else -> "${date.monthValue}月${date.dayOfMonth}日"
}

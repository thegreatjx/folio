package app.folio.ui.editor

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.folio.core.ledger.*
import app.folio.core.ledger.ai.AiComplexityDetector
import app.folio.core.ledger.ai.AiComplexitySignal
import app.folio.core.ledger.ai.AiParseResult
import app.folio.core.ledger.ai.AiRoutingTier
import app.folio.data.db.SeedData
import app.folio.data.prefs.ComposerMode
import app.folio.data.repo.AccountModel
import app.folio.data.repo.TagModel
import app.folio.feature.quickentry.data.QuickTemplateModel
import app.folio.feature.quickentry.ui.QuickTemplateEditorSheet
import app.folio.ui.components.EditorialSegmentedBar
import app.folio.ui.components.HeaderIconButton
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.LocalFolioColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

@Composable
fun TransactionEditorSheet(
    accounts: List<AccountModel>,
    tags: List<TagModel> = emptyList(),
    categoryRules: List<ParserCategoryRule>,
    quickTemplates: List<QuickTemplateModel>,
    defaultAccountId: String,
    ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
    initialTabOverride: Int? = null,
    initialSpecialAction: String? = null,
    initialAccountOverride: String? = null,
    initialDateOverride: LocalDate? = null,
    initialComposerMode: ComposerMode = ComposerMode.TEXT,
    aiEnabled: Boolean = false,
    onParseWithAi: suspend (String) -> Result<AiParseResult> = { Result.failure(IllegalStateException("未配置 AI")) },
    onAiDraftsReady: (AiParseResult) -> Unit = {},
    onCreateTag: suspend (String, String) -> Result<TagModel> = { _, _ -> Result.failure(IllegalStateException("不支持新建标签")) },
    onLearnCategoryRule: (String, String) -> Unit,
    onComposerModeChange: (ComposerMode) -> Unit = {},
    onSaveTemplate: (String, Money, String, String?, String?) -> Unit,
    onDeleteTemplate: (String) -> Unit,
    onDismiss: () -> Unit,
    onCommit: (List<DraftTransaction>, String?, String, Boolean, List<String>) -> Unit,
) {
    val colors = LocalFolioColors.current
    val view = LocalView.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val textFocusRequester = remember { FocusRequester() }
    var today by remember { mutableStateOf(LocalDate.now()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val catalog = remember(accounts, ledgerId) { buildEditorCatalog(accounts, ledgerId) }
    val tabLabels = remember { EditorTab.entries.map { it.label } }
    fun confirmHaptic() {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.KEYBOARD_TAP
        view.performHapticFeedback(code)
    }

    var selectedTabIndex by remember { mutableIntStateOf(initialTabOverride ?: 0) }
    val currentTab = EditorTab.entries[selectedTabIndex]
    var composerMode by remember(initialTabOverride, initialDateOverride, initialComposerMode) {
        mutableStateOf(if (initialTabOverride != null || initialDateOverride != null) ComposerMode.KEYPAD else initialComposerMode)
    }
    var specialAction by remember { mutableStateOf(SpecialAction.entries.firstOrNull { it.name == initialSpecialAction } ?: SpecialAction.REPAYMENT) }
    var smartText by remember { mutableStateOf("") }
    val parsedEntries = remember { mutableStateListOf<ParsedEntry>() }
    var displayedKeys by remember { mutableStateOf<List<String>>(emptyList()) }
    var smartOverrides by remember { mutableStateOf(SmartPreviewOverrides()) }
    var parsedForText by remember { mutableStateOf("") }
    var aiParsing by remember { mutableStateOf(false) }
    var forceLocalPreview by remember(smartText) { mutableStateOf(false) }
    var savedBannerText by remember { mutableStateOf<String?>(null) }
    var showTemplateEditor by remember { mutableStateOf(false) }
    var editingTemplate by remember { mutableStateOf<QuickTemplateModel?>(null) }
    val exprState = remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var extraFeeInput by remember { mutableStateOf("") }
    var aaPeopleCount by remember { mutableIntStateOf(2) }
    var chosenDateTime by remember(initialDateOverride) {
        mutableStateOf(initialDateOverride?.atTime(LocalTime.now().hour, LocalTime.now().minute) ?: LocalDateTime.now())
    }
    var selectedTagIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var discount by remember { mutableStateOf(Money.ZERO) }
    var isReimbursePending by remember { mutableStateOf(false) }
    var showDateTimeSheet by remember { mutableStateOf(false) }
    var showTagSheet by remember { mutableStateOf(false) }
    var showDiscountSheet by remember { mutableStateOf(false) }
    var showAccountSheet by remember { mutableStateOf(false) }
    var selectedExpenseCatId by remember(catalog.expenseCategories) { mutableStateOf(catalog.expenseCategories.firstOrNull()?.id ?: "") }
    var selectedIncomeCatId by remember(catalog.incomeCategories) { mutableStateOf(catalog.incomeCategories.firstOrNull()?.id ?: "") }
    var primaryAccountId by remember(catalog.fundingAccounts, catalog.assetAccounts, defaultAccountId, initialAccountOverride, initialSpecialAction) {
        mutableStateOf(
            if (initialSpecialAction == "REPAYMENT") catalog.assetAccounts.firstOrNull { it.id == defaultAccountId }?.id ?: catalog.assetAccounts.firstOrNull()?.id ?: ""
            else initialAccountOverride?.takeIf { id -> catalog.fundingAccounts.any { it.id == id } } ?: catalog.fundingAccounts.firstOrNull { it.id == defaultAccountId }?.id ?: catalog.fundingAccounts.firstOrNull()?.id ?: "",
        )
    }
    var targetAccountId by remember(catalog.fundingAccounts, catalog.liabilityAccounts, initialAccountOverride) {
        mutableStateOf(if (initialSpecialAction == "REPAYMENT" && initialAccountOverride != null) initialAccountOverride else catalog.liabilityAccounts.firstOrNull()?.id ?: catalog.fundingAccounts.firstOrNull { it.id != primaryAccountId }?.id ?: catalog.fundingAccounts.firstOrNull()?.id ?: "")
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showDiscardConfirm by remember { mutableStateOf(false) }
    val hasDraft = smartText.isNotBlank() || exprState.value.isNotEmpty() || note.isNotBlank()

    fun requestClose() {
        keyboardController?.hide()
        if (hasDraft) showDiscardConfirm = true else onDismiss()
    }

    BackHandler(enabled = true) { requestClose() }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) today = LocalDate.now()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(primaryAccountId, currentTab, specialAction) {
        if (currentTab == EditorTab.TRANSFER && (targetAccountId == primaryAccountId || catalog.fundingAccounts.none { it.id == targetAccountId })) {
            targetAccountId = catalog.fundingAccounts.firstOrNull { it.id != primaryAccountId }?.id ?: ""
        }
    }

    LaunchedEffect(composerMode) {
        if (composerMode == ComposerMode.TEXT) {
            delay(40L); runCatching { textFocusRequester.requestFocus() }; keyboardController?.show()
        } else keyboardController?.hide()
    }
    LaunchedEffect(savedBannerText) { if (savedBannerText != null) { delay(1300L); savedBannerText = null } }
    val aiScope = rememberCoroutineScope()
    val aiSignal by remember(aiEnabled, smartText, parsedForText) {
        derivedStateOf {
            if (!aiEnabled || smartText.isBlank() || parsedForText != smartText) AiComplexitySignal(AiRoutingTier.LOCAL_ONLY, emptyList())
            else AiComplexityDetector.evaluate(smartText, parsedEntries.toList())
        }
    }
    val isTakeoverMode = aiSignal.tier == AiRoutingTier.TAKEOVER && !forceLocalPreview
    val showSoftReviewPill = aiSignal.tier == AiRoutingTier.SOFT_REVIEW || (aiSignal.tier == AiRoutingTier.TAKEOVER && forceLocalPreview)
    LaunchedEffect(smartText, catalog.parserAccountHints, catalog.parserCategoryHints, categoryRules, today, ledgerId) {
        if (smartText.isBlank()) { parsedEntries.clear(); displayedKeys = emptyList(); parsedForText = ""; return@LaunchedEffect }
        val textSnapshot = smartText
        delay(80L)
        val parsed = withContext(Dispatchers.Default) { SmartInputParser.parse(textSnapshot, catalog.parserAccountHints, catalog.parserCategoryHints, primaryAccountId, today, categoryRules) }
        if (smartText != textSnapshot) return@LaunchedEffect
        val (merged, keys) = smartOverrides.mergeWithKeys(parsed)
        parsedEntries.clear(); parsedEntries.addAll(merged); displayedKeys = keys; parsedForText = textSnapshot
    }

    fun submitLocalSmart(closeAfter: Boolean) {
        if (smartText.isBlank() || parsedForText != smartText) {
            errorMsg = "文本已修改，正在重新识别最新内容，请稍候再保存"
            return
        }
        if (parsedEntries.isEmpty() || parsedEntries.none { it.amount?.isPositive == true }) {
            errorMsg = "未识别到金额，请试试「打车 13 元」"
            return
        }
        val drafts = ArrayList<DraftTransaction>(parsedEntries.size)
        var failure: String? = null
        for ((idx, e) in parsedEntries.withIndex()) {
            val amt = e.amount?.takeIf { it.isPositive }
            if (amt == null) {
                failure = "第 ${idx + 1} 笔未识别到有效金额，请检查后再保存"
                break
            }
            val ts = if (e.date == today) System.currentTimeMillis() else e.date.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            try {
                drafts.add(catalog.buildEditorDraft(e.kind, amt, ts, e.accountId.orEmpty(), e.toAccountId, e.categoryId, selectedExpenseCatId, selectedIncomeCatId, e.note))
            } catch (err: Exception) {
                failure = "第 ${idx + 1} 笔：${err.message ?: "缺少必要信息，请检查账户与分类"}"
                break
            }
        }
        if (failure != null || drafts.size != parsedEntries.size) {
            errorMsg = failure ?: "有账单缺少必要信息，请检查后再保存"
            return
        }
        errorMsg = null; confirmHaptic()
        val first = parsedEntries.first()
        val summary = if (drafts.size == 1) "已记 ${first.note.ifBlank { first.categoryName ?: "账单" }} ${first.amount?.format().orEmpty()}" else "已记 ${drafts.size} 笔 · 合计 ${Money(parsedEntries.sumOf { it.amount?.minor ?: 0L }).format()}"
        onCommit(drafts, first.accountId, summary, closeAfter, emptyList())
        if (!closeAfter) {
            savedBannerText = "✓ $summary"
            smartText = ""; parsedEntries.clear(); displayedKeys = emptyList(); parsedForText = ""; smartOverrides = SmartPreviewOverrides()
        }
    }

    fun triggerAiParse() {
        if (!aiEnabled || smartText.isBlank() || aiParsing) return
        val snapshot = smartText.trim(); errorMsg = null; aiParsing = true; keyboardController?.hide()
        aiScope.launch {
            val res = onParseWithAi(snapshot); aiParsing = false
            res.onSuccess { parsed ->
                if (parsed.items.isNotEmpty()) onAiDraftsReady(parsed) else { forceLocalPreview = true; errorMsg = parsed.globalWarning ?: "未能整理出账单，已为你切换为直接记账" }
            }.onFailure { err ->
                forceLocalPreview = true
                errorMsg = if (err.message?.contains("网络未连接") == true) "网络未连接，已为你切换为直接记账" else "${err.message ?: "服务暂不可用"}，已为你切换为直接记账"
            }
        }
    }

    fun submitKeypad(amount: Money?) {
        val validAmount = amount?.takeIf { it.isPositive } ?: run { errorMsg = "请输入大于 0 的金额"; return }
        errorMsg = null
        runCatching {
            val ts = chosenDateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val (kind, catId, toAcc) = when (currentTab) {
                EditorTab.EXPENSE -> Triple(if (isReimbursePending) ParsedEntryKind.REIMBURSE else ParsedEntryKind.EXPENSE, selectedExpenseCatId, null)
                EditorTab.INCOME -> Triple(ParsedEntryKind.INCOME, selectedIncomeCatId, null)
                EditorTab.TRANSFER -> Triple(ParsedEntryKind.TRANSFER, null, targetAccountId)
                EditorTab.SPECIAL -> Triple(specialAction.entryKind, selectedExpenseCatId, if (specialAction == SpecialAction.REPAYMENT) targetAccountId else null)
            }
            val fee = if (currentTab == EditorTab.TRANSFER) Money.parse(extraFeeInput) ?: Money.ZERO else Money.ZERO
            val entryDiscount = if (currentTab == EditorTab.EXPENSE && !isReimbursePending) discount else Money.ZERO
            val draft = catalog.buildEditorDraft(kind, validAmount, ts, primaryAccountId, toAcc, catId, selectedExpenseCatId, selectedIncomeCatId, note, entryDiscount, fee, aaPeopleCount)
            confirmHaptic()
            val label = when (currentTab) {
                EditorTab.EXPENSE -> if (isReimbursePending) "待报销" else catalog.accountMap[selectedExpenseCatId]?.name ?: "支出"
                EditorTab.INCOME -> catalog.accountMap[selectedIncomeCatId]?.name ?: "收入"
                EditorTab.TRANSFER -> "转账"
                EditorTab.SPECIAL -> specialAction.label
            }
            if (note.isNotBlank() && (currentTab == EditorTab.EXPENSE || currentTab == EditorTab.INCOME) && catId != null) {
                SmartInputParser.extractLearningKeyword(note)?.let { onLearnCategoryRule(it, catId) }
            }
            onCommit(listOf(draft), if (currentTab == EditorTab.EXPENSE || currentTab == EditorTab.INCOME) primaryAccountId else null, "已记 $label ${validAmount.format()}", true, selectedTagIds.toList())
        }.onFailure { errorMsg = it.message ?: "无法保存该笔记录" }
    }

    Column(Modifier.fillMaxSize().background(colors.canvas).statusBarsPadding().navigationBarsPadding().imePadding()) {
        EditorTopBar(composerMode, tabLabels, selectedTabIndex, { selectedTabIndex = it; errorMsg = null }, { requestClose() })
        AnimatedVisibility(savedBannerText != null, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.screenHorizontal, vertical = FolioSpacing.xs), Alignment.Center) {
                Text(savedBannerText.orEmpty(), style = MaterialTheme.typography.labelMedium, color = colors.softButtonText, modifier = Modifier.clip(CircleShape).background(colors.softButtonBg).padding(horizontal = FolioSpacing.lg, vertical = 5.dp))
            }
        }
        if (composerMode == ComposerMode.TEXT) {
            EditorQuickTextPane(
                smartText, {
                    smartText = it; parsedEntries.clear(); displayedKeys = emptyList(); parsedForText = ""
                    smartOverrides = SmartPreviewOverrides(); errorMsg = null
                }, textFocusRequester, parsedEntries, catalog.accountMap,
                catalog.expenseCategories, catalog.incomeCategories, catalog.fundingAccounts, quickTemplates, today,
                isTakeoverMode, showSoftReviewPill, aiParsing, errorMsg, { forceLocalPreview = true }, ::triggerAiParse,
                onApplyTemplate = { tpl ->
                    runCatching {
                        val accId = tpl.accountId ?: primaryAccountId
                        val draft = if (tpl.isIncome) LedgerEngine.income(ledgerId, System.currentTimeMillis(), accId, tpl.categoryId, tpl.amount, note = tpl.label)
                        else LedgerEngine.expense(ledgerId, System.currentTimeMillis(), accId, tpl.categoryId, tpl.amount, note = tpl.label)
                        onCommit(listOf(draft), accId, "已记 ${tpl.label} ${tpl.amount.format()}", true, emptyList())
                    }.onFailure { errorMsg = it.message ?: "模板账户或分类已失效，请编辑模板后再使用" }
                },
                onAddTemplate = { editingTemplate = null; showTemplateEditor = true },
                onEditTemplate = { editingTemplate = it; showTemplateEditor = true },
                onLearnCategoryRule = onLearnCategoryRule,
                onSwitchToAa = { entry ->
                    selectedTabIndex = EditorTab.SPECIAL.ordinal; specialAction = SpecialAction.AA
                    entry.categoryId?.takeIf { catalog.accountMap[it]?.type == AccountType.EXPENSE }?.let { selectedExpenseCatId = it }
                    entry.accountId?.takeIf { id -> catalog.fundingAccounts.any { it.id == id } }?.let { primaryAccountId = it }
                    entry.amount?.let { exprState.value = it.formatPlainInput() }; note = entry.note; composerMode = ComposerMode.KEYPAD
                },
                onSwitchToKeypad = { composerMode = ComposerMode.KEYPAD; onComposerModeChange(ComposerMode.KEYPAD) },
                onSubmitSmart = { closeAfter -> if (isTakeoverMode) triggerAiParse() else submitLocalSmart(closeAfter) },
                subcategoriesByParent = catalog.subcategoriesByParent,
                canSubmitSmart = parsedForText == smartText && smartText.isNotBlank(),
                onEntryEdited = { idx, updated, change ->
                    val key = displayedKeys.getOrNull(idx)
                    smartOverrides = smartOverrides.withEdit(key, updated, change)
                    if (idx in parsedEntries.indices) parsedEntries[idx] = updated
                    errorMsg = null
                },
                onRemoveEntry = { idx ->
                    if (idx in parsedEntries.indices) {
                        val key = displayedKeys.getOrNull(idx)
                        smartOverrides = smartOverrides.withRemoval(key)
                        parsedEntries.removeAt(idx)
                        displayedKeys = displayedKeys.filterIndexed { i, _ -> i != idx }
                        errorMsg = null
                    }
                },
            )
        } else {
            val amountColor = when (currentTab) { EditorTab.INCOME -> colors.income; EditorTab.TRANSFER -> colors.transfer; else -> colors.inkPrimary }
            val expr = exprState.value
            val evaluated = remember(expr) { CalculatorEvaluator.evaluate(expr) }
            EditorAmountHero(expr, evaluated, remember(expr) { expr.drop(1).any { it in "+-×÷" } }, amountColor)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (currentTab) {
                    EditorTab.EXPENSE -> EditorCategoryGrid(catalog.expenseCategories, selectedExpenseCatId, catalog.accountMap) { selectedExpenseCatId = it }
                    EditorTab.INCOME -> EditorCategoryGrid(catalog.incomeCategories, selectedIncomeCatId, catalog.accountMap) { selectedIncomeCatId = it }
                    EditorTab.TRANSFER -> EditorTransferPanel(catalog.fundingAccounts, primaryAccountId, targetAccountId, extraFeeInput, { primaryAccountId = it }, { targetAccountId = it }, { val t = primaryAccountId; primaryAccountId = targetAccountId; targetAccountId = t }, { extraFeeInput = it })
                    EditorTab.SPECIAL -> EditorSpecialPanel(
                        specialAction, catalog.fundingAccounts, catalog.assetAccounts, catalog.liabilityAccounts, primaryAccountId, targetAccountId, { exprState.value }, aaPeopleCount,
                        onSelectAction = { act ->
                            specialAction = act
                            if (act == SpecialAction.REPAYMENT) {
                                catalog.liabilityAccounts.firstOrNull()?.let { targetAccountId = it.id }
                                if (catalog.assetAccounts.none { it.id == primaryAccountId }) catalog.assetAccounts.firstOrNull()?.let { primaryAccountId = it.id }
                            }
                        },
                        onPrimaryChange = { primaryAccountId = it }, onTargetChange = { targetAccountId = it },
                        onFillRepayment = { exprState.value = it.formatPlainInput() }, onAaPeopleChange = { aaPeopleCount = it },
                        expenseCategories = catalog.expenseCategories,
                        subcategoriesByParent = catalog.subcategoriesByParent,
                        selectedExpenseCatId = selectedExpenseCatId,
                        onExpenseCatChange = { selectedExpenseCatId = it },
                    )
                }
            }
            val activeCatId = if (currentTab == EditorTab.EXPENSE) selectedExpenseCatId else selectedIncomeCatId
            val stripParent = remember(catalog, activeCatId, currentTab) {
                if (currentTab != EditorTab.EXPENSE && currentTab != EditorTab.INCOME) null
                else {
                    val sel = catalog.accountMap[activeCatId]
                    val expectedType = if (currentTab == EditorTab.EXPENSE) AccountType.EXPENSE else AccountType.INCOME
                    catalog.accountMap[sel?.parentId ?: activeCatId]?.takeIf { it.parentId == null && it.type == expectedType }
                }
            }
            val stripSubs = stripParent?.let { catalog.subcategoriesByParent[it.id] }.orEmpty()
            AnimatedVisibility(
                visible = stripParent != null && stripSubs.isNotEmpty(),
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                if (stripParent != null) {
                    EditorSubcategoryStrip(
                        parent = stripParent,
                        subcategories = stripSubs,
                        selectedCatId = activeCatId,
                        onSelect = { id ->
                            if (currentTab == EditorTab.EXPENSE) selectedExpenseCatId = id else selectedIncomeCatId = id
                        },
                    )
                }
            }
            EditorKeypadSection(
                exprState = exprState, note = note,
                notePlaceholder = if (currentTab == EditorTab.SPECIAL && (specialAction == SpecialAction.LEND || specialAction == SpecialAction.BORROW)) "填写对方姓名或事由..." else "添加备注或商户...",
                onNoteChange = { note = it }, onSwitchToText = { composerMode = ComposerMode.TEXT; onComposerModeChange(ComposerMode.TEXT) },
                selectedTags = tags.filter { it.id in selectedTagIds }, onOpenTags = { showTagSheet = true },
                chosenDateTime = chosenDateTime, today = today, onOpenDateTime = { showDateTimeSheet = true },
                primaryAccountName = catalog.accountMap[primaryAccountId]?.displayName.orEmpty(),
                showAccountChip = currentTab == EditorTab.EXPENSE || currentTab == EditorTab.INCOME, onOpenAccount = { showAccountSheet = true },
                showExpenseExtras = currentTab == EditorTab.EXPENSE, isReimbursePending = isReimbursePending, onToggleReimburse = { isReimbursePending = !isReimbursePending },
                discount = discount, onOpenDiscount = { showDiscountSheet = true }, errorMsg = errorMsg,
                onClearError = { errorMsg = null }, onError = { errorMsg = it }, onSubmit = ::submitKeypad,
            )
        }
    }
    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text("放弃当前记账内容？") },
            text = { Text("当前已输入的内容尚未保存，退出后将丢失。") },
            confirmButton = {
                TextButton(onClick = { showDiscardConfirm = false; onDismiss() }) {
                    Text("放弃退出", color = colors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) { Text("保留编辑") }
            },
            containerColor = colors.surface,
            titleContentColor = colors.inkPrimary,
            textContentColor = colors.inkSecondary,
        )
    }
    EditorMetaSheetHost(showDateTimeSheet, { showDateTimeSheet = false }, chosenDateTime, { chosenDateTime = it; showDateTimeSheet = false }, showTagSheet, tags, selectedTagIds, { id -> selectedTagIds = if (id in selectedTagIds) selectedTagIds - id else selectedTagIds + id }, onCreateTag, { showTagSheet = false }, showDiscountSheet, discount, { showDiscountSheet = false }, { discount = it }, showAccountSheet, catalog.fundingAccounts, primaryAccountId, { primaryAccountId = it }, { showAccountSheet = false })
    if (showTemplateEditor) QuickTemplateEditorSheet(
        editing = editingTemplate,
        expenseCategories = catalog.expenseCategories,
        fundingAccounts = catalog.fundingAccounts,
        onDismiss = { showTemplateEditor = false; editingTemplate = null },
        onSave = onSaveTemplate,
        onDelete = onDeleteTemplate,
        subcategoriesByParent = catalog.subcategoriesByParent,
    )
}

@Composable
private fun EditorTopBar(mode: ComposerMode, tabLabels: List<String>, selectedTabIndex: Int, onSelectTab: (Int) -> Unit, onClose: () -> Unit) {
    val colors = LocalFolioColors.current
    Row(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = FolioSpacing.md), Arrangement.spacedBy(FolioSpacing.sm), Alignment.CenterVertically) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { HeaderIconButton(FolioIcons.Close, onClose, "关闭") }
        if (mode == ComposerMode.TEXT) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Text("快速记账", style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary) }
        } else {
            EditorialSegmentedBar(tabLabels, selectedTabIndex, onSelectTab, Modifier.weight(1f))
        }
        Spacer(Modifier.size(40.dp))
    }
}

@Composable
private fun EditorMetaSheetHost(
    showDate: Boolean, onDismissDate: () -> Unit, dateTime: LocalDateTime, onDate: (LocalDateTime) -> Unit,
    showTag: Boolean, tags: List<TagModel>, selectedTagIds: Set<String>, onToggleTag: (String) -> Unit, onCreateTag: suspend (String, String) -> Result<TagModel>, onDismissTag: () -> Unit,
    showDiscount: Boolean, discount: Money, onDismissDiscount: () -> Unit, onDiscount: (Money) -> Unit,
    showAccount: Boolean, accounts: List<AccountModel>, selectedAccountId: String, onAccount: (String) -> Unit, onDismissAccount: () -> Unit,
) {
    if (showDate) DateTimePickerSheet(dateTime, onDismissDate, onDate)
    if (showTag) TagPickerSheet(tags, selectedTagIds, onToggleTag, onCreateTag, onDismissTag)
    if (showDiscount) DiscountInputSheet(discount, onDismissDiscount, onDiscount)
    if (showAccount) AccountQuickPickerSheet(accounts, selectedAccountId, { onAccount(it); onDismissAccount() }) { onDismissAccount() }
}

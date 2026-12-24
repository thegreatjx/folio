package app.folio.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.Money
import app.folio.core.ledger.ParsedEntry
import app.folio.core.ledger.ParsedEntryKind
import app.folio.core.ledger.ParsedField
import app.folio.core.ledger.SmartInputParser
import app.folio.data.repo.AccountModel
import app.folio.feature.ai.ui.AiQuickEntryCapsule
import app.folio.feature.ai.ui.AiTakeoverHintCard
import app.folio.feature.quickentry.data.QuickTemplateModel
import app.folio.feature.quickentry.ui.ParsedEntryCard
import app.folio.feature.quickentry.ui.QuickTemplateStrip
import app.folio.ui.components.*
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import java.time.LocalDate

@Composable
internal fun ColumnScope.EditorQuickTextPane(
    smartText: String, onSmartTextChange: (String) -> Unit, textFocusRequester: FocusRequester,
    parsedEntries: List<ParsedEntry>, accountMap: Map<String, AccountModel>,
    expenseCategories: List<AccountModel>, incomeCategories: List<AccountModel>, fundingAccounts: List<AccountModel>,
    quickTemplates: List<QuickTemplateModel>, today: LocalDate, isTakeoverMode: Boolean, showSoftReviewPill: Boolean,
    aiParsing: Boolean, errorMsg: String?, onForceLocalPreview: () -> Unit, onTriggerAiParse: () -> Unit,
    onApplyTemplate: (QuickTemplateModel) -> Unit, onAddTemplate: () -> Unit, onEditTemplate: (QuickTemplateModel) -> Unit,
    onLearnCategoryRule: (String, String) -> Unit, onSwitchToAa: (ParsedEntry) -> Unit,
    onSwitchToKeypad: () -> Unit, onSubmitSmart: (Boolean) -> Unit,
    subcategoriesByParent: Map<String, List<AccountModel>> = emptyMap(),
    canSubmitSmart: Boolean = true,
    onEntryEdited: (Int, ParsedEntry, String) -> Unit = { _, _, _ -> },
    onRemoveEntry: (Int) -> Unit = {},
) {
    val colors = LocalFolioColors.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var expandedMultiIdx by remember { mutableIntStateOf(0) }
    var editingChipField by remember(smartText) { mutableStateOf<Pair<Int, String>?>(null) }
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = FolioSpacing.screenHorizontal, vertical = FolioSpacing.sm),
        Arrangement.spacedBy(FolioSpacing.lg),
    ) {
        FolioCard(cornerRadius = FolioRadii.card) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).border(0.5.dp, colors.accent.copy(alpha = 0.35f), RoundedCornerShape(FolioRadii.card)).padding(horizontal = FolioSpacing.lg, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md),
            ) {
                Box(Modifier.weight(1f)) {
                    if (smartText.isEmpty()) Text("输入消费，如：午饭 25 工商银行", style = MaterialTheme.typography.bodyLarge, color = colors.inkTertiary)
                    BasicTextField(
                        value = smartText, onValueChange = onSmartTextChange, minLines = 1, maxLines = 4,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.inkPrimary, fontSize = 16.sp, lineHeight = 22.sp),
                        cursorBrush = SolidColor(colors.accent), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { keyboardController?.hide() }), modifier = Modifier.fillMaxWidth().focusRequester(textFocusRequester),
                    )
                }
                if (smartText.isNotEmpty()) Icon(FolioIcons.Close, "清空", Modifier.size(18.dp).pressScaleClickable(haptic = FolioHaptic.TICK) { onSmartTextChange("") }, colors.inkTertiary)
            }
        }
        AiQuickEntryCapsule(visible = showSoftReviewPill, loading = aiParsing, label = "智能整理", subtle = true, onClick = onTriggerAiParse)
        if (smartText.isBlank()) {
            QuickTemplateStrip(templates = quickTemplates, accountMap = accountMap, onApplyTemplate = onApplyTemplate, onAddTemplate = onAddTemplate, onEditTemplate = onEditTemplate)
        }
        errorMsg?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = colors.danger) }
        EditorQuickPreviewArea(
            parsedEntries, accountMap, today, isTakeoverMode, aiParsing, expandedMultiIdx,
            { expandedMultiIdx = it },
            { idx -> if (editingChipField?.first == idx) editingChipField = null; onRemoveEntry(idx) },
            onSwitchToAa,
        ) { idx, field -> editingChipField = idx to field }
        editingChipField?.let { (idx, field) ->
            parsedEntries.getOrNull(idx)?.let { target ->
                EditorChipEditCard(target, field, incomeCategories, expenseCategories, fundingAccounts, today, onLearnCategoryRule,
                    onUpdate = { updated -> onEntryEdited(idx, updated, field) }, onDone = { editingChipField = null },
                    accountMap = accountMap, subcategoriesByParent = subcategoriesByParent)
            }
        }
    }
    HairlineDivider()
    EditorQuickBottomBar(isTakeoverMode, aiParsing, parsedEntries.count { it.amount?.isPositive == true }, canSubmitSmart, onSwitchToKeypad, onForceLocalPreview, onTriggerAiParse, onSubmitSmart)
}

@Composable
private fun EditorQuickPreviewArea(
    parsedEntries: List<ParsedEntry>, accountMap: Map<String, AccountModel>, today: LocalDate,
    isTakeoverMode: Boolean, aiParsing: Boolean, expandedMultiIdx: Int, onExpand: (Int) -> Unit,
    onRemoveEntry: (Int) -> Unit, onSwitchToAa: (ParsedEntry) -> Unit, onEditField: (Int, String) -> Unit,
) {
    Box(Modifier.fillMaxWidth().heightIn(min = 96.dp)) {
        when {
            isTakeoverMode -> AiTakeoverHintCard(loading = aiParsing)
            parsedEntries.isEmpty() -> FolioCard {
                Column(Modifier.fillMaxWidth().padding(FolioSpacing.xl), Arrangement.spacedBy(FolioSpacing.sm)) {
                    Text("实时智能识别预览", style = MaterialTheme.typography.titleSmall, color = LocalFolioColors.current.inkPrimary)
                    Text("支持单笔或多笔连续输入（如「早餐 8 午饭 25 打车 13」），自动匹配分类、金额、日期与银行卡。", style = MaterialTheme.typography.bodyMedium, color = LocalFolioColors.current.inkSecondary)
                }
            }
            else -> Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                if (parsedEntries.size > 1) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.xs), Arrangement.SpaceBetween) {
                        Text("识别到 ${parsedEntries.size} 笔", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = LocalFolioColors.current.accent)
                        Text("合计 ${Money(parsedEntries.sumOf { it.amount?.minor ?: 0L }).format()}", style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures), color = LocalFolioColors.current.inkSecondary)
                    }
                }
                parsedEntries.forEachIndexed { idx, entry ->
                    val isSingle = parsedEntries.size == 1
                    ParsedEntryCard(entry, accountMap, today, isSingle, isSingle || expandedMultiIdx == idx, { onExpand(idx) }, if (isSingle) null else ({ onRemoveEntry(idx) }), { field -> onEditField(idx, field) }, { onSwitchToAa(entry) })
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditorChipEditCard(
    target: ParsedEntry, field: String, incomeCategories: List<AccountModel>, expenseCategories: List<AccountModel>,
    fundingAccounts: List<AccountModel>, today: LocalDate, onLearnCategoryRule: (String, String) -> Unit,
    onUpdate: (ParsedEntry) -> Unit, onDone: () -> Unit,
    accountMap: Map<String, AccountModel> = emptyMap(),
    subcategoriesByParent: Map<String, List<AccountModel>> = emptyMap(),
) {
    val colors = LocalFolioColors.current
    FolioCard {
        Column(Modifier.padding(FolioSpacing.lg), Arrangement.spacedBy(FolioSpacing.md)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(
                    when (field) {
                        "cat" -> "修改分类"
                        "acc" -> if (target.kind == ParsedEntryKind.REPAYMENT) "修改付款资产账户" else if (target.kind == ParsedEntryKind.TRANSFER) "修改转出账户" else "修改付款/入账账户"
                        "toAcc" -> if (target.kind == ParsedEntryKind.REPAYMENT) "修改还款目标账户" else "修改转入账户"
                        else -> "修改日期"
                    },
                    style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary,
                )
                Text("完成", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.accent, modifier = Modifier.pressScaleClickable(haptic = FolioHaptic.TICK, onClick = onDone))
            }
            when (field) {
                "cat" -> {
                    val catPool = if (target.kind == ParsedEntryKind.INCOME) incomeCategories else expenseCategories
                    var activeParentId by remember(target.categoryId, catPool) {
                        mutableStateOf(
                            accountMap[target.categoryId]?.parentId?.takeIf { pid -> catPool.any { it.id == pid } }
                                ?: catPool.firstOrNull { it.id == target.categoryId }?.id
                                ?: catPool.firstOrNull()?.id.orEmpty(),
                        )
                    }
                    val activeParent = catPool.firstOrNull { it.id == activeParentId }
                    val activeSubs = activeParent?.let { subcategoriesByParent[it.id] }.orEmpty()
                    val applyCat: (AccountModel, Boolean) -> Unit = { cat, close ->
                        onUpdate(target.copy(categoryId = cat.id, categoryName = cat.name, confidence = target.confidence + (ParsedField.CATEGORY to 1f)))
                        SmartInputParser.extractLearningKeyword(target.note, target.rawSegment)?.let { kw -> onLearnCategoryRule(kw, cat.id) }
                        if (close) onDone()
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            catPool.forEach { cat ->
                                FilterPill(cat.name, activeParentId == cat.id, {
                                    activeParentId = cat.id
                                    applyCat(cat, subcategoriesByParent[cat.id].isNullOrEmpty())
                                })
                            }
                        }
                        if (activeParent != null && activeSubs.isNotEmpty()) {
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterPill("全部${activeParent.name}", target.categoryId == activeParent.id, { applyCat(activeParent, true) })
                                activeSubs.forEach { sub ->
                                    FilterPill(sub.name, target.categoryId == sub.id, { applyCat(sub, true) })
                                }
                            }
                        }
                    }
                }
                "acc" -> {
                    val pool = if (target.kind == ParsedEntryKind.REPAYMENT) {
                        fundingAccounts.filter { it.type == AccountType.ASSET && it.subType != AccountSubType.RECEIVABLE }
                    } else fundingAccounts
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        pool.forEach { acc ->
                            FilterPill(acc.displayName, target.accountId == acc.id, { onUpdate(target.copy(accountId = acc.id, confidence = target.confidence + (ParsedField.ACCOUNT to 1f))); onDone() })
                        }
                    }
                }
                "toAcc" -> {
                    val pool = if (target.kind == ParsedEntryKind.REPAYMENT) {
                        fundingAccounts.filter { it.type == AccountType.LIABILITY && it.subType != AccountSubType.PAYABLE }
                    } else fundingAccounts.filter { it.id != target.accountId }
                    if (pool.isEmpty()) {
                        Text("暂无可选目标账户，请先在资产页添加账户", style = MaterialTheme.typography.labelSmall, color = colors.danger)
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            pool.forEach { acc ->
                                FilterPill(acc.displayName, target.toAccountId == acc.id, { onUpdate(target.copy(toAccountId = acc.id)); onDone() })
                            }
                        }
                    }
                }
                else -> FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("今天" to today, "昨天" to today.minusDays(1), "前天" to today.minusDays(2), "3天前" to today.minusDays(3)).forEach { (lbl, d) ->
                        FilterPill(lbl, target.date == d, { onUpdate(target.copy(date = d)); onDone() })
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorQuickBottomBar(
    isTakeoverMode: Boolean, aiParsing: Boolean, validSmartCount: Int, canSubmitSmart: Boolean,
    onSwitchToKeypad: () -> Unit, onForceLocalPreview: () -> Unit, onTriggerAiParse: () -> Unit, onSubmitSmart: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().background(LocalFolioColors.current.surface).padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
        Arrangement.spacedBy(FolioSpacing.sm), Alignment.CenterVertically,
    ) {
        SoftActionButton("手动记账", onSwitchToKeypad, icon = FolioIcons.Keyboard, height = 48.dp, cornerRadius = FolioRadii.control)
        Spacer(Modifier.weight(1f))
        if (isTakeoverMode) {
            SoftActionButton("直接保存", onForceLocalPreview, secondary = true, enabled = !aiParsing, height = 48.dp, cornerRadius = FolioRadii.control)
            PrimaryActionButton(
                label = if (aiParsing) "整理中…" else "智能整理", onClick = onTriggerAiParse, enabled = !aiParsing,
                icon = if (aiParsing) null else FolioIcons.Sparkle, height = 48.dp, cornerRadius = FolioRadii.control, modifier = Modifier.widthIn(min = 136.dp),
            )
        } else {
            PrimaryActionButton(
                label = if (validSmartCount > 1) "保存 $validSmartCount 笔" else "保存",
                onClick = { onSubmitSmart(true) }, enabled = canSubmitSmart && validSmartCount > 0, height = 48.dp, cornerRadius = FolioRadii.control,
                modifier = Modifier.widthIn(min = 120.dp),
            )
        }
    }
}

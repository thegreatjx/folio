package app.folio.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.*
import app.folio.data.db.SeedData
import app.folio.data.repo.AccountModel
import app.folio.data.repo.TagModel
import app.folio.data.repo.TransactionItem
import app.folio.ui.components.*
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import app.folio.ui.theme.LocalPrivacyMode
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val EDIT_DATE_FMT = DateTimeFormatter.ofPattern("M月d日 HH:mm")

private sealed interface EditValidationError {
    data object InvalidAmount : EditValidationError
    data object NoCategory : EditValidationError
    data object NoAccount : EditValidationError
    data object BelowRefunded : EditValidationError
    data class Detail(val message: String) : EditValidationError
}

@Composable
fun EditTransactionSheet(
    tx: TransactionItem,
    accounts: List<AccountModel>,
    tags: List<TagModel>,
    refundState: LinkedRefundState?,
    onDismiss: () -> Unit,
    onSave: (DraftTransaction, List<String>) -> Unit,
    onCreateTag: (suspend (String, String) -> Result<TagModel>)? = null,
    hideAmounts: Boolean = LocalPrivacyMode.current,
) {
    val isExpense = tx.kind == TransactionKind.EXPENSE
    var amountInput by remember(tx.id) { mutableStateOf(tx.displayAmount.absolute.formatPlainInput()) }
    var accountId by remember(tx.id) { mutableStateOf(tx.primaryAccountId.orEmpty()) }
    var categoryId by remember(tx.id) { mutableStateOf(tx.primaryCategoryId.orEmpty()) }
    var note by remember(tx.id) { mutableStateOf(tx.note.orEmpty()) }
    var chosenDateTime by remember(tx.id) { mutableStateOf(LocalDateTime.ofInstant(Instant.ofEpochMilli(tx.occurredAt), ZoneId.systemDefault())) }
    var discount by remember(tx.id) { mutableStateOf(tx.discount) }
    var selectedTagIds by remember(tx.id) { mutableStateOf(tx.tags.map { it.id }.toSet()) }
    var errorMsg by remember(tx.id) { mutableStateOf<EditValidationError?>(null) }
    var showAccountSheet by remember(tx.id) { mutableStateOf(false) }
    var showDateSheet by remember(tx.id) { mutableStateOf(false) }
    var showTagSheet by remember(tx.id) { mutableStateOf(false) }
    var showDiscountSheet by remember(tx.id) { mutableStateOf(false) }
    var revealAmounts by remember(tx.id) { mutableStateOf(false) }
    val amountsMasked = hideAmounts && !revealAmounts

    val fundingAccounts = remember(accounts) {
        accounts.filter { (it.type == AccountType.ASSET || it.type == AccountType.LIABILITY) && it.subType != AccountSubType.RECEIVABLE && it.subType != AccountSubType.PAYABLE }
    }
    val categories = remember(accounts, isExpense) {
        accounts.filter { it.type == (if (isExpense) AccountType.EXPENSE else AccountType.INCOME) && it.parentId == null }.sortedBy { it.sortOrder }
    }
    val accountMap = remember(accounts) { accounts.associateBy { it.id } }
    val subcategoriesByParent = remember(accounts) {
        accounts.filter { it.parentId != null }.sortedBy { it.sortOrder }.groupBy { it.parentId.orEmpty() }
    }

    val submit = {
        val amt = Money.parse(amountInput.trim())
        when {
            amt == null || !amt.isPositive -> errorMsg = EditValidationError.InvalidAmount
            categoryId.isEmpty() -> errorMsg = EditValidationError.NoCategory
            accountId.isEmpty() -> errorMsg = EditValidationError.NoAccount
            isExpense && refundState != null && amt < refundState.refundedAmount -> errorMsg = EditValidationError.BelowRefunded
            else -> {
                val ts = chosenDateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                val built = runCatching {
                    if (isExpense) LedgerEngine.expense(SeedData.DEFAULT_LEDGER_ID, ts, accountId, categoryId, amt, discount = discount, paymentChannel = PaymentChannel.NONE, payee = tx.payee, note = note.trim().ifEmpty { null }, excludeFromBudget = tx.excludeFromBudget, excludeFromStats = tx.excludeFromStats, id = tx.id)
                    else LedgerEngine.income(SeedData.DEFAULT_LEDGER_ID, ts, accountId, categoryId, amt, paymentChannel = PaymentChannel.NONE, payee = tx.payee, note = note.trim().ifEmpty { null }, id = tx.id)
                }
                built.onSuccess { errorMsg = null; onSave(it, selectedTagIds.toList()) }
                    .onFailure { errorMsg = EditValidationError.Detail(it.message ?: "账单数据校验未通过") }
            }
        }
    }

    FolioBottomSheet(onDismiss, scrollable = true) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = FolioSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.md),
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("编辑账单", style = MaterialTheme.typography.headlineSmall, color = LocalFolioColors.current.inkPrimary)
                SoftActionButton(if (isExpense) "支出" else "收入", {}, enabled = false, height = 32.dp)
            }
            EditAmountCard(
                isExpense = isExpense,
                amountInput = amountInput,
                onAmountChange = { amountInput = it; errorMsg = null },
                discount = discount,
                refundState = refundState,
                masked = amountsMasked,
                onToggleMask = if (hideAmounts) ({ revealAmounts = !revealAmounts }) else null,
                onOpenDiscount = { showDiscountSheet = true },
            )
            Text("分类", style = MaterialTheme.typography.labelMedium, color = LocalFolioColors.current.inkSecondary)
            val selectedParentId = accountMap[categoryId]?.parentId
            val activeParent = categories.firstOrNull { it.id == (selectedParentId ?: categoryId) }
            val activeSubs = activeParent?.let { subcategoriesByParent[it.id] }.orEmpty()
            Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.xs)) {
                EditCategoryStaticGrid(categories, categoryId, accountMap, onSelect = { categoryId = it; errorMsg = null })
                AnimatedVisibility(visible = activeParent != null && activeSubs.isNotEmpty()) {
                    if (activeParent != null) {
                        EditorSubcategoryStrip(
                            parent = activeParent,
                            subcategories = activeSubs,
                            selectedCatId = categoryId,
                            onSelect = { categoryId = it; errorMsg = null },
                            horizontalPadding = 0.dp,
                        )
                    }
                }
            }
            EditMetaFields(accounts, fundingAccounts, accountId, chosenDateTime, selectedTagIds.size, note, { note = it },
                { showAccountSheet = true }, { showDateSheet = true }, { showTagSheet = true })
            errorMsg?.let { err ->
                val message = when (err) {
                    EditValidationError.InvalidAmount -> "请输入大于 0 的有效金额"
                    EditValidationError.NoCategory -> "请选择分类"
                    EditValidationError.NoAccount -> "请选择资金账户"
                    EditValidationError.BelowRefunded -> if (amountsMasked) "修改后的金额不能小于已退款金额 ••••" else "修改后的金额不能小于已退款金额 ${refundState?.refundedAmount?.format().orEmpty()}"
                    is EditValidationError.Detail -> err.message
                }
                Text(message, style = MaterialTheme.typography.bodySmall, color = LocalFolioColors.current.danger)
            }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.sm)) {
                SoftActionButton("取消", onDismiss, Modifier.weight(1f), height = 48.dp)
                PrimaryActionButton(label = "保存修改", onClick = { submit() }, modifier = Modifier.weight(2f), height = 48.dp)
            }
            Spacer(Modifier.height(FolioSpacing.sm))
        }
    }

    if (showDateSheet) DateTimePickerSheet(chosenDateTime, { showDateSheet = false }) { chosenDateTime = it; showDateSheet = false }
    if (showTagSheet) TagPickerSheet(tags, selectedTagIds, { id -> selectedTagIds = if (id in selectedTagIds) selectedTagIds - id else selectedTagIds + id }, onCreateTag) { showTagSheet = false }
    if (showDiscountSheet) {
        EditDiscountInputSheet(
            initialDiscount = discount,
            onDismiss = { showDiscountSheet = false },
            onApply = { discount = it; showDiscountSheet = false },
            hideAmounts = hideAmounts,
        )
    }
    if (showAccountSheet) AccountQuickPickerSheet(fundingAccounts, accountId, { accountId = it; showAccountSheet = false; errorMsg = null }) { showAccountSheet = false }
}

@Composable
private fun EditCategoryStaticGrid(
    categories: List<AccountModel>,
    selectedCatId: String,
    accountMap: Map<String, AccountModel> = emptyMap(),
    onSelect: (String) -> Unit,
) {
    val colors = LocalFolioColors.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(FolioSpacing.md)) {
        categories.chunked(5).forEach { rowCats ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(FolioSpacing.xs)) {
                rowCats.forEach { cat ->
                    val isSel = cat.id == selectedCatId || accountMap[selectedCatId]?.parentId == cat.id
                    Column(
                        modifier = Modifier
                            .weight(1f)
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
                            color = if (isSel) colors.inkPrimary else colors.inkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                repeat(5 - rowCats.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun EditAmountCard(
    isExpense: Boolean,
    amountInput: String,
    onAmountChange: (String) -> Unit,
    discount: Money,
    refundState: LinkedRefundState?,
    masked: Boolean,
    onToggleMask: (() -> Unit)?,
    onOpenDiscount: () -> Unit,
) {
    val colors = LocalFolioColors.current
    val focusManager = LocalFocusManager.current
    FolioCard {
        Column(Modifier.fillMaxWidth().padding(FolioSpacing.lg), verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(if (isExpense) "实付金额" else "收入金额", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                if (onToggleMask != null) {
                    FilterPill(if (masked) "显示金额" else "隐藏金额", !masked, onToggleMask)
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                Text("¥", style = MaterialTheme.typography.headlineMedium, color = colors.inkSecondary)
                BasicTextField(
                    value = amountInput,
                    onValueChange = { raw -> onAmountChange(raw.filter { it.isDigit() || it == '.' }) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.displaySmall.copy(fontSize = 36.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = FolioTabularFeatures, color = colors.inkPrimary, textAlign = TextAlign.Start),
                    cursorBrush = SolidColor(colors.accent),
                    visualTransformation = if (masked) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                    modifier = Modifier.weight(1f),
                )
            }
            if (isExpense) {
                val discountLabel = when {
                    masked -> "优惠 ••••"
                    discount.isPositive -> "优惠 ${discount.format()}"
                    else -> "优惠 ¥0.00"
                }
                SoftActionButton(discountLabel, onOpenDiscount, icon = FolioIcons.Percent, height = 36.dp)
                if (discount.isPositive) {
                    val originalPrice = (Money.parse(amountInput.trim()) ?: Money.ZERO) + discount
                    Text(
                        if (masked) "原价 ••••（实付 + 优惠）" else "原价 ${originalPrice.format()}（实付 + 优惠）",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkSecondary,
                    )
                }
            }
            if (isExpense && refundState != null && refundState.refundedAmount.isPositive) {
                Text(
                    if (masked) "该账单已累计退款 ••••，修改后的金额不能小于已退款金额。" else "该账单已累计退款 ${refundState.refundedAmount.format()}，修改后的金额不能小于已退款金额。",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.inkSecondary,
                )
            }
        }
    }
}

@Composable
private fun EditDiscountInputSheet(
    initialDiscount: Money,
    onDismiss: () -> Unit,
    onApply: (Money) -> Unit,
    hideAmounts: Boolean = LocalPrivacyMode.current,
) {
    val colors = LocalFolioColors.current
    var revealAmount by remember { mutableStateOf(false) }
    val masked = hideAmounts && !revealAmount
    var input by remember(initialDiscount) {
        mutableStateOf(if (initialDiscount.isPositive) initialDiscount.formatPlainInput() else "")
    }
    var err by remember { mutableStateOf<String?>(null) }

    FolioBottomSheet(onDismiss, scrollable = true) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("记录立减 / 优惠", style = MaterialTheme.typography.headlineSmall, color = colors.inkPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                if (hideAmounts) {
                    FilterPill(if (masked) "显示金额" else "隐藏金额", !masked, { revealAmount = !revealAmount })
                }
                if (initialDiscount.isPositive || input.isNotEmpty()) {
                    SoftActionButton("清除", { onApply(Money.ZERO); onDismiss() }, destructive = true, height = 32.dp)
                }
            }
        }
        Text("仅记录已享立减或满减优惠，首页流水将自动展示「省 ¥X.XX」。", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
        MaskedAmountFieldRow("优惠金额", input, { input = it; err = null }, "如 5.00", prefix = "¥", masked = masked)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
            listOf("2", "5", "10", "20").forEach { preset ->
                FilterPill("¥$preset", input == preset, { input = preset; err = null })
            }
        }
        err?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = colors.danger) }
        PrimaryActionButton("确认优惠", {
            if (input.isBlank()) { onApply(Money.ZERO); onDismiss(); return@PrimaryActionButton }
            val parsed = Money.parse(input)
            if (parsed == null || parsed.isNegative) { err = "请输入有效的优惠金额"; return@PrimaryActionButton }
            onApply(parsed); onDismiss()
        }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(FolioSpacing.sm))
    }
}

@Composable
private fun EditMetaFields(
    accounts: List<AccountModel>, fundingAccounts: List<AccountModel>, accountId: String, chosenDateTime: LocalDateTime,
    tagCount: Int, note: String, onNoteChange: (String) -> Unit, onOpenAccount: () -> Unit, onOpenDate: () -> Unit, onOpenTag: () -> Unit,
) {
    val colors = LocalFolioColors.current
    Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(FolioSpacing.sm)) {
            SoftActionButton(accounts.firstOrNull { it.id == accountId }?.displayName ?: "选择账户", onOpenAccount, icon = FolioIcons.Assets, height = 40.dp)
            SoftActionButton(chosenDateTime.format(EDIT_DATE_FMT), onOpenDate, icon = FolioIcons.Calendar, height = 40.dp)
            SoftActionButton(if (tagCount > 0) "标签 ($tagCount)" else "标签", onOpenTag, icon = FolioIcons.Tag, height = 40.dp)
        }
        BasicTextField(
            value = note,
            onValueChange = onNoteChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.inkPrimary),
            cursorBrush = SolidColor(colors.accent),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(FolioRadii.control))
                .background(colors.surfaceSubtle)
                .padding(horizontal = FolioSpacing.md, vertical = 12.dp),
            decorationBox = { inner ->
                Box {
                    if (note.isEmpty()) Text("备注（可选）", style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
                    inner()
                }
            },
        )
    }
}

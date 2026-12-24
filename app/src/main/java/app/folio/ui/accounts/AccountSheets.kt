package app.folio.ui.accounts

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.Money
import app.folio.data.bank.BankCatalog
import app.folio.data.bank.BankPreset
import app.folio.data.bank.InstitutionGroup
import app.folio.data.repo.AccountModel
import app.folio.data.repo.CreateAccountInput
import app.folio.ui.components.*
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors

@Composable
internal fun AddAccountOverlay(onDismiss: () -> Unit, onSave: (CreateAccountInput) -> Unit) {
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
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showDiscardDraft by remember { mutableStateOf(false) }
    val hasStep2Draft = cardLast4.isNotBlank() || balanceInput.isNotBlank() || limitInput.isNotBlank() || accountNote.isNotBlank()

    fun requestBack() {
        if (step == 2 && hasStep2Draft) showDiscardDraft = true
        else if (step == 2) step = 1
        else onDismiss()
    }
    BackHandler(enabled = true) { requestBack() }

    val groupLabels = remember { InstitutionGroup.entries.map { it.label } }
    val popularRows = remember { BankCatalog.popularBanks.chunked(3) }
    val searchMatches = remember(search) { if (search.isNotBlank()) BankCatalog.search(search) else emptyList() }

    fun pickPreset(preset: BankPreset) {
        chosenPreset = preset
        isCreditCard = preset.code == "HUABEI" || preset.code == "BAITIAO"
        alias = if (preset.group == InstitutionGroup.BANK) "${preset.shortName}储蓄卡" else preset.shortName
        step = 2
    }

    Column(Modifier.fillMaxSize().background(colors.canvas).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = FolioSpacing.md), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            HeaderIconButton(if (step == 1) FolioIcons.Close else FolioIcons.ChevronLeft, { requestBack() }, if (step == 1) "关闭" else "上一步")
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(FolioSpacing.xs)) {
                Text(if (step == 1) "选择开户行或账户" else "填写账户信息", style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 2).forEach { s ->
                        Box(Modifier.size(if (step == s) 16.dp else 6.dp, 4.dp).clip(CircleShape).background(if (step == s) colors.accent else colors.inkTertiary.copy(alpha = 0.35f)))
                    }
                }
            }
            Spacer(Modifier.width(48.dp))
        }

        if (step == 1) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = FolioSpacing.screenHorizontal, vertical = FolioSpacing.sm), Arrangement.spacedBy(FolioSpacing.lg)) {
                SearchBarBox(search, { search = it }, "搜索银行或拼音首字母（如 zs 招商、js 建设）")
                EditorialSegmentedBar(groupLabels, groupIdx, { groupIdx = it })

                val selectedGroup = InstitutionGroup.entries[groupIdx]
                when {
                    search.isNotBlank() -> FolioCard {
                        if (searchMatches.isEmpty()) {
                            Box(Modifier.fillMaxWidth().padding(FolioSpacing.xxl), Alignment.Center) {
                                Text("未找到匹配银行，可点「现金与其他」自定义", style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
                            }
                        } else {
                            searchMatches.forEachIndexed { idx, bank ->
                                BankPickRow(bank) { pickPreset(bank) }
                                if (idx < searchMatches.lastIndex) HairlineDivider(startIndent = ACCOUNTS_DIVIDER_INDENT)
                            }
                        }
                    }
                    selectedGroup == InstitutionGroup.BANK -> {
                        Text("常用银行", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                        FolioCard {
                            Column(Modifier.padding(FolioSpacing.lg), Arrangement.spacedBy(FolioSpacing.lg)) {
                                popularRows.forEach { rowBanks ->
                                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
                                        rowBanks.forEach { bank ->
                                            Column(
                                                Modifier.weight(1f).clip(RoundedCornerShape(FolioRadii.control)).pressScaleClickable(pressedScale = 0.95f, haptic = FolioHaptic.TICK) { pickPreset(bank) }.padding(vertical = 6.dp),
                                                Arrangement.spacedBy(6.dp),
                                                Alignment.CenterHorizontally,
                                            ) {
                                                BankBadge(bank.monogram, bank.brandColor, size = 46.dp, fontSize = 18.sp, bankCode = bank.code)
                                                Text(bank.shortName, style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp), color = colors.inkPrimary, maxLines = 1)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        Text("更多国内银行", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                        FolioCard {
                            BankCatalog.moreBanks.forEachIndexed { idx, bank ->
                                BankPickRow(bank) { pickPreset(bank) }
                                if (idx < BankCatalog.moreBanks.lastIndex) HairlineDivider(startIndent = ACCOUNTS_DIVIDER_INDENT)
                            }
                        }
                    }
                    else -> {
                        val pool = if (selectedGroup == InstitutionGroup.WALLET) BankCatalog.wallets else BankCatalog.others
                        FolioCard {
                            pool.forEachIndexed { idx, item ->
                                BankPickRow(item) { pickPreset(item) }
                                if (idx < pool.lastIndex) HairlineDivider(startIndent = ACCOUNTS_DIVIDER_INDENT)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(FolioSpacing.lg))
            }
        } else {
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
                "preview", alias.ifBlank { preset.shortName }, resolvedSubType.defaultType, resolvedSubType,
                if (isLiabilityForm && previewBal.isPositive) -previewBal else previewBal,
                cardLast4.ifBlank { null }, Money.parse(limitInput),
                billingDay.toIntOrNull()?.takeIf { it in 1..31 }, repaymentDay.toIntOrNull()?.takeIf { it in 1..31 },
                bankCode = preset.code, bankName = preset.shortName, brandColorHex = preset.brandColorHex, accountNote = accountNote.ifBlank { null },
            )

            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = FolioSpacing.screenHorizontal, vertical = FolioSpacing.sm), Arrangement.spacedBy(FolioSpacing.lg)) {
                Box(Modifier.padding(horizontal = FolioSpacing.sm)) { BankCardFace(previewModel, masked = false) }
                if (preset.group == InstitutionGroup.BANK) {
                    EditorialSegmentedBar(listOf("储蓄卡", "信用卡"), if (isCreditCard) 1 else 0, { idx ->
                        isCreditCard = idx == 1
                        val expDebit = "${preset.shortName}储蓄卡"
                        val expCredit = "${preset.shortName}信用卡"
                        if (alias == expDebit || alias == expCredit || alias.isBlank()) alias = if (isCreditCard) expCredit else expDebit
                    })
                }
                FolioCard {
                    FormFieldRow("账户名称", alias, "如：招行工资卡", false) { alias = it; errorMsg = null }
                    HairlineDivider(startIndent = FolioSpacing.lg)
                    FormFieldRow("卡号尾号(选填)", cardLast4, "4位数字，如 6228", true, integerOnly = true) { if (it.length <= 4) cardLast4 = it }
                    HairlineDivider(startIndent = FolioSpacing.lg)
                    FormFieldRow(if (isLiabilityForm) "当前已用待还" else "当前余额（可为负）", balanceInput, "0.00", true, allowNegative = !isLiabilityForm) { balanceInput = it; errorMsg = null }
                    if (isLiabilityForm) {
                        HairlineDivider(startIndent = FolioSpacing.lg)
                        FormFieldRow("信用总额度", limitInput, "30000", true) { limitInput = it; errorMsg = null }
                        HairlineDivider(startIndent = FolioSpacing.lg)
                        FormFieldRow("每月账单日", billingDay, "1-31", true, integerOnly = true) { if (it.length <= 2) { billingDay = it; errorMsg = null } }
                        HairlineDivider(startIndent = FolioSpacing.lg)
                        FormFieldRow("每月还款日", repaymentDay, "1-31", true, integerOnly = true) { if (it.length <= 2) { repaymentDay = it; errorMsg = null } }
                        Row(Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.sm), Arrangement.End) {
                            FilterPill("还款日 = 账单日 + 20 天", false, {
                                val bd = billingDay.toIntOrNull()?.takeIf { it in 1..31 } ?: 10
                                repaymentDay = (((bd + 19) % 28) + 1).toString()
                                errorMsg = null
                            })
                        }
                    }
                }
                FolioCard {
                    LabeledSwitchRow("计入总净资产", "公积金或代管卡可关闭", includeInNetWorth, { includeInNetWorth = it })
                    HairlineDivider(startIndent = FolioSpacing.lg)
                    LabeledSwitchRow("设为默认支付账户", "一句话记账未指定卡时默认使用", setAsDefault, { setAsDefault = it })
                    HairlineDivider(startIndent = FolioSpacing.lg)
                    FormFieldRow("备注(选填)", accountNote, "如：工资卡 / 开户网点", false) { accountNote = it }
                }
                Spacer(Modifier.height(FolioSpacing.md))
            }

            Column(Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.screenHorizontal, vertical = FolioSpacing.md)) {
                errorMsg?.let { msg ->
                    Text(msg, style = MaterialTheme.typography.labelMedium, color = colors.danger, modifier = Modifier.padding(bottom = FolioSpacing.xs))
                }
                PrimaryActionButton(
                    label = "保存账户",
                    enabled = alias.isNotBlank(),
                    height = 52.dp,
                    cornerRadius = FolioRadii.control,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val balanceVal = if (balanceInput.isBlank()) Money.ZERO else Money.parse(balanceInput)
                        if (balanceVal == null) {
                            errorMsg = if (isLiabilityForm) "当前已用待还请填写有效金额" else "当前余额格式不正确，请检查后重试"
                            return@PrimaryActionButton
                        }
                        val limitVal = if (limitInput.isBlank()) null else Money.parse(limitInput)
                        if (limitInput.isNotBlank() && (limitVal == null || limitVal.isNegative)) {
                            errorMsg = "信用总额度需为不小于 0 的有效金额"
                            return@PrimaryActionButton
                        }
                        val billVal: Int?
                        val repayVal: Int?
                        if (isLiabilityForm) {
                            if (balanceVal.isNegative) {
                                errorMsg = "负债账户请按正数填写当前已用待还金额"
                                return@PrimaryActionButton
                            }
                            val bd = billingDay.toIntOrNull()
                            val rd = repaymentDay.toIntOrNull()
                            if (bd == null || bd !in 1..31) {
                                errorMsg = "账单日必须在 1-31 之间，请修改后再保存"
                                return@PrimaryActionButton
                            }
                            if (rd == null || rd !in 1..31) {
                                errorMsg = "还款日必须在 1-31 之间，请修改后再保存"
                                return@PrimaryActionButton
                            }
                            billVal = bd; repayVal = rd
                        } else {
                            billVal = null; repayVal = null
                        }
                        errorMsg = null
                        val iconKey = if (isLiabilityForm) "credit_card" else if (preset.group == InstitutionGroup.BANK) "bank" else "wallet"
                        onSave(
                            CreateAccountInput(
                                name = alias.trim(), subType = resolvedSubType,
                                initialBalance = balanceVal,
                                cardLast4 = cardLast4.ifBlank { null }, creditLimit = limitVal,
                                billingDay = billVal,
                                repaymentDay = repayVal,
                                includeInNetWorth = includeInNetWorth, iconKey = iconKey,
                                bankCode = preset.code, bankName = preset.shortName,
                                brandColorHex = preset.brandColorHex, accountNote = accountNote.ifBlank { null },
                                setAsDefault = setAsDefault,
                            ),
                        )
                    },
                )
            }
        }
    }

    if (showDiscardDraft) {
        AlertDialog(
            onDismissRequest = { showDiscardDraft = false },
            title = { Text("放弃当前填写的账户信息？") },
            text = { Text("账户尚未保存，确定返回上一步重新选择银行或账户类型吗？") },
            confirmButton = {
                TextButton(onClick = { showDiscardDraft = false; step = 1 }) {
                    Text("返回上一步", color = colors.danger, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDraft = false }) { Text("继续填写") }
            },
            containerColor = colors.surface,
            titleContentColor = colors.inkPrimary,
            textContentColor = colors.inkSecondary,
        )
    }
}

@Composable
private fun BankPickRow(bank: BankPreset, onClick: () -> Unit) {
    val colors = LocalFolioColors.current
    Row(Modifier.fillMaxWidth().height(58.dp).rowPressClickable(haptic = FolioHaptic.TICK, onClick = onClick).padding(horizontal = FolioSpacing.lg), Arrangement.spacedBy(FolioSpacing.md), Alignment.CenterVertically) {
        BankBadge(bank.monogram, bank.brandColor, size = 38.dp, fontSize = 15.sp, bankCode = bank.code)
        Column(Modifier.weight(1f)) {
            Text(bank.shortName, style = MaterialTheme.typography.bodyLarge, color = colors.inkPrimary)
            if (bank.fullName != bank.shortName) Text(bank.fullName, style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
        }
        Icon(FolioIcons.ChevronRight, null, Modifier.size(16.dp), colors.inkTertiary)
    }
}

internal fun isAccountAmountInputValid(raw: String, integerOnly: Boolean = false, allowNegative: Boolean = false): Boolean {
    if (raw.isEmpty()) return true
    val body = if (allowNegative && !integerOnly && raw.startsWith('-')) raw.substring(1) else raw
    if (body.isEmpty()) return allowNegative && !integerOnly && raw.startsWith('-')
    if (integerOnly) return body.all { it.isDigit() }
    var dots = 0
    for (c in body) {
        if (c == '.') dots++ else if (!c.isDigit()) return false
    }
    return dots <= 1
}

@Composable
private fun FormFieldRow(
    label: String,
    value: String,
    placeholder: String,
    numeric: Boolean,
    integerOnly: Boolean = false,
    allowNegative: Boolean = false,
    onValueChange: (String) -> Unit,
) {
    val colors = LocalFolioColors.current
    val focusManager = LocalFocusManager.current
    Row(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = FolioSpacing.lg), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
        Box(Modifier.width(180.dp), Alignment.CenterEnd) {
            if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
            BasicTextField(
                value = value,
                onValueChange = { raw ->
                    if (!numeric || isAccountAmountInputValid(raw, integerOnly, allowNegative)) onValueChange(raw)
                },
                singleLine = true,
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(
                    keyboardType = when {
                        integerOnly -> KeyboardType.Number
                        numeric -> KeyboardType.Decimal
                        else -> KeyboardType.Text
                    },
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.inkPrimary, fontFeatureSettings = FolioTabularFeatures),
            )
        }
    }
}

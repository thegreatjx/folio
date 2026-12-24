package app.folio.ui.accounts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.Money
import app.folio.data.repo.AccountModel
import app.folio.data.repo.TransactionItem
import app.folio.ui.components.*
import app.folio.ui.home.TransactionRow
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import app.folio.ui.theme.LocalPrivacyMode

@Composable
internal fun AccountDetailSheet(
    account: AccountModel,
    transactions: List<TransactionItem>,
    masked: Boolean,
    onDismiss: () -> Unit,
    onEditBalance: () -> Unit,
    onRecordIncome: () -> Unit,
    onTransfer: () -> Unit,
    onRepay: () -> Unit,
    onRename: () -> Unit,
    onArchive: () -> Unit,
    onInspectTx: (TransactionItem) -> Unit,
) {
    val colors = LocalFolioColors.current
    val recent = remember(transactions) { transactions.take(8) }
    var confirmArchive by remember(account.id) { mutableStateOf(false) }
    FolioBottomSheet(onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.lg),
        ) {
            BankCardFace(account = account, masked = masked)

            AccountActionDock(
                account = account,
                onEditBalance = onEditBalance,
                onRecordIncome = onRecordIncome,
                onTransfer = onTransfer,
                onRepay = onRepay,
            )

            FolioCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .rowPressClickable(haptic = FolioHaptic.TICK, onClick = onRename)
                        .padding(horizontal = FolioSpacing.lg, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md)) {
                        Icon(FolioIcons.Edit, null, Modifier.size(18.dp), colors.inkSecondary)
                        Text("修改账户名称", style = MaterialTheme.typography.bodyLarge, color = colors.inkPrimary)
                    }
                    Icon(FolioIcons.ChevronRight, null, Modifier.size(16.dp), colors.inkTertiary)
                }
                HairlineDivider(startIndent = 46.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .rowPressClickable(haptic = FolioHaptic.TICK) { confirmArchive = true }
                        .padding(horizontal = FolioSpacing.lg, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md),
                    ) {
                        Icon(FolioIcons.EyeOff, null, Modifier.size(18.dp), colors.inkSecondary)
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("隐藏此账户", style = MaterialTheme.typography.bodyLarge, color = colors.inkPrimary)
                            Text(
                                "隐藏后不再显示在资产页，历史流水与统计保留",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.inkTertiary,
                            )
                        }
                    }
                    Icon(FolioIcons.ChevronRight, null, Modifier.size(16.dp), colors.inkTertiary)
                }
            }

            Text("近期流水（共 ${transactions.size} 笔）", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
            if (recent.isEmpty()) {
                FolioCard {
                    Box(Modifier.fillMaxWidth().padding(vertical = FolioSpacing.xxl), Alignment.Center) {
                        Text("该账户暂无交易记录", style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
                    }
                }
            } else {
                FolioCard {
                    recent.forEachIndexed { idx, tx ->
                        TransactionRow(tx, masked, onClick = { onInspectTx(tx) })
                        if (idx < recent.lastIndex) HairlineDivider(startIndent = ACCOUNTS_DIVIDER_INDENT)
                    }
                }
            }
            Spacer(Modifier.height(FolioSpacing.md))
        }
    }

    if (confirmArchive) {
        AlertDialog(
            onDismissRequest = { confirmArchive = false },
            title = { Text("确认隐藏「${account.displayName}」？") },
            text = { Text("隐藏后不再在资产页显示，历史流水保留且可随时在“已隐藏账户”恢复。") },
            confirmButton = {
                TextButton(onClick = { confirmArchive = false; onArchive() }) {
                    Text("确认隐藏", color = colors.accent, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmArchive = false }) { Text("取消") }
            },
            containerColor = colors.surface,
            titleContentColor = colors.inkPrimary,
            textContentColor = colors.inkSecondary,
        )
    }
}

@Composable
internal fun ReconcileAccountSheet(account: AccountModel, onDismiss: () -> Unit, onConfirm: (Money, String) -> Unit) {
    val colors = LocalFolioColors.current
    val isLiability = account.type == AccountType.LIABILITY
    val initialInput = remember(account) {
        (if (isLiability && account.balance.isNegative) account.balance.absolute else account.balance).formatPlainInput()
    }
    var actualInput by remember { mutableStateOf(initialInput) }
    var note by remember { mutableStateOf("") }
    val parsedActual = remember(actualInput, isLiability) {
        val m = Money.parse(actualInput) ?: return@remember null
        if (isLiability && m.isNegative) return@remember null
        if (isLiability && m.isPositive) -m else m
    }
    val delta = remember(parsedActual, account.balance) { parsedActual?.let { it - account.balance } }

    val privacyMasked = LocalPrivacyMode.current
    FolioBottomSheet(onDismiss, scrollable = true) {
        Text("修改余额 · ${account.displayName}", style = MaterialTheme.typography.headlineSmall, color = colors.inkPrimary)
        Text(
            "直接更新当前${if (isLiability) "待还" else "余额"}，不计入本月收支。当前为 ${if (privacyMasked) "••••" else if (isLiability) account.balance.absolute.format() else account.balance.format()}。",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkSecondary,
        )
        FolioCard {
            SheetFieldRow(
                label = if (isLiability) "当前待还(正数)" else "最新余额(可为负)",
                value = actualInput,
                placeholder = "0.00",
                numeric = true,
                allowNegative = !isLiability,
                masked = privacyMasked,
            ) { actualInput = it }
            HairlineDivider(startIndent = FolioSpacing.lg)
            SheetFieldRow("备注(选填)", note, "如：与银行 App 核对", false) { note = it }
        }
        delta?.let { d ->
            Text(
                when {
                    d.isZero -> "与当前余额一致 ✓"
                    privacyMasked && d.isPositive -> "将调增 ••••（生成余额调整记录，不计入收支）"
                    privacyMasked -> "将调减 ••••（生成余额调整记录，不计入收支）"
                    d.isPositive -> "将调增 +${d.format()}（生成余额调整记录，不计入收支）"
                    else -> "将调减 ${d.format()}（生成余额调整记录，不计入收支）"
                },
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = FolioTabularFeatures),
                color = if (privacyMasked && !d.isZero) colors.maskInk else if (d.isNegative) colors.danger else colors.income,
            )
        }
        PrimaryActionButton(
            label = if (privacyMasked) "确认修改" else parsedActual?.let { "更新为 ${(if (isLiability) it.absolute else it).format()}" } ?: "确认修改",
            onClick = { parsedActual?.let { onConfirm(it, note) } },
            modifier = Modifier.fillMaxWidth(),
            enabled = parsedActual != null,
        )
        Spacer(Modifier.height(FolioSpacing.sm))
    }
}

@Composable
internal fun RenameAccountSheet(
    account: AccountModel,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val colors = LocalFolioColors.current
    var nameInput by remember(account.id) { mutableStateOf(account.name) }

    FolioBottomSheet(onDismiss, scrollable = true) {
        Text("修改账户名称", style = MaterialTheme.typography.headlineSmall, color = colors.inkPrimary)
        Text(
            "修改后资产页与历史流水将同步显示新名称。",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkSecondary,
        )
        FolioCard {
            SheetFieldRow("账户名称", nameInput, "如：招行工资卡", false) { if (it.length <= 24) nameInput = it }
        }
        PrimaryActionButton(
            label = "保存名称",
            onClick = { onConfirm(nameInput.trim()) },
            modifier = Modifier.fillMaxWidth(),
            enabled = nameInput.isNotBlank() && nameInput.trim() != account.name,
        )
        Spacer(Modifier.height(FolioSpacing.sm))
    }
}

@Composable
fun ArchivedAccountsSheet(
    archivedAccounts: List<AccountModel>,
    masked: Boolean,
    onDismiss: () -> Unit,
    onUnarchive: (AccountModel) -> Unit,
) {
    val colors = LocalFolioColors.current
    FolioBottomSheet(onDismiss) {
        Text("已隐藏账户", style = MaterialTheme.typography.headlineSmall, color = colors.inkPrimary)
        Text(
            "已隐藏账户不占用资产页版面，但所有历史流水与统计数据均完整保留。可随时恢复显示。",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkSecondary,
        )
        if (archivedAccounts.isEmpty()) {
            FolioCard {
                Box(Modifier.fillMaxWidth().padding(vertical = FolioSpacing.xxl), Alignment.Center) {
                    Text("当前没有已隐藏的账户", style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
            ) {
                FolioCard {
                    archivedAccounts.forEachIndexed { idx, acc ->
                        val isLiability = acc.type == AccountType.LIABILITY
                        val amount = if (isLiability) acc.owedAmount else acc.balance
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
                            horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AccountLeadingBadge(acc, sizeDp = 34)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    acc.displayName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.inkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(acc.subType.displayName, style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
                                    Text("·", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
                                    AmountText(
                                        money = amount,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.inkSecondary,
                                        masked = masked,
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(FolioRadii.chip))
                                    .background(colors.softButtonBg)
                                    .pressScaleClickable(pressedScale = 0.95f, haptic = FolioHaptic.TICK) { onUnarchive(acc) }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    "恢复显示",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.softButtonText,
                                )
                            }
                        }
                        if (idx < archivedAccounts.lastIndex) HairlineDivider(startIndent = ACCOUNTS_DIVIDER_INDENT)
                    }
                }
            }
        }
        Spacer(Modifier.height(FolioSpacing.sm))
    }
}

@Composable
private fun SheetFieldRow(
    label: String,
    value: String,
    placeholder: String,
    numeric: Boolean,
    allowNegative: Boolean = false,
    masked: Boolean = false,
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
                onValueChange = { if (!numeric || isAccountAmountInputValid(it, allowNegative = allowNegative)) onValueChange(it) },
                singleLine = true,
                cursorBrush = SolidColor(colors.accent),
                visualTransformation = if (masked) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = if (numeric) KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done) else KeyboardOptions.Default,
                keyboardActions = if (numeric) KeyboardActions(onDone = { focusManager.clearFocus() }) else KeyboardActions.Default,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.inkPrimary, fontFeatureSettings = FolioTabularFeatures),
            )
        }
    }
}

package app.folio.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.folio.core.ledger.Money
import app.folio.data.repo.AccountModel
import app.folio.data.repo.TagModel
import app.folio.ui.components.*
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.LocalFolioColors
import app.folio.ui.theme.LocalPrivacyMode
import kotlinx.coroutines.launch

private val TAG_COLOR_SWATCHES = listOf(
    "#2E74F6", "#11C251", "#F68002", "#EE493A",
    "#E03E86", "#7C5CFF", "#0A97B8", "#64768C",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagPickerSheet(
    tags: List<TagModel>,
    selectedTagIds: Set<String>,
    onToggleTag: (String) -> Unit,
    onCreateTag: (suspend (String, String) -> Result<TagModel>)? = null,
    onDismiss: () -> Unit,
) {
    val colors = LocalFolioColors.current
    val scope = rememberCoroutineScope()
    var newTagName by remember { mutableStateOf("") }
    var pickedColorHex by remember { mutableStateOf(TAG_COLOR_SWATCHES.first()) }
    var err by remember { mutableStateOf<String?>(null) }

    FolioBottomSheet(onDismiss, scrollable = true) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("选择彩色标签", style = MaterialTheme.typography.headlineSmall, color = colors.inkPrimary)
            Text("已选 ${selectedTagIds.size}", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
        }

        if (tags.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                tags.forEach { tag ->
                    ColoredTagChip(
                        name = tag.name,
                        colorHex = tag.colorHex,
                        selected = tag.id in selectedTagIds,
                        onClick = { onToggleTag(tag.id) },
                    )
                }
            }
        }

        if (onCreateTag != null) FolioCard {
            Column(Modifier.fillMaxWidth().padding(FolioSpacing.md), Arrangement.spacedBy(FolioSpacing.md)) {
                Text("随手新建标签", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.sm), Alignment.CenterVertically) {
                    PlaceholderTextField(
                        value = newTagName,
                        onValueChange = { newTagName = it; err = null },
                        placeholder = "如：云南旅行、咖啡、团建",
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(FolioRadii.control))
                            .background(colors.surfaceSubtle)
                            .padding(horizontal = FolioSpacing.md, vertical = 10.dp),
                    )
                    SoftActionButton(
                        label = "添加",
                        enabled = newTagName.isNotBlank(),
                        height = 40.dp,
                        onClick = {
                            scope.launch {
                                onCreateTag(newTagName.trim(), pickedColorHex)
                                    .onSuccess { created -> onToggleTag(created.id); newTagName = "" }
                                    .onFailure { err = it.message ?: "新建标签失败" }
                            }
                        },
                    )
                }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    TAG_COLOR_SWATCHES.forEach { hex ->
                        val c = parseHexColor(hex, colors.accent)
                        val isSel = hex == pickedColorHex
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(c)
                                .then(if (isSel) Modifier.border(2.5.dp, colors.inkPrimary, CircleShape) else Modifier)
                                .pressScaleClickable(pressedScale = 0.9f, haptic = FolioHaptic.TICK) { pickedColorHex = hex },
                        )
                    }
                }
                err?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = colors.danger) }
            }
        }

        PrimaryActionButton("完成", onDismiss, Modifier.fillMaxWidth())
        Spacer(Modifier.height(FolioSpacing.sm))
    }
}

@Composable
fun DiscountInputSheet(
    initialDiscount: Money,
    onDismiss: () -> Unit,
    onApply: (Money) -> Unit,
) {
    val colors = LocalFolioColors.current
    var input by remember(initialDiscount) {
        mutableStateOf(if (initialDiscount.isPositive) initialDiscount.formatPlainInput() else "")
    }
    var err by remember { mutableStateOf<String?>(null) }

    FolioBottomSheet(onDismiss, scrollable = true) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("记录立减 / 优惠", style = MaterialTheme.typography.headlineSmall, color = colors.inkPrimary)
            if (initialDiscount.isPositive || input.isNotEmpty()) {
                SoftActionButton("清除", { onApply(Money.ZERO); onDismiss() }, destructive = true, height = 32.dp)
            }
        }
        Text("仅记录已享立减或满减优惠，首页流水将自动展示「省 ¥X.XX」。", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
        LabeledFieldRow("优惠金额", input, { input = it; err = null }, "如 5.00", prefix = "¥", numericOnly = true)
        Row(horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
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
fun AccountQuickPickerSheet(
    accounts: List<AccountModel>,
    selectedAccountId: String,
    onSelect: (String) -> Unit,
    masked: Boolean = LocalPrivacyMode.current,
    onDismiss: () -> Unit,
) {
    val colors = LocalFolioColors.current
    FolioBottomSheet(onDismiss, scrollable = true) {
        Text("选择资金账户", style = MaterialTheme.typography.headlineSmall, color = colors.inkPrimary)
        FolioCard {
            accounts.forEachIndexed { idx, acc ->
                val isSel = acc.id == selectedAccountId
                val bank = acc.resolvedBank
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (isSel) colors.softButtonBg else Color.Transparent)
                        .rowPressClickable(haptic = FolioHaptic.TICK) { onSelect(acc.id); onDismiss() }
                        .padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
                    horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BankBadge(
                        monogram = bank?.monogram ?: acc.name,
                        brandColor = parseHexColor(acc.brandColorHex ?: bank?.brandColorHex ?: "#2E74F6", colors.accent),
                        bankCode = bank?.code ?: acc.bankCode,
                        size = 34.dp,
                    )
                    Text(
                        acc.displayName,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium),
                        color = if (isSel) colors.softButtonText else colors.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    AmountText(
                        money = acc.balance,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (acc.balance.isNegative) colors.danger else colors.inkSecondary,
                        masked = masked,
                    )
                }
                if (idx < accounts.lastIndex) HairlineDivider(startIndent = 64.dp)
            }
        }
        Spacer(Modifier.height(FolioSpacing.sm))
    }
}

package app.folio.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.Money
import app.folio.data.repo.TagModel
import app.folio.ui.components.FolioHaptic
import app.folio.ui.components.pressScaleClickable
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm")
private val DOCK_SHAPE = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)

@Composable
internal fun EditorAmountHero(expr: String, evaluated: Money?, hasOperator: Boolean, amountColor: Color) {
    val colors = LocalFolioColors.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    Column(
        modifier = Modifier.fillMaxWidth().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { focusManager.clearFocus(); keyboardController?.hide() }.padding(top = FolioSpacing.xs, bottom = FolioSpacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = when {
                expr.isEmpty() -> "¥0.00"
                evaluated != null -> evaluated.format()
                else -> "¥$expr"
            },
            style = MaterialTheme.typography.displaySmall.copy(
                fontSize = 42.sp,
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = FolioTabularFeatures,
            ),
            color = if (expr.isEmpty()) colors.inkTertiary else amountColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (hasOperator && expr.isNotEmpty()) {
            Text(
                text = expr,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures),
                color = colors.inkTertiary,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun EditorInputDock(
    note: String,
    notePlaceholder: String,
    onNoteChange: (String) -> Unit,
    onSwitchToText: () -> Unit,
    selectedTags: List<TagModel>,
    onOpenTagPicker: () -> Unit,
    chosenDateTime: LocalDateTime,
    today: LocalDate,
    onOpenDateTimePicker: () -> Unit,
    accountName: String,
    showAccountChip: Boolean,
    onOpenAccountPicker: () -> Unit,
    showExpenseExtras: Boolean,
    isReimbursePending: Boolean,
    onToggleReimburse: () -> Unit,
    discount: Money,
    onOpenDiscountSheet: () -> Unit,
    errorMsg: String?,
    onNoteFocusChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(DOCK_SHAPE)
            .background(colors.surface)
            .border(0.5.dp, if (colors.isDark) colors.rimLight else colors.hairline, DOCK_SHAPE)
            .padding(horizontal = FolioSpacing.md, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
        ) {
            Box(
                modifier = Modifier
                    .height(32.dp)
                    .clip(RoundedCornerShape(FolioRadii.control))
                    .background(colors.surfaceSubtle)
                    .pressScaleClickable(pressedScale = 0.95f, haptic = FolioHaptic.TICK, onClick = onSwitchToText)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("快记", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.inkSecondary, maxLines = 1)
            }
            Box(Modifier.weight(1f)) {
                if (note.isEmpty()) {
                    Text(notePlaceholder, style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                BasicTextField(
                    value = note,
                    onValueChange = onNoteChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.inkPrimary),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus(); keyboardController?.hide() }),
                    modifier = Modifier.fillMaxWidth().onFocusChanged { onNoteFocusChanged(it.isFocused) },
                )
            }
        }

        errorMsg?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = colors.danger, maxLines = 1) }

        EditorDockChipsRow(selectedTags, onOpenTagPicker, chosenDateTime, today, onOpenDateTimePicker, accountName, showAccountChip, onOpenAccountPicker, showExpenseExtras, isReimbursePending, onToggleReimburse, discount, onOpenDiscountSheet)
    }
}

@Composable
private fun EditorDockChipsRow(
    selectedTags: List<TagModel>,
    onOpenTagPicker: () -> Unit,
    chosenDateTime: LocalDateTime,
    today: LocalDate,
    onOpenDateTimePicker: () -> Unit,
    accountName: String,
    showAccountChip: Boolean,
    onOpenAccountPicker: () -> Unit,
    showExpenseExtras: Boolean,
    isReimbursePending: Boolean,
    onToggleReimburse: () -> Unit,
    discount: Money,
    onOpenDiscountSheet: () -> Unit,
) {
    val colors = LocalFolioColors.current
    val tagLabel = when {
        selectedTags.isEmpty() -> "标签"
        selectedTags.size == 1 -> selectedTags.first().name
        else -> "${selectedTags.first().name}+${selectedTags.size - 1}"
    }
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DockMicroChip(tagLabel, FolioIcons.Tag, selectedTags.isNotEmpty(), onOpenTagPicker)
        DockMicroChip(formatDockDateTime(chosenDateTime, today), FolioIcons.Calendar, chosenDateTime.toLocalDate() != today, onOpenDateTimePicker)
        if (showAccountChip) {
            DockMicroChip(accountName.ifBlank { "选择账户" }, FolioIcons.Assets, true, onOpenAccountPicker)
        }
        if (showExpenseExtras) {
            DockMicroChip(
                label = if (isReimbursePending) "待报销" else "报销",
                icon = FolioIcons.Receipt,
                active = isReimbursePending,
                onClick = onToggleReimburse,
                activeColor = colors.warning,
                activeBg = colors.warningSoft,
            )
            if (!isReimbursePending) {
                DockMicroChip(if (discount.isPositive) "省 ${discount.format()}" else "优惠", FolioIcons.Percent, discount.isPositive, onOpenDiscountSheet)
            }
        }
    }
}

@Composable
private fun DockMicroChip(
    label: String,
    icon: ImageVector?,
    active: Boolean,
    onClick: () -> Unit,
    activeColor: Color = LocalFolioColors.current.softButtonText,
    activeBg: Color = LocalFolioColors.current.softButtonBg,
) {
    val colors = LocalFolioColors.current
    val bg = if (active) activeBg else colors.softSecondaryBg
    val fg = if (active) activeColor else colors.inkSecondary
    Row(
        modifier = Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(FolioRadii.chip))
            .background(bg)
            .pressScaleClickable(pressedScale = 0.95f, haptic = FolioHaptic.TICK, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(13.dp), fg)
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                fontFeatureSettings = FolioTabularFeatures,
            ),
            color = fg,
            maxLines = 1,
        )
    }
}

private fun formatDockDateTime(dt: LocalDateTime, today: LocalDate): String {
    val d = dt.toLocalDate()
    val dayStr = when (d) {
        today -> "今天"
        today.minusDays(1) -> "昨天"
        today.minusDays(2) -> "前天"
        else -> if (d.year == today.year) "${d.monthValue}月${d.dayOfMonth}日" else "${d.year}/${d.monthValue}/${d.dayOfMonth}"
    }
    return "$dayStr ${dt.format(TIME_FMT)}"
}

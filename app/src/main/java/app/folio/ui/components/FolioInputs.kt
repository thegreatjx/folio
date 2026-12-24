package app.folio.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors

@Composable
fun PlaceholderTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = MaterialTheme.typography.bodyMedium,
    singleLine: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val colors = LocalFolioColors.current
    Box(modifier) {
        if (value.isEmpty()) Text(placeholder, style = textStyle, color = colors.inkTertiary)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            textStyle = textStyle.copy(color = colors.inkPrimary),
            cursorBrush = SolidColor(colors.accent),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun SearchBarBox(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    backgroundColor: Color = LocalFolioColors.current.surface,
) {
    val colors = LocalFolioColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(FolioRadii.control))
            .background(backgroundColor)
            .padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
    ) {
        Icon(FolioIcons.Search, null, Modifier.size(16.dp), colors.inkTertiary)
        PlaceholderTextField(query, onQueryChange, placeholder, Modifier.weight(1f))
        if (query.isNotEmpty()) {
            Icon(
                FolioIcons.Close,
                "清除搜索",
                Modifier.size(18.dp).pressScaleClickable(haptic = FolioHaptic.TICK) { onQueryChange("") },
                colors.inkSecondary,
            )
        }
    }
}

@Composable
fun LabeledFieldRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    prefix: String? = null,
    numericOnly: Boolean = false,
    integerOnly: Boolean = false,
) {
    val colors = LocalFolioColors.current
    val focusManager = LocalFocusManager.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(FolioRadii.control))
            .background(colors.surfaceSubtle)
            .padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
        if (prefix != null) Text(prefix, style = MaterialTheme.typography.titleSmall, color = colors.accent)
        PlaceholderTextField(
            value = value,
            onValueChange = { s ->
                when {
                    integerOnly -> if (s.all { it.isDigit() }) onValueChange(s)
                    numericOnly -> if (s.all { it.isDigit() || it == '.' || it == '-' }) onValueChange(s)
                    else -> onValueChange(s)
                }
            },
            placeholder = placeholder,
            modifier = Modifier.weight(1f),
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = if (numericOnly || integerOnly) FolioTabularFeatures else null),
            keyboardOptions = when {
                integerOnly -> KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done)
                numericOnly -> KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done)
                else -> KeyboardOptions.Default
            },
            keyboardActions = if (integerOnly || numericOnly) KeyboardActions(onDone = { focusManager.clearFocus() }) else KeyboardActions.Default,
        )
    }
}

@Composable
fun LabeledSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f), Arrangement.spacedBy(FolioSpacing.md), Alignment.CenterVertically) {
            if (icon != null) Icon(icon, null, Modifier.size(19.dp), colors.accent)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = colors.inkPrimary)
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.accent,
                uncheckedThumbColor = colors.surface,
                uncheckedTrackColor = colors.surfaceSubtle,
                uncheckedBorderColor = colors.hairline,
            ),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CalculatorKeypad(
    hasOperator: Boolean,
    confirmEnabled: Boolean,
    onKey: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onSaveAndMore: () -> Unit,
    onEvaluateOrConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    val view = LocalView.current
    fun tick(action: () -> Unit) {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        action()
    }
    val rows = remember {
        listOf(
            listOf("7", "8", "9", "+"),
            listOf("4", "5", "6", "-"),
            listOf("1", "2", "3", "MORE"),
            listOf(".", "0", "⌫", "DONE"),
        )
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface)
            .padding(horizontal = FolioSpacing.md, vertical = FolioSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
    ) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.sm)) {
                row.forEach { key ->
                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val scale by animateFloatAsState(
                        if (pressed) 0.95f else 1f,
                        spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
                        label = "key_scale",
                    )
                    val isOp = key == "+" || key == "-"
                    val isBack = key == "⌫"
                    val isMore = key == "MORE"
                    val isDone = key == "DONE"
                    val bgColor = when {
                        isDone && (confirmEnabled || hasOperator) -> colors.accent
                        isOp || isMore -> colors.softButtonBg
                        else -> colors.surfaceSubtle
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .scale(scale)
                            .clip(RoundedCornerShape(FolioRadii.control))
                            .background(bgColor)
                            .combinedClickable(
                                interactionSource = interaction,
                                indication = null,
                                enabled = (!isDone && !isMore) || confirmEnabled || hasOperator,
                                onClick = {
                                    tick {
                                        when (key) {
                                            "⌫" -> onBackspace()
                                            "MORE" -> onSaveAndMore()
                                            "DONE" -> onEvaluateOrConfirm()
                                            else -> onKey(key)
                                        }
                                    }
                                },
                                onLongClick = {
                                    tick {
                                        when (key) {
                                            "+" -> onKey("×")
                                            "-" -> onKey("÷")
                                            "⌫" -> onClear()
                                        }
                                    }
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            isBack -> Icon(FolioIcons.Backspace, "退格（长按清空）", Modifier.size(21.dp), colors.inkPrimary)
                            isMore -> Text(
                                "再记",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                                color = if (confirmEnabled) colors.softButtonText else colors.inkTertiary,
                            )
                            isDone -> Text(
                                if (hasOperator) "=" else "完成",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = if (hasOperator) 24.sp else 15.sp,
                                ),
                                color = if (confirmEnabled || hasOperator) colors.onAccent else colors.inkTertiary,
                            )
                            isOp -> Text(
                                if (key == "+") "＋" else "－",
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 19.sp, fontWeight = FontWeight.SemiBold),
                                color = colors.softButtonText,
                            )
                            else -> Text(
                                key,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = FolioTabularFeatures,
                                ),
                                color = colors.inkPrimary,
                            )
                        }
                    }
                }
            }
        }
    }
}

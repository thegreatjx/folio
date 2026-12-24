package app.folio.ui.editor

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.CalculatorEvaluator
import app.folio.core.ledger.Money
import app.folio.data.repo.TagModel
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import java.time.LocalDate
import java.time.LocalDateTime

private val CALC_OPS = setOf('+', '-', '×', '÷')

private val KEY_HEIGHT = 46.dp
private val KEY_GAP = 6.dp
private val KEY_SHAPE = RoundedCornerShape(FolioRadii.chip)

private val LIGHT_TRAY_BG = Color(0xFFEEF2F7)
private val LIGHT_KEY_BG = Color(0xFFFFFFFF)
private val DARK_TRAY_BG = Color(0xFF081224)
private val DARK_KEY_BG = Color(0xFF132440)

@Composable
fun EditorCompactKeypad(
    hasOperator: Boolean,
    confirmEnabled: Boolean,
    onKey: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onEvaluateOrConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    val trayBg = if (colors.isDark) DARK_TRAY_BG else LIGHT_TRAY_BG
    val keyBg = if (colors.isDark) DARK_KEY_BG else LIGHT_KEY_BG
    val keyBorder = if (colors.isDark) colors.rimLight else colors.hairline

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(trayBg)
            .padding(horizontal = FolioSpacing.md, vertical = FolioSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(KEY_GAP),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(KEY_GAP)) {
            DigitKey("7", keyBg, keyBorder, Modifier.weight(1f)) { onKey("7") }
            DigitKey("8", keyBg, keyBorder, Modifier.weight(1f)) { onKey("8") }
            DigitKey("9", keyBg, keyBorder, Modifier.weight(1f)) { onKey("9") }
            KeypadTile(keyBg, keyBorder, onBackspace, Modifier.weight(1.18f), onLongClick = onClear) {
                Icon(FolioIcons.Backspace, "退格", Modifier.size(20.dp), colors.inkPrimary)
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(KEY_GAP)) {
            DigitKey("4", keyBg, keyBorder, Modifier.weight(1f)) { onKey("4") }
            DigitKey("5", keyBg, keyBorder, Modifier.weight(1f)) { onKey("5") }
            DigitKey("6", keyBg, keyBorder, Modifier.weight(1f)) { onKey("6") }
            Row(Modifier.weight(1.18f), Arrangement.spacedBy(KEY_GAP)) {
                OperatorKey("＋", Modifier.weight(1f)) { onKey("+") }
                OperatorKey("－", Modifier.weight(1f)) { onKey("-") }
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(KEY_GAP)) {
            DigitKey("1", keyBg, keyBorder, Modifier.weight(1f)) { onKey("1") }
            DigitKey("2", keyBg, keyBorder, Modifier.weight(1f)) { onKey("2") }
            DigitKey("3", keyBg, keyBorder, Modifier.weight(1f)) { onKey("3") }
            Row(Modifier.weight(1.18f), Arrangement.spacedBy(KEY_GAP)) {
                OperatorKey("×", Modifier.weight(1f)) { onKey("×") }
                OperatorKey("÷", Modifier.weight(1f)) { onKey("÷") }
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(KEY_GAP)) {
            DigitKey("0", keyBg, keyBorder, Modifier.weight(1f)) { onKey("0") }
            DigitKey(".", keyBg, keyBorder, Modifier.weight(1f)) { onKey(".") }
            val actionReady = confirmEnabled || hasOperator
            KeypadTile(
                bgColor = if (actionReady) colors.accent else colors.surfaceSubtle, borderColor = Color.Transparent,
                onClick = onEvaluateOrConfirm, modifier = Modifier.weight(2.18f), enabled = actionReady, confirmHaptic = !hasOperator,
            ) {
                Text(
                    text = if (hasOperator) "=" else "完成",
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = if (hasOperator) 22.sp else 15.sp, fontWeight = FontWeight.SemiBold),
                    color = if (actionReady) colors.onAccent else colors.inkTertiary,
                )
            }
        }
    }
}

@Composable
private fun DigitKey(
    label: String,
    bgColor: Color,
    borderColor: Color,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalFolioColors.current
    KeypadTile(bgColor = bgColor, borderColor = borderColor, onClick = onClick, modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = FolioTabularFeatures,
            ),
            color = colors.inkPrimary,
        )
    }
}

@Composable
private fun OperatorKey(
    symbol: String,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalFolioColors.current
    KeypadTile(
        bgColor = colors.softButtonBg,
        borderColor = Color.Transparent,
        onClick = onClick,
        modifier = modifier,
    ) {
        Text(
            text = symbol,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
            color = colors.softButtonText,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun KeypadTile(
    bgColor: Color,
    borderColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    confirmHaptic: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.95f else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
        label = "compact_key_scale",
    )
    fun performHaptic(confirm: Boolean) {
        val code = if (confirm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        view.performHapticFeedback(code)
    }
    Box(
        modifier = modifier
            .height(KEY_HEIGHT)
            .scale(scale)
            .clip(KEY_SHAPE)
            .background(bgColor)
            .then(if (borderColor != Color.Transparent) Modifier.border(0.5.dp, borderColor, KEY_SHAPE) else Modifier)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = { performHaptic(confirmHaptic); onClick() },
                onLongClick = onLongClick?.let { cb -> { performHaptic(false); cb() } },
            ),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
internal fun EditorKeypadSection(
    exprState: MutableState<String>,
    note: String,
    notePlaceholder: String,
    onNoteChange: (String) -> Unit,
    onSwitchToText: () -> Unit,
    selectedTags: List<TagModel>,
    onOpenTags: () -> Unit,
    chosenDateTime: LocalDateTime,
    today: LocalDate,
    onOpenDateTime: () -> Unit,
    primaryAccountName: String,
    showAccountChip: Boolean,
    onOpenAccount: () -> Unit,
    showExpenseExtras: Boolean,
    isReimbursePending: Boolean,
    onToggleReimburse: () -> Unit,
    discount: Money,
    onOpenDiscount: () -> Unit,
    errorMsg: String?,
    onClearError: () -> Unit,
    onError: (String) -> Unit,
    onSubmit: (Money?) -> Unit,
) {
    val expr = exprState.value
    val evaluated = remember(expr) { CalculatorEvaluator.evaluate(expr) }
    val hasOperator = remember(expr) { expr.drop(1).any { it in CALC_OPS } }
    var isNoteFocused by remember { mutableStateOf(false) }

    EditorInputDock(
        note, notePlaceholder, onNoteChange, onSwitchToText, selectedTags, onOpenTags,
        chosenDateTime, today, onOpenDateTime, primaryAccountName, showAccountChip, onOpenAccount,
        showExpenseExtras, isReimbursePending, onToggleReimburse, discount, onOpenDiscount, errorMsg,
        onNoteFocusChanged = { isNoteFocused = it },
    )

    if (!isNoteFocused) {
        EditorCompactKeypad(
            hasOperator = hasOperator,
            confirmEnabled = evaluated != null && evaluated.isPositive,
            onKey = { k ->
                onClearError()
                val cur = exprState.value
                if (k.length == 1 && k[0] in CALC_OPS) {
                    if (cur.isEmpty()) return@EditorCompactKeypad
                    if (cur.last() in CALC_OPS) { exprState.value = cur.dropLast(1) + k; return@EditorCompactKeypad }
                }
                if (k == "." && '.' in cur.takeLastWhile { it !in CALC_OPS }) return@EditorCompactKeypad
                if (cur.length < 20) exprState.value = cur + k
            },
            onBackspace = { val cur = exprState.value; if (cur.isNotEmpty()) exprState.value = cur.dropLast(1) },
            onClear = { exprState.value = ""; onClearError() },
            onEvaluateOrConfirm = {
                if (hasOperator) CalculatorEvaluator.evaluate(exprState.value)?.let { exprState.value = it.formatPlainInput() } ?: onError("表达式无法计算")
                else onSubmit(evaluated)
            },
        )
    }
}

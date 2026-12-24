package app.folio.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import kotlinx.coroutines.launch

enum class FolioHaptic { NONE, TICK, CONFIRM }

private data class PressScaleIndication(
    val pressedScale: Float,
    val pressedAlpha: Float,
    val haptic: FolioHaptic,
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        PressScaleNode(interactionSource, pressedScale, pressedAlpha, haptic)
}

private class PressScaleNode(
    private val interactionSource: InteractionSource,
    private val pressedScale: Float,
    private val pressedAlpha: Float,
    private val haptic: FolioHaptic,
) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
    private val scaleAnim = Animatable(1f)
    private val alphaAnim = Animatable(1f)
    private var graphicsLayer: GraphicsLayer? = null

    override fun onAttach() {
        coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        launch { scaleAnim.animateTo(pressedScale, spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessHigh)) }
                        launch { alphaAnim.animateTo(pressedAlpha, tween(75)) }
                    }
                    is PressInteraction.Release -> {
                        performFolioHaptic(haptic)
                        launch { scaleAnim.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessHigh)) }
                        launch { alphaAnim.animateTo(1f, tween(95)) }
                    }
                    is PressInteraction.Cancel -> {
                        launch { scaleAnim.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessHigh)) }
                        launch { alphaAnim.animateTo(1f, tween(95)) }
                    }
                }
            }
        }
    }

    override fun onDetach() {
        graphicsLayer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        graphicsLayer = null
    }

    override fun ContentDrawScope.draw() {
        val s = scaleAnim.value
        val a = alphaAnim.value
        if (s == 1f && a == 1f) {
            drawContent()
        } else if (a >= 1f) {
            scale(s, s) { this@draw.drawContent() }
        } else {
            val layer = graphicsLayer ?: requireGraphicsContext().createGraphicsLayer().also { graphicsLayer = it }
            layer.scaleX = s
            layer.scaleY = s
            layer.alpha = a
            layer.record { this@draw.drawContent() }
            drawLayer(layer)
        }
    }
}

private fun CompositionLocalConsumerModifierNode.performFolioHaptic(haptic: FolioHaptic) {
    if (haptic == FolioHaptic.NONE) return
    val view = currentValueOf(LocalView)
    when (haptic) {
        FolioHaptic.TICK -> view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        FolioHaptic.CONFIRM -> {
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
            else HapticFeedbackConstants.KEYBOARD_TAP
            view.performHapticFeedback(code)
        }
        FolioHaptic.NONE -> Unit
    }
}

fun Modifier.pressScaleClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.965f,
    pressedAlpha: Float = 0.88f,
    haptic: FolioHaptic = FolioHaptic.NONE,
    onClick: () -> Unit,
): Modifier = clickable(
    interactionSource = null,
    indication = PressScaleIndication(pressedScale, pressedAlpha, haptic),
    enabled = enabled,
    onClick = onClick,
)

private data class RowPressIndication(
    val haptic: FolioHaptic,
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        RowPressNode(interactionSource, haptic)
}

private class RowPressNode(
    private val interactionSource: InteractionSource,
    private val haptic: FolioHaptic,
) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
    private val overlayAlpha = Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        launch { overlayAlpha.animateTo(1f, tween(70)) }
                    }
                    is PressInteraction.Release -> {
                        performFolioHaptic(haptic)
                        launch { overlayAlpha.animateTo(0f, tween(110)) }
                    }
                    is PressInteraction.Cancel -> {
                        launch { overlayAlpha.animateTo(0f, tween(110)) }
                    }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val progress = overlayAlpha.value
        if (progress > 0f) {
            val overlayColor = if (currentValueOf(LocalFolioColors).isDark) Color(0x14FFFFFF) else Color(0x0A14273D)
            drawRect(color = overlayColor, alpha = progress)
        }
    }
}

fun Modifier.rowPressClickable(
    enabled: Boolean = true,
    haptic: FolioHaptic = FolioHaptic.NONE,
    onClick: () -> Unit,
): Modifier = clickable(
    interactionSource = null,
    indication = RowPressIndication(haptic),
    enabled = enabled,
    onClick = onClick,
)

@Composable
fun FolioCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = FolioRadii.card,
    elevated: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalFolioColors.current
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val lightShadow = if (elevated && !colors.isDark) {
        Modifier.shadow(
            elevation = 10.dp,
            shape = shape,
            ambientColor = Color(0xFF0C2240).copy(alpha = 0.06f),
            spotColor = Color(0xFF0C2240).copy(alpha = 0.08f),
        )
    } else Modifier
    Surface(
        modifier = modifier.fillMaxWidth().then(lightShadow),
        shape = shape,
        color = if (elevated && colors.isDark) colors.surfaceElevated else colors.surface,
        border = BorderStroke(Dp.Hairline, if (colors.isDark) colors.rimLight else colors.hairline),
        shadowElevation = 0.dp,
    ) {
        Column(content = content)
    }
}

@Composable
fun HeroSurfaceCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    FolioCard(modifier = modifier, cornerRadius = FolioRadii.hero, elevated = true, content = content)
}

@Composable
fun HairlineDivider(modifier: Modifier = Modifier, startIndent: Dp = 0.dp) {
    HorizontalDivider(modifier = modifier.padding(start = startIndent), thickness = Dp.Hairline, color = LocalFolioColors.current.hairline)
}

@Composable
fun HeaderIconButton(icon: ImageVector, onClick: () -> Unit, contentDescription: String? = null, active: Boolean = false) {
    val colors = LocalFolioColors.current
    Box(Modifier.size(48.dp).pressScaleClickable(pressedScale = 0.92f, haptic = FolioHaptic.TICK, onClick = onClick), Alignment.Center) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(if (active) colors.softButtonBg else Color.Transparent), Alignment.Center) {
            Icon(icon, contentDescription, Modifier.size(20.dp), if (active) colors.softButtonText else colors.inkSecondary)
        }
    }
}

@Composable
fun PeriodSwitcherHeader(title: String, onPrev: () -> Unit, onNext: () -> Unit, canStep: Boolean = true, trailing: (@Composable RowScope.() -> Unit)? = null) {
    val colors = LocalFolioColors.current
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = if (canStep) Modifier.offset(x = (-14).dp) else Modifier) {
            if (canStep) HeaderIconButton(FolioIcons.ChevronLeft, onPrev, "上一周期")
            Text(title, style = MaterialTheme.typography.headlineMedium.copy(fontSize = 22.sp, fontFeatureSettings = FolioTabularFeatures), color = colors.inkPrimary, maxLines = 1)
            if (canStep) HeaderIconButton(FolioIcons.ChevronRight, onNext, "下一周期")
        }
        if (trailing != null) Row(Modifier.offset(x = 10.dp), verticalAlignment = Alignment.CenterVertically, content = trailing)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolioBottomSheet(
    onDismiss: () -> Unit,
    cornerRadius: Dp = FolioRadii.sheet,
    scrollable: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalFolioColors.current
    val scrollModifier = if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.canvas,
        shape = RoundedCornerShape(topStart = cornerRadius, topEnd = cornerRadius),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .then(scrollModifier)
                .padding(horizontal = FolioSpacing.screenHorizontal),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.lg),
            content = content,
        )
    }
}

@Composable
fun PrimaryActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    height: Dp = 52.dp,
    cornerRadius: Dp = FolioRadii.control,
) {
    val colors = LocalFolioColors.current
    val bg by animateColorAsState(if (enabled) colors.accent else colors.surfaceSubtle, label = "cta_bg")
    val fg = if (enabled) colors.onAccent else colors.inkTertiary
    Row(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(cornerRadius))
            .background(bg)
            .pressScaleClickable(enabled = enabled, pressedScale = 0.965f, haptic = FolioHaptic.CONFIRM, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(17.dp), fg)
            Spacer(Modifier.width(FolioSpacing.sm))
        }
        Text(label, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = fg)
    }
}

@Composable
fun BudgetProgressPill(progress: Float, fillColor: Color, modifier: Modifier = Modifier, height: Dp = 8.dp, trackColor: Color = LocalFolioColors.current.surfaceSubtle) {
    val animated by animateFloatAsState(progress.coerceIn(0f, 1f), spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow), label = "pill_progress")
    Box(modifier.fillMaxWidth().height(height).clip(CircleShape).background(trackColor)) {
        if (animated > 0f) Box(Modifier.fillMaxWidth(animated).height(height).clip(CircleShape).background(fillColor))
    }
}

@Composable
fun EditorialSegmentedBar(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, onImmersionHeader: Boolean = false) {
    val colors = LocalFolioColors.current
    val trackBg = if (onImmersionHeader) Color.White.copy(alpha = 0.16f) else colors.surfaceSubtle
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(FolioRadii.control))
            .background(trackBg)
            .padding(horizontal = FolioSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            val bg by animateColorAsState(
                when {
                    selected && onImmersionHeader -> colors.immersionPillBg
                    selected -> colors.surfaceElevated
                    else -> Color.Transparent
                },
                label = "seg_bg",
            )
            val fg by animateColorAsState(
                when {
                    selected && onImmersionHeader -> colors.immersionPillFg
                    onImmersionHeader -> Color.White.copy(alpha = 0.88f)
                    selected -> colors.inkPrimary
                    else -> colors.inkSecondary
                },
                label = "seg_fg",
            )
            val innerShape = RoundedCornerShape(FolioRadii.control - FolioSpacing.xs)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .selectable(
                        selected = selected,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = PressScaleIndication(0.97f, 0.88f, FolioHaptic.TICK),
                        enabled = true,
                        role = Role.RadioButton,
                        onClick = { onSelect(idx) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(32.dp)
                        .clip(innerShape)
                        .background(bg)
                        .then(if (selected && !onImmersionHeader) Modifier.border(Dp.Hairline, colors.hairline, innerShape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium), color = fg, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun FilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    lowConfidence: Boolean = false,
    accentColor: Color? = null,
) {
    val colors = LocalFolioColors.current
    val activeBg = accentColor ?: colors.softButtonBg
    val activeFg = if (accentColor != null) colors.onAccent else colors.softButtonText
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .selectable(
                selected = selected,
                interactionSource = remember { MutableInteractionSource() },
                indication = PressScaleIndication(0.96f, 0.88f, FolioHaptic.TICK),
                enabled = true,
                role = Role.RadioButton,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(if (selected) activeBg else colors.surfaceSubtle)
                .then(
                    if (lowConfidence) Modifier.drawBehind {
                        drawRoundRect(colors.accent, style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))), cornerRadius = CornerRadius(size.height / 2f))
                    } else Modifier,
                )
                .padding(horizontal = FolioSpacing.md, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (leadingIcon != null) Icon(leadingIcon, null, Modifier.size(14.dp), if (selected) activeFg else colors.inkSecondary)
            Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium), color = if (selected) activeFg else colors.inkSecondary, maxLines = 1)
            if (lowConfidence) Box(Modifier.size(5.dp).clip(CircleShape).background(colors.accent))
        }
    }
}

@Composable
fun MaskedAmountFieldRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    prefix: String? = "¥",
    masked: Boolean = false,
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
            onValueChange = { s -> if (s.all { it.isDigit() || it == '.' || it == '-' }) onValueChange(s) },
            placeholder = placeholder,
            modifier = Modifier.weight(1f),
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = FolioTabularFeatures),
            visualTransformation = if (masked) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        )
    }
}

@Composable
fun MinimalEmptyState(
    title: String,
    subtitle: String? = null,
    icon: ImageVector = FolioIcons.Ledger,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 44.dp, horizontal = FolioSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(FolioSpacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(FolioRadii.control)).background(colors.surfaceSubtle), Alignment.Center) {
            Icon(icon, null, Modifier.size(22.dp), colors.inkTertiary)
        }
        Text(title, style = MaterialTheme.typography.titleSmall, color = colors.inkPrimary)
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(FolioSpacing.xs))
            SoftActionButton(label = actionLabel, onClick = onAction, modifier = Modifier.widthIn(min = 132.dp), height = 42.dp)
        }
    }
}

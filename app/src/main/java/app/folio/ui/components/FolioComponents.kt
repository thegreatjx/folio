package app.folio.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.Money
import app.folio.data.bank.BankLogos
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import app.folio.ui.theme.LocalPrivacyMode

enum class FolioHaptic { NONE, TICK, CONFIRM }

fun Modifier.pressScaleClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.965f,
    pressedAlpha: Float = 0.88f,
    haptic: FolioHaptic = FolioHaptic.NONE,
    onClick: () -> Unit,
): Modifier = composed {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
        label = "press_scale",
    )
    val contentAlpha by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedAlpha else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "press_alpha",
    )
    this
        .scale(scale)
        .alpha(contentAlpha)
        .clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            onClick = {
                when (haptic) {
                    FolioHaptic.TICK -> view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    FolioHaptic.CONFIRM -> {
                        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
                        else HapticFeedbackConstants.KEYBOARD_TAP
                        view.performHapticFeedback(code)
                    }
                    FolioHaptic.NONE -> Unit
                }
                onClick()
            },
        )
}

fun formatMoneyParts(money: Money, showSign: Boolean = false): Triple<String, String, String> {
    val formatted = money.format(showSign = showSign, symbol = "", withGrouping = true)
    val sign = when {
        formatted.startsWith("-") -> "\u2212"
        formatted.startsWith("+") -> "+"
        else -> ""
    }
    val body = if (sign.isNotEmpty()) formatted.substring(1) else formatted
    val dot = body.lastIndexOf('.')
    return if (dot >= 0) Triple(sign, body.substring(0, dot), body.substring(dot)) else Triple(sign, body, ".00")
}

@Composable
fun FolioCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = FolioRadii.card,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalFolioColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(cornerRadius),
        color = colors.surface,
        border = BorderStroke(0.5.dp, colors.hairline),
        shadowElevation = 0.dp,
    ) {
        Column(content = content)
    }
}

@Composable
fun HeroSurfaceCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    FolioCard(modifier = modifier, cornerRadius = FolioRadii.hero, content = content)
}

fun DrawScope.drawSmoothAreaLine(
    points: List<Offset>,
    baselineY: Float,
    lineColor: Color,
    fillColors: List<Color>,
    strokeWidth: Float,
) {
    if (points.size < 2) return
    val linePath = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            val midX = (prev.x + curr.x) / 2f
            cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
        }
    }
    val fillPath = Path().apply {
        addPath(linePath)
        lineTo(points.last().x, baselineY)
        lineTo(points.first().x, baselineY)
        close()
    }
    drawPath(fillPath, Brush.verticalGradient(fillColors))
    drawPath(linePath, lineColor, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

@Composable
fun HeroSparkline(values: List<Float>, modifier: Modifier = Modifier, lineColor: Color = LocalFolioColors.current.accent) {
    Canvas(modifier = modifier) {
        if (values.size < 2) return@Canvas
        val maxVal = (values.maxOrNull() ?: 0f).coerceAtLeast(1f)
        val stepX = size.width / (values.size - 1)
        val points = values.mapIndexed { idx, v ->
            Offset(idx * stepX, size.height - ((v / maxVal).coerceIn(0f, 1f) * size.height * 0.78f) - size.height * 0.12f)
        }
        drawSmoothAreaLine(
            points,
            size.height,
            lineColor,
            listOf(lineColor.copy(alpha = 0.20f), Color.Transparent),
            2.dp.toPx(),
        )
        drawCircle(lineColor, 3.dp.toPx(), points.last())
    }
}

@Composable
fun HairlineDivider(modifier: Modifier = Modifier, startIndent: Dp = 0.dp) {
    HorizontalDivider(
        modifier = modifier.padding(start = startIndent),
        thickness = 0.5.dp,
        color = LocalFolioColors.current.hairline,
    )
}

@Composable
fun HeroAmountText(
    money: Money,
    modifier: Modifier = Modifier,
    color: Color = LocalFolioColors.current.inkPrimary,
    masked: Boolean = LocalPrivacyMode.current,
) {
    if (masked) {
        Text(
            "••••",
            modifier,
            color = color,
            maxLines = 1,
            style = MaterialTheme.typography.displaySmall.copy(
                fontSize = 36.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.8).sp,
                fontFeatureSettings = FolioTabularFeatures,
            ),
        )
        return
    }
    val (sign, intPart, decPart) = formatMoneyParts(money, false)
    val charLen = sign.length + 1 + intPart.length + decPart.length
    val baseSize = when {
        charLen <= 9 -> 40.sp
        charLen <= 11 -> 34.sp
        charLen <= 13 -> 30.sp
        else -> 26.sp
    }
    val annotated = buildAnnotatedString {
        if (sign.isNotEmpty()) {
            withStyle(SpanStyle(fontSize = baseSize * 0.72f, fontWeight = FontWeight.SemiBold, color = color.copy(alpha = 0.72f))) {
                append(sign)
            }
        }
        withStyle(
            SpanStyle(
                fontSize = baseSize * 0.55f,
                fontWeight = FontWeight.SemiBold,
                baselineShift = BaselineShift(0.20f),
                color = color.copy(alpha = 0.55f),
            ),
        ) { append("¥") }
        withStyle(SpanStyle(fontSize = baseSize, fontWeight = FontWeight.Bold, letterSpacing = (-1.0).sp)) {
            append(intPart)
        }
        withStyle(SpanStyle(fontSize = baseSize * 0.62f, fontWeight = FontWeight.SemiBold, color = color.copy(alpha = 0.58f))) {
            append(decPart)
        }
    }
    Text(
        annotated,
        modifier,
        color = color,
        maxLines = 1,
        style = MaterialTheme.typography.displaySmall.copy(
            fontSize = baseSize,
            lineHeight = baseSize * 1.12f,
            letterSpacing = (-1.0).sp,
            fontFeatureSettings = FolioTabularFeatures,
        ),
    )
}

@Composable
fun AmountText(
    money: Money,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleMedium,
    color: Color = LocalFolioColors.current.inkPrimary,
    showSign: Boolean = false,
    masked: Boolean = LocalPrivacyMode.current,
) {
    if (masked) {
        Text(
            "••••",
            modifier,
            color = color,
            maxLines = 1,
            style = style.copy(fontFeatureSettings = FolioTabularFeatures),
        )
        return
    }
    val (sign, intPart, decPart) = formatMoneyParts(money, showSign)
    val baseSize = if (style.fontSize != TextUnit.Unspecified) style.fontSize else 16.sp
    val adjustedSize = if (sign.length + 1 + intPart.length + decPart.length > 12 && baseSize >= 15.sp) baseSize * 0.84f else baseSize
    val annotated = buildAnnotatedString {
        if (sign.isNotEmpty()) append(sign)
        withStyle(SpanStyle(fontSize = adjustedSize * 0.76f, color = color.copy(alpha = 0.58f))) { append("¥") }
        append(intPart)
        withStyle(SpanStyle(fontSize = adjustedSize * 0.76f, color = color.copy(alpha = 0.58f))) { append(decPart) }
    }
    Text(
        annotated,
        modifier,
        color = color,
        maxLines = 1,
        style = style.copy(
            fontSize = adjustedSize,
            letterSpacing = (-0.4).sp,
            fontFeatureSettings = FolioTabularFeatures,
        ),
    )
}

@Composable
fun CategoryBadge(
    iconKey: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    size: Dp = 38.dp,
    iconSize: Dp = 19.dp,
    tintOverride: Color? = null,
) {
    val colors = LocalFolioColors.current
    val catColor = tintOverride ?: colors.categoryColor(iconKey)
    val scale by animateFloatAsState(
        if (selected) 1.06f else 1f,
        spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "cat_scale",
    )
    val shape = RoundedCornerShape(FolioRadii.badge)
    Box(
        modifier = modifier
            .scale(scale)
            .size(size)
            .clip(shape)
            .background(if (selected) catColor else catColor.copy(alpha = if (colors.isDark) 0.16f else 0.12f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(FolioIcons.forKey(iconKey), null, Modifier.size(iconSize), if (selected) Color.White else catColor)
    }
}

@Composable
fun BankBadge(
    monogram: String,
    brandColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    fontSize: TextUnit = 15.sp,
    bankCode: String? = null,
    onDarkSurface: Boolean = false,
) {
    val colors = LocalFolioColors.current
    val logoRes = remember(bankCode) { BankLogos.drawableRes(bankCode) }
    val shape = RoundedCornerShape(FolioRadii.badge)
    if (logoRes != null) {
        Box(
            modifier = modifier
                .size(size)
                .clip(shape)
                .background(if (onDarkSurface) Color.White.copy(alpha = 0.94f) else colors.surface)
                .border(0.5.dp, if (onDarkSurface) Color.White.copy(alpha = 0.3f) else colors.hairline, shape),
            contentAlignment = Alignment.Center,
        ) {
            Image(painterResource(logoRes), null, Modifier.size(size * 0.64f), contentScale = ContentScale.Fit)
        }
    } else {
        Box(modifier.size(size).clip(shape).background(brandColor.copy(alpha = 0.14f)), Alignment.Center) {
            Text(
                monogram.take(1),
                style = MaterialTheme.typography.titleMedium.copy(fontSize = fontSize, fontWeight = FontWeight.SemiBold),
                color = brandColor,
            )
        }
    }
}

@Composable
fun HeaderIconButton(
    icon: ImageVector,
    onClick: () -> Unit,
    contentDescription: String? = null,
    active: Boolean = false,
) {
    val colors = LocalFolioColors.current
    Box(
        modifier = Modifier
            .size(48.dp)
            .pressScaleClickable(pressedScale = 0.92f, haptic = FolioHaptic.TICK, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(if (active) colors.accentSoft else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription, Modifier.size(20.dp), if (active) colors.accent else colors.inkSecondary)
        }
    }
}

@Composable
fun PeriodSwitcherHeader(
    title: String,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    canStep: Boolean = true,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = LocalFolioColors.current
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = if (canStep) Modifier.offset(x = (-14).dp) else Modifier,
        ) {
            if (canStep) HeaderIconButton(FolioIcons.ChevronLeft, onPrev, "上一周期")
            Text(
                title,
                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 22.sp, fontFeatureSettings = FolioTabularFeatures),
                color = colors.inkPrimary,
                maxLines = 1,
            )
            if (canStep) HeaderIconButton(FolioIcons.ChevronRight, onNext, "下一周期")
        }
        if (trailing != null) {
            Row(
                modifier = Modifier.offset(x = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = trailing,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolioBottomSheet(
    onDismiss: () -> Unit,
    cornerRadius: Dp = FolioRadii.sheet,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalFolioColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.canvas,
        shape = RoundedCornerShape(topStart = cornerRadius, topEnd = cornerRadius),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = FolioSpacing.screenHorizontal),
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
        Text(
            label,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = fg,
        )
    }
}

@Composable
fun PlaceholderTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = MaterialTheme.typography.bodyMedium,
    singleLine: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val colors = LocalFolioColors.current
    Box(modifier) {
        if (value.isEmpty()) Text(placeholder, style = textStyle, color = colors.inkTertiary)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            visualTransformation = visualTransformation,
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
    backgroundColor: Color = LocalFolioColors.current.surfaceSubtle,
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
) {
    val colors = LocalFolioColors.current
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
            onValueChange = { s -> if (!numericOnly || s.all { it.isDigit() || it == '.' || it == '-' }) onValueChange(s) },
            placeholder = placeholder,
            modifier = Modifier.weight(1f),
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = if (numericOnly) FolioTabularFeatures else null),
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

@Composable
fun BudgetProgressPill(
    progress: Float,
    fillColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
    trackColor: Color = LocalFolioColors.current.surfaceSubtle,
) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow),
        label = "pill_progress",
    )
    Box(modifier.fillMaxWidth().height(height).clip(CircleShape).background(trackColor)) {
        if (animated > 0f) {
            Box(Modifier.fillMaxWidth(animated).height(height).clip(CircleShape).background(fillColor))
        }
    }
}

@Composable
fun EditorialSegmentedBar(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(FolioRadii.control))
            .background(colors.surfaceSubtle)
            .padding(FolioSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            val bg by animateColorAsState(if (selected) colors.surfaceElevated else Color.Transparent, label = "seg_bg")
            val fg by animateColorAsState(if (selected) colors.inkPrimary else colors.inkSecondary, label = "seg_fg")
            val innerShape = RoundedCornerShape(FolioRadii.control - FolioSpacing.xs)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(innerShape)
                    .background(bg)
                    .then(if (selected) Modifier.border(0.5.dp, colors.hairline, innerShape) else Modifier)
                    .pressScaleClickable(pressedScale = 0.97f, haptic = FolioHaptic.TICK) { onSelect(idx) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
                    color = fg,
                    maxLines = 1,
                )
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
    val activeBg = accentColor ?: colors.accentSoft
    val activeFg = if (accentColor != null) colors.onAccent else colors.onAccentSoft
    val shape = CircleShape
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) activeBg else colors.surfaceSubtle)
            .then(
                if (lowConfidence) Modifier.drawBehind {
                    drawRoundRect(
                        colors.accent,
                        style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))),
                        cornerRadius = CornerRadius(size.height / 2f),
                    )
                } else Modifier,
            )
            .pressScaleClickable(pressedScale = 0.96f, haptic = FolioHaptic.TICK, onClick = onClick)
            .padding(horizontal = FolioSpacing.md, vertical = 7.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            if (leadingIcon != null) Icon(leadingIcon, null, Modifier.size(14.dp), if (selected) activeFg else colors.inkSecondary)
            Text(
                label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
                color = if (selected) activeFg else colors.inkSecondary,
                maxLines = 1,
            )
            if (lowConfidence) Box(Modifier.size(5.dp).clip(CircleShape).background(colors.accent))
        }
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
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(FolioRadii.control))
                .background(colors.surfaceSubtle),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(22.dp), colors.inkTertiary)
        }
        Text(title, style = MaterialTheme.typography.titleSmall, color = colors.inkPrimary)
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(FolioSpacing.xs))
            PrimaryActionButton(
                label = actionLabel,
                onClick = onAction,
                modifier = Modifier.widthIn(min = 132.dp),
                height = 42.dp,
                cornerRadius = FolioRadii.control,
            )
        }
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
                        isOp || isMore -> colors.accentSoft
                        else -> colors.surfaceSubtle
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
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
                                color = if (confirmEnabled) colors.onAccentSoft else colors.inkTertiary,
                            )
                            isDone -> Text(
                                if (hasOperator) "=" else "完成",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = if (hasOperator) 24.sp else 15.sp,
                                ),
                                color = if (confirmEnabled || hasOperator) colors.onAccent else colors.inkTertiary,
                            )
                            isOp -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    if (key == "+") "＋" else "－",
                                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 19.sp, fontWeight = FontWeight.SemiBold),
                                    color = colors.onAccentSoft,
                                )
                                Text(
                                    if (key == "+") "长按×" else "长按÷",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                                    color = colors.onAccentSoft.copy(alpha = 0.55f),
                                )
                            }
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

data class NavTabSpec(val label: String, val icon: ImageVector)

@Composable
fun FloatingNavDock(
    tabs: List<NavTabSpec>,
    selectedIndex: Int,
    fabExpanded: Boolean,
    onSelectTab: (Int) -> Unit,
    onFabClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    val fabRotation by animateFloatAsState(
        if (fabExpanded) 45f else 0f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "fab_rot",
    )
    val dockShape = RoundedCornerShape(FolioRadii.dock)
    val scrimBrush = remember(colors.canvas) {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to Color.Transparent,
                0.42f to colors.canvas.copy(alpha = 0.86f),
                1.0f to colors.canvas,
            ),
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(scrimBrush)
            .navigationBarsPadding()
            .padding(start = FolioSpacing.screenHorizontal, end = FolioSpacing.screenHorizontal, top = FolioSpacing.xl, bottom = FolioSpacing.md),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .then(
                    if (!colors.isDark) {
                        Modifier.shadow(
                            elevation = 8.dp,
                            shape = dockShape,
                            ambientColor = Color.Black.copy(alpha = 0.04f),
                            spotColor = Color.Black.copy(alpha = 0.06f),
                        )
                    } else Modifier,
                )
                .clip(dockShape)
                .background(colors.surfaceElevated)
                .border(0.5.dp, colors.hairline, dockShape)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEachIndexed { idx, tab ->
                if (idx == 2) {
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 6.dp)
                            .size(48.dp)
                            .pressScaleClickable(pressedScale = 0.92f, haptic = FolioHaptic.CONFIRM, onClick = onFabClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(colors.accent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(FolioIcons.Plus, "记一笔", Modifier.size(22.dp).rotate(fabRotation), colors.onAccent)
                        }
                    }
                }
                DockTabItem(tab, selectedIndex == idx, { onSelectTab(idx) }, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun DockTabItem(
    tab: NavTabSpec,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    val pillBg by animateColorAsState(if (selected) colors.accentSoft.copy(alpha = if (colors.isDark) 0.22f else 0.10f) else Color.Transparent, label = "tab_pill")
    val tint by animateColorAsState(if (selected) colors.accent else colors.inkSecondary, label = "tab_tint")
    val innerShape = RoundedCornerShape(FolioRadii.dockInner)
    Column(
        modifier = modifier
            .fillMaxHeight()
            .padding(horizontal = 2.dp)
            .clip(innerShape)
            .background(pillBg)
            .pressScaleClickable(pressedScale = 0.95f, haptic = FolioHaptic.TICK, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(tab.icon, tab.label, Modifier.size(20.dp), tint)
        Spacer(Modifier.height(2.dp))
        Text(
            tab.label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = tint,
            maxLines = 1,
        )
    }
}

package app.folio.ui.components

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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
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
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import app.folio.ui.theme.LocalPrivacyMode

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
fun EditorialCard(modifier: Modifier = Modifier, cornerRadius: Dp = 20.dp, content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalFolioColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(cornerRadius),
        color = colors.surface,
        border = BorderStroke(if (colors.isDark) 0.5.dp else 0.75.dp, colors.border),
        shadowElevation = 0.dp,
    ) { Column(content = content) }
}

@Composable
fun HeroGradientCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalFolioColors.current
    val shape = RoundedCornerShape(28.dp)
    val heroBrush = remember(colors.heroStart, colors.heroMid, colors.heroEnd) {
        Brush.linearGradient(listOf(colors.heroStart, colors.heroMid, colors.heroEnd), Offset.Zero, Offset(900f, 650f))
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(heroBrush)
            .drawBehind {
                drawCircle(Color.White.copy(alpha = 0.12f), size.height * 0.85f, Offset(size.width * 0.92f, size.height * 0.08f))
                val c = Offset(size.width * 0.12f, size.height * 0.05f)
                val r = size.width * 0.55f
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.14f), Color.Transparent), c, r), r, c)
            }
            .then(if (colors.isDark) Modifier.border(0.5.dp, Color.White.copy(alpha = 0.10f), shape) else Modifier),
    ) { Column(Modifier.fillMaxWidth(), content = content) }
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
            val prev = points[i - 1]; val curr = points[i]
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
fun HeroSparkline(values: List<Float>, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        if (values.size < 2) return@Canvas
        val maxVal = (values.maxOrNull() ?: 0f).coerceAtLeast(1f)
        val stepX = size.width / (values.size - 1)
        val points = values.mapIndexed { idx, v ->
            Offset(idx * stepX, size.height - ((v / maxVal).coerceIn(0f, 1f) * size.height * 0.78f) - size.height * 0.12f)
        }
        drawSmoothAreaLine(
            points, size.height, Color.White.copy(alpha = 0.72f),
            listOf(Color.White.copy(alpha = 0.25f), Color.Transparent), 2.dp.toPx(),
        )
        drawCircle(Color.White, 3.dp.toPx(), points.last())
    }
}

@Composable
fun HairlineDivider(modifier: Modifier = Modifier, startIndent: Dp = 0.dp) {
    HorizontalDivider(modifier.padding(start = startIndent), thickness = 0.5.dp, color = LocalFolioColors.current.border)
}

@Composable
fun HeroAmountText(
    money: Money,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    masked: Boolean = LocalPrivacyMode.current,
) {
    if (masked) {
        Text(
            "••••", modifier, color = color, maxLines = 1,
            style = MaterialTheme.typography.displaySmall.copy(fontSize = 36.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = FolioTabularFeatures),
        )
        return
    }
    val (sign, intPart, decPart) = formatMoneyParts(money, false)
    val charLen = sign.length + 1 + intPart.length + decPart.length
    val baseSize = when { charLen <= 9 -> 40.sp; charLen <= 11 -> 34.sp; charLen <= 13 -> 30.sp; else -> 26.sp }
    val annotated = buildAnnotatedString {
        if (sign.isNotEmpty()) withStyle(SpanStyle(fontSize = baseSize * 0.78f, fontWeight = FontWeight.Medium)) { append(sign) }
        withStyle(SpanStyle(fontSize = baseSize * 0.60f, fontWeight = FontWeight.Medium, baselineShift = BaselineShift(0.18f), color = color.copy(alpha = 0.88f))) { append("¥") }
        withStyle(SpanStyle(fontSize = baseSize, fontWeight = FontWeight.SemiBold)) { append(intPart) }
        withStyle(SpanStyle(fontSize = baseSize * 0.68f, fontWeight = FontWeight.Medium, color = color.copy(alpha = 0.76f))) { append(decPart) }
    }
    Text(
        annotated, modifier, color = color, maxLines = 1,
        style = MaterialTheme.typography.displaySmall.copy(fontSize = baseSize, lineHeight = baseSize * 1.18f, fontFeatureSettings = FolioTabularFeatures),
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
        Text("••••", modifier, color = color, maxLines = 1, style = style.copy(fontFeatureSettings = FolioTabularFeatures))
        return
    }
    val (sign, intPart, decPart) = formatMoneyParts(money, showSign)
    val baseSize = if (style.fontSize != TextUnit.Unspecified) style.fontSize else 16.sp
    val adjustedSize = if (sign.length + 1 + intPart.length + decPart.length > 12 && baseSize >= 15.sp) baseSize * 0.84f else baseSize
    val annotated = buildAnnotatedString {
        append(sign)
        withStyle(SpanStyle(fontSize = adjustedSize * 0.78f, color = color.copy(alpha = 0.82f))) { append("¥") }
        append(intPart)
        withStyle(SpanStyle(fontSize = adjustedSize * 0.78f, color = color.copy(alpha = 0.74f))) { append(decPart) }
    }
    Text(annotated, modifier, color = color, maxLines = 1, style = style.copy(fontSize = adjustedSize, fontFeatureSettings = FolioTabularFeatures))
}

@Composable
fun CategoryBadge(
    iconKey: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    tintOverride: Color? = null,
) {
    val colors = LocalFolioColors.current
    val catColor = tintOverride ?: colors.categoryColor(iconKey)
    val scale by animateFloatAsState(if (selected) 1.06f else 1f, spring(0.75f, 420f), label = "cat_scale")
    Box(
        modifier = modifier
            .scale(scale)
            .size(size)
            .then(if (selected) Modifier.border(2.dp, catColor.copy(alpha = 0.35f), CircleShape).padding(2.dp) else Modifier)
            .clip(CircleShape)
            .background(if (selected) catColor else catColor.copy(alpha = if (colors.isDark) 0.22f else 0.14f)),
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
    size: Dp = 40.dp,
    fontSize: TextUnit = 16.sp,
    bankCode: String? = null,
    onDarkSurface: Boolean = false,
) {
    val colors = LocalFolioColors.current
    val logoRes = remember(bankCode) { BankLogos.drawableRes(bankCode) }
    if (logoRes != null) {
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(if (onDarkSurface) Color.White.copy(alpha = 0.96f) else Color.White)
                .border(
                    if (onDarkSurface) 0.5.dp else 0.75.dp,
                    if (onDarkSurface) Color.White.copy(alpha = 0.4f) else colors.border,
                    CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Image(painterResource(logoRes), null, Modifier.size(size * 0.64f), contentScale = ContentScale.Fit)
        }
    } else {
        Box(modifier.size(size).clip(CircleShape).background(brandColor), Alignment.Center) {
            Text(monogram.take(1), style = MaterialTheme.typography.titleMedium.copy(fontSize = fontSize, fontWeight = FontWeight.SemiBold), color = Color.White)
        }
    }
}

@Composable
fun SmallIconButton(icon: ImageVector, onClick: () -> Unit, contentDescription: String? = null, active: Boolean = false) {
    val colors = LocalFolioColors.current
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (active) colors.accentSoft else colors.surface)
            .border(0.5.dp, if (active) colors.accent.copy(alpha = 0.35f) else colors.border, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, Modifier.size(18.dp), if (active) colors.accent else colors.inkSecondary)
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
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (canStep) SmallIconButton(FolioIcons.ChevronLeft, onPrev, "上一周期")
            Text(
                title,
                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 22.sp, fontFeatureSettings = FolioTabularFeatures),
                color = colors.inkPrimary,
            )
            if (canStep) SmallIconButton(FolioIcons.ChevronRight, onNext, "下一周期")
        }
        if (trailing != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = trailing)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolioBottomSheet(
    onDismiss: () -> Unit,
    cornerRadius: Dp = 32.dp,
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
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

@Composable
fun GradientCtaButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    height: Dp = 52.dp,
    cornerRadius: Dp = 18.dp,
) {
    val colors = LocalFolioColors.current
    val brush = if (enabled) {
        Brush.horizontalGradient(listOf(colors.heroStart, colors.heroMid, colors.heroEnd))
    } else {
        Brush.horizontalGradient(listOf(colors.surfaceSubtle, colors.surfaceSubtle))
    }
    Row(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(cornerRadius))
            .background(brush)
            .clickable(enabled = enabled, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(16.dp), if (enabled) Color.White else colors.inkTertiary)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            label,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (enabled) Color.White else colors.inkTertiary,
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
            value = value, onValueChange = onValueChange, singleLine = singleLine,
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
    backgroundColor: Color = LocalFolioColors.current.surface,
) {
    val colors = LocalFolioColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(backgroundColor)
            .border(0.5.dp, colors.border, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(FolioIcons.Search, null, Modifier.size(16.dp), colors.inkTertiary)
        PlaceholderTextField(query, onQueryChange, placeholder, Modifier.weight(1f))
        if (query.isNotEmpty()) {
            Icon(FolioIcons.Close, "清除搜索", Modifier.size(18.dp).clickable { onQueryChange("") }, colors.inkSecondary)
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
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceSubtle)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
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
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            if (icon != null) Icon(icon, null, Modifier.size(19.dp), colors.accent)
            Column {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = colors.inkPrimary)
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun ProgressBarTrack(
    progress: Float,
    fillBrush: Brush,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp,
    trackColor: Color = LocalFolioColors.current.surfaceSubtle,
) {
    Box(modifier.fillMaxWidth().height(height).clip(CircleShape).background(trackColor)) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(height).clip(CircleShape).background(fillBrush))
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
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.surfaceSubtle).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            val bg by animateColorAsState(if (selected) colors.surfaceElevated else Color.Transparent, label = "seg_bg")
            val fg by animateColorAsState(if (selected) colors.accent else colors.inkSecondary, label = "seg_fg")
            Box(
                modifier = Modifier
                    .weight(1f).height(34.dp).clip(RoundedCornerShape(11.dp)).background(bg)
                    .then(if (selected) Modifier.border(0.5.dp, colors.border, RoundedCornerShape(11.dp)) else Modifier)
                    .clickable { onSelect(idx) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal), color = fg, maxLines = 1)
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
    val activeFg = if (accentColor != null) Color.White else colors.onAccentSoft
    val borderColor = when { lowConfidence -> colors.accent; selected -> colors.accent.copy(alpha = 0.35f); else -> colors.border }
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) activeBg else colors.surfaceSubtle)
            .then(
                if (lowConfidence) Modifier.drawBehind {
                    drawRoundRect(
                        colors.accent, style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))),
                        cornerRadius = CornerRadius(14.dp.toPx()),
                    )
                } else Modifier.border(0.5.dp, borderColor, shape)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            if (leadingIcon != null) Icon(leadingIcon, null, Modifier.size(14.dp), if (selected) activeFg else colors.inkSecondary)
            Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal), color = if (selected) activeFg else colors.inkPrimary, maxLines = 1)
            if (lowConfidence) Box(Modifier.size(6.dp).clip(CircleShape).background(colors.accent))
        }
    }
}

@Composable
fun CloudEmptyState(title: String, actionLabel: String? = null, onAction: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    val colors = LocalFolioColors.current
    Column(modifier.fillMaxWidth().padding(vertical = 36.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        Canvas(Modifier.size(140.dp, 84.dp)) {
            val base = colors.accentSoft
            drawRoundRect(base, Offset(size.width * 0.14f, size.height * 0.45f), Size(size.width * 0.72f, size.height * 0.36f), CornerRadius(size.height * 0.18f))
            drawCircle(base, size.height * 0.28f, Offset(size.width * 0.36f, size.height * 0.44f))
            drawCircle(base, size.height * 0.34f, Offset(size.width * 0.56f, size.height * 0.38f))
            drawCircle(colors.accent.copy(alpha = 0.22f), size.height * 0.20f, Offset(size.width * 0.74f, size.height * 0.50f))
            drawCircle(colors.accent.copy(alpha = 0.45f), 4.dp.toPx(), Offset(size.width * 0.84f, size.height * 0.24f))
            drawCircle(colors.secondary.copy(alpha = 0.40f), 2.5.dp.toPx(), Offset(size.width * 0.18f, size.height * 0.28f))
        }
        Text(title, style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
        if (actionLabel != null && onAction != null) {
            GradientCtaButton(actionLabel, onAction, Modifier.padding(horizontal = 4.dp).widthIn(min = 120.dp), height = 38.dp, cornerRadius = 16.dp)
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
    val haptic = LocalHapticFeedback.current
    fun press(action: () -> Unit) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); action() }
    val rows = remember {
        listOf(listOf("7", "8", "9", "+"), listOf("4", "5", "6", "-"), listOf("1", "2", "3", "MORE"), listOf(".", "0", "⌫", "DONE"))
    }
    Column(modifier.fillMaxWidth().background(colors.surface).padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                row.forEach { key ->
                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, spring(0.8f, 450f), label = "key_scale")
                    val isOp = key == "+" || key == "-"
                    val isBack = key == "⌫"; val isMore = key == "MORE"; val isDone = key == "DONE"
                    val bgMod = when {
                        isDone && (confirmEnabled || hasOperator) -> Modifier.background(Brush.linearGradient(listOf(colors.heroStart, colors.heroMid, colors.heroEnd)))
                        isOp || isMore -> Modifier.background(colors.accentSoft)
                        else -> Modifier.background(colors.surfaceSubtle)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f).height(58.dp).scale(scale).clip(RoundedCornerShape(16.dp)).then(bgMod)
                            .combinedClickable(
                                interactionSource = interaction, indication = null,
                                enabled = (!isDone && !isMore) || confirmEnabled || hasOperator,
                                onClick = { press { when (key) { "⌫" -> onBackspace(); "MORE" -> onSaveAndMore(); "DONE" -> onEvaluateOrConfirm(); else -> onKey(key) } } },
                                onLongClick = { press { when (key) { "+" -> onKey("×"); "-" -> onKey("÷"); "⌫" -> onClear() } } },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            isBack -> Icon(FolioIcons.Backspace, "退格（长按清空）", Modifier.size(22.dp), colors.inkPrimary)
                            isMore -> Text("再记", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp), color = if (confirmEnabled) colors.onAccentSoft else colors.inkTertiary)
                            isDone -> Text(if (hasOperator) "=" else "完成", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = if (hasOperator) 24.sp else 15.sp), color = if (confirmEnabled || hasOperator) Color.White else colors.inkTertiary)
                            isOp -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(if (key == "+") "＋" else "－", style = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold), color = colors.onAccentSoft)
                                Text(if (key == "+") "长按×" else "长按÷", style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp), color = colors.onAccentSoft.copy(alpha = 0.55f))
                            }
                            else -> Text(key, style = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = FolioTabularFeatures), color = colors.inkPrimary)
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
    val fabRotation by animateFloatAsState(if (fabExpanded) 45f else 0f, spring(Spring.DampingRatioMediumBouncy, 400f), label = "fab_rot")
    val dockShape = RoundedCornerShape(28.dp)
    val fabShape = RoundedCornerShape(20.dp)
    Box(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), Alignment.BottomCenter) {
        Row(
            modifier = Modifier
                .fillMaxWidth().height(64.dp)
                .then(if (!colors.isDark) Modifier.shadow(14.dp, dockShape, ambientColor = colors.accent.copy(alpha = 0.14f), spotColor = colors.accent.copy(alpha = 0.18f)) else Modifier)
                .clip(dockShape)
                .background(if (colors.isDark) colors.surfaceElevated else colors.surface)
                .border(0.5.dp, if (colors.isDark) Color.White.copy(alpha = 0.08f) else colors.border, dockShape)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEachIndexed { idx, tab ->
                if (idx == 2) Spacer(Modifier.width(72.dp))
                DockTabItem(tab, selectedIndex == idx, { onSelectTab(idx) }, Modifier.weight(1f))
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter).offset(y = (-14).dp).size(64.dp)
                .clip(RoundedCornerShape(24.dp)).background(colors.canvas).padding(4.dp)
                .then(if (!colors.isDark) Modifier.shadow(12.dp, fabShape, ambientColor = colors.accent.copy(alpha = 0.35f), spotColor = colors.accent.copy(alpha = 0.40f)) else Modifier)
                .clip(fabShape)
                .background(Brush.linearGradient(listOf(colors.heroStart, colors.heroMid, colors.heroEnd)))
                .clickable(onClick = onFabClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(FolioIcons.Plus, "记一笔", Modifier.size(28.dp).rotate(fabRotation), Color.White)
        }
    }
}

@Composable
private fun DockTabItem(tab: NavTabSpec, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalFolioColors.current
    val pillBg by animateColorAsState(if (selected) colors.accentSoft else Color.Transparent, label = "tab_pill")
    val tint = if (selected) colors.accent else colors.inkSecondary
    Column(
        modifier = modifier.height(64.dp).clickable(remember { MutableInteractionSource() }, null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.width(50.dp).height(30.dp).clip(RoundedCornerShape(15.dp)).background(pillBg), Alignment.Center) {
            Icon(tab.icon, tab.label, Modifier.size(22.dp), tint)
        }
        Spacer(Modifier.height(2.dp))
        Text(tab.label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal), color = tint, maxLines = 1)
    }
}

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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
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
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextOverflow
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

fun formatMoneyParts(
    money: Money,
    showSign: Boolean = false,
): Triple<String, String, String> {
    val sign = when {
        money.minor < 0L -> "\u2212"
        showSign && money.minor > 0L -> "+"
        else -> ""
    }
    val absMinor = if (money.minor == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(money.minor)
    val roundedCents = (absMinor + 50L) / 100L
    val yuan = roundedCents / 100L
    val cents = (roundedCents % 100L).toInt()

    val rawInt = yuan.toString()
    val intPart = if (rawInt.length <= 3) {
        rawInt
    } else {
        val sb = StringBuilder(rawInt.length + rawInt.length / 3)
        val firstGroup = rawInt.length % 3
        if (firstGroup > 0) {
            sb.append(rawInt, 0, firstGroup)
        }
        var i = firstGroup
        while (i < rawInt.length) {
            if (sb.isNotEmpty()) sb.append(',')
            sb.append(rawInt, i, i + 3)
            i += 3
        }
        sb.toString()
    }
    val decPart = if (cents < 10) ".0$cents" else ".$cents"
    return Triple(sign, intPart, decPart)
}

@Composable
fun EditorialCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    containerColor: Color = LocalFolioColors.current.surface,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalFolioColors.current
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = containerColor,
        border = BorderStroke(if (colors.isDark) 0.5.dp else 0.75.dp, colors.border),
        shadowElevation = 0.dp,
    ) {
        Column(content = content)
    }
}

@Composable
fun HeroGradientCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 28.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalFolioColors.current
    val shape = RoundedCornerShape(cornerRadius)
    val heroBrush = remember(colors.heroStart, colors.heroMid, colors.heroEnd) {
        Brush.linearGradient(
            colors = listOf(colors.heroStart, colors.heroMid, colors.heroEnd),
            start = Offset(0f, 0f),
            end = Offset(900f, 650f),
        )
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(heroBrush)
            .drawBehind {
                // Top-right overflowing soft arc
                drawCircle(
                    color = Color.White.copy(alpha = 0.12f),
                    radius = size.height * 0.85f,
                    center = Offset(size.width * 0.92f, size.height * 0.08f),
                )
                // Top-left subtle glass highlight
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.14f), Color.Transparent),
                        center = Offset(size.width * 0.12f, size.height * 0.05f),
                        radius = size.width * 0.55f,
                    ),
                    radius = size.width * 0.55f,
                    center = Offset(size.width * 0.12f, size.height * 0.05f),
                )
            }
            .then(
                if (colors.isDark) {
                    Modifier.border(0.5.dp, Color.White.copy(alpha = 0.10f), shape)
                } else {
                    Modifier
                }
            ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            content = content,
        )
    }
}

@Composable
fun HeroSparkline(
    values: List<Float>,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        if (values.size < 2) return@Canvas
        val maxVal = (values.maxOrNull() ?: 0f).coerceAtLeast(1f)
        val w = size.width
        val h = size.height
        val stepX = w / (values.size - 1)
        val points = values.mapIndexed { idx, v ->
            val ratio = (v / maxVal).coerceIn(0f, 1f)
            Offset(idx * stepX, h - (ratio * h * 0.78f) - h * 0.12f)
        }
        val linePath = Path().apply {
            moveTo(points.first().x, points.first().y)
            for (i in 1 until points.size) {
                val prev = points[i - 1]
                val curr = points[i]
                val midX = (prev.x + curr.x) / 2f
                cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
            }
        }
        val fillPath = Path().apply {
            addPath(linePath)
            lineTo(points.last().x, h)
            lineTo(points.first().x, h)
            close()
        }
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.25f), Color.Transparent),
            ),
        )
        drawPath(
            path = linePath,
            color = Color.White.copy(alpha = 0.72f),
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        drawCircle(
            color = Color.White,
            radius = 3.dp.toPx(),
            center = points.last(),
        )
    }
}

@Composable
fun HairlineDivider(
    modifier: Modifier = Modifier,
    startIndent: Dp = 0.dp,
) {
    HorizontalDivider(
        modifier = modifier.padding(start = startIndent),
        thickness = 0.5.dp,
        color = LocalFolioColors.current.border,
    )
}

@Composable
fun HeroAmountText(
    money: Money,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    showSign: Boolean = false,
    masked: Boolean = LocalPrivacyMode.current,
    symbol: String = "¥",
) {
    if (masked) {
        Text(
            text = "••••",
            modifier = modifier,
            style = MaterialTheme.typography.displaySmall.copy(
                fontSize = 36.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = FolioTabularFeatures,
            ),
            color = color,
            maxLines = 1,
        )
        return
    }
    val (sign, intPart, decPart) = formatMoneyParts(money, showSign)
    val charLen = sign.length + symbol.length + intPart.length + decPart.length
    val baseSize: TextUnit = when {
        charLen <= 9 -> 40.sp
        charLen <= 11 -> 34.sp
        charLen <= 13 -> 30.sp
        else -> 26.sp
    }
    val annotated = buildAnnotatedString {
        if (sign.isNotEmpty()) {
            withStyle(SpanStyle(fontSize = baseSize * 0.78f, fontWeight = FontWeight.Medium)) {
                append(sign)
            }
        }
        withStyle(
            SpanStyle(
                fontSize = baseSize * 0.60f,
                fontWeight = FontWeight.Medium,
                baselineShift = BaselineShift(0.18f),
                color = color.copy(alpha = 0.88f),
            )
        ) {
            append(symbol)
        }
        withStyle(SpanStyle(fontSize = baseSize, fontWeight = FontWeight.SemiBold)) {
            append(intPart)
        }
        withStyle(
            SpanStyle(
                fontSize = baseSize * 0.68f,
                fontWeight = FontWeight.Medium,
                color = color.copy(alpha = 0.76f),
            )
        ) {
            append(decPart)
        }
    }
    Text(
        text = annotated,
        modifier = modifier,
        style = MaterialTheme.typography.displaySmall.copy(
            fontSize = baseSize,
            lineHeight = baseSize * 1.18f,
            fontFeatureSettings = FolioTabularFeatures,
        ),
        color = color,
        maxLines = 1,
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
    symbol: String = "¥",
) {
    if (masked) {
        Text(
            text = "••••",
            modifier = modifier,
            style = style.copy(fontFeatureSettings = FolioTabularFeatures),
            color = color,
            maxLines = 1,
        )
        return
    }
    val (sign, intPart, decPart) = formatMoneyParts(money, showSign)
    val baseSize = if (style.fontSize != TextUnit.Unspecified) style.fontSize else 16.sp
    val fullLen = sign.length + symbol.length + intPart.length + decPart.length
    val adjustedSize = if (fullLen > 12 && baseSize >= 15.sp) (baseSize * 0.84f) else baseSize
    val annotated = buildAnnotatedString {
        append(sign)
        withStyle(
            SpanStyle(
                fontSize = adjustedSize * 0.78f,
                color = color.copy(alpha = 0.82f),
            )
        ) {
            append(symbol)
        }
        append(intPart)
        withStyle(
            SpanStyle(
                fontSize = adjustedSize * 0.78f,
                color = color.copy(alpha = 0.74f),
            )
        ) {
            append(decPart)
        }
    }
    Text(
        text = annotated,
        modifier = modifier,
        style = style.copy(
            fontSize = adjustedSize,
            fontFeatureSettings = FolioTabularFeatures,
        ),
        color = color,
        maxLines = 1,
    )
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
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.06f else 1f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 420f),
        label = "cat_scale",
    )
    Box(
        modifier = modifier
            .scale(scale)
            .size(size)
            .then(
                if (selected) {
                    Modifier
                        .border(2.dp, catColor.copy(alpha = 0.35f), CircleShape)
                        .padding(2.dp)
                } else {
                    Modifier
                }
            )
            .clip(CircleShape)
            .background(if (selected) catColor else catColor.copy(alpha = if (colors.isDark) 0.22f else 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = FolioIcons.forKey(iconKey),
            contentDescription = null,
            modifier = Modifier.size(iconSize),
            tint = if (selected) Color.White else catColor,
        )
    }
}

@Composable
fun IconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    size: Dp = 40.dp,
    iconSize: Dp = 19.dp,
    tint: Color? = null,
    background: Color? = null,
) {
    val colors = LocalFolioColors.current
    val bg = background ?: if (selected) colors.accent else colors.accentSoft
    val fg = tint ?: if (selected) colors.onAccent else colors.accent
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bg),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(iconSize),
            tint = fg,
        )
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
        val trayBg = if (onDarkSurface) Color.White.copy(alpha = 0.96f) else Color.White
        val borderMod = if (onDarkSurface) {
            Modifier.border(0.5.dp, Color.White.copy(alpha = 0.4f), CircleShape)
        } else {
            Modifier.border(0.75.dp, colors.border, CircleShape)
        }
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(trayBg)
                .then(borderMod),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(id = logoRes),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(size * 0.64f),
            )
        }
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(brandColor),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = monogram.take(1),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = fontSize,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = Color.White,
            )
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
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceSubtle)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            val bg by animateColorAsState(
                targetValue = if (selected) colors.surfaceElevated else Color.Transparent,
                label = "seg_bg",
            )
            val fg by animateColorAsState(
                targetValue = if (selected) colors.accent else colors.inkSecondary,
                label = "seg_fg",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(bg)
                    .then(
                        if (selected) {
                            Modifier.border(0.5.dp, colors.border, RoundedCornerShape(11.dp))
                        } else {
                            Modifier
                        }
                    )
                    .clickable { onSelect(idx) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    ),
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
    val activeFg = if (accentColor != null) Color.White else colors.onAccentSoft
    val borderColor = when {
        lowConfidence -> colors.accent
        selected -> colors.accent.copy(alpha = 0.35f)
        else -> colors.border
    }
    val shape = RoundedCornerShape(14.dp)

    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) activeBg else colors.surfaceSubtle)
            .then(
                if (lowConfidence) {
                    Modifier.drawBehind {
                        drawRoundRect(
                            color = colors.accent,
                            style = Stroke(
                                width = 1.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)),
                            ),
                            cornerRadius = CornerRadius(14.dp.toPx()),
                        )
                    }
                } else {
                    Modifier.border(0.5.dp, borderColor, shape)
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = if (selected) activeFg else colors.inkSecondary,
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = if (selected) activeFg else colors.inkPrimary,
                maxLines = 1,
            )
            if (lowConfidence) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(colors.accent),
                )
            }
        }
    }
}

@Composable
fun CloudEmptyState(
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Canvas(modifier = Modifier.size(width = 140.dp, height = 84.dp)) {
            val base = colors.accentSoft
            val tint = colors.accent.copy(alpha = 0.22f)
            // Soft sky cloud composed of overlapping circles + pill base
            drawRoundRect(
                color = base,
                topLeft = Offset(size.width * 0.14f, size.height * 0.45f),
                size = Size(size.width * 0.72f, size.height * 0.36f),
                cornerRadius = CornerRadius(size.height * 0.18f),
            )
            drawCircle(
                color = base,
                radius = size.height * 0.28f,
                center = Offset(size.width * 0.36f, size.height * 0.44f),
            )
            drawCircle(
                color = base,
                radius = size.height * 0.34f,
                center = Offset(size.width * 0.56f, size.height * 0.38f),
            )
            drawCircle(
                color = tint,
                radius = size.height * 0.20f,
                center = Offset(size.width * 0.74f, size.height * 0.50f),
            )
            // Subtle sparkle dot
            drawCircle(
                color = colors.accent.copy(alpha = 0.45f),
                radius = 4.dp.toPx(),
                center = Offset(size.width * 0.84f, size.height * 0.24f),
            )
            drawCircle(
                color = colors.secondary.copy(alpha = 0.40f),
                radius = 2.5.dp.toPx(),
                center = Offset(size.width * 0.18f, size.height * 0.28f),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkSecondary,
        )
        if (actionLabel != null && onAction != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.horizontalGradient(listOf(colors.heroStart, colors.heroMid))
                    )
                    .clickable(onClick = onAction)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CalculatorKeypad(
    hasOperator: Boolean,
    confirmEnabled: Boolean,
    confirmLabel: String = "完成",
    onKey: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onSaveAndMore: () -> Unit,
    onEvaluateOrConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    val haptic = LocalHapticFeedback.current

    fun press(action: () -> Unit) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        action()
    }

    val rows = listOf(
        listOf("7", "8", "9", "+"),
        listOf("4", "5", "6", "-"),
        listOf("1", "2", "3", "MORE"),
        listOf(".", "0", "⌫", "DONE"),
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                row.forEach { key ->
                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val scale by animateFloatAsState(
                        targetValue = if (pressed) 0.97f else 1f,
                        animationSpec = spring(dampingRatio = 0.8f, stiffness = 450f),
                        label = "key_scale",
                    )

                    val isOp = key == "+" || key == "-"
                    val isBack = key == "⌫"
                    val isMore = key == "MORE"
                    val isDone = key == "DONE"

                    val bgModifier = when {
                        isDone && (confirmEnabled || hasOperator) -> Modifier.background(
                            Brush.linearGradient(listOf(colors.heroStart, colors.heroMid, colors.heroEnd))
                        )
                        isDone -> Modifier.background(colors.surfaceSubtle)
                        isOp || isMore -> Modifier.background(colors.accentSoft)
                        else -> Modifier.background(colors.surfaceSubtle)
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(58.dp)
                            .scale(scale)
                            .clip(RoundedCornerShape(16.dp))
                            .then(bgModifier)
                            .combinedClickable(
                                interactionSource = interaction,
                                indication = null,
                                enabled = (!isDone && !isMore) || confirmEnabled || hasOperator,
                                onClick = {
                                    press {
                                        when (key) {
                                            "⌫" -> onBackspace()
                                            "MORE" -> onSaveAndMore()
                                            "DONE" -> onEvaluateOrConfirm()
                                            else -> onKey(key)
                                        }
                                    }
                                },
                                onLongClick = {
                                    press {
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
                            isBack -> Icon(
                                imageVector = FolioIcons.Backspace,
                                contentDescription = "退格（长按清空）",
                                modifier = Modifier.size(22.dp),
                                tint = colors.inkPrimary,
                            )
                            isMore -> Text(
                                text = "再记",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                ),
                                color = if (confirmEnabled) colors.onAccentSoft else colors.inkTertiary,
                            )
                            isDone -> Text(
                                text = if (hasOperator) "=" else confirmLabel,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = if (hasOperator) 24.sp else 15.sp,
                                ),
                                color = if (confirmEnabled || hasOperator) Color.White else colors.inkTertiary,
                            )
                            isOp -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = if (key == "+") "＋" else "－",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = colors.onAccentSoft,
                                )
                                Text(
                                    text = if (key == "+") "长按×" else "长按÷",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                                    color = colors.onAccentSoft.copy(alpha = 0.55f),
                                )
                            }
                            else -> Text(
                                text = key,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Medium,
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

data class NavTabSpec(
    val label: String,
    val icon: ImageVector,
)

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
        targetValue = if (fabExpanded) 45f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 400f),
        label = "fab_rot",
    )
    val dockShape = RoundedCornerShape(28.dp)
    val dockBg = if (colors.isDark) colors.surfaceElevated else colors.surface
    val dockShadow = if (!colors.isDark) {
        Modifier.shadow(
            elevation = 14.dp,
            shape = dockShape,
            ambientColor = colors.accent.copy(alpha = 0.14f),
            spotColor = colors.accent.copy(alpha = 0.18f),
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        // Capsule bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .then(dockShadow)
                .clip(dockShape)
                .background(dockBg)
                .border(
                    width = 0.5.dp,
                    color = if (colors.isDark) Color.White.copy(alpha = 0.08f) else colors.border,
                    shape = dockShape,
                )
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // First 2 tabs
            tabs.take(2).forEachIndexed { idx, tab ->
                DockTabItem(
                    tab = tab,
                    selected = selectedIndex == idx,
                    onClick = { onSelectTab(idx) },
                    modifier = Modifier.weight(1f),
                )
            }
            // Center spacer slot for FAB
            Spacer(modifier = Modifier.width(72.dp))
            // Last 2 tabs
            tabs.drop(2).forEachIndexed { offset, tab ->
                val idx = offset + 2
                DockTabItem(
                    tab = tab,
                    selected = selectedIndex == idx,
                    onClick = { onSelectTab(idx) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Elevated rounded-square gradient FAB with canvas halo ring
        val fabShape = RoundedCornerShape(20.dp)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset(y = (-14).dp)
                .size(64.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(colors.canvas)
                .padding(4.dp)
                .then(
                    if (!colors.isDark) {
                        Modifier.shadow(
                            elevation = 12.dp,
                            shape = fabShape,
                            ambientColor = colors.accent.copy(alpha = 0.35f),
                            spotColor = colors.accent.copy(alpha = 0.40f),
                        )
                    } else {
                        Modifier
                    }
                )
                .clip(fabShape)
                .background(
                    Brush.linearGradient(listOf(colors.heroStart, colors.heroMid, colors.heroEnd))
                )
                .clickable(onClick = onFabClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = FolioIcons.Plus,
                contentDescription = "记一笔",
                modifier = Modifier
                    .size(28.dp)
                    .rotate(fabRotation),
                tint = Color.White,
            )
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
    val pillBg by animateColorAsState(
        targetValue = if (selected) colors.accentSoft else Color.Transparent,
        label = "tab_pill",
    )
    Column(
        modifier = modifier
            .height(64.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .width(50.dp)
                .height(30.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(pillBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = tab.icon,
                contentDescription = tab.label,
                modifier = Modifier.size(22.dp),
                tint = if (selected) colors.accent else colors.inkSecondary,
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = tab.label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            ),
            color = if (selected) colors.accent else colors.inkSecondary,
            maxLines = 1,
        )
    }
}

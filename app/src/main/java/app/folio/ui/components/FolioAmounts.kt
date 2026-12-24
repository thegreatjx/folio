package app.folio.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.Money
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
        drawSmoothAreaLine(points, size.height, lineColor, listOf(lineColor.copy(alpha = 0.20f), Color.Transparent), 2.dp.toPx())
        drawCircle(lineColor, 3.dp.toPx(), points.last())
    }
}

@Composable
fun HeroAmountText(
    money: Money,
    modifier: Modifier = Modifier,
    color: Color = LocalFolioColors.current.inkPrimary,
    masked: Boolean = LocalPrivacyMode.current,
    maskDots: Int = 6,
) {
    if (masked) {
        Text(
            "•".repeat(maskDots.coerceIn(1, 12)),
            modifier,
            color = LocalFolioColors.current.maskInk,
            maxLines = 1,
            style = MaterialTheme.typography.displaySmall.copy(
                fontSize = 30.sp,
                lineHeight = 44.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                fontFeatureSettings = FolioTabularFeatures,
            ),
        )
        return
    }
    val parts = remember(money.minor) { formatMoneyParts(money, false) }
    val charLen = parts.first.length + 1 + parts.second.length + parts.third.length
    val baseSize = when {
        charLen <= 9 -> 40.sp
        charLen <= 11 -> 34.sp
        charLen <= 13 -> 30.sp
        else -> 26.sp
    }
    val annotated = remember(money.minor, baseSize, color) {
        val (sign, intPart, decPart) = parts
        buildAnnotatedString {
            if (sign.isNotEmpty()) {
                withStyle(SpanStyle(fontSize = baseSize * 0.72f, fontWeight = FontWeight.SemiBold, color = color.copy(alpha = 0.72f))) { append(sign) }
            }
            withStyle(SpanStyle(fontSize = baseSize * 0.55f, fontWeight = FontWeight.SemiBold, baselineShift = BaselineShift(0.20f), color = color.copy(alpha = 0.55f))) { append("¥") }
            withStyle(SpanStyle(fontSize = baseSize, fontWeight = FontWeight.Bold, letterSpacing = (-1.0).sp)) { append(intPart) }
            withStyle(SpanStyle(fontSize = baseSize * 0.62f, fontWeight = FontWeight.SemiBold, color = color.copy(alpha = 0.58f))) { append(decPart) }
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
    softWrap: Boolean = false,
    maskDots: Int = 4,
) {
    if (masked) {
        Text(
            "•".repeat(maskDots.coerceIn(1, 12)),
            modifier,
            color = LocalFolioColors.current.maskInk,
            maxLines = 1,
            style = style.copy(
                letterSpacing = if (maskDots >= 6) 2.sp else 1.sp,
                fontFeatureSettings = FolioTabularFeatures,
            ),
        )
        return
    }
    val (sign, intPart, decPart) = remember(money.minor, showSign) { formatMoneyParts(money, showSign) }
    val baseSize = if (style.fontSize != TextUnit.Unspecified) style.fontSize else 16.sp
    val adjustedSize = if (sign.length + 1 + intPart.length + decPart.length > 12 && baseSize >= 15.sp) baseSize * 0.84f else baseSize
    val annotated = remember(money.minor, showSign, color, adjustedSize) {
        buildAnnotatedString {
            if (sign.isNotEmpty()) append(sign)
            withStyle(SpanStyle(fontSize = adjustedSize * 0.76f, color = color.copy(alpha = 0.58f))) { append("¥") }
            append(intPart)
            withStyle(SpanStyle(fontSize = adjustedSize * 0.76f, color = color.copy(alpha = 0.58f))) { append(decPart) }
        }
    }
    Text(
        annotated,
        modifier,
        color = color,
        maxLines = 1,
        softWrap = softWrap,
        style = style.copy(fontSize = adjustedSize, letterSpacing = (-0.4).sp, fontFeatureSettings = FolioTabularFeatures),
    )
}

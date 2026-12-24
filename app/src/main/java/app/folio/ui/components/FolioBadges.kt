package app.folio.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.data.bank.BankLogos
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.LocalFolioColors

@Composable
fun CategoryBadge(
    iconKey: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    size: Dp = 38.dp,
    iconSize: Dp = 20.dp,
    tintOverride: Color? = null,
    monochromeWhenUnselected: Boolean = false,
    tintKey: String = iconKey,
) {
    val colors = LocalFolioColors.current
    val catColor = tintOverride ?: colors.categoryColor(tintKey)
    val scaleModifier = if (selected) {
        val scale by animateFloatAsState(
            1.06f,
            spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
            label = "cat_scale",
        )
        Modifier.scale(scale)
    } else {
        Modifier
    }
    val shape = RoundedCornerShape(FolioRadii.badge)
    val bgColor = when {
        selected -> catColor
        monochromeWhenUnselected -> colors.surfaceSubtle
        else -> catColor.copy(alpha = if (colors.isDark) 0.18f else 0.12f)
    }
    val fgColor = when {
        selected -> Color.White
        monochromeWhenUnselected -> colors.inkSecondary
        else -> catColor
    }
    Box(
        modifier = modifier
            .then(scaleModifier)
            .size(size)
            .clip(shape)
            .background(bgColor),
        contentAlignment = Alignment.Center,
    ) {
        val badgeIcon = when {
            selected -> FolioIcons.forKeyFill(iconKey)
            iconSize >= 18.dp -> FolioIcons.forKeyDuotone(iconKey)
            else -> FolioIcons.forKey(iconKey)
        }
        Icon(badgeIcon, null, Modifier.size(iconSize), fgColor)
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
                .border(Dp.Hairline, if (onDarkSurface) Color.White.copy(alpha = 0.3f) else colors.hairline, shape),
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

fun parseHexColor(hex: String, fallback: Color): Color {
    val clean = hex.trim().removePrefix("#")
    val parsed = clean.toLongOrNull(16) ?: return fallback
    return when (clean.length) {
        6 -> Color(0xFF000000L or parsed)
        8 -> Color(parsed)
        else -> fallback
    }
}

@Composable
fun ColoredTagChip(
    name: String,
    colorHex: String,
    selected: Boolean = false,
    compact: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    val tagColor = remember(colorHex, colors.accent) { parseHexColor(colorHex, colors.accent) }
    val bg = when {
        selected -> tagColor.copy(alpha = if (colors.isDark) 0.28f else 0.16f)
        compact -> tagColor.copy(alpha = if (colors.isDark) 0.18f else 0.11f)
        else -> colors.surfaceSubtle
    }
    val borderColor = if (selected) tagColor.copy(alpha = 0.7f) else Color.Transparent
    val shape = RoundedCornerShape(if (compact) FolioRadii.tag else FolioRadii.chip)
    Row(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .then(if (selected) Modifier.border(0.8.dp, borderColor, shape) else Modifier)
            .then(if (onClick != null) Modifier.pressScaleClickable(pressedScale = 0.95f, haptic = FolioHaptic.TICK, onClick = onClick) else Modifier)
            .padding(
                horizontal = if (compact) 6.dp else 10.dp,
                vertical = if (compact) 2.dp else 5.dp,
            ),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(if (compact) 5.dp else 7.dp).clip(CircleShape).background(tagColor))
        Text(
            text = name,
            style = if (compact) {
                MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
            } else {
                MaterialTheme.typography.labelMedium.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
            },
            color = if (selected || compact) tagColor else colors.inkPrimary,
            maxLines = 1,
        )
    }
}

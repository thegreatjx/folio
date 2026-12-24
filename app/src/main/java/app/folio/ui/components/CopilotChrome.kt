package app.folio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors

@Composable
fun CopilotImmersionHeader(
    listState: LazyListState,
    modifier: Modifier = Modifier,
    backdropHeight: Dp = 276.dp,
) {
    val colors = LocalFolioColors.current
    val gradientBrush = remember(
        colors.headerGradientStart,
        colors.headerGradientMid,
        colors.headerGradientEnd,
        colors.canvas,
    ) {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0.00f to colors.headerGradientStart,
                0.38f to colors.headerGradientMid,
                0.68f to colors.headerGradientEnd,
                0.92f to colors.canvas.copy(alpha = 0.94f),
                1.00f to colors.canvas,
            ),
        )
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(backdropHeight)
            .graphicsLayer {
                val collapseFraction = if (listState.firstVisibleItemIndex > 0) 1f
                else (listState.firstVisibleItemScrollOffset / 240f).coerceIn(0f, 1f)
                translationY = -collapseFraction * 72.dp.toPx()
                alpha = 1f - (collapseFraction * 0.65f)
            }
            .background(gradientBrush),
    )
}

@Composable
fun ImmersionIconButton(
    icon: ImageVector,
    onClick: () -> Unit,
    contentDescription: String? = null,
    active: Boolean = false,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .pressScaleClickable(pressedScale = 0.92f, haptic = FolioHaptic.TICK, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(if (active) Color.White.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.14f))
                .border(0.5.dp, Color.White.copy(alpha = 0.22f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription, Modifier.size(18.dp), Color.White)
        }
    }
}

@Composable
fun ImmersionPeriodHeaderRow(
    title: String,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    canStep: Boolean = true,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = FolioSpacing.xs)
            .heightIn(min = 44.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = if (canStep) Modifier.offset(x = (-6).dp) else Modifier,
        ) {
            if (canStep) ImmersionIconButton(FolioIcons.ChevronLeft, onPrev, "上一周期")
            Text(
                title,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 20.sp,
                    fontFeatureSettings = FolioTabularFeatures,
                ),
                color = Color.White,
                maxLines = 1,
            )
            if (canStep) ImmersionIconButton(FolioIcons.ChevronRight, onNext, "下一周期")
        }
        if (trailing != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                content = trailing,
            )
        }
    }
}

@Composable
fun SoftActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    secondary: Boolean = false,
    destructive: Boolean = false,
    enabled: Boolean = true,
    height: Dp = 44.dp,
    cornerRadius: Dp = FolioRadii.control,
) {
    val colors = LocalFolioColors.current
    val bg = when {
        !enabled -> colors.surfaceSubtle
        destructive -> colors.dangerSoft
        secondary -> colors.softSecondaryBg
        else -> colors.softButtonBg
    }
    val fg = when {
        !enabled -> colors.inkTertiary
        destructive -> colors.danger
        secondary -> colors.inkSecondary
        else -> colors.softButtonText
    }
    Row(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(cornerRadius))
            .background(bg)
            .pressScaleClickable(enabled = enabled, pressedScale = 0.965f, haptic = FolioHaptic.TICK, onClick = onClick)
            .padding(horizontal = FolioSpacing.md),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(16.dp), fg)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
fun TrendDeltaPill(
    text: String,
    positive: Boolean,
    neutral: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    val bg = when {
        neutral -> colors.surfaceSubtle
        positive -> colors.incomeSoft
        else -> colors.dangerSoft
    }
    val fg = when {
        neutral -> colors.inkSecondary
        positive -> colors.income
        else -> colors.danger
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.SemiBold,
            fontFeatureSettings = FolioTabularFeatures,
        ),
        color = fg,
        maxLines = 1,
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = FolioSpacing.sm, vertical = 2.dp),
    )
}

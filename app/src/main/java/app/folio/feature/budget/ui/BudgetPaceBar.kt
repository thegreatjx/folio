package app.folio.feature.budget.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.folio.core.ledger.BudgetPaceStatus
import app.folio.ui.theme.FolioColors
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.LocalFolioColors

fun paceColor(status: BudgetPaceStatus, colors: FolioColors): Color = when (status) {
    BudgetPaceStatus.ON_TRACK -> colors.income
    BudgetPaceStatus.FAST -> colors.warning
    BudgetPaceStatus.OVER -> colors.danger
}

fun paceSoftColor(status: BudgetPaceStatus, colors: FolioColors): Color = when (status) {
    BudgetPaceStatus.ON_TRACK -> colors.incomeSoft
    BudgetPaceStatus.FAST -> colors.warningSoft
    BudgetPaceStatus.OVER -> colors.dangerSoft
}

@Composable
fun BudgetPaceProgressBar(
    ratio: Float,
    timeProgress: Float,
    status: BudgetPaceStatus,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
    showTodayMarker: Boolean = true,
) {
    val colors = LocalFolioColors.current
    val fillColor = paceColor(status, colors)
    val animatedRatio by animateFloatAsState(
        targetValue = ratio.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow),
        label = "pace_ratio",
    )
    val clampedMarker = timeProgress.coerceIn(0f, 1f)
    val verticalBleed = 3.dp

    Box(modifier.fillMaxWidth().height(height + verticalBleed * 2)) {
        Canvas(Modifier.matchParentSize()) {
            val barH = height.toPx()
            val topY = (size.height - barH) / 2f
            val corner = CornerRadius(barH / 2f, barH / 2f)

            drawRoundRect(
                color = colors.surfaceSubtle,
                topLeft = Offset(0f, topY),
                size = Size(size.width, barH),
                cornerRadius = corner,
            )

            if (animatedRatio > 0f) {
                val fillW = (size.width * animatedRatio).coerceAtLeast(barH).coerceAtMost(size.width)
                drawRoundRect(
                    color = fillColor,
                    topLeft = Offset(0f, topY),
                    size = Size(fillW, barH),
                    cornerRadius = corner,
                )
            }

            if (showTodayMarker && clampedMarker in 0.01f..0.99f) {
                val markerX = (size.width * clampedMarker).coerceIn(2.dp.toPx(), size.width - 2.dp.toPx())
                drawLine(
                    color = colors.surface,
                    start = Offset(markerX, 0f),
                    end = Offset(markerX, size.height),
                    strokeWidth = 3.5.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = colors.inkPrimary.copy(alpha = 0.82f),
                    start = Offset(markerX, 0.5.dp.toPx()),
                    end = Offset(markerX, size.height - 0.5.dp.toPx()),
                    strokeWidth = 1.6.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

@Composable
fun BudgetPaceBadge(
    status: BudgetPaceStatus,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    Text(
        text = status.label,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
        color = paceColor(status, colors),
        modifier = modifier
            .clip(CircleShape)
            .background(paceSoftColor(status, colors))
            .padding(horizontal = FolioSpacing.sm, vertical = 2.dp),
    )
}

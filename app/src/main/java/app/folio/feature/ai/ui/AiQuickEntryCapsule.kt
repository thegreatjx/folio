package app.folio.feature.ai.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.folio.ui.components.FolioCard
import app.folio.ui.components.FolioHaptic
import app.folio.ui.components.pressScaleClickable
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.LocalFolioColors

@Composable
fun AiQuickEntryCapsule(
    visible: Boolean,
    loading: Boolean,
    label: String = "智能整理",
    subtle: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) +
            expandVertically(spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)),
        exit = fadeOut(spring(stiffness = Spring.StiffnessMedium)) +
            shrinkVertically(spring(stiffness = Spring.StiffnessMedium)),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = if (subtle) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (subtle) colors.surfaceSubtle else colors.accentSoft)
                    .then(
                        if (subtle) Modifier
                        else Modifier.border(0.5.dp, colors.accent.copy(alpha = 0.32f), CircleShape),
                    )
                    .pressScaleClickable(
                        enabled = !loading,
                        pressedScale = 0.96f,
                        haptic = FolioHaptic.TICK,
                        onClick = onClick,
                    )
                    .padding(horizontal = FolioSpacing.md, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (loading) {
                    CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.6.dp, color = colors.accent)
                    Text("整理中...", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
                } else {
                    Icon(FolioIcons.Sparkle, null, Modifier.size(13.dp), if (subtle) colors.inkSecondary else colors.accent)
                    Text(
                        label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (subtle) FontWeight.Medium else FontWeight.SemiBold,
                        ),
                        color = if (subtle) colors.inkSecondary else colors.onAccentSoft,
                    )
                }
            }
        }
    }
}

@Composable
fun AiTakeoverHintCard(
    loading: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    FolioCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.xl, vertical = FolioSpacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
        ) {
            if (loading) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = colors.accent)
            } else {
                Icon(FolioIcons.Sparkle, null, Modifier.size(18.dp), colors.accent)
            }
            Text(
                if (loading) "正在整理账单草稿..." else "含复杂计算，点下方「智能记账」核对",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.inkPrimary,
            )
        }
    }
}

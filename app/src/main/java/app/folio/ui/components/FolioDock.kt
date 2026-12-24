package app.folio.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.LocalFolioColors

data class NavTabSpec(val label: String, val icon: ImageVector, val selectedIcon: ImageVector = icon)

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
                0.26f to colors.canvas.copy(alpha = 0.42f),
                0.56f to colors.canvas.copy(alpha = 0.90f),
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
                            elevation = 12.dp,
                            shape = dockShape,
                            ambientColor = Color(0xFF0C2240).copy(alpha = 0.06f),
                            spotColor = Color(0xFF0C2240).copy(alpha = 0.08f),
                        )
                    } else Modifier,
                )
                .clip(dockShape)
                .background(colors.surfaceElevated)
                .border(Dp.Hairline, if (colors.isDark) colors.rimLight else colors.hairline, dockShape)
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
    val pillBg by animateColorAsState(
        if (selected) colors.softButtonBg else Color.Transparent,
        label = "tab_pill",
    )
    val tint by animateColorAsState(
        if (selected) colors.softButtonText else colors.inkSecondary,
        label = "tab_tint",
    )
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
        Icon(if (selected) tab.selectedIcon else tab.icon, tab.label, Modifier.size(20.dp), tint)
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

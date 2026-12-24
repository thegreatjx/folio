package app.folio

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.folio.ui.FolioViewModel
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.LocalFolioColors

@Composable
internal fun FolioToastHost(vm: FolioViewModel, modifier: Modifier = Modifier) {
    val colors = LocalFolioColors.current
    val snackbarHostState = remember { SnackbarHostState() }
    val toastEvent by vm.toastEvent.collectAsStateWithLifecycle()

    LaunchedEffect(toastEvent) {
        val event = toastEvent ?: return@LaunchedEffect
        val hasUndo = event.undoTxIds.isNotEmpty()
        val action = if (hasUndo) "撤销" else null
        val duration = if (hasUndo) SnackbarDuration.Long else SnackbarDuration.Short
        val res = snackbarHostState.showSnackbar(event.message, action, duration = duration)
        if (res == SnackbarResult.ActionPerformed) vm.undoEvent(event)
        vm.clearToast()
    }

    SnackbarHost(hostState = snackbarHostState, modifier = modifier) { data ->
        Snackbar(
            snackbarData = data,
            containerColor = colors.inkPrimary,
            contentColor = colors.canvas,
            actionColor = colors.accent,
            shape = RoundedCornerShape(FolioRadii.control),
        )
    }
}

@Composable
internal fun <T> rememberActiveValue(active: Boolean, latest: T): T {
    var cached by remember { mutableStateOf(latest) }
    if (active) cached = latest
    return cached
}

@Composable
internal fun KeepAliveTabLayer(
    isCurrent: Boolean,
    isUnderlay: Boolean,
    content: @Composable () -> Unit,
) {
    val isRendered = isCurrent || isUnderlay
    val fadeAlpha by animateFloatAsState(
        targetValue = if (isCurrent) 1f else 0f,
        animationSpec = if (isCurrent) tween(110, easing = FastOutSlowInEasing) else tween(0),
        label = "tab_fade",
    )
    val layerAlpha = if (isUnderlay) 1f else fadeAlpha
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(if (isCurrent) 2f else if (isUnderlay) 1f else 0f)
            .graphicsLayer {
                alpha = layerAlpha
                translationX = if (isRendered) 0f else 1_000_000f
            },
    ) { content() }
}

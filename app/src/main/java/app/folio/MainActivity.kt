package app.folio

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.folio.ui.FolioViewModel
import app.folio.ui.accounts.AccountsScreen
import app.folio.ui.analytics.AnalyticsScreen
import app.folio.ui.components.FloatingNavDock
import app.folio.ui.components.NavTabSpec
import app.folio.ui.editor.TransactionEditorSheet
import app.folio.ui.home.HomeScreen
import app.folio.ui.icons.FolioIcons
import app.folio.ui.settings.ProfileScreen
import app.folio.ui.theme.FolioTheme
import app.folio.ui.theme.LocalFolioColors
import kotlinx.coroutines.delay
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
        )

        val app = application as FolioApp
        val vmFactory = FolioViewModel.Factory(app.repository, app.preferences)

        setContent {
            val vm: FolioViewModel = viewModel(factory = vmFactory)
            val state by vm.uiState.collectAsStateWithLifecycle()

            FolioTheme(
                themeMode = state.prefs.themeMode,
                privacyMode = state.prefs.hideAmounts,
            ) {
                FolioRootScaffold(vm = vm, state = state)
            }
        }
    }
}

private data class EditorLaunchArgs(
    val tabOverride: Int? = null,
    val specialAction: String? = null,
    val accountOverride: String? = null,
    val dateOverride: LocalDate? = null,
)

@Composable
private fun FolioRootScaffold(
    vm: FolioViewModel,
    state: app.folio.ui.FolioUiState,
) {
    val colors = LocalFolioColors.current
    var currentTab by remember { mutableIntStateOf(0) }
    var mountedTabs by remember { mutableStateOf(setOf(0)) }
    var editorArgs by remember { mutableStateOf<EditorLaunchArgs?>(null) }
    val showEditor = editorArgs != null
    val snackbarHostState = remember { SnackbarHostState() }

    // Pre-warm remaining tabs gently after Home renders its first frame so every tab tap is 0ms instant
    LaunchedEffect(Unit) {
        delay(260L)
        mountedTabs = mountedTabs + 2
        delay(180L)
        mountedTabs = mountedTabs + 1
        delay(180L)
        mountedTabs = mountedTabs + 3
    }

    LaunchedEffect(state.toastEvent) {
        val event = state.toastEvent ?: return@LaunchedEffect
        val action = if (event.undoTxIds.isNotEmpty()) "撤销" else null
        val res = snackbarHostState.showSnackbar(
            message = event.message,
            actionLabel = action,
            duration = SnackbarDuration.Short,
        )
        if (res == SnackbarResult.ActionPerformed) {
            vm.undoEvent(event)
        }
        vm.clearToast()
    }

    val navTabs = remember {
        listOf(
            NavTabSpec("明细", FolioIcons.Ledger),
            NavTabSpec("统计", FolioIcons.Analytics),
            NavTabSpec("资产", FolioIcons.Assets),
            NavTabSpec("我的", FolioIcons.Profile),
        )
    }

    val openQuickAdd = remember { { editorArgs = EditorLaunchArgs() } }
    val onSelectTab = remember {
        { idx: Int ->
            mountedTabs = mountedTabs + idx
            currentTab = idx
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            // Keep-alive tabs: never destroy Composition / scroll / chart state on tab switch
            if (0 in mountedTabs) {
                KeepAliveTabLayer(visible = currentTab == 0) {
                    HomeScreen(
                        state = state,
                        onPrevMonth = vm::prevMonth,
                        onNextMonth = vm::nextMonth,
                        onSearchChange = vm::setSearchQuery,
                        onOpenCalendar = {
                            vm.setAnalyticsCalendarTab(true)
                            onSelectTab(1)
                        },
                        onOpenQuickAdd = openQuickAdd,
                        onDeleteTx = vm::deleteTransaction,
                        onRefundTx = vm::createRefund,
                        onSettleReimburse = vm::settleReimbursement,
                        onClearHighlight = vm::clearHighlight,
                    )
                }
            }
            if (1 in mountedTabs) {
                KeepAliveTabLayer(visible = currentTab == 1) {
                    AnalyticsScreen(
                        state = state,
                        onPrevMonth = vm::prevMonth,
                        onNextMonth = vm::nextMonth,
                        onSelectMonth = vm::setMonth,
                        onToggleCalendarMode = vm::setAnalyticsCalendarTab,
                        onSelectPeriodKind = vm::setAnalyticsPeriodKind,
                        onStepPeriod = vm::stepAnalyticsPeriod,
                        onSelectCustomRange = vm::setAnalyticsCustomRange,
                        onSelectNetWorthMonths = vm::setNetWorthMonthsBack,
                        onQuickAddForDate = { date ->
                            editorArgs = EditorLaunchArgs(dateOverride = date)
                        },
                        onDeleteTx = vm::deleteTransaction,
                        onRefundTx = vm::createRefund,
                        onSettleReimburse = vm::settleReimbursement,
                    )
                }
            }
            if (2 in mountedTabs) {
                KeepAliveTabLayer(visible = currentTab == 2) {
                    AccountsScreen(
                        state = state,
                        onToggleListView = vm::setAssetsListView,
                        onReconcile = vm::reconcileAccount,
                        onCreateAccount = vm::createAccount,
                        onQuickTransfer = { acc ->
                            editorArgs = EditorLaunchArgs(tabOverride = 2, accountOverride = acc.id)
                        },
                        onQuickRepay = { acc ->
                            editorArgs = EditorLaunchArgs(
                                tabOverride = 3,
                                specialAction = "REPAYMENT",
                                accountOverride = acc.id,
                            )
                        },
                    )
                }
            }
            if (3 in mountedTabs) {
                KeepAliveTabLayer(visible = currentTab == 3) {
                    ProfileScreen(
                        state = state,
                        onThemeChange = vm::setThemeMode,
                        onToggleHide = vm::toggleHideAmounts,
                        onSaveBudget = vm::saveMonthlyBudget,
                        onBudgetWarnPercentChange = vm::setBudgetWarnPercent,
                        onExportBytes = vm::exportEncryptedBackup,
                        onImportBytes = vm::importEncryptedBackup,
                    )
                }
            }

            FloatingNavDock(
                tabs = navTabs,
                selectedIndex = currentTab,
                fabExpanded = showEditor,
                onSelectTab = onSelectTab,
                onFabClick = openQuickAdd,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(10f)
                    .navigationBarsPadding(),
            )

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(11f)
                    .navigationBarsPadding()
                    .padding(bottom = 92.dp, start = 20.dp, end = 20.dp),
            ) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = colors.inkPrimary,
                    contentColor = colors.canvas,
                    actionColor = colors.accent,
                    shape = RoundedCornerShape(16.dp),
                )
            }
        }

        // Snappy GPU-only fullscreen slide for composer
        AnimatedVisibility(
            visible = showEditor,
            enter = slideInVertically(
                initialOffsetY = { it / 4 },
                animationSpec = tween(160, easing = FastOutSlowInEasing),
            ) + fadeIn(animationSpec = tween(140)),
            exit = slideOutVertically(
                targetOffsetY = { it / 4 },
                animationSpec = tween(140, easing = FastOutSlowInEasing),
            ) + fadeOut(animationSpec = tween(120)),
        ) {
            val args = editorArgs ?: EditorLaunchArgs()
            TransactionEditorSheet(
                accounts = state.accounts,
                defaultAccountId = state.prefs.lastAccountId,
                defaultChannel = state.prefs.lastChannel,
                initialMode = state.prefs.lastComposerMode,
                seenQuickSamples = state.prefs.seenQuickSamples,
                initialTabOverride = args.tabOverride,
                initialSpecialAction = args.specialAction,
                initialAccountOverride = args.accountOverride,
                initialDateOverride = args.dateOverride,
                onModeChanged = vm::setComposerMode,
                onQuickSampleUsed = vm::markQuickSamplesSeen,
                onDismiss = { editorArgs = null },
                onCommit = { drafts, accId, ch, summary, closeAfter ->
                    vm.commitTransactions(drafts, accId, ch, summary)
                    if (closeAfter) {
                        editorArgs = null
                    }
                },
            )
        }
    }
}

@Composable
private fun KeepAliveTabLayer(
    visible: Boolean,
    content: @Composable () -> Unit,
) {
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 100),
        label = "tab_alpha",
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(if (visible) 1f else 0f)
            .layout { measurable, constraints ->
                if (!visible && alpha <= 0.01f) {
                    layout(0, 0) {}
                } else {
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) {
                        placeable.place(0, 0)
                    }
                }
            }
            .graphicsLayer { this.alpha = alpha },
    ) {
        content()
    }
}

package app.folio

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.folio.core.ledger.ai.AiParseResult
import app.folio.ui.FolioUiState
import app.folio.ui.FolioViewModel
import app.folio.ui.accounts.AccountsScreen
import app.folio.ui.analytics.AnalyticsScreen
import app.folio.ui.components.FloatingNavDock
import app.folio.ui.components.NavTabSpec
import app.folio.ui.home.HomeScreen
import app.folio.ui.icons.FolioIcons
import app.folio.ui.settings.ProfileScreen
import app.folio.ui.settings.ProfileSubPage
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTheme
import app.folio.ui.theme.LocalFolioColors
import app.folio.ui.theme.resolveIsDarkTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
        )
        val app = application as FolioApp
        val vmFactory = FolioViewModel.Factory(
            app.repository, app.quickEntryRepository, app.budgetRecurringRepository,
            app.billTransferRepository, app.cloudSyncRepository, app.aiQuickEntryRepository, app.preferences,
        )
        setContent {
            val vm: FolioViewModel = viewModel(factory = vmFactory)
            val state by vm.uiState.collectAsStateWithLifecycle()
            val isDark = resolveIsDarkTheme(state.prefs.themeMode)
            var useLightStatusIcons by remember { mutableStateOf(true) }

            DisposableEffect(isDark, useLightStatusIcons) {
                enableEdgeToEdge(
                    statusBarStyle = if (isDark || useLightStatusIcons) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                    navigationBarStyle = if (isDark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                )
                onDispose {}
            }
            FolioTheme(themeMode = state.prefs.themeMode, privacyMode = state.prefs.hideAmounts) {
                FolioRootScaffold(
                    vm = vm,
                    state = state,
                    onStatusIconLightnessChanged = { useLightStatusIcons = it },
                )
            }
        }
    }
}

@Composable
private fun FolioRootScaffold(
    vm: FolioViewModel,
    state: FolioUiState,
    onStatusIconLightnessChanged: (Boolean) -> Unit,
) {
    val colors = LocalFolioColors.current
    var currentTab by remember { mutableIntStateOf(0) }
    var previousTab by remember { mutableIntStateOf(0) }
    var mountedTabs by remember { mutableStateOf(setOf(0)) }
    var showLedgerManager by remember { mutableStateOf(false) }
    var showArchivedAccounts by remember { mutableStateOf(false) }
    var activeProfileSubPage by remember { mutableStateOf<ProfileSubPage?>(null) }
    var editorArgs by remember { mutableStateOf<EditorLaunchArgs?>(null) }
    var budgetHubInitialTab by remember { mutableStateOf<Int?>(null) }
    var showCloudSync by remember { mutableStateOf(false) }
    var showAddAccount by remember { mutableStateOf(false) }
    var aiDraftResult by remember { mutableStateOf<AiParseResult?>(null) }
    val cloudSyncState by vm.cloudSyncState.collectAsStateWithLifecycle()
    val aiState by vm.aiState.collectAsStateWithLifecycle()
    val importSession = rememberBillImportSessionController(vm)

    val onSelectTab = remember {
        { idx: Int ->
            if (idx != currentTab) {
                previousTab = currentTab
                mountedTabs = mountedTabs + idx
                currentTab = idx
            }
        }
    }

    BackHandler(enabled = currentTab != 0) { onSelectTab(0) }

    val hasLightCanvasOverlay = editorArgs != null || showCloudSync || showAddAccount ||
        importSession.overlay != null || budgetHubInitialTab != null || aiDraftResult != null ||
        showLedgerManager || activeProfileSubPage != null
    var headerCollapsedByTab by remember { mutableStateOf(mapOf(0 to false, 1 to false, 2 to false, 3 to false)) }
    val activeHeaderCollapsed = headerCollapsedByTab[currentTab] == true
    val onImmersionTab = currentTab in 0..3 && !hasLightCanvasOverlay
    val lightStatusIcons = onImmersionTab && !activeHeaderCollapsed
    LaunchedEffect(lightStatusIcons) { onStatusIconLightnessChanged(lightStatusIcons) }
    LaunchedEffect(Unit) {
        delay(240L)
        mountedTabs = setOf(0, 1, 2, 3)
    }

    LaunchedEffect(currentTab) {
        vm.setAnalyticsActive(currentTab == 1)
        if (currentTab != previousTab) {
            delay(130L)
            previousTab = currentTab
        }
    }

    var previousLedgerId by remember { mutableStateOf(state.activeLedgerId) }
    LaunchedEffect(state.activeLedgerId) {
        if (previousLedgerId != state.activeLedgerId) {
            previousLedgerId = state.activeLedgerId
            vm.resetLedgerFilter()
            importSession.dismiss()
        }
    }

    val navTabs = remember {
        listOf(
            NavTabSpec("明细", FolioIcons.Ledger, FolioIcons.LedgerFill),
            NavTabSpec("统计", FolioIcons.Analytics, FolioIcons.AnalyticsFill),
            NavTabSpec("资产", FolioIcons.Assets, FolioIcons.AssetsFill),
            NavTabSpec("我的", FolioIcons.Profile, FolioIcons.ProfileFill),
        )
    }
    val openQuickAdd = remember { { editorArgs = EditorLaunchArgs() } }

    Box(Modifier.fillMaxSize().background(colors.canvas)) {
        Box(Modifier.fillMaxSize()) {
            if (0 in mountedTabs) KeepAliveTabLayer(
                isCurrent = currentTab == 0,
                isUnderlay = previousTab == 0 && currentTab != 0,
            ) {
                val tabState = rememberActiveValue(currentTab == 0, state)
                HomeScreen(
                    state = tabState,
                    isActiveTab = currentTab == 0,
                    lastInsertedTxIdFlow = vm.lastInsertedTxId,
                    onPrevMonth = vm::prevMonth,
                    onNextMonth = vm::nextMonth,
                    onSearchChange = vm::setSearchQuery,
                    onFilterChange = vm::setLedgerFilter,
                    onResetFilter = vm::resetLedgerFilter,
                    onOpenCalendar = { vm.setAnalyticsCalendarTab(true); onSelectTab(1) },
                    onOpenLedgerManager = { showLedgerManager = true },
                    onOpenBudgetHub = { tab -> budgetHubInitialTab = tab },
                    onConfirmRecurring = vm::confirmRecurring,
                    onOpenQuickAdd = openQuickAdd,
                    onToggleHide = vm::toggleHideAmounts,
                    onDeleteTx = vm::deleteTransaction,
                    onUpdateTx = { d, t, done -> vm.updateTransaction(d, t, done) },
                    onRefundTx = vm::createRefund,
                    onSettleReimburse = vm::settleReimbursement,
                    onSettleReimbursePartial = vm::settleReimbursementPartial,
                    onClearHighlight = vm::clearHighlight,
                    onCreateTag = vm::createTag,
                    onHeaderCollapsedChange = { collapsed -> headerCollapsedByTab = headerCollapsedByTab + (0 to collapsed) },
                )
            }
            if (1 in mountedTabs) KeepAliveTabLayer(
                isCurrent = currentTab == 1,
                isUnderlay = previousTab == 1 && currentTab != 1,
            ) {
                val tabState = rememberActiveValue(currentTab == 1, state)
                val analyticsState by vm.analyticsState.collectAsStateWithLifecycle()
                val activeAnalytics = rememberActiveValue(currentTab == 1, analyticsState)
                AnalyticsScreen(
                    state = tabState,
                    analyticsState = activeAnalytics,
                    onPrevMonth = vm::prevMonth,
                    onNextMonth = vm::nextMonth,
                    onSelectMonth = vm::setMonth,
                    onToggleCalendarMode = vm::setAnalyticsCalendarTab,
                    onSelectPeriodKind = vm::setAnalyticsPeriodKind,
                    onStepPeriod = vm::stepAnalyticsPeriod,
                    onSelectCustomRange = vm::setAnalyticsCustomRange,
                    onSelectNetWorthMonths = vm::setNetWorthMonthsBack,
                    onQuickAddForDate = { editorArgs = EditorLaunchArgs(dateOverride = it) },
                    onDeleteTx = vm::deleteTransaction,
                    onUpdateTx = { d, t, done -> vm.updateTransaction(d, t, done) },
                    onRefundTx = vm::createRefund,
                    onSettleReimburse = vm::settleReimbursement,
                    onSettleReimbursePartial = vm::settleReimbursementPartial,
                    onBuildSummary = vm::buildMarkdownReviewSummary,
                    onShowNotice = vm::showNotice,
                    onCreateTag = vm::createTag,
                    onHeaderCollapsedChange = { collapsed -> headerCollapsedByTab = headerCollapsedByTab + (1 to collapsed) },
                )
            }
            if (2 in mountedTabs) KeepAliveTabLayer(
                isCurrent = currentTab == 2,
                isUnderlay = previousTab == 2 && currentTab != 2,
            ) {
                val tabState = rememberActiveValue(currentTab == 2, state)
                AccountsScreen(
                    state = tabState,
                    isActiveTab = currentTab == 2,
                    onToggleHide = vm::toggleHideAmounts,
                    onReconcile = vm::reconcileAccount,
                    onOpenAddAccount = { showAddAccount = true },
                    onQuickIncome = { editorArgs = EditorLaunchArgs(tabOverride = 1, accountOverride = it.id) },
                    onQuickTransfer = { editorArgs = EditorLaunchArgs(tabOverride = 2, accountOverride = it.id) },
                    onQuickRepay = { editorArgs = EditorLaunchArgs(tabOverride = 3, specialAction = "REPAYMENT", accountOverride = it.id) },
                    onArchiveAccount = { vm.archiveAccount(it.id, it.displayName) },
                    onUnarchiveAccount = { vm.unarchiveAccount(it.id, it.displayName) },
                    onRenameAccount = vm::renameAccount,
                    onDeleteTx = vm::deleteTransaction,
                    onUpdateTx = { d, t, done -> vm.updateTransaction(d, t, done) },
                    onRefundTx = vm::createRefund,
                    onSettleReimburse = vm::settleReimbursement,
                    onSettleReimbursePartial = vm::settleReimbursementPartial,
                    onCreateTag = vm::createTag,
                    onHeaderCollapsedChange = { collapsed -> headerCollapsedByTab = headerCollapsedByTab + (2 to collapsed) },
                )
            }
            if (3 in mountedTabs) KeepAliveTabLayer(
                isCurrent = currentTab == 3,
                isUnderlay = previousTab == 3 && currentTab != 3,
            ) {
                val tabState = rememberActiveValue(currentTab == 3, state)
                ProfileScreen(
                    state = tabState,
                    cloudSyncState = cloudSyncState,
                    aiState = aiState,
                    onOpenLedgerManager = { showLedgerManager = true },
                    onOpenBudgetHub = { tab -> budgetHubInitialTab = tab },
                    onOpenCloudSync = { showCloudSync = true },
                    onOpenArchivedAccounts = { showArchivedAccounts = true },
                    onOpenSubPage = { page -> activeProfileSubPage = page },
                    onHeaderCollapsedChange = { collapsed -> headerCollapsedByTab = headerCollapsedByTab + (3 to collapsed) },
                )
            }

            FloatingNavDock(
                tabs = navTabs,
                selectedIndex = currentTab,
                fabExpanded = editorArgs != null,
                onSelectTab = onSelectTab,
                onFabClick = openQuickAdd,
                modifier = Modifier.align(Alignment.BottomCenter).zIndex(10f),
            )
        }

        FolioOverlayHost(
            vm = vm,
            state = state,
            cloudSyncState = cloudSyncState,
            aiState = aiState,
            showCloudSync = showCloudSync,
            onDismissCloudSync = { showCloudSync = false },
            showAddAccount = showAddAccount,
            onDismissAddAccount = { showAddAccount = false },
            importSession = importSession,
            budgetHubInitialTab = budgetHubInitialTab,
            onDismissBudgetHub = { budgetHubInitialTab = null },
            editorArgs = editorArgs,
            onDismissEditor = { editorArgs = null },
            aiDraftResult = aiDraftResult,
            onSetAiDraftResult = { aiDraftResult = it },
            onDismissAllAfterAiCommit = { aiDraftResult = null; editorArgs = null },
        )
        FolioSecondaryOverlayHost(
            vm = vm,
            state = state,
            aiState = aiState,
            activeProfileSubPage = activeProfileSubPage,
            onDismissProfileSubPage = { activeProfileSubPage = null },
            onStartBillImport = { name, bytes ->
                activeProfileSubPage = null
                importSession.startParse(name, bytes, null)
            },
            showArchivedAccounts = showArchivedAccounts,
            onDismissArchivedAccounts = { showArchivedAccounts = false },
            showLedgerManager = showLedgerManager,
            onDismissLedgerManager = { showLedgerManager = false },
        )
        FolioToastHost(
            vm = vm,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .zIndex(30f)
                .navigationBarsPadding()
                .padding(bottom = 96.dp, start = FolioSpacing.screenHorizontal, end = FolioSpacing.screenHorizontal),
        )
    }
}

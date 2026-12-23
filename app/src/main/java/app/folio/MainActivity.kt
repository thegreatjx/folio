package app.folio

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.folio.core.ledger.ai.AiParseResult
import app.folio.feature.ai.ui.AiDraftConfirmOverlay
import app.folio.feature.budget.ui.BudgetHubOverlay
import app.folio.feature.sync.ui.CloudSyncOverlay
import app.folio.feature.transfer.ui.BillImportOverlay
import app.folio.feature.transfer.ui.BillImportOverlayState
import app.folio.ui.FolioUiState
import app.folio.ui.FolioViewModel
import app.folio.ui.accounts.AccountsScreen
import app.folio.ui.analytics.AnalyticsScreen
import app.folio.ui.components.FloatingNavDock
import app.folio.ui.components.NavTabSpec
import app.folio.ui.editor.TransactionEditorSheet
import app.folio.ui.home.HomeScreen
import app.folio.ui.icons.FolioIcons
import app.folio.ui.settings.ProfileScreen
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTheme
import app.folio.ui.theme.LocalFolioColors
import app.folio.ui.theme.resolveIsDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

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
            DisposableEffect(isDark) {
                enableEdgeToEdge(
                    statusBarStyle = if (isDark) {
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
private fun FolioRootScaffold(vm: FolioViewModel, state: FolioUiState) {
    val colors = LocalFolioColors.current
    var currentTab by remember { mutableIntStateOf(0) }
    var mountedTabs by remember { mutableStateOf(setOf(0)) }
    var editorArgs by remember { mutableStateOf<EditorLaunchArgs?>(null) }
    var budgetHubInitialTab by remember { mutableStateOf<Int?>(null) }
    var showCloudSync by remember { mutableStateOf(false) }
    var importOverlay by remember { mutableStateOf<BillImportOverlayState?>(null) }
    var aiDraftResult by remember { mutableStateOf<AiParseResult?>(null) }
    val cloudSyncState by vm.cloudSyncState.collectAsStateWithLifecycle()
    val aiState by vm.aiState.collectAsStateWithLifecycle()
    var pendingImportFile by remember { mutableStateOf<Pair<String, ByteArray>?>(null) }
    val showEditor = editorArgs != null
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val runBillParse: (String, ByteArray, String?) -> Unit = { name, bytes, pwd ->
        pendingImportFile = name to bytes
        importOverlay = BillImportOverlayState.Loading("正在解析「$name」…")
        scope.launch {
            val res = withContext(Dispatchers.IO) { vm.inspectImportFile(name, bytes, pwd) }
            importOverlay = BillImportOverlayState.Result(res)
        }
    }

    LaunchedEffect(Unit) {
        delay(260L); mountedTabs = mountedTabs + 2
        delay(180L); mountedTabs = mountedTabs + 1
        delay(180L); mountedTabs = mountedTabs + 3
    }

    LaunchedEffect(state.toastEvent) {
        val event = state.toastEvent ?: return@LaunchedEffect
        val action = if (event.undoTxIds.isNotEmpty()) "撤销" else null
        val res = snackbarHostState.showSnackbar(event.message, action, duration = SnackbarDuration.Short)
        if (res == SnackbarResult.ActionPerformed) vm.undoEvent(event)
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
    val onSelectTab = remember { { idx: Int -> mountedTabs = mountedTabs + idx; currentTab = idx } }

    Box(Modifier.fillMaxSize().background(colors.canvas)) {
        Box(Modifier.fillMaxSize().statusBarsPadding()) {
            if (0 in mountedTabs) KeepAliveTabLayer(currentTab == 0) {
                HomeScreen(
                    state = state,
                    onPrevMonth = vm::prevMonth,
                    onNextMonth = vm::nextMonth,
                    onSearchChange = vm::setSearchQuery,
                    onFilterChange = vm::setLedgerFilter,
                    onResetFilter = vm::resetLedgerFilter,
                    onOpenCalendar = { vm.setAnalyticsCalendarTab(true); onSelectTab(1) },
                    onOpenBudgetHub = { tab -> budgetHubInitialTab = tab },
                    onConfirmRecurring = vm::confirmRecurring,
                    onOpenQuickAdd = openQuickAdd,
                    onDeleteTx = vm::deleteTransaction,
                    onRefundTx = vm::createRefund,
                    onSettleReimburse = vm::settleReimbursement,
                    onSettleReimbursePartial = vm::settleReimbursementPartial,
                    onClearHighlight = vm::clearHighlight,
                )
            }
            if (1 in mountedTabs) KeepAliveTabLayer(currentTab == 1) {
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
                    onQuickAddForDate = { editorArgs = EditorLaunchArgs(dateOverride = it) },
                    onDeleteTx = vm::deleteTransaction,
                    onRefundTx = vm::createRefund,
                    onSettleReimburse = vm::settleReimbursement,
                    onBuildSummary = vm::buildMarkdownReviewSummary,
                    onShowNotice = vm::showNotice,
                )
            }
            if (2 in mountedTabs) KeepAliveTabLayer(currentTab == 2) {
                AccountsScreen(
                    state = state,
                    onToggleListView = vm::setAssetsListView,
                    onReconcile = vm::reconcileAccount,
                    onCreateAccount = vm::createAccount,
                    onQuickTransfer = { editorArgs = EditorLaunchArgs(tabOverride = 2, accountOverride = it.id) },
                    onQuickRepay = { editorArgs = EditorLaunchArgs(tabOverride = 3, specialAction = "REPAYMENT", accountOverride = it.id) },
                )
            }
            if (3 in mountedTabs) KeepAliveTabLayer(currentTab == 3) {
                ProfileScreen(
                    state = state,
                    cloudSyncState = cloudSyncState,
                    aiState = aiState,
                    onThemeChange = vm::setThemeMode,
                    onToggleHide = vm::toggleHideAmounts,
                    onOpenBudgetHub = { tab -> budgetHubInitialTab = tab },
                    onOpenCloudSync = { showCloudSync = true },
                    onQuickCloudBackup = { vm.triggerCloudBackup() },
                    onSaveAiConfig = vm::saveAiConfig,
                    onTestAiConnection = vm::testAiConnection,
                    onExportPlainCsv = vm::exportPlainCsv,
                    onExportPlainJson = vm::exportPlainJson,
                    onStartBillImport = { name, bytes -> runBillParse(name, bytes, null) },
                    onExportEncrypted = vm::exportEncryptedBackup,
                    onImportEncrypted = vm::importEncryptedBackup,
                )
            }

            FloatingNavDock(
                tabs = navTabs,
                selectedIndex = currentTab,
                fabExpanded = showEditor,
                onSelectTab = onSelectTab,
                onFabClick = openQuickAdd,
                modifier = Modifier.align(Alignment.BottomCenter).zIndex(10f),
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(11f)
                    .navigationBarsPadding()
                    .padding(bottom = 96.dp, start = FolioSpacing.screenHorizontal, end = FolioSpacing.screenHorizontal),
            ) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = colors.inkPrimary,
                    contentColor = colors.canvas,
                    actionColor = colors.accent,
                    shape = RoundedCornerShape(FolioRadii.control),
                )
            }
        }

        AnimatedVisibility(
            visible = showCloudSync,
            enter = slideInVertically(spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)) { it / 5 } + fadeIn(tween(140)),
            exit = slideOutVertically(spring(stiffness = Spring.StiffnessMedium)) { it / 5 } + fadeOut(tween(110)),
        ) {
            CloudSyncOverlay(
                syncState = cloudSyncState,
                onDismiss = { showCloudSync = false },
                onSaveConfig = vm::saveCloudSyncConfig,
                onTestConnection = vm::testCloudConnection,
                onBackupNow = vm::runCloudBackup,
                onRestoreLatest = vm::restoreFromCloud,
            )
        }

        AnimatedVisibility(
            visible = importOverlay != null,
            enter = slideInVertically(spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)) { it / 5 } + fadeIn(tween(140)),
            exit = slideOutVertically(spring(stiffness = Spring.StiffnessMedium)) { it / 5 } + fadeOut(tween(110)),
        ) {
            importOverlay?.let { ov ->
                BillImportOverlay(
                    overlayState = ov,
                    accounts = state.accounts,
                    onDismiss = { importOverlay = null; pendingImportFile = null },
                    onRetryPick = { importOverlay = null; pendingImportFile = null },
                    onSubmitZipPassword = { pwd ->
                        pendingImportFile?.let { (name, bytes) -> runBillParse(name, bytes, pwd) }
                    },
                    onConfirmMapping = { needs, mapping ->
                        importOverlay = BillImportOverlayState.Loading("正在生成导入预览…")
                        scope.launch {
                            val res = withContext(Dispatchers.IO) { vm.applyColumnMapping(needs.fileName, needs.table, mapping) }
                            importOverlay = BillImportOverlayState.Result(res)
                        }
                    },
                    onConfirmImport = { ready, skipDup ->
                        importOverlay = BillImportOverlayState.Loading("正在写入复式账本…")
                        scope.launch {
                            withContext(Dispatchers.IO) { vm.commitImportedRows(ready.rows, skipDup) }
                            importOverlay = null
                            pendingImportFile = null
                        }
                    },
                )
            }
        }

        AnimatedVisibility(
            visible = budgetHubInitialTab != null,
            enter = slideInVertically(spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)) { it / 5 } + fadeIn(tween(140)),
            exit = slideOutVertically(spring(stiffness = Spring.StiffnessMedium)) { it / 5 } + fadeOut(tween(110)),
        ) {
            BudgetHubOverlay(
                selectedMonth = state.selectedMonth,
                initialTab = budgetHubInitialTab ?: 0,
                snapshot = state.budgetSnapshot,
                recurringSummary = state.recurringSummary,
                accounts = state.accounts,
                masked = state.prefs.hideAmounts,
                onDismiss = { budgetHubInitialTab = null },
                onSaveTotalBudget = vm::saveTotalBudget,
                onSaveCategoryBudget = vm::saveCategoryBudget,
                onDeleteCategoryBudget = vm::deleteCategoryBudget,
                onSaveRecurringRule = vm::saveRecurringRule,
                onDeleteRecurringRule = vm::deleteRecurringRule,
                onConfirmRecurring = vm::confirmRecurring,
            )
        }

        AnimatedVisibility(
            visible = showEditor,
            enter = slideInVertically(spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)) { it / 4 } + fadeIn(tween(150)),
            exit = slideOutVertically(spring(stiffness = Spring.StiffnessMedium)) { it / 4 } + fadeOut(tween(120)),
        ) {
            val args = editorArgs ?: EditorLaunchArgs()
            TransactionEditorSheet(
                accounts = state.accounts,
                categoryRules = state.categoryRules,
                quickTemplates = state.quickTemplates,
                defaultAccountId = state.prefs.lastAccountId,
                defaultChannel = state.prefs.lastChannel,
                initialMode = state.prefs.lastComposerMode,
                initialTabOverride = args.tabOverride,
                initialSpecialAction = args.specialAction,
                initialAccountOverride = args.accountOverride,
                initialDateOverride = args.dateOverride,
                aiEnabled = aiState.config.isActive,
                onParseWithAi = vm::parseLongTextWithAi,
                onAiDraftsReady = { result -> aiDraftResult = result },
                onModeChanged = vm::setComposerMode,
                onLearnCategoryRule = vm::learnCategoryRule,
                onSaveTemplate = vm::saveQuickTemplate,
                onDeleteTemplate = vm::deleteQuickTemplate,
                onDismiss = { editorArgs = null },
                onCommit = { drafts, accId, ch, summary, closeAfter ->
                    vm.commitTransactions(drafts, accId, ch, summary)
                    if (closeAfter) editorArgs = null
                },
            )
        }

        AnimatedVisibility(
            visible = aiDraftResult != null,
            enter = slideInVertically(spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)) { it / 5 } + fadeIn(tween(140)),
            exit = slideOutVertically(spring(stiffness = Spring.StiffnessMedium)) { it / 5 } + fadeOut(tween(110)),
        ) {
            aiDraftResult?.let { result ->
                AiDraftConfirmOverlay(
                    parseResult = result,
                    accounts = state.accounts,
                    onFindRefundCandidates = vm::findRefundCandidates,
                    onLearnCategoryRule = vm::learnCategoryRule,
                    onDismiss = { aiDraftResult = null },
                    onCommitAll = { drafts ->
                        vm.commitAiDrafts(drafts)
                        aiDraftResult = null
                        editorArgs = null
                    },
                )
            }
        }
    }
}

@Composable
private fun KeepAliveTabLayer(visible: Boolean, content: @Composable () -> Unit) {
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(110), label = "tab_alpha")
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(if (visible) 1f else 0f)
            .layout { measurable, constraints ->
                if (!visible && alpha <= 0.01f) layout(0, 0) {} else {
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                }
            }
            .graphicsLayer { this.alpha = alpha },
    ) { content() }
}

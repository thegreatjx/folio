package app.folio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import app.folio.core.ledger.ai.AiParseResult
import app.folio.feature.ai.data.AiStoredState
import app.folio.feature.ai.ui.AiDraftConfirmOverlay
import app.folio.feature.budget.ui.BudgetHubOverlay
import app.folio.feature.sync.data.CloudSyncStoredState
import app.folio.feature.sync.ui.CloudSyncOverlay
import app.folio.feature.transfer.ui.BillImportOverlay
import app.folio.feature.transfer.ui.BillImportOverlayState
import app.folio.ui.FolioUiState
import app.folio.ui.FolioViewModel
import app.folio.ui.accounts.AddAccountOverlay
import app.folio.ui.editor.TransactionEditorSheet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

internal data class EditorLaunchArgs(
    val tabOverride: Int? = null,
    val specialAction: String? = null,
    val accountOverride: String? = null,
    val dateOverride: LocalDate? = null,
)

@Composable
internal fun FolioOverlayHost(
    vm: FolioViewModel,
    state: FolioUiState,
    cloudSyncState: CloudSyncStoredState,
    aiState: AiStoredState,
    scope: CoroutineScope,
    showCloudSync: Boolean,
    onDismissCloudSync: () -> Unit,
    showAddAccount: Boolean,
    onDismissAddAccount: () -> Unit,
    importOverlay: BillImportOverlayState?,
    pendingImportFile: Pair<String, ByteArray>?,
    onUpdateImportOverlay: (BillImportOverlayState?, Pair<String, ByteArray>?) -> Unit,
    onRunBillParse: (String, ByteArray, String?) -> Unit,
    budgetHubInitialTab: Int?,
    onDismissBudgetHub: () -> Unit,
    editorArgs: EditorLaunchArgs?,
    onDismissEditor: () -> Unit,
    aiDraftResult: AiParseResult?,
    onSetAiDraftResult: (AiParseResult?) -> Unit,
    onDismissAllAfterAiCommit: () -> Unit,
) {
    val enterAnim = slideInVertically(tween(190, easing = FastOutSlowInEasing)) { it / 8 } +
        fadeIn(tween(150, easing = FastOutSlowInEasing))
    val exitAnim = slideOutVertically(tween(150, easing = FastOutSlowInEasing)) { it / 8 } +
        fadeOut(tween(120, easing = FastOutSlowInEasing))

    AnimatedVisibility(visible = showCloudSync, enter = enterAnim, exit = exitAnim) {
        CloudSyncOverlay(
            syncState = cloudSyncState,
            onDismiss = onDismissCloudSync,
            onSaveConfig = vm::saveCloudSyncConfig,
            onTestConnection = vm::testCloudConnection,
            onBackupNow = vm::runCloudBackupWithResult,
            onRestoreLatest = vm::restoreFromCloud,
        )
    }

    AnimatedVisibility(visible = showAddAccount, enter = enterAnim, exit = exitAnim) {
        AddAccountOverlay(
            onDismiss = onDismissAddAccount,
            onSave = { input ->
                vm.createAccount(input)
                onDismissAddAccount()
            },
        )
    }

    AnimatedVisibility(visible = importOverlay != null, enter = enterAnim, exit = exitAnim) {
        importOverlay?.let { ov ->
            BillImportOverlay(
                overlayState = ov,
                accounts = state.accounts,
                onDismiss = { onUpdateImportOverlay(null, null) },
                onRetryPick = { onUpdateImportOverlay(null, null) },
                onSubmitZipPassword = { pwd -> pendingImportFile?.let { (name, bytes) -> onRunBillParse(name, bytes, pwd) } },
                onConfirmMapping = { needs, mapping ->
                    onUpdateImportOverlay(BillImportOverlayState.Loading("正在生成导入预览…"), pendingImportFile)
                    scope.launch {
                        val res = withContext(Dispatchers.IO) { vm.applyColumnMapping(needs.fileName, needs.table, mapping) }
                        onUpdateImportOverlay(BillImportOverlayState.Result(res), pendingImportFile)
                    }
                },
                onConfirmImport = { ready, skipDup, autoZero ->
                    onUpdateImportOverlay(BillImportOverlayState.Loading("正在导入账单…"), pendingImportFile)
                    scope.launch {
                        withContext(Dispatchers.IO) { vm.commitImportedRows(ready.rows, skipDup, autoZero) }
                        onUpdateImportOverlay(null, null)
                    }
                },
            )
        }
    }

    AnimatedVisibility(visible = budgetHubInitialTab != null, enter = enterAnim, exit = exitAnim) {
        BudgetHubOverlay(
            selectedMonth = state.selectedMonth,
            initialTab = budgetHubInitialTab ?: 0,
            snapshot = state.budgetSnapshot,
            recurringSummary = state.recurringSummary,
            accounts = state.accounts,
            masked = state.prefs.hideAmounts,
            onDismiss = onDismissBudgetHub,
            onSaveTotalBudget = vm::saveTotalBudget,
            onDeleteTotalBudget = vm::deleteTotalBudget,
            onSaveCategoryBudget = vm::saveCategoryBudget,
            onDeleteCategoryBudget = vm::deleteCategoryBudget,
            onRebalanceBudget = vm::rebalanceBudget,
            onSaveRecurringRule = vm::saveRecurringRule,
            onDeleteRecurringRule = vm::deleteRecurringRule,
            onConfirmRecurring = vm::confirmRecurring,
        )
    }

    AnimatedVisibility(visible = editorArgs != null, enter = enterAnim, exit = exitAnim) {
        val args = editorArgs ?: EditorLaunchArgs()
        TransactionEditorSheet(
            accounts = state.accounts,
            tags = state.tags,
            categoryRules = state.categoryRules,
            quickTemplates = state.quickTemplates,
            defaultAccountId = state.prefs.lastAccountId,
            initialTabOverride = args.tabOverride,
            initialSpecialAction = args.specialAction,
            initialAccountOverride = args.accountOverride,
            initialDateOverride = args.dateOverride,
            initialComposerMode = state.prefs.lastComposerMode,
            onComposerModeChange = vm::setComposerMode,
            aiEnabled = aiState.config.isActive,
            onParseWithAi = vm::parseLongTextWithAi,
            onAiDraftsReady = onSetAiDraftResult,
            onCreateTag = vm::createTag,
            onLearnCategoryRule = vm::learnCategoryRule,
            onSaveTemplate = vm::saveQuickTemplate,
            onDeleteTemplate = vm::deleteQuickTemplate,
            onDismiss = onDismissEditor,
            onCommit = { drafts, accId, summary, closeAfter, tagIds ->
                vm.commitTransactions(drafts, accId, summary, tagIds)
                if (closeAfter) onDismissEditor()
            },
        )
    }

    AnimatedVisibility(visible = aiDraftResult != null, enter = enterAnim, exit = exitAnim) {
        aiDraftResult?.let { result ->
            AiDraftConfirmOverlay(
                parseResult = result,
                accounts = state.accounts,
                onFindRefundCandidates = vm::findRefundCandidates,
                onLearnCategoryRule = vm::learnCategoryRule,
                onDismiss = { onSetAiDraftResult(null) },
                onCommitAll = { drafts ->
                    vm.commitAiDrafts(drafts)
                    onDismissAllAfterAiCommit()
                },
            )
        }
    }
}

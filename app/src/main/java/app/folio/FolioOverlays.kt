package app.folio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import app.folio.core.ledger.ai.AiParseResult
import app.folio.feature.ai.data.AiStoredState
import app.folio.feature.ai.ui.AiDraftConfirmOverlay
import app.folio.feature.budget.ui.BudgetHubOverlay
import app.folio.feature.sync.data.CloudSyncStoredState
import app.folio.feature.sync.ui.CloudSyncOverlay
import app.folio.feature.transfer.ui.BillImportOverlay
import app.folio.ui.FolioUiState
import app.folio.ui.FolioViewModel
import app.folio.ui.accounts.AddAccountOverlay
import app.folio.ui.accounts.ArchivedAccountsSheet
import app.folio.ui.editor.TransactionEditorSheet
import app.folio.ui.settings.LedgerManagerSheet
import app.folio.ui.settings.ProfileSubPage
import app.folio.ui.settings.ProfileSubPageOverlay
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
    showCloudSync: Boolean,
    onDismissCloudSync: () -> Unit,
    showAddAccount: Boolean,
    onDismissAddAccount: () -> Unit,
    importSession: BillImportSessionController,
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

    AnimatedVisibility(visible = importSession.overlay != null, enter = enterAnim, exit = exitAnim) {
        importSession.overlay?.let { ov ->
            BillImportOverlay(
                overlayState = ov,
                accounts = state.accounts,
                onDismiss = { importSession.dismiss() },
                onRetryPick = { importSession.dismiss() },
                onSubmitZipPassword = { pwd -> importSession.submitZipPassword(pwd) },
                onConfirmMapping = { needs, mapping -> importSession.confirmMapping(needs, mapping) },
                onConfirmImport = { ready, skipDup, autoZero -> importSession.confirmImport(ready, skipDup, autoZero) },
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
            postedTxAmounts = remember(state.allTransactions) {
                state.allTransactions.associate { it.id to it.displayAmount.absolute }
            },
        )
    }

    AnimatedVisibility(visible = editorArgs != null, enter = enterAnim, exit = exitAnim) {
        val args = editorArgs ?: EditorLaunchArgs()
        TransactionEditorSheet(
            ledgerId = state.activeLedgerId,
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

@Composable
internal fun FolioSecondaryOverlayHost(
    vm: FolioViewModel,
    state: FolioUiState,
    aiState: AiStoredState,
    activeProfileSubPage: ProfileSubPage?,
    onDismissProfileSubPage: () -> Unit,
    onStartBillImport: (String, ByteArray) -> Unit,
    showArchivedAccounts: Boolean,
    onDismissArchivedAccounts: () -> Unit,
    showLedgerManager: Boolean,
    onDismissLedgerManager: () -> Unit,
) {
    AnimatedVisibility(
        visible = activeProfileSubPage != null,
        enter = slideInHorizontally(tween(180, easing = FastOutSlowInEasing)) { it / 4 } + fadeIn(tween(150)),
        exit = slideOutHorizontally(tween(160, easing = FastOutSlowInEasing)) { it / 4 } + fadeOut(tween(120)),
        modifier = Modifier.zIndex(20f),
    ) {
        activeProfileSubPage?.let { page ->
            ProfileSubPageOverlay(
                page = page,
                currentTheme = state.prefs.themeMode,
                aiState = aiState,
                onDismiss = onDismissProfileSubPage,
                onThemeChange = vm::setThemeMode,
                onSaveAiConfig = vm::saveAiConfig,
                onTestAiConnection = vm::testAiConnection,
                onExportPlainCsv = vm::exportPlainCsv,
                onExportPlainJson = vm::exportPlainJson,
                onStartBillImport = onStartBillImport,
                onExportEncrypted = vm::exportEncryptedBackup,
                onPreviewPlainJson = vm::previewPlainJsonBackup,
                onPreviewEncrypted = vm::previewEncryptedBackup,
                onApplyBackupSnapshot = vm::applyBackupSnapshot,
                onListLocalSafetyBackups = vm::listLocalSafetyBackups,
                onPreviewLocalSafetyBackup = vm::previewLocalSafetyBackup,
                onRestoreLocalSafetyBackup = vm::restoreLocalSafetyBackup,
                onLocalSafetyRestored = { vm.resetLedgerFilter() },
            )
        }
    }

    if (showArchivedAccounts) {
        ArchivedAccountsSheet(
            archivedAccounts = state.archivedAccounts,
            masked = state.prefs.hideAmounts,
            onDismiss = onDismissArchivedAccounts,
            onUnarchive = { vm.unarchiveAccount(it.id, it.displayName) },
        )
    }

    if (showLedgerManager) {
        LedgerManagerSheet(
            ledgers = state.ledgers,
            activeLedgerId = state.activeLedgerId,
            onDismiss = onDismissLedgerManager,
            onSelectLedger = vm::switchLedger,
            onCreateLedger = vm::createLedger,
            onRenameLedger = vm::renameLedger,
            onDeleteLedger = vm::deleteLedger,
        )
    }
}

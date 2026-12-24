package app.folio.feature.sync.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.folio.core.ledger.sync.CloudConnectionCheckResult
import app.folio.core.ledger.sync.CloudSyncConfig
import app.folio.core.ledger.sync.CloudSyncConflictException
import app.folio.core.ledger.sync.CloudSyncConflictReason
import app.folio.feature.sync.data.CloudSyncStoredState
import app.folio.ui.components.FolioCard
import app.folio.ui.components.FolioHaptic
import app.folio.ui.components.HeaderIconButton
import app.folio.ui.components.PrimaryActionButton
import app.folio.ui.components.pressScaleClickable
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun CloudSyncOverlay(
    syncState: CloudSyncStoredState,
    onDismiss: () -> Unit,
    onSaveConfig: (CloudSyncConfig) -> Result<Unit>,
    onTestConnection: suspend (CloudSyncConfig) -> CloudConnectionCheckResult,
    onBackupNow: suspend (CloudSyncConfig, Boolean) -> Result<String>,
    onRestoreLatest: suspend (CloudSyncConfig) -> Unit,
) {
    val colors = LocalFolioColors.current
    val scope = rememberCoroutineScope()
    var draft by remember(syncState.config) { mutableStateOf(syncState.config) }
    var testing by remember { mutableStateOf(false) }
    var localActionRunning by remember { mutableStateOf(false) }
    var restoring by remember { mutableStateOf(false) }
    var feedbackText by remember { mutableStateOf<String?>(null) }
    var feedbackIsError by remember { mutableStateOf(false) }
    var confirmRestore by remember { mutableStateOf(false) }
    var pendingConflict by remember { mutableStateOf<CloudSyncConflictException?>(null) }

    val isBusy = syncState.isSyncing || localActionRunning || testing
    val safeDismiss: () -> Unit = {
        if (isBusy) {
            feedbackIsError = true
            feedbackText = "正在执行测试或云同步，请等待完成后再关闭，以免中断备份或恢复"
        } else {
            onDismiss()
        }
    }
    BackHandler(enabled = true, onBack = safeDismiss)

    val saveDraftOrReport: () -> Boolean = {
        val res = onSaveConfig(draft)
        if (res.isFailure) {
            feedbackIsError = true
            feedbackText = res.exceptionOrNull()?.message ?: "配置保存失败，请检查安全存储状态"
            false
        } else true
    }

    val runBackup: (Boolean) -> Unit = { forceOverwrite ->
        if (!isBusy && saveDraftOrReport()) {
            feedbackText = null
            localActionRunning = true
            restoring = false
            scope.launch {
                try {
                    onBackupNow(draft, forceOverwrite)
                        .onSuccess { msg ->
                            feedbackIsError = false
                            feedbackText = msg.ifBlank { "云端备份成功" }
                        }
                        .onFailure { err ->
                            if (err is CancellationException) throw err
                            if (err is CloudSyncConflictException) {
                                pendingConflict = err
                            } else {
                                feedbackIsError = true
                                feedbackText = err.message ?: "云端备份失败"
                            }
                        }
                } catch (ce: CancellationException) {
                    throw ce
                } finally {
                    localActionRunning = false
                }
            }
        }
    }

    val runRestore: () -> Unit = {
        if (!isBusy && saveDraftOrReport()) {
            feedbackText = null
            restoring = true
            localActionRunning = true
            scope.launch {
                try {
                    onRestoreLatest(draft)
                } catch (ce: CancellationException) {
                    throw ce
                } finally {
                    restoring = false
                    localActionRunning = false
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = FolioSpacing.md),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HeaderIconButton(FolioIcons.Close, safeDismiss, "关闭")
            Text("云同步设置", style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
            TextButton(
                enabled = !isBusy,
                onClick = {
                    onSaveConfig(draft)
                        .onSuccess {
                            feedbackIsError = false
                            feedbackText = "配置已加密保存至本地设备"
                        }
                        .onFailure { err ->
                            feedbackIsError = true
                            feedbackText = err.message ?: "配置保存失败，请检查安全存储状态"
                        }
                },
            ) {
                Text("保存", style = MaterialTheme.typography.titleSmall, color = if (isBusy) colors.inkTertiary else colors.accent)
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(
                start = FolioSpacing.screenHorizontal,
                end = FolioSpacing.screenHorizontal,
                top = FolioSpacing.sm,
                bottom = FolioSpacing.xxl,
            ),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.lg),
        ) {
            syncState.storageError?.let { storageError ->
                item(key = "storage_error") {
                    FolioCard {
                        Column(
                            modifier = Modifier.fillMaxWidth().background(colors.dangerSoft).padding(FolioSpacing.lg),
                            verticalArrangement = Arrangement.spacedBy(FolioSpacing.xs),
                        ) {
                            Text(
                                "安全存储异常，凭据可能无法加密保存",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.danger,
                            )
                            Text(storageError, style = MaterialTheme.typography.bodySmall, color = colors.danger)
                        }
                    }
                }
            }

            item(key = "protocol") {
                ProtocolSelectorCard(
                    selected = draft.protocol,
                    onSelect = { draft = draft.copy(protocol = it) },
                )
            }

            item(key = "credentials") {
                when (draft.protocol) {
                    app.folio.core.ledger.sync.CloudProtocol.WEBDAV ->
                        WebDavConfigSection(draft = draft, onUpdate = { draft = it })
                    app.folio.core.ledger.sync.CloudProtocol.S3 ->
                        S3ConfigSection(draft = draft, onUpdate = { draft = it })
                }
            }

            item(key = "policy") {
                SyncPolicySection(draft = draft, onUpdate = { draft = it })
            }

            item(key = "actions") {
                FolioCard {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(FolioSpacing.xl),
                        verticalArrangement = Arrangement.spacedBy(FolioSpacing.md),
                    ) {
                        feedbackText?.let { msg ->
                            Text(
                                msg,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (feedbackIsError) colors.danger else colors.income,
                            )
                        }
                        if (localActionRunning || syncState.isSyncing) {
                            Text(
                                if (restoring) "正在从云端恢复，完成前请勿关闭页面…" else "正在与云端同步，完成前请勿关闭页面…",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.accent,
                            )
                        } else {
                            syncState.lastSyncMessage?.takeIf { feedbackText == null }?.let { msg ->
                                Text(
                                    msg,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (syncState.lastSyncIsError) colors.danger else colors.income,
                                )
                            }
                        }
                        syncState.lastSyncAt?.let { ts ->
                            Text(
                                "最近成功同步：${formatSyncTime(ts)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                                color = colors.inkTertiary,
                            )
                        }

                        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.md)) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(FolioRadii.control))
                                    .background(colors.surfaceSubtle)
                                    .pressScaleClickable(
                                        enabled = !testing && !syncState.isSyncing,
                                        pressedScale = 0.965f,
                                        haptic = FolioHaptic.TICK,
                                    ) {
                                        testing = true
                                        feedbackText = null
                                        scope.launch {
                                            try {
                                                val res = onTestConnection(draft)
                                                feedbackIsError = !res.ok
                                                feedbackText = if (res.ok && res.latencyMs > 0) {
                                                    "${res.message}（${res.latencyMs} ms）"
                                                } else {
                                                    res.message
                                                }
                                            } catch (ce: CancellationException) {
                                                throw ce
                                            } finally {
                                                testing = false
                                            }
                                        }
                                    },
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(FolioIcons.CheckCircle, null, Modifier.size(16.dp), colors.inkPrimary)
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (testing) "检测中…" else "测试连接",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.inkPrimary,
                                )
                            }

                            PrimaryActionButton(
                                label = if (syncState.isSyncing) "处理中…" else "立即备份",
                                icon = if (syncState.isSyncing) null else FolioIcons.CloudUp,
                                height = 46.dp,
                                cornerRadius = FolioRadii.control,
                                enabled = !syncState.isSyncing && draft.isConfigured && draft.isEncryptionReady,
                                onClick = { runBackup(false) },
                                modifier = Modifier.weight(1f),
                            )
                        }

                        val canMutate = !syncState.isSyncing && draft.isConfigured && draft.isEncryptionReady
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .clip(RoundedCornerShape(FolioRadii.control))
                                .background(if (canMutate) colors.dangerSoft else colors.surfaceSubtle)
                                .pressScaleClickable(
                                    enabled = canMutate,
                                    pressedScale = 0.975f,
                                    haptic = FolioHaptic.TICK,
                                ) { confirmRestore = true },
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                FolioIcons.CloudDown,
                                null,
                                Modifier.size(17.dp),
                                if (canMutate) colors.danger else colors.inkTertiary,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "从云端拉取恢复",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (canMutate) colors.danger else colors.inkTertiary,
                            )
                        }

                        Text(
                            "凭据仅通过 Android EncryptedSharedPreferences 加密存于本机；恢复云端快照前会自动将当前账本备份到本地安全目录。",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkTertiary,
                        )
                    }
                }
            }
        }
    }

    pendingConflict?.let { conflict ->
        AlertDialog(
            onDismissRequest = { pendingConflict = null },
            containerColor = colors.surfaceElevated,
            title = {
                Text(
                    when (conflict.reason) {
                        CloudSyncConflictReason.EMPTY_LOCAL_VS_REMOTE -> "本机暂无账单"
                        CloudSyncConflictReason.REMOTE_CHANGED -> "云端快照已更新"
                    },
                    color = colors.inkPrimary,
                )
            },
            text = { Text(conflict.userMessage, color = colors.inkSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    pendingConflict = null
                    runRestore()
                }) {
                    Text("先从云端恢复", color = colors.accent, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(onClick = {
                        pendingConflict = null
                        runBackup(true)
                    }) {
                        Text("仍用本机覆盖", color = colors.danger, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = { pendingConflict = null }) {
                        Text("取消", color = colors.inkSecondary)
                    }
                }
            },
        )
    }

    if (confirmRestore) {
        AlertDialog(
            onDismissRequest = { confirmRestore = false },
            containerColor = colors.surfaceElevated,
            title = { Text("确认从云端恢复？", color = colors.inkPrimary) },
            text = {
                Text(
                    "恢复会使用云端最新快照覆盖当前设备账本。执行前拾厘会自动先在本地保存一份安全备份，防止误覆盖。",
                    color = colors.inkSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmRestore = false
                    runRestore()
                }) {
                    Text("确认恢复", color = colors.danger, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRestore = false }) {
                    Text("取消", color = colors.inkSecondary)
                }
            },
        )
    }
}

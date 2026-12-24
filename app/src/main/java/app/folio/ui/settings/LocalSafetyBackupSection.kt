package app.folio.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.folio.data.backup.BackupPreviewInfo
import app.folio.data.backup.LocalSafetyBackupInfo
import app.folio.data.backup.LocalSafetyRestoreOutcome
import app.folio.ui.components.FilterPill
import app.folio.ui.components.FolioCard
import app.folio.ui.components.FolioHaptic
import app.folio.ui.components.rowPressClickable
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.LocalFolioColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val SAFETY_TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

private data class LocalSafetyPreview(
    val fileName: String,
    val exportedAt: Long,
    val ledgerCount: Int,
    val accountCount: Int,
    val txCount: Int,
)

private fun formatSafetyTime(epochMs: Long): String =
    Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(SAFETY_TIME_FMT)

private fun formatSafetySize(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}

@Composable
internal fun LocalSafetyBackupSection(
    onListBackups: suspend () -> List<LocalSafetyBackupInfo>,
    onPreviewBackup: suspend (String) -> BackupPreviewInfo,
    onRestoreBackup: suspend (String) -> Result<LocalSafetyRestoreOutcome>,
    onRestored: () -> Unit,
) {
    val colors = LocalFolioColors.current
    val scope = rememberCoroutineScope()
    var backups by remember { mutableStateOf<List<LocalSafetyBackupInfo>>(emptyList()) }
    var listLoading by remember { mutableStateOf(true) }
    var listError by remember { mutableStateOf<String?>(null) }
    var previewingFile by remember { mutableStateOf<String?>(null) }
    var sectionError by remember { mutableStateOf<String?>(null) }
    var restoreSuccess by remember { mutableStateOf<LocalSafetyRestoreOutcome?>(null) }
    var pendingPreview by remember { mutableStateOf<LocalSafetyPreview?>(null) }
    var restoring by remember { mutableStateOf(false) }
    var restoreDialogError by remember { mutableStateOf<String?>(null) }

    suspend fun loadBackups() {
        listLoading = true
        listError = null
        try {
            backups = withContext(Dispatchers.IO) { onListBackups() }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            listError = e.message ?: "加载本地安全备份失败"
        } finally {
            listLoading = false
        }
    }

    LaunchedEffect(Unit) { loadBackups() }

    FolioCard {
        Column(
            modifier = Modifier.fillMaxWidth().padding(FolioSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.md),
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                    Icon(FolioIcons.ShieldCheck, null, Modifier.size(19.dp), colors.accent)
                    Text("本地安全备份", style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                }
                if (listLoading) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = colors.accent, strokeWidth = 2.dp)
                } else {
                    FilterPill(
                        label = "刷新",
                        selected = false,
                        onClick = {
                            if (!restoring && previewingFile == null) scope.launch { loadBackups() }
                        },
                    )
                }
            }
            Text(
                "恢复文件或云端数据前自动留存的本机快照（最多保留最近 5 份），可预览后回退。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkSecondary,
            )

            listError?.let { message ->
                Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                    Text("加载失败：$message", style = MaterialTheme.typography.bodySmall, color = colors.danger)
                    FilterPill("重试加载", false, { scope.launch { loadBackups() } })
                }
            }

            if (listError == null) {
                when {
                    listLoading && backups.isEmpty() -> {
                        Text("正在读取本地安全备份…", style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary)
                    }
                    backups.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(FolioRadii.control))
                                .background(colors.surfaceSubtle)
                                .padding(FolioSpacing.xl),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(FolioSpacing.xs),
                            ) {
                                Text("暂无本地安全备份", style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
                                Text(
                                    "在恢复备份或从云端恢复前会自动生成，届时可在此回退。",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.inkTertiary,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                    else -> {
                        Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                            backups.forEach { backup ->
                                val isPreviewing = previewingFile == backup.fileName
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(FolioRadii.control))
                                        .background(if (isPreviewing) colors.softButtonBg else colors.surfaceSubtle)
                                        .rowPressClickable(
                                            enabled = previewingFile == null && !restoring,
                                            haptic = FolioHaptic.TICK,
                                        ) {
                                            if (previewingFile != null || restoring) return@rowPressClickable
                                            scope.launch {
                                                previewingFile = backup.fileName
                                                sectionError = null
                                                try {
                                                    val info = withContext(Dispatchers.IO) { onPreviewBackup(backup.fileName) }
                                                    pendingPreview = LocalSafetyPreview(
                                                        fileName = backup.fileName,
                                                        exportedAt = info.exportedAt,
                                                        ledgerCount = info.ledgerCount,
                                                        accountCount = info.accountCount,
                                                        txCount = info.txCount,
                                                    )
                                                    restoreDialogError = null
                                                } catch (ce: CancellationException) {
                                                    throw ce
                                                } catch (e: Exception) {
                                                    sectionError = "预览失败：${e.message ?: "无法读取该备份"}，点击该备份可重试"
                                                } finally {
                                                    previewingFile = null
                                                }
                                            }
                                        }
                                        .padding(horizontal = FolioSpacing.md, vertical = FolioSpacing.md),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            backup.fileName,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                            color = colors.inkPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            "${formatSafetyTime(backup.lastModifiedAt)} · ${formatSafetySize(backup.sizeBytes)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.inkSecondary,
                                        )
                                    }
                                    Spacer(Modifier.size(FolioSpacing.sm))
                                    if (isPreviewing) {
                                        CircularProgressIndicator(Modifier.size(18.dp), color = colors.accent, strokeWidth = 2.dp)
                                    } else {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.xs)) {
                                            Text("预览", style = MaterialTheme.typography.labelMedium, color = colors.accent)
                                            Icon(FolioIcons.ChevronRight, null, Modifier.size(16.dp), colors.inkTertiary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            sectionError?.let { message ->
                Text(message, style = MaterialTheme.typography.bodySmall, color = colors.danger)
            }

            restoreSuccess?.let { outcome ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(FolioRadii.control))
                        .background(colors.incomeSoft)
                        .padding(FolioSpacing.md),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.xs)) {
                        Text("本地安全备份已恢复", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.income)
                        Text(
                            "已恢复 ${outcome.txCount} 笔账单（账本 ${outcome.ledgerCount} 个 · 账户 ${outcome.accountCount} 个）。",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkPrimary,
                        )
                        Text(
                            "恢复前备份：${outcome.preRestoreBackupName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkSecondary,
                        )
                    }
                }
            }
        }
    }

    pendingPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = { if (!restoring) pendingPreview = null },
            containerColor = colors.surfaceElevated,
            title = { Text("确认恢复这份安全备份？", color = colors.inkPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                    Text("文件：${preview.fileName}", style = MaterialTheme.typography.bodyMedium, color = colors.inkPrimary)
                    Text("备份时间：${formatSafetyTime(preview.exportedAt)}", style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
                    Text(
                        "将恢复：账本 ${preview.ledgerCount} 个 · 账户 ${preview.accountCount} 个 · 账单 ${preview.txCount} 笔",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkPrimary,
                    )
                    Text(
                        "恢复会覆盖当前数据，但会先自动备份当前数据。恢复前的数据会作为新备份出现在列表中。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.warning,
                    )
                    restoreDialogError?.let { message ->
                        Text(message, style = MaterialTheme.typography.bodySmall, color = colors.danger)
                    }
                    if (restoring) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                            CircularProgressIndicator(Modifier.size(18.dp), color = colors.accent, strokeWidth = 2.dp)
                            Text("正在备份当前数据并恢复…", style = MaterialTheme.typography.labelMedium, color = colors.accent)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !restoring,
                    onClick = {
                        if (restoring) return@TextButton
                        scope.launch {
                            restoring = true
                            restoreDialogError = null
                            try {
                                val result = withContext(Dispatchers.IO) { onRestoreBackup(preview.fileName) }
                                val failure = result.exceptionOrNull()
                                if (failure is CancellationException) throw failure
                                if (failure != null) {
                                    restoreDialogError = failure.message ?: "恢复失败，请检查备份后重试"
                                } else {
                                    val outcome = result.getOrThrow()
                                    pendingPreview = null
                                    restoreSuccess = outcome
                                    onRestored()
                                    loadBackups()
                                }
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (e: Exception) {
                                restoreDialogError = e.message ?: "恢复失败，请重试"
                            } finally {
                                restoring = false
                            }
                        }
                    },
                ) {
                    Text(
                        text = when {
                            restoring -> "恢复中…"
                            restoreDialogError != null -> "重试恢复"
                            else -> "确认恢复"
                        },
                        color = if (restoring) colors.inkTertiary else colors.danger,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !restoring,
                    onClick = {
                        if (!restoring) {
                            pendingPreview = null
                            restoreDialogError = null
                        }
                    },
                ) {
                    Text("取消", color = colors.inkSecondary)
                }
            },
        )
    }
}

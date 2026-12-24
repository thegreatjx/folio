package app.folio.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.folio.data.backup.BackupPreviewInfo
import app.folio.data.backup.BackupSnapshot
import app.folio.data.backup.LocalSafetyBackupInfo
import app.folio.data.backup.LocalSafetyRestoreOutcome
import app.folio.ui.components.FolioCard
import app.folio.ui.components.FolioHaptic
import app.folio.ui.components.PlaceholderTextField
import app.folio.ui.components.PrimaryActionButton
import app.folio.ui.components.pressScaleClickable
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.LocalFolioColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private data class PendingRestore(
    val fileName: String,
    val preview: BackupPreviewInfo,
    val successMessage: String,
)

@Composable
internal fun DataBackupSubPage(
    onExportPlainJson: suspend () -> ByteArray,
    onExportEncrypted: suspend (String) -> ByteArray,
    onPreviewPlainJson: (ByteArray) -> BackupPreviewInfo,
    onPreviewEncrypted: (ByteArray, String) -> BackupPreviewInfo,
    onApplyBackupSnapshot: suspend (BackupSnapshot, String) -> Unit,
    onListLocalSafetyBackups: suspend () -> List<LocalSafetyBackupInfo>,
    onPreviewLocalSafetyBackup: suspend (String) -> BackupPreviewInfo,
    onRestoreLocalSafetyBackup: suspend (String) -> Result<LocalSafetyRestoreOutcome>,
    onLocalSafetyRestored: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var passphrase by remember { mutableStateOf("") }
    var statusText by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<PendingRestore?>(null) }

    fun writeUri(uri: Uri?, producer: suspend () -> ByteArray, successMsg: String, failMsg: String) {
        if (uri == null) return
        scope.launch {
            try {
                val bytes = producer()
                writeUriBytes(context, uri, bytes)
                isError = false; statusText = successMsg
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                isError = true; statusText = e.message ?: failMsg
            }
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        writeUri(it, onExportPlainJson, "已导出明文 JSON 整库快照", "导出 JSON 失败")
    }
    val importJsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val (fileName, preview) = withContext(Dispatchers.IO) {
                    val name = queryDisplayName(context, uri, "所选备份文件")
                    val bytes = readUriBytesLimited(context, uri, MAX_BACKUP_FILE_BYTES)
                    name to onPreviewPlainJson(bytes)
                }
                isError = false; statusText = null
                pendingRestore = PendingRestore(fileName, preview, "JSON 快照已恢复，全部账目已更新")
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                isError = true; statusText = e.message ?: "JSON 解析失败，请检查文件格式"
            }
        }
    }
    val exportEncLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) {
        writeUri(it, { onExportEncrypted(passphrase) }, "已加密导出（AES-256-GCM · .jzb）", "加密导出失败")
    }
    val importEncLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val pwd = passphrase
        scope.launch {
            try {
                val (fileName, preview) = withContext(Dispatchers.IO) {
                    val name = queryDisplayName(context, uri, "所选备份文件")
                    val bytes = readUriBytesLimited(context, uri, MAX_BACKUP_FILE_BYTES)
                    name to onPreviewEncrypted(bytes, pwd)
                }
                isError = false; statusText = null
                pendingRestore = PendingRestore(fileName, preview, "加密备份已恢复，全部账目已更新")
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                isError = true; statusText = e.message ?: "解密失败，请检查密码或文件"
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = FolioSpacing.screenHorizontal, vertical = FolioSpacing.md),
        verticalArrangement = Arrangement.spacedBy(FolioSpacing.lg),
    ) {
        statusText?.let { text ->
            item(key = "status") { BackupStatusCard(text, isError) }
        }
        item(key = "encrypted_backup") {
            EncryptedBackupCard(
                passphrase = passphrase,
                onPassphraseChange = { passphrase = it },
                onImportClick = { importEncLauncher.launch(arrayOf("*/*")) },
                onExportClick = { exportEncLauncher.launch("shili_backup_${LocalDate.now()}.jzb") },
            )
        }
        item(key = "plain_json_backup") {
            PlainJsonBackupCard(
                onExportClick = { exportJsonLauncher.launch("shili_snapshot_${LocalDate.now()}.json") },
                onImportClick = { importJsonLauncher.launch(arrayOf("application/json", "*/*")) },
            )
        }
        item(key = "local_safety_backup") {
            LocalSafetyBackupSection(
                onListBackups = onListLocalSafetyBackups,
                onPreviewBackup = onPreviewLocalSafetyBackup,
                onRestoreBackup = onRestoreLocalSafetyBackup,
                onRestored = onLocalSafetyRestored,
            )
        }
    }

    pendingRestore?.let { pending ->
        RestoreBackupDialog(
            pending = pending,
            onConfirm = {
                pendingRestore = null
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { onApplyBackupSnapshot(pending.preview.snapshot, pending.successMessage) }
                        isError = false; statusText = pending.successMessage
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        isError = true; statusText = e.message ?: "备份恢复失败"
                    }
                }
            },
            onDismiss = { pendingRestore = null },
        )
    }
}

@Composable
private fun BackupStatusCard(text: String, isError: Boolean) {
    val colors = LocalFolioColors.current
    FolioCard {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isError) colors.danger else colors.income,
            modifier = Modifier.fillMaxWidth().padding(FolioSpacing.lg),
        )
    }
}

@Composable
private fun EncryptedBackupCard(
    passphrase: String,
    onPassphraseChange: (String) -> Unit,
    onImportClick: () -> Unit,
    onExportClick: () -> Unit,
) {
    val colors = LocalFolioColors.current
    FolioCard {
        Column(
            modifier = Modifier.fillMaxWidth().padding(FolioSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.md),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                Icon(FolioIcons.Lock, null, Modifier.size(19.dp), colors.accent)
                Text("加密整库备份与恢复（.jzb）", style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
            }
            Text(
                "先输入 4 位以上密码，再点击下方按钮打开手机文件管理器选择 .jzb 文件（恢复前会展示备份预览供确认）。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkSecondary,
            )
            PlaceholderTextField(
                value = passphrase,
                onValueChange = onPassphraseChange,
                placeholder = "输入加密/解密密码（至少 4 位）",
                textStyle = MaterialTheme.typography.bodyLarge,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(FolioRadii.control))
                    .background(colors.surfaceSubtle)
                    .padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
            )
            val ready = passphrase.length >= 4
            PrimaryActionButton(
                label = "选择 .jzb 备份文件并恢复",
                icon = FolioIcons.Import,
                enabled = ready,
                onClick = onImportClick,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(FolioRadii.control))
                    .background(colors.surfaceSubtle)
                    .pressScaleClickable(enabled = ready, pressedScale = 0.97f, haptic = FolioHaptic.TICK) { onExportClick() },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(FolioIcons.Export, null, Modifier.size(16.dp), if (ready) colors.inkPrimary else colors.inkTertiary)
                Spacer(Modifier.width(6.dp))
                Text(
                    "加密导出当前全部数据",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (ready) colors.inkPrimary else colors.inkTertiary,
                )
            }
        }
    }
}

@Composable
private fun PlainJsonBackupCard(onExportClick: () -> Unit, onImportClick: () -> Unit) {
    val colors = LocalFolioColors.current
    FolioCard {
        Column(
            modifier = Modifier.fillMaxWidth().padding(FolioSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.md),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                Icon(FolioIcons.Ledger, null, Modifier.size(19.dp), colors.accent)
                Text("明文 JSON 整库快照", style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
            }
            Text(
                "无需密码即可导出或恢复全量账本、账户与流水，恢复前会展示备份预览供确认。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkSecondary,
            )
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.md)) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(FolioRadii.control))
                        .background(colors.surfaceSubtle)
                        .pressScaleClickable(pressedScale = 0.97f, haptic = FolioHaptic.TICK, onClick = onExportClick),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(FolioIcons.Export, null, Modifier.size(16.dp), colors.inkPrimary)
                    Spacer(Modifier.width(6.dp))
                    Text("导出 JSON", style = MaterialTheme.typography.titleSmall, color = colors.inkPrimary)
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(FolioRadii.control))
                        .background(colors.accentSoft)
                        .pressScaleClickable(pressedScale = 0.97f, haptic = FolioHaptic.TICK, onClick = onImportClick),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(FolioIcons.Import, null, Modifier.size(16.dp), colors.accent)
                    Spacer(Modifier.width(6.dp))
                    Text("恢复 JSON", style = MaterialTheme.typography.titleSmall, color = colors.onAccentSoft)
                }
            }
        }
    }
}

@Composable
private fun RestoreBackupDialog(pending: PendingRestore, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val colors = LocalFolioColors.current
    val preview = pending.preview
    val exportedAtText = remember(preview.exportedAt) {
        Instant.ofEpochMilli(preview.exportedAt).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        title = { Text("确认恢复这份备份？", color = colors.inkPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                Text("文件：${pending.fileName}", style = MaterialTheme.typography.bodyMedium, color = colors.inkPrimary)
                Text("导出时间：$exportedAtText", style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
                Text("账本 ${preview.ledgerCount} 个 · 账户 ${preview.accountCount} 个 · 账单 ${preview.txCount} 笔", style = MaterialTheme.typography.bodyMedium, color = colors.inkPrimary)
                Text("恢复会覆盖当前本地所有账目，执行前会自动保存一份本地安全备份。", style = MaterialTheme.typography.bodySmall, color = colors.warning)
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("确认恢复", color = colors.danger, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = colors.inkSecondary)
            }
        },
    )
}

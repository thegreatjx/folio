package app.folio.ui.settings

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.folio.core.ledger.ai.AiConfig
import app.folio.core.ledger.ai.AiConnectionResult
import app.folio.data.backup.BackupPreviewInfo
import app.folio.data.backup.BackupSnapshot
import app.folio.data.prefs.ThemeMode
import app.folio.feature.ai.data.AiStoredState
import app.folio.feature.ai.ui.AiSettingsCard
import app.folio.ui.components.FolioCard
import app.folio.ui.components.FolioHaptic
import app.folio.ui.components.HairlineDivider
import app.folio.ui.components.HeaderIconButton
import app.folio.ui.components.PlaceholderTextField
import app.folio.ui.components.PrimaryActionButton
import app.folio.ui.components.pressScaleClickable
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.DarkFolioColors
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.LightFolioColors
import app.folio.ui.theme.LocalFolioColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class ProfileSubPage(val title: String) {
    APPEARANCE("主题与外观"),
    AI_SETTINGS("AI 记账助手"),
    DATA_BACKUP("数据备份与恢复"),
    DATA_TRANSFER("账单导入与导出"),
}

@Composable
fun ProfileSubPageOverlay(
    page: ProfileSubPage,
    currentTheme: ThemeMode,
    aiState: AiStoredState,
    onDismiss: () -> Unit,
    onThemeChange: (ThemeMode) -> Unit,
    onSaveAiConfig: (AiConfig) -> Unit,
    onTestAiConnection: suspend (AiConfig) -> AiConnectionResult,
    onExportPlainCsv: suspend () -> ByteArray,
    onExportPlainJson: suspend () -> ByteArray,
    onStartBillImport: (fileName: String, bytes: ByteArray) -> Unit,
    onExportEncrypted: suspend (String) -> ByteArray,
    onPreviewPlainJson: (ByteArray) -> BackupPreviewInfo,
    onPreviewEncrypted: (ByteArray, String) -> BackupPreviewInfo,
    onApplyBackupSnapshot: suspend (BackupSnapshot, String) -> Unit,
) {
    BackHandler(enabled = true, onBack = onDismiss)
    val colors = LocalFolioColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = FolioSpacing.md),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HeaderIconButton(FolioIcons.ChevronLeft, onDismiss, "返回")
            Text(page.title, style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
            Spacer(Modifier.size(44.dp))
        }

        when (page) {
            ProfileSubPage.APPEARANCE -> AppearanceSubPage(currentTheme, onThemeChange)
            ProfileSubPage.AI_SETTINGS -> LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = FolioSpacing.screenHorizontal, vertical = FolioSpacing.md),
                verticalArrangement = Arrangement.spacedBy(FolioSpacing.lg),
            ) {
                item { AiSettingsCard(aiState, onSaveAiConfig, onTestAiConnection) }
            }
            ProfileSubPage.DATA_BACKUP -> DataBackupSubPage(
                onExportPlainJson = onExportPlainJson,
                onExportEncrypted = onExportEncrypted,
                onPreviewPlainJson = onPreviewPlainJson,
                onPreviewEncrypted = onPreviewEncrypted,
                onApplyBackupSnapshot = onApplyBackupSnapshot,
            )
            ProfileSubPage.DATA_TRANSFER -> DataTransferSubPage(
                onExportPlainCsv = onExportPlainCsv,
                onExportPlainJson = onExportPlainJson,
                onStartBillImport = onStartBillImport,
            )
        }
    }
}

@Composable
private fun AppearanceSubPage(
    currentTheme: ThemeMode,
    onThemeChange: (ThemeMode) -> Unit,
) {
    val colors = LocalFolioColors.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = FolioSpacing.screenHorizontal, vertical = FolioSpacing.md),
        verticalArrangement = Arrangement.spacedBy(FolioSpacing.lg),
    ) {
        item {
            FolioCard {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(FolioSpacing.xl),
                    verticalArrangement = Arrangement.spacedBy(FolioSpacing.md),
                ) {
                    Text("外观模式", style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                    Text("切换浅色、暗黑或跟随系统自动适配。", style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary)
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.md)) {
                        ThemeMode.entries.forEach { mode ->
                            ThemePreviewCard(mode, currentTheme == mode, { onThemeChange(mode) }, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

private data class PendingRestore(
    val fileName: String,
    val preview: BackupPreviewInfo,
    val successMessage: String,
)

@Composable
private fun DataBackupSubPage(
    onExportPlainJson: suspend () -> ByteArray,
    onExportEncrypted: suspend (String) -> ByteArray,
    onPreviewPlainJson: (ByteArray) -> BackupPreviewInfo,
    onPreviewEncrypted: (ByteArray, String) -> BackupPreviewInfo,
    onApplyBackupSnapshot: suspend (BackupSnapshot, String) -> Unit,
) {
    val colors = LocalFolioColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var passphrase by remember { mutableStateOf("") }
    var statusText by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<PendingRestore?>(null) }

    fun writeUri(uri: Uri?, producer: suspend () -> ByteArray, successMsg: String, failMsg: String) {
        if (uri == null) return
        scope.launch {
            runCatching {
                val bytes = withContext(Dispatchers.IO) { producer() }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("无法写入目标文件")
                }
            }.onSuccess { isError = false; statusText = successMsg }
                .onFailure { isError = true; statusText = it.message ?: failMsg }
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        writeUri(it, onExportPlainJson, "已导出明文 JSON 整库快照", "导出 JSON 失败")
    }
    val importJsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val fileName = queryDisplayName(context, uri, "所选备份文件")
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("无法读取所选文件")
                    fileName to onPreviewPlainJson(bytes)
                }
            }.onSuccess { (fileName, preview) ->
                isError = false
                statusText = null
                pendingRestore = PendingRestore(fileName, preview, "JSON 快照已恢复，全部账目已更新")
            }.onFailure {
                isError = true
                statusText = it.message ?: "JSON 解析失败，请检查文件格式"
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
            runCatching {
                withContext(Dispatchers.IO) {
                    val fileName = queryDisplayName(context, uri, "所选备份文件")
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("无法读取备份文件")
                    fileName to onPreviewEncrypted(bytes, pwd)
                }
            }.onSuccess { (fileName, preview) ->
                isError = false
                statusText = null
                pendingRestore = PendingRestore(fileName, preview, "加密备份已恢复，全部账目已更新")
            }.onFailure {
                isError = true
                statusText = it.message ?: "解密失败，请检查密码或文件"
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = FolioSpacing.screenHorizontal, vertical = FolioSpacing.md),
        verticalArrangement = Arrangement.spacedBy(FolioSpacing.lg),
    ) {
        if (statusText != null) {
            item(key = "status") {
                FolioCard {
                    Text(
                        statusText.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isError) colors.danger else colors.income,
                        modifier = Modifier.fillMaxWidth().padding(FolioSpacing.lg),
                    )
                }
            }
        }

        item(key = "encrypted_backup") {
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
                        onValueChange = { passphrase = it },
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
                        onClick = { importEncLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .clip(RoundedCornerShape(FolioRadii.control))
                            .background(colors.surfaceSubtle)
                            .pressScaleClickable(enabled = ready, pressedScale = 0.97f, haptic = FolioHaptic.TICK) {
                                exportEncLauncher.launch("shili_backup_${LocalDate.now()}.jzb")
                            },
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

        item(key = "plain_json_backup") {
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
                                .pressScaleClickable(pressedScale = 0.97f, haptic = FolioHaptic.TICK) {
                                    exportJsonLauncher.launch("shili_snapshot_${LocalDate.now()}.json")
                                },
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
                                .pressScaleClickable(pressedScale = 0.97f, haptic = FolioHaptic.TICK) {
                                    importJsonLauncher.launch(arrayOf("application/json", "*/*"))
                                },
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
    }

    pendingRestore?.let { pending ->
        val preview = pending.preview
        val exportedAtText = remember(preview.exportedAt) {
            Instant.ofEpochMilli(preview.exportedAt).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
        }
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            containerColor = colors.surfaceElevated,
            title = { Text("确认恢复这份备份？", color = colors.inkPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                    Text("文件：${pending.fileName}", style = MaterialTheme.typography.bodyMedium, color = colors.inkPrimary)
                    Text("导出时间：$exportedAtText", style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
                    Text(
                        "账本 ${preview.ledgerCount} 个 · 账户 ${preview.accountCount} 个 · 账单 ${preview.txCount} 笔",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkPrimary,
                    )
                    Text(
                        "恢复会覆盖当前本地所有账目，执行前会自动保存一份本地安全备份。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.warning,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingRestore = null
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) { onApplyBackupSnapshot(preview.snapshot, pending.successMessage) }
                        }.onSuccess { isError = false; statusText = pending.successMessage }
                            .onFailure { isError = true; statusText = it.message ?: "备份恢复失败" }
                    }
                }) {
                    Text("确认恢复", color = colors.danger, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestore = null }) {
                    Text("取消", color = colors.inkSecondary)
                }
            },
        )
    }
}

@Composable
private fun DataTransferSubPage(
    onExportPlainCsv: suspend () -> ByteArray,
    onExportPlainJson: suspend () -> ByteArray,
    onStartBillImport: (fileName: String, bytes: ByteArray) -> Unit,
) {
    val colors = LocalFolioColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var statusText by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    fun writeUri(uri: Uri?, producer: suspend () -> ByteArray, successMsg: String, failMsg: String) {
        if (uri == null) return
        scope.launch {
            runCatching {
                val bytes = withContext(Dispatchers.IO) { producer() }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("无法写入目标文件")
                }
            }.onSuccess { isError = false; statusText = successMsg }
                .onFailure { isError = true; statusText = it.message ?: failMsg }
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) {
        writeUri(it, onExportPlainCsv, "已导出明文 CSV（Excel / WPS 可直接打开）", "导出 CSV 失败")
    }
    val exportJsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        writeUri(it, onExportPlainJson, "已导出明文 JSON 快照", "导出 JSON 失败")
    }
    val importBillLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val fileName = withContext(Dispatchers.IO) { queryDisplayName(context, uri) }
                val bytes = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("无法读取所选文件") }
                fileName to bytes
            }.onSuccess { (name, bytes) -> isError = false; statusText = null; onStartBillImport(name, bytes) }
                .onFailure { isError = true; statusText = it.message ?: "读取文件失败" }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = FolioSpacing.screenHorizontal, vertical = FolioSpacing.md),
        verticalArrangement = Arrangement.spacedBy(FolioSpacing.lg),
    ) {
        if (statusText != null) {
            item(key = "status") {
                FolioCard {
                    Text(
                        statusText.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isError) colors.danger else colors.income,
                        modifier = Modifier.fillMaxWidth().padding(FolioSpacing.lg),
                    )
                }
            }
        }

        item(key = "import_card") {
            FolioCard {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(FolioSpacing.xl),
                    verticalArrangement = Arrangement.spacedBy(FolioSpacing.md),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                        Icon(FolioIcons.Import, null, Modifier.size(19.dp), colors.accent)
                        Text("导入外部账单", style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                    }
                    Text(
                        "支持微信、支付宝、钱迹、一木及自定义 CSV / XLSX / ZIP；导入时可勾选自动将涉及账户余额归零。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkSecondary,
                    )
                    PrimaryActionButton(
                        label = "选择账单文件（CSV / XLSX / ZIP）",
                        icon = FolioIcons.Import,
                        onClick = { importBillLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        item(key = "export_card") {
            FolioCard {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(FolioSpacing.xl),
                    verticalArrangement = Arrangement.spacedBy(FolioSpacing.md),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                        Icon(FolioIcons.Export, null, Modifier.size(19.dp), colors.accent)
                        Text("导出当前账本", style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                    }
                    Text(
                        "明文 CSV 可直接在 Excel / WPS 打开分析；JSON 包含全量账本结构。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkSecondary,
                    )
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.md)) {
                        PrimaryActionButton(
                            label = "导出 CSV",
                            icon = FolioIcons.Export,
                            height = 46.dp,
                            cornerRadius = FolioRadii.control,
                            onClick = { exportCsvLauncher.launch("shili_bills_${LocalDate.now()}.csv") },
                            modifier = Modifier.weight(1f),
                        )
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(FolioRadii.control))
                                .background(colors.surfaceSubtle)
                                .pressScaleClickable(pressedScale = 0.965f, haptic = FolioHaptic.TICK) {
                                    exportJsonLauncher.launch("shili_snapshot_${LocalDate.now()}.json")
                                },
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(FolioIcons.Ledger, null, Modifier.size(16.dp), colors.inkPrimary)
                            Spacer(Modifier.width(6.dp))
                            Text("导出 JSON", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = colors.inkPrimary)
                        }
                    }
                }
            }
        }
    }
}

private fun queryDisplayName(context: android.content.Context, uri: Uri, fallback: String = "bill_import"): String {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) cursor.getString(idx)?.takeIf { it.isNotBlank() }?.let { return it }
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: fallback
}

@Composable
internal fun ThemePreviewCard(mode: ThemeMode, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalFolioColors.current
    val outerShape = RoundedCornerShape(FolioRadii.control)
    val innerShape = RoundedCornerShape(FolioRadii.tag)
    val (phoneBg, cardBg, headerBar) = when (mode) {
        ThemeMode.LIGHT -> Triple(LightFolioColors.canvas, LightFolioColors.surface, LightFolioColors.headerGradientStart)
        ThemeMode.DARK -> Triple(DarkFolioColors.canvas, DarkFolioColors.surface, DarkFolioColors.headerGradientStart)
        ThemeMode.SYSTEM -> Triple(LightFolioColors.surfaceSubtle, DarkFolioColors.surface, colors.accent)
    }
    Column(
        modifier = modifier
            .clip(outerShape)
            .background(if (selected) colors.softButtonBg else colors.surfaceSubtle)
            .then(if (selected) Modifier.border(0.5.dp, colors.accent.copy(alpha = 0.5f), outerShape) else Modifier)
            .pressScaleClickable(pressedScale = 0.96f, haptic = FolioHaptic.TICK, onClick = onClick)
            .padding(FolioSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
    ) {
        Column(
            Modifier.fillMaxWidth().height(74.dp).clip(innerShape).background(phoneBg).border(0.5.dp, colors.hairline, innerShape),
            Arrangement.spacedBy(4.dp),
        ) {
            Box(Modifier.fillMaxWidth().height(20.dp).background(headerBar))
            Column(Modifier.padding(horizontal = 6.dp), Arrangement.spacedBy(4.dp)) {
                Box(Modifier.fillMaxWidth().height(16.dp).clip(RoundedCornerShape(4.dp)).background(cardBg))
                Box(Modifier.fillMaxWidth(0.72f).height(12.dp).clip(RoundedCornerShape(4.dp)).background(cardBg))
            }
        }
        Text(mode.label, style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium), color = if (selected) colors.softButtonText else colors.inkSecondary, maxLines = 1)
    }
}

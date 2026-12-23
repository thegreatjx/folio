package app.folio.ui.settings

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.ai.AiConfig
import app.folio.core.ledger.ai.AiConnectionResult
import app.folio.data.prefs.ThemeMode
import app.folio.feature.ai.data.AiStoredState
import app.folio.feature.ai.ui.AiSettingsCard
import app.folio.feature.sync.data.CloudSyncStoredState
import app.folio.feature.sync.ui.CloudSyncCard
import app.folio.feature.transfer.ui.DataTransferCard
import app.folio.ui.FolioUiState
import app.folio.ui.components.*
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.DarkFolioColors
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LightFolioColors
import app.folio.ui.theme.LocalFolioColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
fun ProfileScreen(
    state: FolioUiState,
    cloudSyncState: CloudSyncStoredState,
    aiState: AiStoredState,
    onThemeChange: (ThemeMode) -> Unit,
    onToggleHide: () -> Unit,
    onOpenBudgetHub: (Int) -> Unit,
    onOpenCloudSync: () -> Unit,
    onQuickCloudBackup: () -> Unit,
    onSaveAiConfig: (AiConfig) -> Unit,
    onTestAiConnection: suspend (AiConfig) -> AiConnectionResult,
    onExportPlainCsv: suspend () -> ByteArray,
    onExportPlainJson: suspend () -> ByteArray,
    onStartBillImport: (fileName: String, bytes: ByteArray) -> Unit,
    onExportEncrypted: suspend (String) -> ByteArray,
    onImportEncrypted: suspend (ByteArray, String) -> Unit,
) {
    val colors = LocalFolioColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingPassphrase by remember { mutableStateOf("") }
    var statusText by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    val exportCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val bytes = withContext(Dispatchers.IO) { onExportPlainCsv() }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("无法写入目标文件")
                }
            }.onSuccess { isError = false; statusText = "已导出明文 CSV（UTF-8 BOM，Excel 可直接打开）" }
                .onFailure { isError = true; statusText = it.message ?: "导出 CSV 失败" }
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val bytes = withContext(Dispatchers.IO) { onExportPlainJson() }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("无法写入目标文件")
                }
            }.onSuccess { isError = false; statusText = "已导出明文 JSON 快照" }
                .onFailure { isError = true; statusText = it.message ?: "导出 JSON 失败" }
        }
    }

    val importBillLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val fileName = withContext(Dispatchers.IO) { queryDisplayName(context, uri) }
                val bytes = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("无法读取所选文件")
                }
                fileName to bytes
            }.onSuccess { (name, bytes) ->
                isError = false
                statusText = null
                onStartBillImport(name, bytes)
            }.onFailure { isError = true; statusText = it.message ?: "读取文件失败" }
        }
    }

    val exportEncLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val encrypted = withContext(Dispatchers.IO) { onExportEncrypted(pendingPassphrase) }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(encrypted) } ?: error("无法写入目标文件")
                }
            }.onSuccess { isError = false; statusText = "已加密导出（AES-256-GCM · .jzb）" }
                .onFailure { isError = true; statusText = it.message ?: "导出失败" }
        }
    }

    val importEncLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val bytes = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("无法读取备份文件")
                }
                withContext(Dispatchers.IO) { onImportEncrypted(bytes, pendingPassphrase) }
            }.onSuccess { isError = false; statusText = "备份验证通过，全部账目已恢复" }
                .onFailure { isError = true; statusText = it.message ?: "恢复失败，请检查密码" }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(colors.canvas).navigationBarsPadding(),
        contentPadding = PaddingValues(
            start = FolioSpacing.screenHorizontal,
            end = FolioSpacing.screenHorizontal,
            top = FolioSpacing.md,
            bottom = FolioSpacing.dockBottomClearance,
        ),
        verticalArrangement = Arrangement.spacedBy(FolioSpacing.sectionGap),
    ) {
        item(key = "header") {
            Text("我的", style = MaterialTheme.typography.headlineMedium, color = colors.inkPrimary)
        }

        item(key = "stats") {
            val stats = listOf(
                "已记账天数" to "${state.profileStats.activeDays}",
                "总笔数" to "${state.profileStats.totalTxCount}",
                "本月笔数" to "${state.profileStats.monthTxCount}",
            )
            FolioCard {
                Row(Modifier.fillMaxWidth().padding(vertical = FolioSpacing.xl), verticalAlignment = Alignment.CenterVertically) {
                    stats.forEachIndexed { idx, (label, value) ->
                        if (idx > 0) Box(Modifier.width(0.5.dp).height(34.dp).background(colors.hairline))
                        Column(Modifier.weight(1f), Arrangement.spacedBy(FolioSpacing.xs), Alignment.CenterHorizontally) {
                            Text(
                                value,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = FolioTabularFeatures,
                                ),
                                color = colors.inkPrimary,
                            )
                            Text(label, style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
                        }
                    }
                }
            }
        }

        item(key = "appearance") {
            FolioCard {
                Column(Modifier.fillMaxWidth().padding(FolioSpacing.xl), Arrangement.spacedBy(FolioSpacing.md)) {
                    Text("界面外观", style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.md)) {
                        ThemeMode.entries.forEach { mode ->
                            ThemePreviewCard(mode, state.prefs.themeMode == mode, { onThemeChange(mode) }, Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        item(key = "ledger_privacy") {
            FolioCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                        .pressScaleClickable(pressedScale = 0.985f, haptic = FolioHaptic.TICK) { onOpenBudgetHub(0) }
                        .padding(horizontal = FolioSpacing.lg),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md)) {
                        Icon(FolioIcons.Sliders, null, Modifier.size(19.dp), colors.accent)
                        Text("预算与消费节奏", style = MaterialTheme.typography.bodyLarge, color = colors.inkPrimary)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            state.monthlyBudget?.format() ?: "未设置",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures),
                            color = if (state.monthlyBudget != null) colors.accent else colors.inkTertiary,
                        )
                        Icon(FolioIcons.ChevronRight, null, Modifier.size(16.dp), colors.inkTertiary)
                    }
                }
                HairlineDivider(startIndent = 46.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                        .pressScaleClickable(pressedScale = 0.985f, haptic = FolioHaptic.TICK) { onOpenBudgetHub(1) }
                        .padding(horizontal = FolioSpacing.lg),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md)) {
                        Icon(FolioIcons.Repeat, null, Modifier.size(19.dp), colors.accent)
                        Text("周期固定支出", style = MaterialTheme.typography.bodyLarge, color = colors.inkPrimary)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val pending = state.recurringSummary.pending.size
                        Text(
                            if (pending > 0) "待扣 $pending 笔" else "${state.recurringSummary.totalCount} 项规则",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures),
                            color = if (pending > 0) colors.warning else colors.inkTertiary,
                        )
                        Icon(FolioIcons.ChevronRight, null, Modifier.size(16.dp), colors.inkTertiary)
                    }
                }
                HairlineDivider(startIndent = 46.dp)
                LabeledSwitchRow(
                    title = "隐藏金额显示",
                    subtitle = "公共场合查看时自动遮盖数字",
                    checked = state.prefs.hideAmounts,
                    onCheckedChange = { onToggleHide() },
                    icon = if (state.prefs.hideAmounts) FolioIcons.EyeOff else FolioIcons.Eye,
                )
            }
        }

        item(key = "cloud_sync") {
            CloudSyncCard(
                syncState = cloudSyncState,
                onOpenSettings = onOpenCloudSync,
                onBackupNow = onQuickCloudBackup,
            )
        }

        item(key = "ai_settings") {
            AiSettingsCard(
                aiState = aiState,
                onSaveConfig = onSaveAiConfig,
                onTestConnection = onTestAiConnection,
            )
        }

        item(key = "transfer") {
            DataTransferCard(
                statusText = statusText,
                isError = isError,
                onExportCsv = { exportCsvLauncher.launch("shili_bills_${LocalDate.now()}.csv") },
                onExportJson = { exportJsonLauncher.launch("shili_snapshot_${LocalDate.now()}.json") },
                onPickImportFile = { importBillLauncher.launch(arrayOf("*/*")) },
                onExportEncrypted = { pwd ->
                    pendingPassphrase = pwd
                    exportEncLauncher.launch("shili_backup_${LocalDate.now()}.jzb")
                },
                onImportEncrypted = { pwd ->
                    pendingPassphrase = pwd
                    importEncLauncher.launch(arrayOf("*/*"))
                },
            )
        }

        item(key = "footer") {
            Text(
                "拾厘记账 v1.0 · 复式零和本地账本",
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkTertiary,
                modifier = Modifier.fillMaxWidth().padding(vertical = FolioSpacing.xs),
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun queryDisplayName(context: android.content.Context, uri: Uri): String {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) cursor.getString(idx)?.takeIf { it.isNotBlank() }?.let { return it }
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "bill_import"
}

@Composable
private fun ThemePreviewCard(
    mode: ThemeMode,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    val outerShape = RoundedCornerShape(FolioRadii.control)
    val innerShape = RoundedCornerShape(FolioRadii.tag)
    val (phoneBg, cardBg, accentBar) = when (mode) {
        ThemeMode.LIGHT -> Triple(LightFolioColors.canvas, LightFolioColors.surface, LightFolioColors.accent)
        ThemeMode.DARK -> Triple(DarkFolioColors.canvas, DarkFolioColors.surface, DarkFolioColors.accent)
        ThemeMode.SYSTEM -> Triple(LightFolioColors.surfaceSubtle, DarkFolioColors.surface, colors.accent)
    }
    Column(
        modifier = modifier
            .clip(outerShape)
            .background(if (selected) colors.accentSoft else colors.surfaceSubtle)
            .then(if (selected) Modifier.border(0.5.dp, colors.accent.copy(alpha = 0.5f), outerShape) else Modifier)
            .pressScaleClickable(pressedScale = 0.96f, haptic = FolioHaptic.TICK, onClick = onClick)
            .padding(FolioSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .height(74.dp)
                .clip(innerShape)
                .background(phoneBg)
                .border(0.5.dp, colors.hairline, innerShape)
                .padding(6.dp),
            Arrangement.spacedBy(5.dp),
        ) {
            Box(Modifier.fillMaxWidth().height(22.dp).clip(RoundedCornerShape(4.dp)).background(cardBg)) {
                Box(Modifier.align(Alignment.CenterStart).padding(start = 5.dp).width(22.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(accentBar))
            }
            Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(4.dp)).background(cardBg))
            Box(Modifier.fillMaxWidth(0.72f).height(12.dp).clip(RoundedCornerShape(4.dp)).background(cardBg))
        }
        Text(
            mode.label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
            color = if (selected) colors.accent else colors.inkSecondary,
            maxLines = 1,
        )
    }
}

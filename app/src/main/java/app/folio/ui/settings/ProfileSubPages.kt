package app.folio.ui.settings

import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.folio.core.ledger.ai.AiConfig
import app.folio.core.ledger.ai.AiConnectionResult
import app.folio.data.backup.BackupPreviewInfo
import app.folio.data.backup.BackupSnapshot
import app.folio.data.backup.LocalSafetyBackupInfo
import app.folio.data.backup.LocalSafetyRestoreOutcome
import app.folio.data.prefs.ThemeMode
import app.folio.feature.ai.data.AiStoredState
import app.folio.feature.ai.ui.AiSettingsCard
import app.folio.ui.components.FolioCard
import app.folio.ui.components.FolioHaptic
import app.folio.ui.components.HeaderIconButton
import app.folio.ui.components.pressScaleClickable
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.DarkFolioColors
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.LightFolioColors
import app.folio.ui.theme.LocalFolioColors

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
    onSaveAiConfig: (AiConfig) -> Result<Unit>,
    onTestAiConnection: suspend (AiConfig) -> AiConnectionResult,
    onExportPlainCsv: suspend () -> ByteArray,
    onExportPlainJson: suspend () -> ByteArray,
    onStartBillImport: (fileName: String, bytes: ByteArray) -> Unit,
    onExportEncrypted: suspend (String) -> ByteArray,
    onPreviewPlainJson: (ByteArray) -> BackupPreviewInfo,
    onPreviewEncrypted: (ByteArray, String) -> BackupPreviewInfo,
    onApplyBackupSnapshot: suspend (BackupSnapshot, String) -> Unit,
    onListLocalSafetyBackups: suspend () -> List<LocalSafetyBackupInfo>,
    onPreviewLocalSafetyBackup: suspend (String) -> BackupPreviewInfo,
    onRestoreLocalSafetyBackup: suspend (String) -> Result<LocalSafetyRestoreOutcome>,
    onLocalSafetyRestored: () -> Unit = {},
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
                onListLocalSafetyBackups = onListLocalSafetyBackups,
                onPreviewLocalSafetyBackup = onPreviewLocalSafetyBackup,
                onRestoreLocalSafetyBackup = onRestoreLocalSafetyBackup,
                onLocalSafetyRestored = onLocalSafetyRestored,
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

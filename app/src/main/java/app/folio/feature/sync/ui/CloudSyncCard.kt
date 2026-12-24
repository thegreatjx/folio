package app.folio.feature.sync.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.folio.feature.sync.data.CloudSyncStoredState
import app.folio.ui.components.FolioCard
import app.folio.ui.components.FolioHaptic
import app.folio.ui.components.HairlineDivider
import app.folio.ui.components.PrimaryActionButton
import app.folio.ui.components.pressScaleClickable
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun CloudSyncCard(
    syncState: CloudSyncStoredState,
    onOpenSettings: () -> Unit,
    onBackupNow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    val cfg = syncState.config
    val modeBadgeText = if (cfg.encryptionEnabled) "端到端加密" else "明文快照"
    val modeBadgeBg = if (cfg.encryptionEnabled) colors.incomeSoft else colors.warningSoft
    val modeBadgeFg = if (cfg.encryptionEnabled) colors.income else colors.warning

    FolioCard(modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(FolioSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.md),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
                ) {
                    Icon(FolioIcons.Cloud, null, Modifier.size(19.dp), colors.accent)
                    Text("云端快照同步", style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(FolioRadii.tag))
                        .background(modeBadgeBg)
                        .padding(horizontal = FolioSpacing.sm, vertical = 3.dp),
                ) {
                    Text(
                        modeBadgeText,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = modeBadgeFg,
                    )
                }
            }

            Text(
                if (cfg.isConfigured) {
                    "${cfg.activeProtocolLabel} · ${cfg.remoteHostSummary}"
                } else {
                    "支持 WebDAV 与腾讯云 COS / 阿里云 OSS / R2 等通用 S3，建议开启端到端加密保护账目隐私。"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            syncState.storageError?.let { msg ->
                Text(
                    msg,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.danger,
                )
            }
            syncState.lastSyncAt?.let { ts ->
                Text(
                    "上次成功同步：${formatSyncTime(ts)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                    color = colors.inkTertiary,
                )
            }
            syncState.lastSyncMessage?.takeIf { syncState.lastSyncIsError }?.let { msg ->
                Text(
                    msg,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.danger,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.md)) {
                PrimaryActionButton(
                    label = if (syncState.isSyncing) "同步中…" else if (cfg.isConfigured) "立即备份" else "配置云同步",
                    icon = if (syncState.isSyncing) null else if (cfg.isConfigured) FolioIcons.CloudUp else FolioIcons.Sliders,
                    height = 46.dp,
                    cornerRadius = FolioRadii.control,
                    enabled = !syncState.isSyncing,
                    onClick = if (cfg.isConfigured) onBackupNow else onOpenSettings,
                    modifier = Modifier.weight(1f),
                )
                if (cfg.isConfigured) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .clip(RoundedCornerShape(FolioRadii.control))
                            .background(colors.surfaceSubtle)
                            .pressScaleClickable(pressedScale = 0.965f, haptic = FolioHaptic.TICK, onClick = onOpenSettings),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (syncState.isSyncing) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = colors.accent)
                        } else {
                            Icon(FolioIcons.Sliders, null, Modifier.size(16.dp), colors.inkPrimary)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "同步设置",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.inkPrimary,
                            )
                        }
                    }
                }
            }
        }

        if (cfg.isConfigured) {
            HairlineDivider(startIndent = FolioSpacing.xl)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .pressScaleClickable(pressedScale = 0.985f, haptic = FolioHaptic.TICK, onClick = onOpenSettings)
                    .padding(horizontal = FolioSpacing.xl, vertical = FolioSpacing.md),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (cfg.autoSyncEnabled) "已开启记账后静默自动上传" else "当前为手动备份模式",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.inkSecondary,
                )
                Icon(FolioIcons.ChevronRight, null, Modifier.size(16.dp), colors.inkTertiary)
            }
        }
    }
}

internal fun formatSyncTime(epochMillis: Long): String {
    val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    return formatter.format(Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()))
}

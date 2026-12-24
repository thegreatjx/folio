package app.folio.feature.sync.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.folio.core.ledger.sync.CloudProtocol
import app.folio.core.ledger.sync.CloudSyncConfig
import app.folio.core.ledger.sync.CloudSyncPaths
import app.folio.core.ledger.sync.S3Preset
import app.folio.ui.components.FilterPill
import app.folio.ui.components.FolioCard
import app.folio.ui.components.FolioHaptic
import app.folio.ui.components.HairlineDivider
import app.folio.ui.components.LabeledSwitchRow
import app.folio.ui.components.PlaceholderTextField
import app.folio.ui.components.pressScaleClickable
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.LocalFolioColors

@Composable
internal fun ProtocolSelectorCard(
    selected: CloudProtocol,
    onSelect: (CloudProtocol) -> Unit,
) {
    val colors = LocalFolioColors.current
    FolioCard {
        Column(
            modifier = Modifier.fillMaxWidth().padding(FolioSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
        ) {
            Text("同步协议", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.sm)) {
                CloudProtocol.entries.forEach { proto ->
                    val active = selected == proto
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(FolioRadii.control))
                            .background(if (active) colors.accentSoft else colors.surfaceSubtle)
                            .pressScaleClickable(pressedScale = 0.97f, haptic = FolioHaptic.TICK) { onSelect(proto) }
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            proto.label,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            color = if (active) colors.onAccentSoft else colors.inkSecondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun WebDavConfigSection(
    draft: CloudSyncConfig,
    onUpdate: (CloudSyncConfig) -> Unit,
) {
    val colors = LocalFolioColors.current
    FolioCard {
        Column(
            modifier = Modifier.fillMaxWidth().padding(FolioSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.md),
        ) {
            Text("WebDAV 服务器配置", style = MaterialTheme.typography.titleSmall, color = colors.inkPrimary)
            Text(
                "兼容坚果云、Nextcloud、Alist 等标准 WebDAV 网盘；坚果云请使用「应用密码」。",
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkSecondary,
            )
            SyncInputField(
                label = "服务器地址",
                value = draft.webDavUrl,
                placeholder = "https://dav.jianguoyun.com/dav/",
                onValueChange = { onUpdate(draft.copy(webDavUrl = it)) },
            )
            SyncInputField(
                label = "账号 / 邮箱",
                value = draft.webDavUsername,
                placeholder = "name@example.com",
                onValueChange = { onUpdate(draft.copy(webDavUsername = it)) },
            )
            SyncInputField(
                label = "应用密码",
                value = draft.webDavPassword,
                placeholder = "仅加密保存在本地设备",
                isSecret = true,
                onValueChange = { onUpdate(draft.copy(webDavPassword = it)) },
            )
            SyncInputField(
                label = "远端目录前缀",
                value = draft.remotePrefix,
                placeholder = CloudSyncConfig.DEFAULT_PREFIX,
                onValueChange = { onUpdate(draft.copy(remotePrefix = it)) },
            )
        }
    }
}

@Composable
internal fun S3ConfigSection(
    draft: CloudSyncConfig,
    onUpdate: (CloudSyncConfig) -> Unit,
) {
    val colors = LocalFolioColors.current
    FolioCard {
        Column(
            modifier = Modifier.fillMaxWidth().padding(FolioSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.md),
        ) {
            Text("对象存储（S3 V4 兼容）", style = MaterialTheme.typography.titleSmall, color = colors.inkPrimary)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
            ) {
                S3Preset.entries.forEach { preset ->
                    FilterPill(
                        label = preset.label,
                        selected = draft.s3Preset == preset,
                        onClick = {
                            val usePresetRegion = draft.s3Region.isBlank() ||
                                S3Preset.entries.any { it.defaultRegionHint == draft.s3Region }
                            onUpdate(
                                draft.copy(
                                    s3Preset = preset,
                                    s3PathStyle = preset.defaultPathStyle,
                                    s3Region = if (usePresetRegion) preset.defaultRegionHint else draft.s3Region,
                                ),
                            )
                        },
                    )
                }
            }
            SyncInputField(
                label = "Endpoint 域名",
                value = draft.s3Endpoint,
                placeholder = draft.s3Preset.defaultEndpointHint,
                onValueChange = { onUpdate(draft.copy(s3Endpoint = it)) },
            )
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.md)) {
                SyncInputField(
                    label = "Region 地域",
                    value = draft.s3Region,
                    placeholder = draft.s3Preset.defaultRegionHint,
                    onValueChange = { onUpdate(draft.copy(s3Region = it)) },
                    modifier = Modifier.weight(0.45f),
                )
                SyncInputField(
                    label = "Bucket 桶名",
                    value = draft.s3Bucket,
                    placeholder = "shili-1250000000",
                    onValueChange = { onUpdate(draft.copy(s3Bucket = it)) },
                    modifier = Modifier.weight(0.55f),
                )
            }
            SyncInputField(
                label = "AccessKeyId（COS 为 SecretId）",
                value = draft.s3AccessKeyId,
                placeholder = "建议使用仅授权该 Bucket 的子密钥",
                isSecret = true,
                onValueChange = { onUpdate(draft.copy(s3AccessKeyId = it)) },
            )
            SyncInputField(
                label = "SecretAccessKey（COS 为 SecretKey）",
                value = draft.s3SecretAccessKey,
                placeholder = "仅加密保存在本地设备",
                isSecret = true,
                onValueChange = { onUpdate(draft.copy(s3SecretAccessKey = it)) },
            )
            SyncInputField(
                label = "对象前缀路径",
                value = draft.remotePrefix,
                placeholder = CloudSyncConfig.DEFAULT_PREFIX,
                onValueChange = { onUpdate(draft.copy(remotePrefix = it)) },
            )
        }
        HairlineDivider(startIndent = FolioSpacing.xl)
        LabeledSwitchRow(
            title = "Path-Style 路径风格",
            subtitle = "腾讯云 COS / 阿里云 OSS 请保持关闭；MinIO 等自建服务按需开启",
            checked = draft.s3PathStyle,
            onCheckedChange = { onUpdate(draft.copy(s3PathStyle = it)) },
        )
    }
}

@Composable
internal fun SyncPolicySection(
    draft: CloudSyncConfig,
    onUpdate: (CloudSyncConfig) -> Unit,
) {
    val colors = LocalFolioColors.current
    val targetPath = CloudSyncPaths.latestPath(draft.normalizedPrefix, draft.encryptionEnabled)

    FolioCard {
        LabeledSwitchRow(
            title = "记账后自动静默上传",
            subtitle = "联网状态下新增或修改账单后防抖 4 秒自动同步",
            checked = draft.autoSyncEnabled,
            onCheckedChange = { onUpdate(draft.copy(autoSyncEnabled = it)) },
            icon = FolioIcons.CloudUp,
        )
        HairlineDivider(startIndent = 46.dp)
        LabeledSwitchRow(
            title = "端到端加密同步（默认关闭）",
            subtitle = "关闭时上传明文 ZIP 快照；开启后使用 AES-256-GCM 加密",
            checked = draft.encryptionEnabled,
            onCheckedChange = { onUpdate(draft.copy(encryptionEnabled = it)) },
            icon = FolioIcons.ShieldCheck,
        )
        AnimatedVisibility(
            visible = draft.encryptionEnabled,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = FolioSpacing.xl, end = FolioSpacing.xl, bottom = FolioSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(FolioRadii.control))
                        .background(colors.warningSoft)
                        .padding(horizontal = FolioSpacing.md, vertical = FolioSpacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(FolioIcons.Lock, null, Modifier.size(16.dp), colors.warning)
                    Text(
                        "忘记口令将无法恢复云端密文，请务必妥善保存。",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = colors.warning,
                    )
                }
                SyncInputField(
                    label = "加密口令（至少 ${CloudSyncConfig.MIN_PASSPHRASE_LEN} 位）",
                    value = draft.encryptionPassphrase,
                    placeholder = "用于 AES-256-GCM 加解密",
                    isSecret = true,
                    onValueChange = { onUpdate(draft.copy(encryptionPassphrase = it)) },
                )
            }
        }
        HairlineDivider(startIndent = FolioSpacing.xl)
        Text(
            "快照路径：$targetPath 及秒级不可变 history 快照",
            style = MaterialTheme.typography.labelSmall,
            color = colors.inkTertiary,
            modifier = Modifier.padding(horizontal = FolioSpacing.xl, vertical = FolioSpacing.md),
        )
    }
}

@Composable
internal fun SyncInputField(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    isSecret: Boolean = false,
) {
    val colors = LocalFolioColors.current
    var reveal by remember { mutableStateOf(false) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(FolioRadii.control))
                .background(colors.surfaceSubtle)
                .padding(horizontal = FolioSpacing.md, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlaceholderTextField(
                value = value,
                onValueChange = onValueChange,
                placeholder = placeholder,
                textStyle = MaterialTheme.typography.bodyMedium,
                visualTransformation = if (isSecret && !reveal) PasswordVisualTransformation() else VisualTransformation.None,
                modifier = Modifier.weight(1f),
            )
            if (isSecret) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .pressScaleClickable(pressedScale = 0.95f, haptic = FolioHaptic.TICK) { reveal = !reveal },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (reveal) FolioIcons.EyeOff else FolioIcons.Eye,
                        contentDescription = if (reveal) "隐藏" else "显示",
                        tint = colors.inkTertiary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

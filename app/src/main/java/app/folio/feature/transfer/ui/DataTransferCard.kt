package app.folio.feature.transfer.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.unit.dp
import app.folio.ui.components.FolioCard
import app.folio.ui.components.FolioHaptic
import app.folio.ui.components.HairlineDivider
import app.folio.ui.components.PlaceholderTextField
import app.folio.ui.components.PrimaryActionButton
import app.folio.ui.components.pressScaleClickable
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.LocalFolioColors

@Composable
fun DataTransferCard(
    statusText: String?,
    isError: Boolean,
    onExportCsv: () -> Unit,
    onExportJson: () -> Unit,
    onPickImportFile: () -> Unit,
    onExportEncrypted: (String) -> Unit,
    onImportEncrypted: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    var showEncrypted by remember { mutableStateOf(false) }
    var passphrase by remember { mutableStateOf("") }

    FolioCard(modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(FolioSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.md),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
            ) {
                Icon(FolioIcons.Export, null, Modifier.size(19.dp), colors.accent)
                Text("数据导出与账单迁移", style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
            }
            Text(
                "默认明文导出，Excel / WPS 可直接打开；也支持随时从其他记账软件批量迁移。",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkSecondary,
            )
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.md)) {
                PrimaryActionButton(
                    label = "导出 CSV",
                    icon = FolioIcons.Export,
                    height = 46.dp,
                    cornerRadius = FolioRadii.control,
                    onClick = onExportCsv,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(FolioRadii.control))
                        .background(colors.surfaceSubtle)
                        .pressScaleClickable(pressedScale = 0.965f, haptic = FolioHaptic.TICK, onClick = onExportJson),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(FolioIcons.Ledger, null, Modifier.size(16.dp), colors.inkPrimary)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "导出 JSON",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.inkPrimary,
                    )
                }
            }
            statusText?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isError) colors.danger else colors.income,
                )
            }
        }

        HairlineDivider(startIndent = FolioSpacing.xl)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pressScaleClickable(pressedScale = 0.985f, haptic = FolioHaptic.TICK, onClick = onPickImportFile)
                .padding(horizontal = FolioSpacing.xl, vertical = FolioSpacing.lg),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md),
            ) {
                Icon(FolioIcons.Import, null, Modifier.size(19.dp), colors.accent)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("导入外部账单", style = MaterialTheme.typography.bodyLarge, color = colors.inkPrimary)
                    Text(
                        "CSV / XLSX / ZIP · 微信、支付宝、一木、钱迹",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkSecondary,
                    )
                }
            }
            Icon(FolioIcons.ChevronRight, null, Modifier.size(16.dp), colors.inkTertiary)
        }

        HairlineDivider(startIndent = FolioSpacing.xl)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pressScaleClickable(pressedScale = 0.985f, haptic = FolioHaptic.TICK) { showEncrypted = !showEncrypted }
                .padding(horizontal = FolioSpacing.xl, vertical = FolioSpacing.md),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md),
            ) {
                Icon(FolioIcons.Lock, null, Modifier.size(17.dp), colors.inkTertiary)
                Text("高级加密备份（可选 · .jzb）", style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
            }
            Icon(
                if (showEncrypted) FolioIcons.ChevronUp else FolioIcons.ChevronDown,
                null,
                Modifier.size(16.dp),
                colors.inkTertiary,
            )
        }

        AnimatedVisibility(
            visible = showEncrypted,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = FolioSpacing.xl, end = FolioSpacing.xl, bottom = FolioSpacing.xl),
                verticalArrangement = Arrangement.spacedBy(FolioSpacing.md),
            ) {
                Text(
                    "使用 AES-256-GCM 加密打包全量账本，仅在需要额外离线口令保护时使用；忘记密码将无法恢复。",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.inkSecondary,
                )
                PlaceholderTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    placeholder = "输入加密/解密密码（至少 6 位）",
                    textStyle = MaterialTheme.typography.bodyLarge,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(FolioRadii.control))
                        .background(colors.surfaceSubtle)
                        .padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
                )
                val ready = passphrase.length >= 6
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.md)) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(FolioRadii.control))
                            .background(if (ready) colors.accentSoft else colors.surfaceSubtle)
                            .pressScaleClickable(enabled = ready, pressedScale = 0.965f, haptic = FolioHaptic.TICK) {
                                onExportEncrypted(passphrase)
                            },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "加密导出",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (ready) colors.onAccentSoft else colors.inkTertiary,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(FolioRadii.control))
                            .background(colors.surfaceSubtle)
                            .pressScaleClickable(enabled = ready, pressedScale = 0.965f, haptic = FolioHaptic.TICK) {
                                onImportEncrypted(passphrase)
                            },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "解密恢复",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (ready) colors.inkPrimary else colors.inkTertiary,
                        )
                    }
                }
            }
        }
    }
}

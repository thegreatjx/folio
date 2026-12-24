package app.folio.feature.ai.ui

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.folio.core.ledger.ai.AiConfig
import app.folio.core.ledger.ai.AiConnectionResult
import app.folio.feature.ai.data.AiStoredState
import app.folio.ui.components.FolioCard
import app.folio.ui.components.FolioHaptic
import app.folio.ui.components.HairlineDivider
import app.folio.ui.components.LabeledSwitchRow
import app.folio.ui.components.PlaceholderTextField
import app.folio.ui.components.PrimaryActionButton
import app.folio.ui.components.pressScaleClickable
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.LocalFolioColors
import kotlinx.coroutines.launch

@Composable
fun AiSettingsCard(
    aiState: AiStoredState,
    onSaveConfig: (AiConfig) -> Result<Unit>,
    onTestConnection: suspend (AiConfig) -> AiConnectionResult,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    val scope = rememberCoroutineScope()
    var baseUrl by remember(aiState.config.baseUrl) { mutableStateOf(aiState.config.baseUrl) }
    var model by remember(aiState.config.model) { mutableStateOf(aiState.config.model) }
    var apiKey by remember(aiState.config.apiKey) { mutableStateOf(aiState.config.apiKey) }
    var enabled by remember(aiState.config.enabled) { mutableStateOf(aiState.config.enabled) }
    var showKey by remember { mutableStateOf(false) }
    var localHint by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    val draft = AiConfig(baseUrl = baseUrl, model = model, apiKey = apiKey, enabled = enabled)
    val configured = aiState.config.isActive
    val badgeBg = if (configured) colors.incomeSoft else colors.surfaceSubtle
    val badgeFg = if (configured) colors.income else colors.inkTertiary
    val badgeText = when {
        !aiState.config.isConfigured -> "纯离线"
        aiState.config.enabled -> "已启用"
        else -> "已停用"
    }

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
                    Icon(FolioIcons.Sparkle, null, Modifier.size(19.dp), colors.accent)
                    Text("AI 智能记账（可选）", style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(FolioRadii.tag))
                        .background(badgeBg)
                        .padding(horizontal = FolioSpacing.sm, vertical = 3.dp),
                ) {
                    Text(
                        badgeText,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = badgeFg,
                    )
                }
            }

            Text(
                "未填 API Key 时 100% 离线运行并隐藏全部 AI 入口；密钥仅加密存于本机，绝不写入数据库或导出文件。",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkSecondary,
            )

            aiState.storageError?.let { storageError ->
                Text(
                    storageError,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.danger,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(FolioRadii.chip))
                        .background(colors.dangerSoft)
                        .padding(horizontal = FolioSpacing.md, vertical = FolioSpacing.sm),
                )
            }

            AiInputRow(
                label = "Base URL",
                value = baseUrl,
                placeholder = AiConfig.DEFAULT_BASE_URL,
                onValueChange = { baseUrl = it; localHint = null },
            )
            AiInputRow(
                label = "模型名称",
                value = model,
                placeholder = AiConfig.DEFAULT_MODEL,
                onValueChange = { model = it; localHint = null },
            )
            AiSecretKeyRow(
                value = apiKey,
                revealed = showKey,
                onToggleReveal = { showKey = !showKey },
                onValueChange = { apiKey = it; localHint = null },
            )

            val feedback = localHint ?: aiState.lastCheckMessage?.let { (aiState.lastCheckOk == true) to it }
            feedback?.let { (ok, msg) ->
                Text(
                    msg,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (ok) colors.income else colors.danger,
                )
            }

            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.md)) {
                PrimaryActionButton(
                    label = "保存配置",
                    height = 44.dp,
                    cornerRadius = FolioRadii.control,
                    onClick = {
                        onSaveConfig(draft)
                            .onSuccess {
                                localHint = true to if (draft.apiKey.isBlank()) "已清空 API Key，回到纯离线模式" else "已加密保存至本机"
                            }
                            .onFailure { err ->
                                localHint = false to ("保存失败：${err.message ?: "无法写入安全存储"}")
                            }
                    },
                    modifier = Modifier.weight(1f),
                )
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(FolioRadii.control))
                        .background(colors.surfaceSubtle)
                        .pressScaleClickable(
                            enabled = !aiState.isChecking,
                            pressedScale = 0.965f,
                            haptic = FolioHaptic.TICK,
                        ) {
                            onSaveConfig(draft)
                                .onSuccess {
                                    localHint = null
                                    scope.launch {
                                        val res = onTestConnection(draft)
                                        localHint = res.ok to res.message
                                    }
                                }
                                .onFailure { err ->
                                    localHint = false to ("保存失败，未执行连通测试：${err.message ?: "无法写入安全存储"}")
                                }
                        },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (aiState.isChecking) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = colors.accent)
                    } else {
                        Icon(FolioIcons.ShieldCheck, null, Modifier.size(16.dp), colors.inkPrimary)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "测试连通性",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.inkPrimary,
                        )
                    }
                }
            }
        }

        HairlineDivider(startIndent = FolioSpacing.xl)
        LabeledSwitchRow(
            title = "智能记账",
            subtitle = "遇到满减、AA 或复杂长句时，自动整理账单草稿供核对",
            checked = enabled,
            onCheckedChange = { on ->
                onSaveConfig(draft.copy(enabled = on))
                    .onSuccess {
                        enabled = on
                        localHint = null
                    }
                    .onFailure { err ->
                        localHint = false to ("开关保存失败，已保持原状态：${err.message ?: "无法写入安全存储"}")
                    }
            },
            icon = FolioIcons.Sparkle,
        )
    }
}

@Composable
private fun AiInputRow(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
) {
    val colors = LocalFolioColors.current
    Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.xs)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
        PlaceholderTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = placeholder,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(FolioRadii.control))
                .background(colors.surfaceSubtle)
                .padding(horizontal = FolioSpacing.md, vertical = 12.dp),
        )
    }
}

@Composable
private fun AiSecretKeyRow(
    value: String,
    revealed: Boolean,
    onToggleReveal: () -> Unit,
    onValueChange: (String) -> Unit,
) {
    val colors = LocalFolioColors.current
    Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.xs)) {
        Text("API Key", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(FolioRadii.control))
                .background(colors.surfaceSubtle)
                .padding(start = FolioSpacing.md, end = FolioSpacing.sm, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
        ) {
            PlaceholderTextField(
                value = value,
                onValueChange = onValueChange,
                placeholder = "sk-...",
                visualTransformation = if (revealed) VisualTransformation.None else PasswordVisualTransformation(),
                modifier = Modifier.weight(1f).padding(vertical = 4.dp),
            )
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(FolioRadii.tag))
                    .pressScaleClickable(haptic = FolioHaptic.TICK, onClick = onToggleReveal),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (revealed) FolioIcons.EyeOff else FolioIcons.Eye,
                    contentDescription = if (revealed) "隐藏密钥" else "显示密钥",
                    modifier = Modifier.size(18.dp),
                    tint = colors.inkSecondary,
                )
            }
        }
    }
}

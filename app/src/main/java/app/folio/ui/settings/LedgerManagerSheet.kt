package app.folio.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.folio.data.repo.LedgerModel
import app.folio.ui.components.FilterPill
import app.folio.ui.components.FolioBottomSheet
import app.folio.ui.components.FolioCard
import app.folio.ui.components.FolioHaptic
import app.folio.ui.components.HairlineDivider
import app.folio.ui.components.PlaceholderTextField
import app.folio.ui.components.PrimaryActionButton
import app.folio.ui.components.SoftActionButton
import app.folio.ui.components.rowPressClickable
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.LocalFolioColors

@Composable
fun LedgerManagerSheet(
    ledgers: List<LedgerModel>,
    activeLedgerId: String,
    onDismiss: () -> Unit,
    onSelectLedger: (String) -> Unit,
    onCreateLedger: (String) -> Unit,
    onRenameLedger: (String, String) -> Unit,
    onDeleteLedger: (String) -> Unit,
) {
    val colors = LocalFolioColors.current
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var renamingTarget by remember { mutableStateOf<LedgerModel?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deletingLedger by remember { mutableStateOf<LedgerModel?>(null) }

    FolioBottomSheet(onDismiss, scrollable = true) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("多账本管理", style = MaterialTheme.typography.headlineSmall, color = colors.inkPrimary)
                Text("各账本的账户、流水与预算彼此独立", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
            }
            FilterPill(
                label = if (creating) "收起" else "新建账本",
                selected = !creating,
                onClick = { creating = !creating; renamingTarget = null },
                leadingIcon = if (creating) null else FolioIcons.Plus,
            )
        }

        if (creating) {
            FolioCard {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(FolioSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(FolioSpacing.md),
                ) {
                    Text("自定义账本名称", style = MaterialTheme.typography.titleSmall, color = colors.inkPrimary)
                    PlaceholderTextField(
                        value = newName,
                        onValueChange = { if (it.length <= 16) newName = it },
                        placeholder = "例如：旅行账本、副业账本、装修账本",
                        textStyle = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(FolioRadii.control))
                            .background(colors.surfaceSubtle)
                            .padding(horizontal = FolioSpacing.md, vertical = FolioSpacing.md),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
                    ) {
                        listOf("旅行账本", "副业账本", "家庭共同", "装修账本", "测试账本").forEach { preset ->
                            FilterPill(preset, newName == preset, { newName = preset })
                        }
                    }
                    PrimaryActionButton(
                        label = "创建并切换",
                        enabled = newName.trim().isNotEmpty(),
                        onClick = {
                            onCreateLedger(newName.trim())
                            newName = ""
                            creating = false
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        renamingTarget?.let { target ->
            FolioCard {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(FolioSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(FolioSpacing.md),
                ) {
                    Text("重命名「${target.name}」", style = MaterialTheme.typography.titleSmall, color = colors.inkPrimary)
                    PlaceholderTextField(
                        value = renameText,
                        onValueChange = { if (it.length <= 16) renameText = it },
                        placeholder = "输入新账本名称",
                        textStyle = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(FolioRadii.control))
                            .background(colors.surfaceSubtle)
                            .padding(horizontal = FolioSpacing.md, vertical = FolioSpacing.md),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                        FilterPill(
                            label = "取消",
                            selected = false,
                            onClick = { renamingTarget = null },
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                        PrimaryActionButton(
                            label = "保存名称",
                            enabled = renameText.trim().isNotEmpty() && renameText.trim() != target.name,
                            onClick = {
                                onRenameLedger(target.id, renameText.trim())
                                renamingTarget = null
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        FolioCard {
            ledgers.forEachIndexed { idx, ledger ->
                val active = ledger.id == activeLedgerId
                if (idx > 0) HairlineDivider(startIndent = 56.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .rowPressClickable(haptic = FolioHaptic.TICK) {
                            if (!active) onSelectLedger(ledger.id)
                            onDismiss()
                        }
                        .padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (active) colors.accentSoft else colors.surfaceSubtle),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (active) FolioIcons.CheckCircle else FolioIcons.Ledger,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = if (active) colors.accent else colors.inkSecondary,
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            ledger.name,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = colors.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            if (active) "当前使用中 · ${ledger.baseCurrency}" else "点击切换 · ${ledger.baseCurrency}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) colors.accent else colors.inkSecondary,
                        )
                    }
                    FilterPill(
                        label = "改名",
                        selected = false,
                        onClick = {
                            creating = false
                            renamingTarget = ledger
                            renameText = ledger.name
                        },
                    )
                    if (ledgers.size > 1) {
                        SoftActionButton(
                            label = "删除",
                            onClick = { deletingLedger = ledger },
                            destructive = true,
                            height = 32.dp,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(FolioSpacing.sm))
    }

    deletingLedger?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingLedger = null },
            title = { Text("确认删除账本「${target.name}」？") },
            text = { Text("该账本下的所有账户、流水与预算将被删除且不可撤销。") },
            confirmButton = {
                TextButton(onClick = { deletingLedger = null; onDeleteLedger(target.id) }) {
                    Text("确认删除", color = colors.danger, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingLedger = null }) { Text("取消") }
            },
            containerColor = colors.surface,
            titleContentColor = colors.inkPrimary,
            textContentColor = colors.inkSecondary,
        )
    }
}

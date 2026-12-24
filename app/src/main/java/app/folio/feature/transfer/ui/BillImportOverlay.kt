package app.folio.feature.transfer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.folio.core.ledger.transfer.BillColumnMapping
import app.folio.core.ledger.transfer.BillImportResult
import app.folio.data.repo.AccountModel
import app.folio.ui.components.FolioCard
import app.folio.ui.components.HeaderIconButton
import app.folio.ui.components.MinimalEmptyState
import app.folio.ui.components.PlaceholderTextField
import app.folio.ui.components.PrimaryActionButton
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.LocalFolioColors

sealed interface BillImportOverlayState {
    data class Loading(val label: String) : BillImportOverlayState
    data class Result(val result: BillImportResult) : BillImportOverlayState
}

@Composable
fun BillImportOverlay(
    overlayState: BillImportOverlayState,
    accounts: List<AccountModel>,
    onDismiss: () -> Unit,
    onRetryPick: () -> Unit,
    onSubmitZipPassword: (String) -> Unit,
    onConfirmMapping: (BillImportResult.NeedsMapping, BillColumnMapping) -> Unit,
    onConfirmImport: (BillImportResult.Ready, Boolean, Boolean) -> Unit,
) {
    BackHandler(enabled = true, onBack = onDismiss)
    val colors = LocalFolioColors.current
    val title = when (overlayState) {
        is BillImportOverlayState.Loading -> "导入账单"
        is BillImportOverlayState.Result -> when (overlayState.result) {
            is BillImportResult.NeedsMapping -> "列字段映射"
            is BillImportResult.NeedsZipPassword -> "加密压缩包"
            is BillImportResult.Ready -> "导入预览"
            is BillImportResult.Failure -> "导入失败"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = FolioSpacing.md),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HeaderIconButton(FolioIcons.Close, onDismiss, "关闭")
            Text(title, style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
            Spacer(Modifier.size(48.dp))
        }

        when (overlayState) {
            is BillImportOverlayState.Loading -> {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(FolioSpacing.md)) {
                        CircularProgressIndicator(color = colors.accent, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                        Text(overlayState.label, style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
                    }
                }
            }
            is BillImportOverlayState.Result -> when (val res = overlayState.result) {
                is BillImportResult.NeedsMapping -> ColumnMappingContent(
                    data = res,
                    onConfirmMapping = { onConfirmMapping(res, it) },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
                is BillImportResult.Ready -> ImportPreviewContent(
                    data = res,
                    accounts = accounts,
                    onConfirmImport = { skipDup, autoZero -> onConfirmImport(res, skipDup, autoZero) },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
                is BillImportResult.NeedsZipPassword -> ZipPasswordContent(
                    data = res,
                    onSubmit = onSubmitZipPassword,
                    onRepick = onRetryPick,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
                is BillImportResult.Failure -> MinimalEmptyState(
                    title = "无法解析该文件",
                    subtitle = res.message,
                    icon = FolioIcons.Receipt,
                    actionLabel = "重新选择文件",
                    onAction = onRetryPick,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ZipPasswordContent(
    data: BillImportResult.NeedsZipPassword,
    onSubmit: (String) -> Unit,
    onRepick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    var password by remember(data) { mutableStateOf("") }

    Column(
        modifier = modifier.padding(horizontal = FolioSpacing.screenHorizontal, vertical = FolioSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(FolioSpacing.lg),
    ) {
        FolioCard {
            Column(
                modifier = Modifier.fillMaxWidth().padding(FolioSpacing.xl),
                verticalArrangement = Arrangement.spacedBy(FolioSpacing.md),
            ) {
                Text(
                    if (data.unsupportedAes) "需先在系统文件管理器解压" else "请输入 ZIP 解压密码",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.inkPrimary,
                )
                Text(
                    data.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (data.wrongPassword || data.unsupportedAes) colors.danger else colors.inkSecondary,
                )
                if (!data.unsupportedAes) {
                    PlaceholderTextField(
                        value = password,
                        onValueChange = { password = it },
                        placeholder = "输入解压密码（如邮件提取码）",
                        textStyle = MaterialTheme.typography.bodyLarge,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(FolioRadii.control))
                            .background(colors.surfaceSubtle)
                            .padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
                    )
                    PrimaryActionButton(
                        label = "解压并解析",
                        enabled = password.isNotEmpty(),
                        onClick = { onSubmit(password) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    PrimaryActionButton(
                        label = "选择已解压的 CSV / XLSX",
                        onClick = onRepick,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

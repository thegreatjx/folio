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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.folio.ui.components.FolioCard
import app.folio.ui.components.FolioHaptic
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
import java.time.LocalDate

@Composable
internal fun DataTransferSubPage(
    onExportPlainCsv: suspend () -> ByteArray,
    onExportPlainJson: suspend () -> ByteArray,
    onStartBillImport: (fileName: String, bytes: ByteArray) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var statusText by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    fun writeUri(uri: Uri?, producer: suspend () -> ByteArray, successMsg: String, failMsg: String) {
        if (uri == null) return
        scope.launch {
            try {
                val bytes = producer()
                writeUriBytes(context, uri, bytes)
                isError = false
                statusText = successMsg
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                isError = true
                statusText = e.message ?: failMsg
            }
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
            try {
                val (name, bytes) = withContext(Dispatchers.IO) {
                    queryDisplayName(context, uri) to readUriBytesLimited(context, uri, MAX_BILL_IMPORT_BYTES)
                }
                isError = false
                statusText = null
                onStartBillImport(name, bytes)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                isError = true
                statusText = e.message ?: "读取文件失败"
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = FolioSpacing.screenHorizontal, vertical = FolioSpacing.md),
        verticalArrangement = Arrangement.spacedBy(FolioSpacing.lg),
    ) {
        statusText?.let { text ->
            item(key = "status") {
                FolioCard {
                    Text(
                        text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isError) LocalFolioColors.current.danger else LocalFolioColors.current.income,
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
                        Icon(FolioIcons.Import, null, Modifier.size(19.dp), LocalFolioColors.current.accent)
                        Text("导入外部账单", style = MaterialTheme.typography.titleMedium, color = LocalFolioColors.current.inkPrimary)
                    }
                    Text(
                        "支持微信、支付宝、钱迹、一木及自定义 CSV / XLSX / ZIP；导入时可勾选自动将涉及账户余额归零。",
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalFolioColors.current.inkSecondary,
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
                        Icon(FolioIcons.Export, null, Modifier.size(19.dp), LocalFolioColors.current.accent)
                        Text("导出当前账本", style = MaterialTheme.typography.titleMedium, color = LocalFolioColors.current.inkPrimary)
                    }
                    Text(
                        "明文 CSV 可直接在 Excel / WPS 打开分析；JSON 包含全量账本结构。",
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalFolioColors.current.inkSecondary,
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
                                .background(LocalFolioColors.current.surfaceSubtle)
                                .pressScaleClickable(pressedScale = 0.965f, haptic = FolioHaptic.TICK) {
                                    exportJsonLauncher.launch("shili_snapshot_${LocalDate.now()}.json")
                                },
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(FolioIcons.Ledger, null, Modifier.size(16.dp), LocalFolioColors.current.inkPrimary)
                            Spacer(Modifier.width(6.dp))
                            Text("导出 JSON", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = LocalFolioColors.current.inkPrimary)
                        }
                    }
                }
            }
        }
    }
}

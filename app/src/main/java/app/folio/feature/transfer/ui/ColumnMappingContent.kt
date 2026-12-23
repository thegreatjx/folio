package app.folio.feature.transfer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.folio.core.ledger.transfer.BillColumnMapping
import app.folio.core.ledger.transfer.BillImportResult
import app.folio.ui.components.FilterPill
import app.folio.ui.components.FolioCard
import app.folio.ui.components.HairlineDivider
import app.folio.ui.components.PrimaryActionButton
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors

@Composable
fun ColumnMappingContent(
    data: BillImportResult.NeedsMapping,
    onConfirmMapping: (BillColumnMapping) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    val colCount = remember(data) {
        maxOf(data.headers.size, data.previewRows.maxOfOrNull { it.size } ?: 0)
    }
    val colLabels = remember(data, colCount) {
        List(colCount) { idx ->
            val raw = data.headers.getOrNull(idx)?.trim().orEmpty()
            if (raw.isEmpty()) "第${idx + 1}列" else raw
        }
    }

    var dateCol by remember(data) { mutableStateOf(data.suggestedMapping?.dateCol ?: if (colCount > 0) 0 else -1) }
    var amountCol by remember(data) { mutableStateOf(data.suggestedMapping?.amountCol ?: if (colCount > 1) 1 else -1) }
    var directionCol by remember(data) { mutableStateOf(data.suggestedMapping?.directionCol) }
    var categoryCol by remember(data) { mutableStateOf(data.suggestedMapping?.categoryCol) }
    var accountCol by remember(data) { mutableStateOf(data.suggestedMapping?.accountCol) }
    var noteCol by remember(data) { mutableStateOf(data.suggestedMapping?.noteCol) }

    val valid = dateCol in 0 until colCount && amountCol in 0 until colCount && dateCol != amountCol

    Column(modifier = modifier) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(
                start = FolioSpacing.screenHorizontal,
                end = FolioSpacing.screenHorizontal,
                top = FolioSpacing.sm,
                bottom = FolioSpacing.xl,
            ),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.lg),
        ) {
            item(key = "hint") {
                Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.xs)) {
                    Text(
                        "未匹配到预设模板，请手动指定对应列",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.inkPrimary,
                    )
                    Text(
                        "${data.fileName} · 共 ${data.totalDataRows} 行数据（以下预览前 ${data.previewRows.size} 行）",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures),
                        color = colors.inkSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            item(key = "preview_table") {
                FolioCard {
                    val hScroll = rememberScrollState()
                    Column(Modifier.fillMaxWidth().horizontalScroll(hScroll).padding(vertical = FolioSpacing.md)) {
                        Row(
                            Modifier.padding(horizontal = FolioSpacing.md),
                            Arrangement.spacedBy(FolioSpacing.sm),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            colLabels.forEachIndexed { idx, label ->
                                val tag = when (idx) {
                                    dateCol -> "日期"
                                    amountCol -> "金额"
                                    directionCol -> "收支"
                                    categoryCol -> "分类"
                                    accountCol -> "账户"
                                    noteCol -> "备注"
                                    else -> null
                                }
                                Column(
                                    modifier = Modifier.width(108.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    if (tag != null) {
                                        Box(
                                            Modifier
                                                .clip(RoundedCornerShape(FolioRadii.tag))
                                                .background(colors.accentSoft)
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                        ) {
                                            Text(tag, style = MaterialTheme.typography.labelSmall, color = colors.onAccentSoft)
                                        }
                                    }
                                    Text(
                                        label,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.inkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        data.previewRows.forEachIndexed { rowIdx, row ->
                            HairlineDivider(Modifier.padding(vertical = FolioSpacing.sm))
                            Row(
                            Modifier.padding(horizontal = FolioSpacing.md),
                            Arrangement.spacedBy(FolioSpacing.sm),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                                colLabels.indices.forEach { colIdx ->
                                    Text(
                                        row.getOrNull(colIdx)?.ifBlank { "—" } ?: "—",
                                        modifier = Modifier.width(108.dp),
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = FolioTabularFeatures),
                                        color = if (rowIdx == 0) colors.inkPrimary else colors.inkSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "selectors") {
                FolioCard {
                    Column(Modifier.fillMaxWidth().padding(vertical = FolioSpacing.sm)) {
                        ColumnSelectorRow("日期 *", colLabels, dateCol, allowSkip = false) { dateCol = it ?: dateCol }
                        HairlineDivider(startIndent = FolioSpacing.lg)
                        ColumnSelectorRow("金额 *", colLabels, amountCol, allowSkip = false) { amountCol = it ?: amountCol }
                        HairlineDivider(startIndent = FolioSpacing.lg)
                        ColumnSelectorRow("收支", colLabels, directionCol, allowSkip = true) { directionCol = it }
                        HairlineDivider(startIndent = FolioSpacing.lg)
                        ColumnSelectorRow("分类", colLabels, categoryCol, allowSkip = true) { categoryCol = it }
                        HairlineDivider(startIndent = FolioSpacing.lg)
                        ColumnSelectorRow("账户", colLabels, accountCol, allowSkip = true) { accountCol = it }
                        HairlineDivider(startIndent = FolioSpacing.lg)
                        ColumnSelectorRow("备注", colLabels, noteCol, allowSkip = true) { noteCol = it }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.canvas)
                .padding(horizontal = FolioSpacing.screenHorizontal, vertical = FolioSpacing.md),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.xs),
        ) {
            if (!valid) {
                Text(
                    "日期列与金额列为必选且不能指向同一列",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.danger,
                )
            }
            PrimaryActionButton(
                label = "下一步：生成导入预览",
                enabled = valid,
                onClick = {
                    onConfirmMapping(
                        BillColumnMapping(
                            headerRowIndex = data.table.headerRowIndex,
                            dateCol = dateCol,
                            amountCol = amountCol,
                            directionCol = directionCol,
                            categoryCol = categoryCol,
                            accountCol = accountCol,
                            noteCol = noteCol,
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ColumnSelectorRow(
    fieldLabel: String,
    columns: List<String>,
    selectedCol: Int?,
    allowSkip: Boolean,
    onSelect: (Int?) -> Unit,
) {
    val colors = LocalFolioColors.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = FolioSpacing.md),
        verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
    ) {
        Text(
            fieldLabel,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = colors.inkPrimary,
            modifier = Modifier.padding(horizontal = FolioSpacing.lg),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = FolioSpacing.lg),
            horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (allowSkip) {
                FilterPill(
                    label = "留空",
                    selected = selectedCol == null,
                    onClick = { onSelect(null) },
                )
            }
            columns.forEachIndexed { idx, label ->
                FilterPill(
                    label = label.take(10),
                    selected = selectedCol == idx,
                    onClick = { onSelect(idx) },
                )
            }
        }
    }
}

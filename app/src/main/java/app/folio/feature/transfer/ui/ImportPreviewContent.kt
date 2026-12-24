package app.folio.feature.transfer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.transfer.BillImportResult
import app.folio.core.ledger.transfer.ImportedTxDirection
import app.folio.core.ledger.transfer.ParsedImportRow
import app.folio.data.repo.AccountModel
import app.folio.ui.components.AmountText
import app.folio.ui.components.CategoryBadge
import app.folio.ui.components.FolioCard
import app.folio.ui.components.HairlineDivider
import app.folio.ui.components.HeroSurfaceCard
import app.folio.ui.components.LabeledSwitchRow
import app.folio.ui.components.PrimaryActionButton
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val previewDateFmt = DateTimeFormatter.ofPattern("MM-dd HH:mm")

@Composable
fun ImportPreviewContent(
    data: BillImportResult.Ready,
    accounts: List<AccountModel>,
    onConfirmImport: (skipDuplicates: Boolean, autoZeroBalance: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    var skipDuplicates by remember(data) { mutableStateOf(true) }
    var autoZeroBalance by remember(data) { mutableStateOf(false) }
    val accountMap = remember(accounts) { accounts.associateBy { it.id } }
    val targetCount = if (skipDuplicates) data.importableCount else data.rows.count { it.direction != ImportedTxDirection.IGNORE }
    val unbuildableCount = remember(data) {
        data.rows.count { it.direction == ImportedTxDirection.IGNORE }
    }
    val sampleRows = remember(data) { data.rows.take(12) }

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
            item(key = "template_tag") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
                ) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(FolioRadii.tag))
                            .background(colors.accentSoft)
                            .padding(horizontal = FolioSpacing.sm, vertical = FolioSpacing.xs),
                    ) {
                        Text(
                            "已识别：${data.template.displayName}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onAccentSoft,
                        )
                    }
                    Text(
                        data.fileName,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            item(key = "summary_hero") {
                HeroSurfaceCard {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = FolioSpacing.xl),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatCell("识别总笔数", "${data.totalParsed}", colors.inkPrimary, Modifier.weight(1f))
                        Box(Modifier.width(0.5.dp).height(34.dp).background(colors.hairline))
                        StatCell("本次待导入", "$targetCount", colors.accent, Modifier.weight(1f))
                        Box(Modifier.width(0.5.dp).height(34.dp).background(colors.hairline))
                        StatCell("去重跳过", "${data.duplicateCount}", if (data.duplicateCount > 0) colors.warning else colors.inkSecondary, Modifier.weight(1f))
                    }
                    if (data.skippedCount > 0) {
                        HairlineDivider(startIndent = FolioSpacing.xl)
                        val invalidCount = (data.skippedCount - unbuildableCount).coerceAtLeast(0)
                        val ignoredDetail = buildString {
                            if (invalidCount > 0) append("表头/无效/已关闭 $invalidCount 行")
                            if (unbuildableCount > 0) {
                                if (invalidCount > 0) append("，")
                                append("缺少匹配账户、分类或转账目标 $unbuildableCount 笔")
                            }
                        }.ifEmpty { "表头/无效/已关闭交易" }
                        Text(
                            "已忽略 $ignoredDetail",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                            color = colors.inkTertiary,
                            modifier = Modifier.padding(horizontal = FolioSpacing.xl, vertical = FolioSpacing.md),
                        )
                    }
                }
            }

            item(key = "import_options") {
                FolioCard {
                    if (data.duplicateCount > 0) {
                        LabeledSwitchRow(
                            title = "跳过重复记录",
                            subtitle = "自动识别并跳过已导入的重复账单",
                            checked = skipDuplicates,
                            onCheckedChange = { skipDuplicates = it },
                            icon = FolioIcons.CheckCircle,
                        )
                        HairlineDivider(startIndent = 46.dp)
                    }
                    LabeledSwitchRow(
                        title = "导入后将涉及账户余额归零",
                        subtitle = "自动将涉及账户余额调整为 ¥0.00（不计入收支），方便之后直接填入真实余额",
                        checked = autoZeroBalance,
                        onCheckedChange = { autoZeroBalance = it },
                        icon = FolioIcons.Sliders,
                    )
                }
            }

            item(key = "samples") {
                Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                    Text(
                        "样例预览（前 ${sampleRows.size} 条）",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.inkSecondary,
                        modifier = Modifier.padding(horizontal = FolioSpacing.xs),
                    )
                    FolioCard {
                        sampleRows.forEachIndexed { idx, row ->
                            if (idx > 0) HairlineDivider(startIndent = 64.dp)
                            PreviewTxRow(row, accountMap, skipDuplicates)
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.canvas)
                .padding(horizontal = FolioSpacing.screenHorizontal, vertical = FolioSpacing.md),
        ) {
            PrimaryActionButton(
                label = if (targetCount > 0) "确认导入 $targetCount 笔账单" else "没有可导入的新账单",
                enabled = targetCount > 0,
                onClick = { onConfirmImport(skipDuplicates, autoZeroBalance) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun StatCell(label: String, value: String, valueColor: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    val colors = LocalFolioColors.current
    Column(modifier, Arrangement.spacedBy(FolioSpacing.xs), Alignment.CenterHorizontally) {
        Text(
            value,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = FolioTabularFeatures,
            ),
            color = valueColor,
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
    }
}

@Composable
private fun PreviewTxRow(
    row: ParsedImportRow,
    accountMap: Map<String, AccountModel>,
    skipDuplicates: Boolean,
) {
    val colors = LocalFolioColors.current
    val catAcc = row.matchedCategoryId?.let { accountMap[it] }
    val fromAcc = row.matchedAccountId?.let { accountMap[it] }
    val iconKey = when (row.direction) {
        ImportedTxDirection.TRANSFER -> "arrows_left_right"
        ImportedTxDirection.REFUND -> "arrow_u_up_left"
        else -> catAcc?.iconKey ?: "dots_three"
    }
    val title = row.payee?.takeIf { it.isNotBlank() }
        ?: row.note?.takeIf { it.isNotBlank() }
        ?: row.matchedCategoryName
        ?: row.direction.label
    val dateStr = remember(row.occurredAt) {
        Instant.ofEpochMilli(row.occurredAt).atZone(ZoneId.systemDefault()).format(previewDateFmt)
    }
    val sub = listOfNotNull(
        dateStr,
        row.matchedCategoryName ?: row.direction.label,
        fromAcc?.name,
    ).joinToString(" · ")
    val amountColor = when {
        row.isDuplicate && skipDuplicates -> colors.inkTertiary
        row.direction == ImportedTxDirection.INCOME || row.direction == ImportedTxDirection.REFUND -> colors.income
        row.direction == ImportedTxDirection.TRANSFER -> colors.transfer
        else -> colors.inkPrimary
    }
    val displayAmount = if (row.direction == ImportedTxDirection.EXPENSE) -row.amount else row.amount

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md),
    ) {
        CategoryBadge(iconKey = iconKey, size = 36.dp, iconSize = 18.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.xs)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (row.isDuplicate && skipDuplicates) colors.inkTertiary else colors.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (row.isDuplicate) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(FolioRadii.tag))
                            .background(colors.warningSoft)
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    ) {
                        Text("重复", style = MaterialTheme.typography.labelSmall, color = colors.warning)
                    }
                }
            }
            Text(sub, style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        AmountText(
            money = displayAmount,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = amountColor,
            showSign = row.direction == ImportedTxDirection.INCOME || row.direction == ImportedTxDirection.REFUND,
            masked = false,
        )
    }
}

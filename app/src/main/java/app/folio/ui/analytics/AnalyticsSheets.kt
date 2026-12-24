package app.folio.ui.analytics

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.folio.core.ledger.CategorySlice
import app.folio.data.repo.TransactionItem
import app.folio.ui.components.*
import app.folio.ui.home.TransactionRow
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import java.time.LocalDate

@Composable
internal fun CategoryDrilldownSheet(
    slice: CategorySlice,
    transactions: List<TransactionItem>,
    masked: Boolean,
    onDismiss: () -> Unit,
    onClickTx: (TransactionItem) -> Unit,
) {
    val colors = LocalFolioColors.current
    FolioBottomSheet(onDismiss) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md)) {
                CategoryBadge(slice.iconKey, size = 38.dp, iconSize = 18.dp)
                Column {
                    Text(slice.categoryName, style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                    Text("${transactions.size} 笔 · 占比 ${slice.percentInt}%", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
                }
            }
            AmountText(slice.amount, style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary, masked = masked)
        }
        if (transactions.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), Alignment.Center) {
                Text("该分类暂无明细", style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
            }
        } else {
            FolioCard {
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    itemsIndexed(transactions, key = { _, tx -> tx.id }, contentType = { _, _ -> "tx_row" }) { idx, tx ->
                        TransactionRow(tx, masked, onClick = { onClickTx(tx) })
                        if (idx < transactions.lastIndex) HairlineDivider(startIndent = ANALYTICS_DIVIDER_INDENT)
                    }
                }
            }
        }
        Spacer(Modifier.height(FolioSpacing.md))
    }
}

@Composable
internal fun CustomRangeSheet(onDismiss: () -> Unit, onPickRange: (LocalDate, LocalDate) -> Unit) {
    val colors = LocalFolioColors.current
    val today = remember { LocalDate.now() }
    val presets = remember(today) {
        val qStart = LocalDate.of(today.year, ((today.monthValue - 1) / 3) * 3 + 1, 1)
        listOf(
            Triple("近 7 天", today.minusDays(6), today),
            Triple("近 30 天", today.minusDays(29), today),
            Triple("近 90 天", today.minusDays(89), today),
            Triple("本季度", qStart, today),
            Triple("上季度", qStart.minusMonths(3), qStart.minusDays(1)),
            Triple("今年以来", LocalDate.of(today.year, 1, 1), today),
        )
    }
    FolioBottomSheet(onDismiss) {
        Text("选择统计时间区间", style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
        FolioCard {
            presets.forEachIndexed { idx, (label, start, end) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .pressScaleClickable(pressedScale = 0.985f, haptic = FolioHaptic.TICK) { onPickRange(start, end) }
                        .padding(horizontal = FolioSpacing.lg, vertical = 14.dp),
                    Arrangement.SpaceBetween,
                    Alignment.CenterVertically,
                ) {
                    Text(label, style = MaterialTheme.typography.bodyLarge, color = colors.inkPrimary)
                    Text(
                        "${start.year}/${start.monthValue}/${start.dayOfMonth} - ${end.monthValue}/${end.dayOfMonth}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures),
                        color = colors.inkTertiary,
                    )
                }
                if (idx < presets.lastIndex) HairlineDivider(startIndent = FolioSpacing.lg)
            }
        }
        Spacer(Modifier.height(FolioSpacing.md))
    }
}

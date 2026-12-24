package app.folio.ui.analytics

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.folio.core.ledger.Money
import app.folio.data.repo.TransactionItem
import app.folio.ui.components.*
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors

@Composable
internal fun TopExpensesCard(items: List<Pair<TransactionItem, Money>>, masked: Boolean, onClickTx: (TransactionItem) -> Unit) {
    val colors = LocalFolioColors.current
    FolioCard {
        Row(Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.xl, vertical = FolioSpacing.lg), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("大额消费排行", style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
            Text("Top ${items.size}", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
        }
        HairlineDivider()
        items.forEachIndexed { idx, (tx, _) ->
            Row(
                Modifier.fillMaxWidth().rowPressClickable(onClick = { onClickTx(tx) }).padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
                Arrangement.spacedBy(FolioSpacing.md),
                Alignment.CenterVertically,
            ) {
                Text("${idx + 1}", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = FolioTabularFeatures), color = if (idx < 3) colors.accent else colors.inkTertiary, modifier = Modifier.width(18.dp), textAlign = TextAlign.Center)
                CategoryBadge(tx.iconKey, size = 36.dp, iconSize = 17.dp, tintKey = tx.effectiveCategoryTintKey)
                Column(Modifier.weight(1f)) {
                    Text(tx.title, style = MaterialTheme.typography.bodyLarge, color = colors.inkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${tx.localDate.monthValue}月${tx.localDate.dayOfMonth}日 · ${tx.subtitle}", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                AmountText(tx.displayAmount, style = MaterialTheme.typography.titleSmall, color = colors.inkPrimary, masked = masked)
            }
            if (idx < items.lastIndex) HairlineDivider(startIndent = 82.dp)
        }
    }
}

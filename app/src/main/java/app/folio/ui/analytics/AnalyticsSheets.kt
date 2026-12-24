package app.folio.ui.analytics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.CategorySlice
import app.folio.core.ledger.Money
import app.folio.data.repo.TransactionItem
import app.folio.ui.components.*
import app.folio.ui.home.TransactionRow
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import java.time.LocalDate
import kotlin.math.roundToInt

private const val DIRECT_CATEGORY_BUCKET = "__direct__"

private data class SubcategoryBreakdownItem(
    val key: String,
    val label: String,
    val iconKey: String,
    val amountMinor: Long,
)

private fun subBucketKeyOf(accountId: String, rootCategoryId: String, isMergedOther: Boolean): String =
    if (!isMergedOther && accountId != rootCategoryId) accountId else DIRECT_CATEGORY_BUCKET

private fun subShadeColor(base: Color, index: Int, isDark: Boolean): Color {
    val steps = if (isDark) {
        listOf(0.0f, 0.32f, 0.12f, 0.48f, 0.22f, 0.60f, 0.38f, 0.68f)
    } else {
        listOf(0.0f, 0.38f, 0.16f, 0.56f, 0.28f, 0.68f, 0.46f, 0.78f)
    }
    val target = if (isDark) Color(0xFF101D32) else Color.White
    val t = steps[index.coerceIn(0, steps.lastIndex)]
    return Color(
        red = base.red + (target.red - base.red) * t,
        green = base.green + (target.green - base.green) * t,
        blue = base.blue + (target.blue - base.blue) * t,
        alpha = 1f,
    )
}

@Composable
internal fun CategoryDrilldownSheet(
    slice: CategorySlice,
    transactions: List<TransactionItem>,
    targetIds: Set<String>,
    isIncome: Boolean,
    masked: Boolean,
    onDismiss: () -> Unit,
    onClickTx: (TransactionItem) -> Unit,
) {
    val colors = LocalFolioColors.current
    var selectedSubKey by remember(slice.categoryId) { mutableStateOf<String?>(null) }
    val accountType = if (isIncome) AccountType.INCOME else AccountType.EXPENSE
    val subItems = remember(slice.categoryId, slice.isMergedOther, targetIds, accountType, transactions) {
        val totals = linkedMapOf<String, Long>()
        val labels = mutableMapOf<String, String>()
        val icons = mutableMapOf<String, String>()
        transactions.forEach { tx ->
            tx.postings.forEach { p ->
                if (p.accountId !in targetIds || p.accountType != accountType) return@forEach
                val key = subBucketKeyOf(p.accountId, slice.categoryId, slice.isMergedOther)
                val signedMinor = if (isIncome) -p.amount.minor else p.amount.minor
                totals[key] = (totals[key] ?: 0L) + signedMinor
                labels.putIfAbsent(key, p.accountName)
                icons.putIfAbsent(key, p.iconKey)
            }
        }
        totals.filterValues { it != 0L }.map { (key, minor) ->
            val isDirect = key == DIRECT_CATEGORY_BUCKET
            SubcategoryBreakdownItem(
                key = key,
                label = if (isDirect) "${slice.categoryName}（未细分）" else (labels[key] ?: slice.categoryName),
                iconKey = if (isDirect) slice.iconKey else (icons[key] ?: slice.iconKey),
                amountMinor = minor,
            )
        }.sortedByDescending { it.amountMinor }
    }
    val totalSubMinor = subItems.sumOf { it.amountMinor.coerceAtLeast(0L) }.coerceAtLeast(1L)
    val totalNetMinor = subItems.sumOf { it.amountMinor }
    val hasSubTransactions = !slice.isMergedOther && subItems.any { it.key != DIRECT_CATEGORY_BUCKET }
    val baseColor = colors.categoryColor(slice.iconKey)
    val segmentColors = subItems.indices.map { subShadeColor(baseColor, it, colors.isDark) }
    val filteredTransactions = remember(transactions, selectedSubKey, slice.categoryId, slice.isMergedOther, targetIds, accountType) {
        val key = selectedSubKey ?: return@remember transactions
        transactions.filter { tx ->
            tx.postings.any { p ->
                p.accountId in targetIds && p.accountType == accountType &&
                    subBucketKeyOf(p.accountId, slice.categoryId, slice.isMergedOther) == key
            }
        }
    }

    FolioBottomSheet(onDismiss, scrollable = true) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md)) {
                CategoryBadge(slice.iconKey, size = 40.dp, iconSize = 20.dp)
                Column {
                    Text(slice.categoryName, style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                    Text("${transactions.size} 笔 · 占比 ${slice.percentInt}%", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
                }
            }
            AmountText(slice.amount, style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary, masked = masked)
        }

        if (hasSubTransactions && subItems.isNotEmpty()) {
            FolioCard {
                Column(Modifier.fillMaxWidth().padding(FolioSpacing.lg), verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Text("子类构成", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                        Text(
                            if (selectedSubKey == null) "点击子类筛选下方明细" else "已筛选 ${filteredTransactions.size} 笔 · 再点取消",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selectedSubKey == null) colors.inkTertiary else colors.accent,
                        )
                    }
                    Canvas(
                        Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp)),
                    ) {
                        val gapPx = if (subItems.size > 1) 2.dp.toPx() else 0f
                        val availWidth = (size.width - gapPx * (subItems.size - 1)).coerceAtLeast(0f)
                        var x = 0f
                        subItems.forEachIndexed { idx, item ->
                            val w = (availWidth * (item.amountMinor.coerceAtLeast(0L).toFloat() / totalSubMinor.toFloat())).coerceAtLeast(0f)
                            val endX = if (idx == subItems.lastIndex) size.width else (x + w).coerceAtMost(size.width)
                            if (endX > x) {
                                drawRect(color = segmentColors[idx], topLeft = Offset(x, 0f), size = Size(endX - x, size.height))
                            }
                            x = endX + gapPx
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        SubBreakdownRow(
                            label = "全部",
                            percent = 100,
                            amountMinor = totalNetMinor,
                            leadingIcon = FolioIcons.Grid,
                            accentColor = baseColor,
                            selected = selectedSubKey == null,
                            masked = masked,
                            onClick = { selectedSubKey = null },
                        )
                        subItems.forEachIndexed { idx, item ->
                            val selected = selectedSubKey == item.key
                            SubBreakdownRow(
                                label = item.label,
                                percent = (item.amountMinor.coerceAtLeast(0L).toDouble() / totalSubMinor * 100.0).roundToInt(),
                                amountMinor = item.amountMinor,
                                leadingIcon = FolioIcons.forKey(item.iconKey),
                                accentColor = segmentColors[idx],
                                selected = selected,
                                masked = masked,
                                onClick = { selectedSubKey = if (selected) null else item.key },
                            )
                        }
                    }
                }
            }
        }

        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.xs), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(
                    text = selectedSubKey?.let { key -> subItems.firstOrNull { it.key == key }?.label?.let { "明细 · $it" } } ?: "交易明细",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selectedSubKey == null) colors.inkSecondary else colors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text("${filteredTransactions.size} 笔", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
            }
            if (filteredTransactions.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), Alignment.Center) {
                    Text("该分类暂无明细", style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
                }
            } else {
                FolioCard {
                    Column(Modifier.fillMaxWidth()) {
                        filteredTransactions.forEachIndexed { idx, tx ->
                            TransactionRow(tx, masked, onClick = { onClickTx(tx) })
                            if (idx < filteredTransactions.lastIndex) HairlineDivider(startIndent = ANALYTICS_DIVIDER_INDENT)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(FolioSpacing.md))
    }
}

@Composable
private fun SubBreakdownRow(
    label: String,
    percent: Int,
    amountMinor: Long,
    leadingIcon: ImageVector,
    accentColor: Color,
    selected: Boolean,
    masked: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalFolioColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) accentColor.copy(alpha = if (colors.isDark) 0.20f else 0.12f) else Color.Transparent)
            .rowPressClickable(haptic = FolioHaptic.TICK, onClick = onClick)
            .padding(horizontal = FolioSpacing.sm, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
    ) {
        Icon(leadingIcon, null, Modifier.size(16.dp), tint = accentColor)
        Text(
            label,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
            color = if (selected) colors.inkPrimary else colors.inkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            "$percent%",
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
            color = if (masked) colors.maskInk else colors.inkTertiary,
        )
        Spacer(Modifier.width(2.dp))
        AmountText(
            money = Money(amountMinor),
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp),
            color = if (selected) colors.inkPrimary else colors.inkSecondary,
            masked = masked,
        )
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

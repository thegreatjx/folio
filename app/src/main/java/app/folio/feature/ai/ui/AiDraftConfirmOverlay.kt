package app.folio.feature.ai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.Money
import app.folio.core.ledger.SmartInputParser
import app.folio.core.ledger.ai.AiActionType
import app.folio.core.ledger.ai.AiDraftItem
import app.folio.core.ledger.ai.AiParseResult
import app.folio.core.ledger.ai.RefundCandidate
import app.folio.data.repo.AccountModel
import app.folio.ui.components.AmountText
import app.folio.ui.components.CategoryBadge
import app.folio.ui.components.FilterPill
import app.folio.ui.components.FolioCard
import app.folio.ui.components.FolioHaptic
import app.folio.ui.components.HairlineDivider
import app.folio.ui.components.HeaderIconButton
import app.folio.ui.components.PrimaryActionButton
import app.folio.ui.components.pressScaleClickable
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import java.time.LocalDate

@Composable
fun AiDraftConfirmOverlay(
    parseResult: AiParseResult,
    accounts: List<AccountModel>,
    onFindRefundCandidates: (AiDraftItem) -> List<RefundCandidate> = { emptyList() },
    onLearnCategoryRule: (String, String) -> Unit = { _, _ -> },
    onDismiss: () -> Unit,
    onCommitAll: (List<AiDraftItem>) -> Unit,
) {
    val colors = LocalFolioColors.current
    val drafts = remember(parseResult) { mutableStateListOf<AiDraftItem>().apply { addAll(parseResult.items) } }
    val originalCatById = remember(parseResult) { parseResult.items.associate { it.id to it.categoryId } }
    var editingId by remember(parseResult) { mutableStateOf<String?>(null) }
    val today = remember { LocalDate.now() }
    val accountMap = remember(accounts) { accounts.associateBy { it.id } }
    val fundingAccounts = remember(accounts) {
        accounts.filter {
            (it.type == AccountType.ASSET || it.type == AccountType.LIABILITY) &&
                it.subType != AccountSubType.RECEIVABLE && it.subType != AccountSubType.PAYABLE
        }
    }
    val expCats = remember(accounts) { accounts.filter { it.type == AccountType.EXPENSE } }
    val incCats = remember(accounts) { accounts.filter { it.type == AccountType.INCOME } }
    val expenseMinor = drafts.filter { it.action == AiActionType.EXPENSE || it.action == AiActionType.REIMBURSEMENT }
        .sumOf { it.amount.minor }
    val inflowMinor = drafts.filter { it.action == AiActionType.INCOME || it.action == AiActionType.REFUND }
        .sumOf { it.amount.minor }
    val transferMinor = drafts.filter { it.action == AiActionType.TRANSFER }
        .sumOf { it.amount.minor }
    val summaryHeadline = when {
        drafts.isEmpty() -> Money.ZERO.format()
        expenseMinor > 0L && inflowMinor == 0L && transferMinor == 0L -> Money(expenseMinor).format()
        inflowMinor > 0L && expenseMinor == 0L && transferMinor == 0L -> "+${Money(inflowMinor).format()}"
        transferMinor > 0L && expenseMinor == 0L && inflowMinor == 0L -> Money(transferMinor).format()
        else -> buildList {
            if (expenseMinor > 0L) add("支 ${Money(expenseMinor).format()}")
            if (inflowMinor > 0L) add("退/入 ${Money(inflowMinor).format()}")
            if (transferMinor > 0L) add("转 ${Money(transferMinor).format()}")
        }.joinToString(" · ")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = FolioSpacing.md, vertical = FolioSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
        ) {
            HeaderIconButton(FolioIcons.Close, onDismiss, "取消")
            Column(Modifier.weight(1f)) {
                Text("账单草稿确认", style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                Text(
                    "核对无误后点击「一键入账」，AI 不会直接写入账本",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.inkSecondary,
                )
            }
        }
        HairlineDivider()

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(FolioSpacing.screenHorizontal, FolioSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.md),
        ) {
            parseResult.globalWarning?.let { warning ->
                item(key = "global_warning") { DraftWarningBanner(warning) }
            }
            if (drafts.isEmpty()) {
                item(key = "empty") {
                    FolioCard {
                        Box(Modifier.fillMaxWidth().padding(FolioSpacing.xxl), Alignment.Center) {
                            Text("暂无待确认草稿，请返回重试", style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
                        }
                    }
                }
            }
            itemsIndexed(drafts, key = { _, item -> item.id }) { idx, item ->
                val isEditing = editingId == item.id
                val refundCandidates = remember(item.id, item.action, item.categoryId, item.amount, item.refundKeyword) {
                    if (item.action == AiActionType.REFUND) onFindRefundCandidates(item) else emptyList()
                }
                DraftItemCard(
                    item = item,
                    accountMap = accountMap,
                    today = today,
                    expanded = isEditing,
                    refundCandidates = refundCandidates,
                    fundingAccounts = fundingAccounts,
                    expenseCategories = expCats,
                    incomeCategories = incCats,
                    onToggleEdit = { editingId = if (isEditing) null else item.id },
                    onUpdate = { updated -> drafts[idx] = updated },
                    onRemove = {
                        if (editingId == item.id) editingId = null
                        drafts.removeAt(idx)
                    },
                )
            }
        }

        HairlineDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .padding(horizontal = FolioSpacing.screenHorizontal, vertical = FolioSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md),
        ) {
            Column(Modifier.weight(1f)) {
                Text("共 ${drafts.size} 笔草稿", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
                Text(
                    summaryHeadline,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = if (summaryHeadline.length > 12) 14.sp else 19.sp,
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = FolioTabularFeatures,
                    ),
                    color = colors.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            PrimaryActionButton(
                label = if (drafts.isEmpty()) "无草稿" else "一键入账 (${drafts.size})",
                enabled = drafts.isNotEmpty(),
                height = 46.dp,
                cornerRadius = FolioRadii.control,
                onClick = {
                    val committed = drafts.toList()
                    for (item in committed) {
                        val origCat = originalCatById[item.id]
                        val nextCat = item.categoryId
                        if (nextCat != null && nextCat != origCat &&
                            (item.action == AiActionType.EXPENSE || item.action == AiActionType.INCOME)
                        ) {
                            SmartInputParser.extractLearningKeyword(item.note)?.let { kw ->
                                onLearnCategoryRule(kw, nextCat)
                            }
                        }
                    }
                    onCommitAll(committed)
                },
                modifier = Modifier.widthIn(min = 148.dp),
            )
        }
    }
}

@Composable
private fun DraftWarningBanner(text: String) {
    val colors = LocalFolioColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(FolioRadii.control))
            .background(colors.warningSoft)
            .padding(horizontal = FolioSpacing.md, vertical = FolioSpacing.sm),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
    ) {
        Icon(FolioIcons.Warning, null, Modifier.size(16.dp).padding(top = 1.dp), colors.warning)
        Text(text, style = MaterialTheme.typography.labelMedium, color = colors.warning)
    }
}

@Composable
private fun DraftItemCard(
    item: AiDraftItem,
    accountMap: Map<String, AccountModel>,
    today: LocalDate,
    expanded: Boolean,
    refundCandidates: List<RefundCandidate>,
    fundingAccounts: List<AccountModel>,
    expenseCategories: List<AccountModel>,
    incomeCategories: List<AccountModel>,
    onToggleEdit: () -> Unit,
    onUpdate: (AiDraftItem) -> Unit,
    onRemove: () -> Unit,
) {
    val colors = LocalFolioColors.current
    val catIcon = when (item.action) {
        AiActionType.REFUND -> "arrow_u_up_left"
        AiActionType.REIMBURSEMENT -> "receipt"
        AiActionType.TRANSFER -> "arrows_left_right"
        else -> accountMap[item.categoryId]?.iconKey ?: "dots_three"
    }
    val accLabel = when (item.action) {
        AiActionType.TRANSFER -> "${item.accountName ?: "转出"} → ${item.toAccountName ?: "转入"}"
        else -> item.accountName ?: accountMap[item.accountId]?.name ?: "默认账户"
    }
    val (badgeBg, badgeFg, amtColor, displayMoney) = when (item.action) {
        AiActionType.INCOME, AiActionType.REFUND -> Quad(colors.incomeSoft, colors.income, colors.income, item.amount)
        AiActionType.TRANSFER -> Quad(colors.transferSoft, colors.transfer, colors.transfer, item.amount)
        AiActionType.REIMBURSEMENT -> Quad(colors.warningSoft, colors.warning, colors.warning, item.amount)
        AiActionType.EXPENSE -> Quad(colors.accentSoft, colors.onAccentSoft, colors.inkPrimary, -item.amount)
    }

    FolioCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .pressScaleClickable(pressedScale = 0.99f, haptic = FolioHaptic.TICK, onClick = onToggleEdit)
                .padding(FolioSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.md), Alignment.CenterVertically) {
                CategoryBadge(
                    iconKey = catIcon,
                    size = 40.dp,
                    iconSize = 19.dp,
                    tintOverride = if (item.action == AiActionType.REFUND) colors.income else null,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        item.note.ifBlank { item.categoryName ?: item.action.label },
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            item.action.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = badgeFg,
                            modifier = Modifier
                                .clip(RoundedCornerShape(FolioRadii.tag))
                                .background(badgeBg)
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                        Text(
                            "${item.categoryName ?: item.action.label} · $accLabel · ${formatDraftDate(item.date, today)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                }
                AmountText(
                    money = displayMoney,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                    color = amtColor,
                    showSign = item.action != AiActionType.REIMBURSEMENT,
                    masked = false,
                )
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(FolioRadii.tag))
                        .pressScaleClickable(haptic = FolioHaptic.TICK, onClick = onRemove),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(FolioIcons.Delete, "删除草稿", Modifier.size(16.dp), colors.inkTertiary)
                }
            }

            item.amountExpr?.let { expr ->
                Text(
                    "本地精确算式：$expr = ${item.amount.format()}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                    color = colors.accent,
                )
            }

            if (item.action == AiActionType.REFUND && refundCandidates.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("关联原消费（可选）", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        refundCandidates.forEach { cand ->
                            val selected = item.linkedTxId == cand.txId
                            FilterPill(
                                label = "${cand.title.take(8)} ${cand.amount.format()}",
                                selected = selected,
                                onClick = {
                                    onUpdate(
                                        item.copy(
                                            linkedTxId = if (selected) null else cand.txId,
                                            categoryId = if (!selected && cand.categoryId != null) cand.categoryId else item.categoryId,
                                            categoryName = if (!selected && cand.categoryName != null) cand.categoryName else item.categoryName,
                                        ),
                                    )
                                },
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                    }
                }
            }

            item.warning?.let { DraftWarningBanner(it) }

            if (expanded) {
                HairlineDivider()
                DraftItemInlineEditor(
                    item = item,
                    today = today,
                    fundingAccounts = fundingAccounts,
                    expenseCategories = expenseCategories,
                    incomeCategories = incomeCategories,
                    onUpdate = onUpdate,
                )
            } else {
                Text(
                    "轻点此卡片可微调金额、分类、账户与类型",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.inkTertiary,
                )
            }
        }
    }
}

private fun formatDraftDate(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "今天"
    today.minusDays(1) -> "昨天"
    today.minusDays(2) -> "前天"
    else -> "${date.monthValue}月${date.dayOfMonth}日"
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

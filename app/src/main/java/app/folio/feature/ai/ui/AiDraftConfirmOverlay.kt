package app.folio.feature.ai.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import app.folio.ui.components.FolioCard
import app.folio.ui.components.HairlineDivider
import app.folio.ui.components.HeaderIconButton
import app.folio.ui.components.PrimaryActionButton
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
    BackHandler(enabled = true, onBack = onDismiss)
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
    val expCats = remember(accounts) { accounts.filter { it.type == AccountType.EXPENSE && it.parentId == null }.sortedBy { it.sortOrder } }
    val incCats = remember(accounts) { accounts.filter { it.type == AccountType.INCOME && it.parentId == null }.sortedBy { it.sortOrder } }
    val subcategoriesByParent = remember(accounts) {
        accounts.filter { it.parentId != null }.sortedBy { it.sortOrder }.groupBy { it.parentId.orEmpty() }
    }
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
            .navigationBarsPadding()
            .imePadding(),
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
                    "核对无误后点下方按钮入账",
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
                item(key = "global_warning", contentType = "warning_banner") { DraftWarningBanner(warning) }
            }
            if (drafts.isEmpty()) {
                item(key = "empty", contentType = "empty_state") {
                    FolioCard {
                        Box(Modifier.fillMaxWidth().padding(FolioSpacing.xxl), Alignment.Center) {
                            Text("暂无待确认草稿，请返回重试", style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
                        }
                    }
                }
            }
            itemsIndexed(drafts, key = { _, item -> item.id }, contentType = { _, _ -> "draft_card" }) { idx, item ->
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
                    subcategoriesByParent = subcategoriesByParent,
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
        val invalidAmountCount = drafts.count { !it.amount.isPositive }
        val canConfirm = drafts.isNotEmpty() && invalidAmountCount == 0
        Column(Modifier.fillMaxWidth().background(colors.surface)) {
            if (invalidAmountCount > 0) {
                Text(
                    "有 $invalidAmountCount 笔草稿金额为空或为 0（需大于 0），请修改金额或删除后再确认",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.danger,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = FolioSpacing.screenHorizontal)
                        .padding(top = FolioSpacing.md),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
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
                    label = if (drafts.isEmpty()) "无草稿" else "确认入账（${drafts.size} 笔）",
                    enabled = canConfirm,
                    height = 46.dp,
                    cornerRadius = FolioRadii.control,
                    onClick = {
                        if (!canConfirm) return@PrimaryActionButton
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
}

package app.folio.feature.ai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.folio.core.ledger.Money
import app.folio.core.ledger.ai.AiActionType
import app.folio.core.ledger.ai.AiDraftItem
import app.folio.data.repo.AccountModel
import app.folio.ui.components.FilterPill
import app.folio.ui.components.PlaceholderTextField
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.LocalFolioColors
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DraftItemInlineEditor(
    item: AiDraftItem,
    today: LocalDate,
    fundingAccounts: List<AccountModel>,
    expenseCategories: List<AccountModel>,
    incomeCategories: List<AccountModel>,
    onUpdate: (AiDraftItem) -> Unit,
) {
    val colors = LocalFolioColors.current
    val focusManager = LocalFocusManager.current
    var amountText by remember(item.id) { mutableStateOf(item.amount.formatPlainInput()) }
    var noteText by remember(item.id) { mutableStateOf(item.note) }

    Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
        Text("类型", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AiActionType.entries.forEach { act ->
                FilterPill(act.label, item.action == act, {
                    val cats = if (act == AiActionType.INCOME) incomeCategories else expenseCategories
                    val nextCat = when (act) {
                        AiActionType.TRANSFER, AiActionType.REIMBURSEMENT -> null
                        else -> cats.firstOrNull { it.id == item.categoryId } ?: cats.firstOrNull()
                    }
                    val nextToAcc = if (act == AiActionType.TRANSFER) {
                        fundingAccounts.firstOrNull { it.id != item.accountId }
                    } else null
                    onUpdate(
                        item.copy(
                            action = act,
                            categoryId = nextCat?.id,
                            categoryName = nextCat?.name,
                            toAccountId = nextToAcc?.id,
                            toAccountName = nextToAcc?.name,
                        ),
                    )
                })
            }
        }

        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.sm)) {
            Column(Modifier.weight(0.42f), Arrangement.spacedBy(FolioSpacing.xs)) {
                Text("金额", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
                PlaceholderTextField(
                    value = amountText,
                    onValueChange = { raw ->
                        val filtered = raw.filter { it in '0'..'9' || it == '.' }
                        amountText = filtered
                        Money.parse(filtered)?.takeIf { it.isPositive }?.let { onUpdate(item.copy(amount = it)) }
                    },
                    placeholder = "0.00",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(FolioRadii.control))
                        .background(colors.surfaceSubtle)
                        .padding(horizontal = FolioSpacing.md, vertical = 10.dp),
                )
            }
            Column(Modifier.weight(0.58f), Arrangement.spacedBy(FolioSpacing.xs)) {
                Text("备注", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
                PlaceholderTextField(
                    value = noteText,
                    onValueChange = { raw ->
                        noteText = raw
                        onUpdate(item.copy(note = raw))
                    },
                    placeholder = "备注说明",
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(FolioRadii.control))
                        .background(colors.surfaceSubtle)
                        .padding(horizontal = FolioSpacing.md, vertical = 10.dp),
                )
            }
        }

        if (item.action != AiActionType.TRANSFER && item.action != AiActionType.REIMBURSEMENT) {
            val cats = if (item.action == AiActionType.INCOME) incomeCategories else expenseCategories
            Text("分类", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                cats.forEach { cat ->
                    FilterPill(cat.name, item.categoryId == cat.id, {
                        onUpdate(item.copy(categoryId = cat.id, categoryName = cat.name))
                    })
                }
            }
        }

        Text(if (item.action == AiActionType.TRANSFER) "转出账户" else "账户", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            fundingAccounts.forEach { acc ->
                FilterPill(acc.name, item.accountId == acc.id, {
                    onUpdate(item.copy(accountId = acc.id, accountName = acc.name))
                })
            }
        }

        if (item.action == AiActionType.TRANSFER) {
            Text("转入账户", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                fundingAccounts.filter { it.id != item.accountId }.forEach { acc ->
                    FilterPill(acc.name, item.toAccountId == acc.id, {
                        onUpdate(item.copy(toAccountId = acc.id, toAccountName = acc.name))
                    })
                }
            }
        }

        Text("日期", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("今天" to today, "昨天" to today.minusDays(1), "前天" to today.minusDays(2)).forEach { (label, d) ->
                FilterPill(label, item.date == d, { onUpdate(item.copy(date = d)) })
            }
        }
    }
}

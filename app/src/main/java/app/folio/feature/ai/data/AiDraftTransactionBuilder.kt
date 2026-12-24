package app.folio.feature.ai.data

import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.ClosedLoopEngine
import app.folio.core.ledger.DraftTransaction
import app.folio.core.ledger.LedgerEngine
import app.folio.core.ledger.LedgerValidationException
import app.folio.core.ledger.LinkedRefundState
import app.folio.core.ledger.Money
import app.folio.core.ledger.TransactionKind
import app.folio.core.ledger.ai.AiActionType
import app.folio.core.ledger.ai.AiDraftItem
import app.folio.data.repo.AccountModel
import app.folio.data.repo.SystemAccountResolver
import app.folio.data.repo.TransactionItem
import java.time.LocalDate
import java.time.ZoneId

internal object AiDraftTransactionBuilder {
    fun prepareDraftTransactions(
        items: List<AiDraftItem>,
        accounts: List<AccountModel>,
        defaultAccountId: String,
        today: LocalDate,
        ledgerId: String,
        existingTransactions: List<TransactionItem>,
        refundStates: Map<String, LinkedRefundState>,
    ): AiDraftBuildResult {
        val fundingAccounts = accounts.filter {
            (it.type == AccountType.ASSET || it.type == AccountType.LIABILITY) &&
                it.subType != AccountSubType.RECEIVABLE && it.subType != AccountSubType.PAYABLE
        }
        val expCats = accounts.filter { it.type == AccountType.EXPENSE }
        val incCats = accounts.filter { it.type == AccountType.INCOME }
        val fallbackExpCatId = expCats.firstOrNull { it.parentId == null && it.name.contains("其他") }?.id
            ?: expCats.firstOrNull { it.parentId == null }?.id
            ?: expCats.firstOrNull()?.id
        val fallbackIncCatId = incCats.firstOrNull { it.parentId == null && it.name.contains("其他") }?.id
            ?: incCats.firstOrNull { it.parentId == null }?.id
            ?: incCats.firstOrNull()?.id
        val fallbackAccId = fundingAccounts.firstOrNull { it.id == defaultAccountId }?.id
            ?: fundingAccounts.firstOrNull()?.id
        val reimburseAccId = SystemAccountResolver.resolveReimburseAccountId(accounts, ledgerId)
        val feeCatId = SystemAccountResolver.resolveFeeCategoryId(accounts, ledgerId)
        val zoneId = ZoneId.systemDefault()
        val txById = existingTransactions.associateBy { it.id }
        val batchRefundedByOrig = HashMap<String, Long>()

        val validItems = ArrayList<AiDraftBuildItem>(items.size)
        val rejections = ArrayList<AiDraftRejection>()

        items.forEachIndexed { idx, item ->
            val label = "第 ${idx + 1} 笔"
            if (!item.amount.isPositive) {
                rejections.add(AiDraftRejection(idx, item, "${label}金额必须大于 0"))
                return@forEachIndexed
            }
            val accId = item.accountId?.takeIf { id -> fundingAccounts.any { it.id == id } } ?: fallbackAccId
            if (accId == null) {
                rejections.add(AiDraftRejection(idx, item, "${label}缺少可用的资金账户"))
                return@forEachIndexed
            }
            val ts = if (item.date == today) {
                System.currentTimeMillis()
            } else {
                item.date.atTime(12, 0).atZone(zoneId).toInstant().toEpochMilli()
            }
            val note = item.note.trim().ifBlank { item.categoryName ?: item.action.label }
            try {
                val draft = when (item.action) {
                    AiActionType.EXPENSE -> {
                        val catId = item.categoryId?.takeIf { id -> expCats.any { it.id == id } }
                            ?: fallbackExpCatId
                            ?: throw LedgerValidationException("缺少可用的支出分类")
                        LedgerEngine.expense(ledgerId, ts, accId, catId, item.amount, note = note)
                    }
                    AiActionType.INCOME -> {
                        val catId = item.categoryId?.takeIf { id -> incCats.any { it.id == id } }
                            ?: fallbackIncCatId
                            ?: throw LedgerValidationException("缺少可用的收入分类")
                        LedgerEngine.income(ledgerId, ts, accId, catId, item.amount, note = note)
                    }
                    AiActionType.TRANSFER -> {
                        val toId = item.toAccountId?.takeIf { id -> id != accId && fundingAccounts.any { it.id == id } }
                            ?: fundingAccounts.firstOrNull { it.id != accId }?.id
                            ?: throw LedgerValidationException("转账需要两个不同的资金账户")
                        LedgerEngine.transfer(ledgerId, ts, accId, toId, item.amount, fee = Money.ZERO, feeExpenseAccountId = feeCatId, note = note)
                    }
                    AiActionType.REFUND -> {
                        val linkedId = item.linkedTxId?.trim()?.ifEmpty { null }
                        var origTx: TransactionItem? = null
                        if (linkedId != null) {
                            origTx = txById[linkedId]
                                ?: throw LedgerValidationException("关联原支出不存在或不属于当前账本")
                            if (origTx.kind != TransactionKind.EXPENSE) {
                                throw LedgerValidationException("关联原账单不是支出记录，无法退款")
                            }
                            val origMinor = ClosedLoopEngine.expensePostingMinor(origTx)
                            if (origMinor <= 0L) {
                                throw LedgerValidationException("关联原支出金额异常，无法退款")
                            }
                            val alreadyRefunded = refundStates[linkedId]?.refundedAmount?.minor ?: 0L
                            val batchAccumulated = batchRefundedByOrig[linkedId] ?: 0L
                            ClosedLoopEngine.validateRefundAmount(
                                originalAmount = Money(origMinor),
                                alreadyRefunded = Money(alreadyRefunded + batchAccumulated),
                                requestedRefund = item.amount,
                            )
                        }
                        val catId = item.categoryId?.takeIf { id -> expCats.any { it.id == id } }
                            ?: origTx?.primaryCategoryId?.takeIf { id -> expCats.any { it.id == id } }
                            ?: fallbackExpCatId
                            ?: throw LedgerValidationException("缺少可用的支出分类")
                        val built = LedgerEngine.refund(ledgerId, ts, accId, catId, item.amount, linkedTxId = linkedId, note = note)
                        if (linkedId != null) {
                            batchRefundedByOrig[linkedId] = (batchRefundedByOrig[linkedId] ?: 0L) + item.amount.minor
                        }
                        built
                    }
                    AiActionType.REIMBURSEMENT -> {
                        val recAcc = reimburseAccId ?: throw LedgerValidationException("缺少待报销应收账户")
                        LedgerEngine.reimburseAdvance(ledgerId, ts, accId, recAcc, item.amount, note = note)
                    }
                }
                validItems.add(AiDraftBuildItem(item, draft))
            } catch (e: LedgerValidationException) {
                rejections.add(AiDraftRejection(idx, item, "${label}${e.message ?: "草稿无效"}"))
            }
        }
        return AiDraftBuildResult(validItems, rejections)
    }

    fun buildDraftTransactions(
        items: List<AiDraftItem>,
        accounts: List<AccountModel>,
        defaultAccountId: String,
        today: LocalDate,
        ledgerId: String,
        existingTransactions: List<TransactionItem>,
        refundStates: Map<String, LinkedRefundState>,
    ): List<DraftTransaction> {
        val result = prepareDraftTransactions(
            items = items,
            accounts = accounts,
            defaultAccountId = defaultAccountId,
            today = today,
            ledgerId = ledgerId,
            existingTransactions = existingTransactions,
            refundStates = refundStates,
        )
        if (result.rejections.isNotEmpty()) {
            val summary = if (result.rejections.size == 1) {
                result.rejections.first().reason
            } else {
                "共 ${result.rejections.size} 笔草稿无效：${result.rejections.first().reason}"
            }
            throw LedgerValidationException(summary)
        }
        return result.drafts
    }
}

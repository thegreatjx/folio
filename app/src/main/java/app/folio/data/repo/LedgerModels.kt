package app.folio.data.repo

import androidx.compose.runtime.Immutable
import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.BudgetTxView
import app.folio.core.ledger.FilterableTxView
import app.folio.core.ledger.LedgerAccountView
import app.folio.core.ledger.LedgerPostingView
import app.folio.core.ledger.LinkedFlowTxView
import app.folio.core.ledger.Money
import app.folio.core.ledger.PaymentChannel
import app.folio.core.ledger.ReimburseStatus
import app.folio.core.ledger.TransactionKind
import app.folio.data.bank.BankCatalog
import app.folio.data.bank.BankPreset
import app.folio.data.db.AccountBalanceRow
import app.folio.data.db.TagEntity
import app.folio.data.db.TransactionWithPostings
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

@Immutable
data class LedgerModel(
    val id: String,
    val name: String,
    val baseCurrency: String = "CNY",
    val sortOrder: Int = 0,
)

@Immutable
data class TagModel(
    val id: String,
    val name: String,
    val colorHex: String,
    val sortOrder: Int = 0,
)

@Immutable
data class AccountModel(
    override val id: String,
    override val name: String,
    override val type: AccountType,
    override val subType: AccountSubType,
    override val balance: Money,
    val cardLast4: String? = null,
    val creditLimit: Money? = null,
    val billingDay: Int? = null,
    val repaymentDay: Int? = null,
    override val includeInNetWorth: Boolean = true,
    override val iconKey: String = "wallet",
    val sortOrder: Int = 0,
    val bankCode: String? = null,
    val bankName: String? = null,
    val brandColorHex: String? = null,
    val accountNote: String? = null,
    val archived: Boolean = false,
    override val parentId: String? = null,
) : LedgerAccountView {
    val isTopLevelCategory: Boolean get() = parentId == null
    val displayName: String get() = if (!cardLast4.isNullOrBlank()) "$name ($cardLast4)" else name
    val resolvedBank: BankPreset? get() = BankCatalog.findByCode(bankCode) ?: BankCatalog.matchByName(bankName ?: name)
    val owedAmount: Money get() = if (balance.isNegative) -balance else Money.ZERO
}

@Immutable
data class CreateAccountInput(
    val name: String,
    val subType: AccountSubType,
    val initialBalance: Money = Money.ZERO,
    val cardLast4: String? = null,
    val creditLimit: Money? = null,
    val billingDay: Int? = null,
    val repaymentDay: Int? = null,
    val includeInNetWorth: Boolean = true,
    val iconKey: String = "wallet",
    val bankCode: String? = null,
    val bankName: String? = null,
    val brandColorHex: String? = null,
    val accountNote: String? = null,
    val setAsDefault: Boolean = false,
)

@Immutable
data class PostingItem(
    override val accountId: String,
    val accountName: String,
    override val accountType: AccountType,
    val iconKey: String,
    override val amount: Money,
    val memo: String?,
) : LedgerPostingView

@Immutable
data class TransactionItem(
    override val id: String,
    override val kind: TransactionKind,
    val occurredAt: Long,
    override val localDate: LocalDate,
    val title: String,
    val subtitle: String,
    val primaryCategoryId: String?,
    val primaryCategoryName: String?,
    val primaryAccountId: String?,
    val primaryAccountName: String?,
    val iconKey: String,
    val displayAmount: Money,
    val isExpenseDisplay: Boolean,
    val isIncomeDisplay: Boolean,
    override val paymentChannel: PaymentChannel,
    override val discount: Money,
    val payee: String?,
    val note: String?,
    val source: String,
    val externalId: String? = null,
    override val linkedTxId: String?,
    override val reimburseStatus: ReimburseStatus,
    override val excludeFromBudget: Boolean,
    override val excludeFromStats: Boolean,
    override val postings: List<PostingItem>,
    val tags: List<TagModel> = emptyList(),
    val parentCategoryId: String? = null,
    val parentCategoryName: String? = null,
    val parentCategoryIconKey: String? = null,
    val maskedSubtitle: String = subtitle,
) : BudgetTxView, LinkedFlowTxView, FilterableTxView {
    val effectiveCategoryTintKey: String get() = parentCategoryIconKey ?: iconKey
    val categoryFullPath: String? get() = when {
        parentCategoryName != null && primaryCategoryName != null -> "$parentCategoryName · $primaryCategoryName"
        else -> primaryCategoryName
    }
    override val epochDay: Long = localDate.toEpochDay()
    override val titleText: String get() = title
    override val subtitleText: String get() = subtitle
    override val noteText: String? get() = note
    override val payeeText: String? get() = payee
    override val primaryCategoryNameText: String? get() = categoryFullPath
    override val primaryAccountNameText: String? get() = primaryAccountName
    override val postingAccountNames: List<String> get() = postings.map { it.accountName }
    override val tagIds: Set<String> get() = tags.mapTo(HashSet()) { it.id }
    override val tagNames: List<String> get() = tags.map { it.name }
}

@Immutable
data class NetWorthSummary(
    val netWorth: Money,
    val totalAssets: Money,
    val totalLiabilities: Money,
    val totalReceivables: Money,
)

@Immutable
data class ProfileStats(
    val activeDays: Int = 0,
    val totalTxCount: Int = 0,
    val monthTxCount: Int = 0,
)

@Immutable
data class MonthlySummary(
    val yearMonth: YearMonth,
    val expense: Money,
    val income: Money,
    val net: Money,
    val transactions: List<TransactionItem>,
    val dailyTotals: Map<LocalDate, Pair<Money, Money>>,
    val last7DaysExpense: List<Float>,
)

internal fun TagEntity.toModel() = TagModel(id, name, colorHex, sortOrder)

internal fun AccountBalanceRow.toModel() = AccountModel(
    id = account.id, name = account.name,
    type = runCatching { AccountType.valueOf(account.accountType) }.getOrDefault(AccountType.ASSET),
    subType = runCatching { AccountSubType.valueOf(account.subType) }.getOrDefault(AccountSubType.CASH),
    balance = Money(balanceMinor), cardLast4 = account.cardLast4,
    creditLimit = account.creditLimitMinor?.let(::Money), billingDay = account.billingDay,
    repaymentDay = account.repaymentDay, includeInNetWorth = account.includeInNetWorth,
    iconKey = account.iconKey, sortOrder = account.sortOrder, bankCode = account.bankCode,
    bankName = account.bankName, brandColorHex = account.brandColorHex, accountNote = account.accountNote,
    archived = account.archived, parentId = account.parentId,
)

private fun joinParts(vararg parts: String?): String = parts.filterNot { it.isNullOrBlank() }.joinToString(" · ")

internal fun TransactionWithPostings.toItem(
    accountMap: Map<String, AccountModel>,
    zoneId: ZoneId,
    txTags: List<TagModel>,
): TransactionItem {
    val kind = runCatching { TransactionKind.valueOf(transaction.txKind) }.getOrDefault(TransactionKind.EXPENSE)
    val channel = runCatching { PaymentChannel.valueOf(transaction.paymentChannel) }.getOrDefault(PaymentChannel.NONE)
    val reimburse = runCatching { ReimburseStatus.valueOf(transaction.reimburseStatus) }.getOrDefault(ReimburseStatus.NONE)
    val localDate = Instant.ofEpochMilli(transaction.occurredAt).atZone(zoneId).toLocalDate()

    val postingItems = postings.map { p ->
        val acc = accountMap[p.accountId]
        PostingItem(p.accountId, acc?.displayName ?: "已隐藏账户", acc?.type ?: AccountType.ASSET, acc?.iconKey ?: "wallet", Money(p.amountMinor), p.memo)
    }
    val exp = postingItems.firstOrNull { it.accountType == AccountType.EXPENSE }
    val inc = postingItems.firstOrNull { it.accountType == AccountType.INCOME }
    val outAcc = postingItems.firstOrNull { (it.accountType == AccountType.ASSET || it.accountType == AccountType.LIABILITY) && it.amount.isNegative }
    val inAcc = postingItems.firstOrNull { (it.accountType == AccountType.ASSET || it.accountType == AccountType.LIABILITY) && it.amount.isPositive }
    val note = transaction.note

    val primaryCatAcc = accountMap[exp?.accountId ?: inc?.accountId]
    val parentCatAcc = primaryCatAcc?.parentId?.let { accountMap[it] }
    fun buildCatSubtitle(titleText: String, accName: String?): String {
        val catHint = when {
            parentCatAcc == null -> null
            titleText == primaryCatAcc.name -> parentCatAcc.name
            else -> primaryCatAcc.name
        }
        val cleanNote = note?.takeIf { it.isNotBlank() && it != titleText && it != catHint }
        return joinParts(catHint, cleanNote, accName)
    }

    val (title, subtitle, iconKey, amount, isExp, isInc, maskedSubtitle) = when (kind) {
        TransactionKind.EXPENSE -> {
            val t = transaction.payee ?: exp?.accountName ?: "支出"
            DisplayTuple(t, buildCatSubtitle(t, outAcc?.accountName), exp?.iconKey ?: "dots_three", -(exp?.amount ?: Money.ZERO), true, false)
        }
        TransactionKind.INCOME -> {
            val t = transaction.payee ?: inc?.accountName ?: "收入"
            DisplayTuple(t, buildCatSubtitle(t, inAcc?.accountName), inc?.iconKey ?: "plus_circle", -(inc?.amount ?: Money.ZERO), false, true)
        }
        TransactionKind.TRANSFER, TransactionKind.REPAYMENT -> DisplayTuple(
            if (kind == TransactionKind.REPAYMENT) "还款 · ${inAcc?.accountName ?: ""}" else "${outAcc?.accountName ?: ""} → ${inAcc?.accountName ?: ""}",
            joinParts(if (kind == TransactionKind.REPAYMENT) "从 ${outAcc?.accountName ?: ""} 支付" else null, exp?.let { "含手续费 ${it.amount.format()}" }, note).ifEmpty { "账户互转" },
            if (kind == TransactionKind.REPAYMENT) "credit_card" else "arrows_left_right", outAcc?.amount?.absolute ?: Money.ZERO, false, false,
            joinParts(if (kind == TransactionKind.REPAYMENT) "从 ${outAcc?.accountName ?: ""} 支付" else null, exp?.let { "含手续费 ••••" }, note).ifEmpty { "账户互转" },
        )
        TransactionKind.REFUND -> DisplayTuple("退款 · ${exp?.accountName ?: ""}", joinParts("退回 ${inAcc?.accountName ?: ""}", note), "arrow_u_up_left", inAcc?.amount ?: Money.ZERO, false, true)
        TransactionKind.REIMBURSE_ADVANCE -> DisplayTuple(transaction.payee ?: "待报销垫付", joinParts(if (reimburse == ReimburseStatus.SETTLED) "已报销" else "待报销", outAcc?.accountName, note), "receipt", outAcc?.amount?.absolute ?: Money.ZERO, false, false)
        TransactionKind.REIMBURSE_SETTLE -> DisplayTuple(
            "报销入账",
            joinParts("入账 ${inAcc?.accountName ?: ""}", exp?.let { "自担 ${it.amount.format()}" }),
            "check_circle", inAcc?.amount ?: Money.ZERO, false, true,
            joinParts("入账 ${inAcc?.accountName ?: ""}", exp?.let { "自担 ••••" }),
        )
        TransactionKind.DEBT_LEND -> DisplayTuple(transaction.payee?.let { "借给 $it" } ?: "借出", "${outAcc?.accountName ?: ""} → ${inAcc?.accountName ?: ""}", "hand_coins", outAcc?.amount?.absolute ?: Money.ZERO, false, false)
        TransactionKind.DEBT_BORROW -> DisplayTuple(transaction.payee?.let { "向 $it 借入" } ?: "借入", "入账 ${inAcc?.accountName ?: ""}", "hand_coins", inAcc?.amount ?: Money.ZERO, false, false)
        TransactionKind.DEBT_SETTLE -> DisplayTuple(transaction.payee?.let { "$it 还款" } ?: "已还清", "${outAcc?.accountName ?: ""} → ${inAcc?.accountName ?: ""}", "check_circle", outAcc?.amount?.absolute ?: Money.ZERO, false, false)
        TransactionKind.AA_SPLIT -> {
            val my = exp?.amount ?: Money.ZERO
            DisplayTuple(
                transaction.payee ?: "AA 分摊 · ${exp?.accountName ?: ""}",
                "实付 ${(outAcc?.amount?.absolute ?: Money.ZERO).format()} · 自担 ${my.format()} · ${outAcc?.accountName ?: ""}",
                "users", -my, true, false,
                "实付 •••• · 自担 •••• · ${outAcc?.accountName ?: ""}",
            )
        }
        TransactionKind.ADJUST -> {
            val target = postingItems.firstOrNull { it.accountType != AccountType.EQUITY }
            DisplayTuple("余额调整 · ${target?.accountName ?: ""}", note ?: "不计入本月收支", "sliders", target?.amount ?: Money.ZERO, false, false)
        }
    }

    return TransactionItem(
        transaction.id, kind, transaction.occurredAt, localDate, title, subtitle,
        exp?.accountId ?: inc?.accountId, exp?.accountName ?: inc?.accountName,
        outAcc?.accountId ?: inAcc?.accountId, outAcc?.accountName ?: inAcc?.accountName,
        iconKey, amount, isExp, isInc, channel, Money(transaction.discountMinor),
        transaction.payee, note, transaction.source, transaction.externalId, transaction.linkedTxId, reimburse,
        transaction.excludeFromBudget, transaction.excludeFromStats, postingItems, txTags,
        parentCategoryId = parentCatAcc?.id,
        parentCategoryName = parentCatAcc?.name,
        parentCategoryIconKey = parentCatAcc?.iconKey,
        maskedSubtitle = maskedSubtitle,
    )
}

private data class DisplayTuple(
    val title: String, val subtitle: String, val iconKey: String,
    val amount: Money, val isExp: Boolean, val isInc: Boolean,
    val maskedSubtitle: String = subtitle,
)

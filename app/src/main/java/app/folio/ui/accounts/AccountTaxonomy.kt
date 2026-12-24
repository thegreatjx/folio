package app.folio.ui.accounts

import androidx.compose.runtime.Immutable
import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.Money
import app.folio.data.repo.AccountModel

enum class AccountGroupKind(val title: String) {
    LIQUID("流动资金"),
    CREDIT_LIABILITY("信用负债"),
    INVESTMENT("理财投资"),
    CONTACTS("借贷与往来"),
}

@Immutable
data class AccountGroupSection(
    val kind: AccountGroupKind,
    val accounts: List<AccountModel>,
    val subtotal: Money,
    val isLiabilityGroup: Boolean,
)

private val LIQUID_SUBTYPES = setOf(
    AccountSubType.DEBIT_CARD,
    AccountSubType.WECHAT_WALLET,
    AccountSubType.ALIPAY_BALANCE,
    AccountSubType.CASH,
    AccountSubType.PREPAID,
)

private val CREDIT_LIABILITY_SUBTYPES = setOf(
    AccountSubType.CREDIT_CARD,
    AccountSubType.ALIPAY_HUABEI,
    AccountSubType.JD_BAITIAO,
    AccountSubType.LOAN,
)

private val INVESTMENT_SUBTYPES = setOf(
    AccountSubType.ALIPAY_YUEBAO,
    AccountSubType.WECHAT_LINGQIANTONG,
    AccountSubType.INVESTMENT,
)

private val CONTACTS_SUBTYPES = setOf(
    AccountSubType.RECEIVABLE,
    AccountSubType.PAYABLE,
)

fun classifyAccountGroup(account: AccountModel): AccountGroupKind? = when (account.subType) {
    in LIQUID_SUBTYPES -> AccountGroupKind.LIQUID
    in CREDIT_LIABILITY_SUBTYPES -> AccountGroupKind.CREDIT_LIABILITY
    in INVESTMENT_SUBTYPES -> AccountGroupKind.INVESTMENT
    in CONTACTS_SUBTYPES -> AccountGroupKind.CONTACTS
    else -> null
}

fun buildPfmAccountSections(
    activeAccounts: List<AccountModel>,
    query: String,
    showEmptyContacts: Boolean,
): Pair<List<AccountGroupSection>, Int> {
    val q = query.trim()
    fun matches(acc: AccountModel): Boolean =
        q.isEmpty() ||
            acc.name.contains(q, ignoreCase = true) ||
            (acc.bankName?.contains(q, ignoreCase = true) == true) ||
            (acc.cardLast4?.contains(q) == true) ||
            acc.subType.displayName.contains(q, ignoreCase = true)

    val filtered = activeAccounts.filter { classifyAccountGroup(it) != null && matches(it) }
    val grouped = filtered.groupBy { classifyAccountGroup(it)!! }

    val sections = ArrayList<AccountGroupSection>(4)

    fun addSection(kind: AccountGroupKind, items: List<AccountModel>, isLiability: Boolean) {
        if (items.isEmpty()) return
        val subtotal = if (isLiability) {
            Money(items.sumOf { it.owedAmount.minor })
        } else {
            Money(items.sumOf { it.balance.minor })
        }
        sections.add(AccountGroupSection(kind, items, subtotal, isLiability))
    }

    addSection(AccountGroupKind.LIQUID, grouped[AccountGroupKind.LIQUID].orEmpty(), isLiability = false)
    addSection(AccountGroupKind.CREDIT_LIABILITY, grouped[AccountGroupKind.CREDIT_LIABILITY].orEmpty(), isLiability = true)
    addSection(AccountGroupKind.INVESTMENT, grouped[AccountGroupKind.INVESTMENT].orEmpty(), isLiability = false)

    val contacts = grouped[AccountGroupKind.CONTACTS].orEmpty()
    val hasNonZeroContact = contacts.any { !it.balance.isZero }
    val hiddenEmptyContactsCount = if (!hasNonZeroContact && !showEmptyContacts && q.isEmpty()) contacts.size else 0
    if (contacts.isNotEmpty() && (hasNonZeroContact || showEmptyContacts || q.isNotEmpty())) {
        val netContacts = Money(contacts.sumOf { it.balance.minor })
        sections.add(AccountGroupSection(AccountGroupKind.CONTACTS, contacts, netContacts, isLiabilityGroup = false))
    }

    return sections to hiddenEmptyContactsCount
}

fun AccountModel.availableCreditLimit(): Money? {
    if (type != AccountType.LIABILITY) return null
    val limit = creditLimit ?: return null
    val remaining = limit - owedAmount
    return if (remaining.isNegative) Money.ZERO else remaining
}

package app.folio.data.repo

import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AccountType
import app.folio.data.db.SeedData

object SystemAccountResolver {

    fun prefixedSeedId(ledgerId: String, seedId: String): String =
        if (ledgerId == SeedData.DEFAULT_LEDGER_ID) seedId else "$ledgerId:$seedId"

    fun matchesSeedId(accountId: String, seedId: String, ledgerId: String? = null): Boolean =
        if (ledgerId != null) {
            accountId == prefixedSeedId(ledgerId, seedId)
        } else {
            accountId == seedId || accountId.endsWith(":$seedId")
        }

    fun resolveReimburseAccountId(
        accounts: List<AccountModel>,
        ledgerId: String? = null,
    ): String? =
        accounts.firstOrNull { matchesSeedId(it.id, SeedData.ACC_REIMBURSE, ledgerId) }?.id
            ?: accounts.firstOrNull { it.subType == AccountSubType.RECEIVABLE && it.name.contains("报销") }?.id
            ?: accounts.firstOrNull { it.subType == AccountSubType.RECEIVABLE }?.id

    fun resolveLendAccountId(
        accounts: List<AccountModel>,
        ledgerId: String? = null,
    ): String? =
        accounts.firstOrNull { matchesSeedId(it.id, SeedData.ACC_LEND, ledgerId) }?.id
            ?: accounts.firstOrNull { it.subType == AccountSubType.RECEIVABLE && (it.name.contains("借出") || it.name.contains("应收")) }?.id
            ?: accounts.firstOrNull { it.subType == AccountSubType.RECEIVABLE && !matchesSeedId(it.id, SeedData.ACC_REIMBURSE, ledgerId) }?.id
            ?: accounts.firstOrNull { it.subType == AccountSubType.RECEIVABLE }?.id

    fun resolveBorrowAccountId(
        accounts: List<AccountModel>,
        ledgerId: String? = null,
    ): String? =
        accounts.firstOrNull { matchesSeedId(it.id, SeedData.ACC_BORROW, ledgerId) }?.id
            ?: accounts.firstOrNull { it.subType == AccountSubType.PAYABLE }?.id

    fun resolveFeeCategoryId(
        accounts: List<AccountModel>,
        ledgerId: String? = null,
    ): String? =
        accounts.firstOrNull { matchesSeedId(it.id, SeedData.CAT_EXP_FEE, ledgerId) }?.id
            ?: accounts.firstOrNull { it.type == AccountType.EXPENSE && it.name.contains("手续费") }?.id
            ?: accounts.lastOrNull { it.type == AccountType.EXPENSE && it.parentId == null }?.id
            ?: accounts.lastOrNull { it.type == AccountType.EXPENSE }?.id

    fun resolveOpeningEquityId(
        accounts: List<AccountModel>,
        ledgerId: String? = null,
    ): String? =
        accounts.firstOrNull { matchesSeedId(it.id, SeedData.EQ_OPENING, ledgerId) }?.id
            ?: accounts.firstOrNull { it.subType == AccountSubType.EQUITY_OPENING }?.id

    fun resolveAdjustEquityId(
        accounts: List<AccountModel>,
        ledgerId: String? = null,
    ): String? =
        accounts.firstOrNull { matchesSeedId(it.id, SeedData.EQ_ADJUST, ledgerId) }?.id
            ?: accounts.firstOrNull { it.subType == AccountSubType.EQUITY_ADJUST }?.id
}

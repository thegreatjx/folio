package app.folio.data.repo

import androidx.compose.runtime.Immutable
import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.BudgetTxView
import app.folio.core.ledger.ClosedLoopEngine
import app.folio.core.ledger.DraftTransaction
import app.folio.core.ledger.FilterableTxView
import app.folio.core.ledger.HlcClock
import app.folio.core.ledger.LedgerAccountView
import app.folio.core.ledger.LedgerEngine
import app.folio.core.ledger.LedgerPostingView
import app.folio.core.ledger.LedgerTxView
import app.folio.core.ledger.LinkedFlowTxView
import app.folio.core.ledger.Money
import app.folio.core.ledger.PaymentChannel
import app.folio.core.ledger.ReimburseStatus
import app.folio.core.ledger.TransactionKind
import app.folio.core.ledger.UuidV7
import app.folio.data.backup.BackupSnapshot
import app.folio.data.backup.EncryptedBackupCodec
import app.folio.data.bank.BankCatalog
import app.folio.data.bank.BankPreset
import app.folio.data.db.AccountBalanceRow
import app.folio.data.db.AccountEntity
import app.folio.data.db.BudgetEntity
import app.folio.data.db.FolioDatabase
import app.folio.data.db.PostingEntity
import app.folio.data.db.ReconciliationEntity
import app.folio.data.db.SeedData
import app.folio.data.db.TransactionEntity
import app.folio.data.db.TransactionWithPostings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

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
) : LedgerAccountView {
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
) : BudgetTxView, LinkedFlowTxView, FilterableTxView {
    override val epochDay: Long = localDate.toEpochDay()
    override val titleText: String get() = title
    override val subtitleText: String get() = subtitle
    override val noteText: String? get() = note
    override val payeeText: String? get() = payee
    override val primaryCategoryNameText: String? get() = primaryCategoryName
    override val primaryAccountNameText: String? get() = primaryAccountName
    override val postingAccountNames: List<String> get() = postings.map { it.accountName }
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

class FolioRepository(private val db: FolioDatabase) {
    private val dao = db.dao()
    private val zoneId: ZoneId = ZoneId.systemDefault()

    suspend fun ensureSeeded(): String {
        if (dao.countActiveLedgers() == 0) {
            dao.upsertLedgers(listOf(SeedData.defaultLedger()))
            dao.upsertAccounts(SeedData.defaultAccounts())
            return SeedData.DEFAULT_LEDGER_ID
        }
        return dao.getPrimaryLedger()?.id ?: SeedData.DEFAULT_LEDGER_ID
    }

    fun observeAccounts(ledgerId: String = SeedData.DEFAULT_LEDGER_ID): Flow<List<AccountModel>> =
        dao.observeAccountsWithBalance(ledgerId).map { rows -> rows.map { it.toModel() } }

    fun observeRawTransactions(ledgerId: String = SeedData.DEFAULT_LEDGER_ID): Flow<List<TransactionWithPostings>> =
        dao.observeAllTransactions(ledgerId)

    fun observeBudgets(ledgerId: String = SeedData.DEFAULT_LEDGER_ID): Flow<List<BudgetEntity>> =
        dao.observeBudgets(ledgerId)

    fun mapTransactions(txList: List<TransactionWithPostings>, accounts: List<AccountModel>): List<TransactionItem> {
        val accountMap = accounts.associateBy { it.id }
        return txList.map { it.toItem(accountMap, zoneId) }
    }

    fun computeNetWorth(accounts: List<AccountModel>): NetWorthSummary {
        var assets = 0L; var liabilities = 0L; var receivables = 0L
        for (acc in accounts) {
            if (!acc.includeInNetWorth) continue
            when (acc.type) {
                AccountType.ASSET -> {
                    assets += acc.balance.minor
                    if (acc.subType == AccountSubType.RECEIVABLE) receivables += acc.balance.minor
                }
                AccountType.LIABILITY -> liabilities += acc.balance.minor
                else -> Unit
            }
        }
        return NetWorthSummary(Money(assets + liabilities), Money(assets), Money(-liabilities), Money(receivables))
    }

    fun computeMonthlySummary(yearMonth: YearMonth, allItems: List<TransactionItem>): MonthlySummary {
        val items = ArrayList<TransactionItem>()
        var totalExpense = 0L; var totalIncome = 0L
        val dailyExp = HashMap<LocalDate, Long>(); val dailyInc = HashMap<LocalDate, Long>()
        val startDay = yearMonth.atDay(1).toEpochDay()
        val endDay = yearMonth.atEndOfMonth().toEpochDay()

        // Binary-search first index with epochDay <= endDay on Room's occurred_at DESC list (O(log N), 0 extra space)
        var lo = 0; var hi = allItems.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (allItems[mid].epochDay > endDay) lo = mid + 1 else hi = mid
        }
        for (i in lo until allItems.size) {
            val item = allItems[i]
            if (item.epochDay < startDay) break
            items.add(item)
            if (item.excludeFromStats) continue
            for (p in item.postings) {
                when (p.accountType) {
                    AccountType.EXPENSE -> {
                        totalExpense += p.amount.minor
                        dailyExp[item.localDate] = (dailyExp[item.localDate] ?: 0L) + p.amount.minor
                    }
                    AccountType.INCOME -> {
                        val inc = -p.amount.minor
                        totalIncome += inc
                        dailyInc[item.localDate] = (dailyInc[item.localDate] ?: 0L) + inc
                    }
                    else -> Unit
                }
            }
        }
        val dailyTotals = (dailyExp.keys + dailyInc.keys).associateWith { d ->
            Money(dailyExp[d] ?: 0L) to Money(dailyInc[d] ?: 0L)
        }
        val anchor = if (yearMonth == YearMonth.now()) LocalDate.now() else yearMonth.atEndOfMonth()
        val last7 = (6 downTo 0).map { offset ->
            ((dailyExp[anchor.minusDays(offset.toLong())] ?: 0L).toDouble() / Money.SCALE.toDouble())
                .toFloat().coerceAtLeast(0f)
        }
        return MonthlySummary(yearMonth, Money(totalExpense), Money(totalIncome), Money(totalIncome - totalExpense), items, dailyTotals, last7)
    }

    suspend fun saveMonthlyBudget(limit: Money, ledgerId: String = SeedData.DEFAULT_LEDGER_ID) {
        dao.upsertBudget(BudgetEntity("budget-total-default", ledgerId, null, "DEFAULT", limit.minor, HlcClock.now()))
    }

    suspend fun commitDraft(draft: DraftTransaction): String {
        val (entity, postings) = toDbEntities(draft, HlcClock.now())
        dao.saveTransaction(entity, postings)
        return entity.id
    }

    suspend fun deleteTransaction(txId: String) = dao.softDeleteTransaction(txId, System.currentTimeMillis(), HlcClock.now())
    suspend fun restoreTransaction(txId: String) = dao.restoreTransaction(txId, HlcClock.now())

    suspend fun settleReimbursement(
        originalTxId: String, receivableAccountId: String, targetAssetId: String,
        advancedAmount: Money, settledAmount: Money, shortfallCategoryId: String?,
        note: String?, ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
    ) {
        val draft = LedgerEngine.reimburseSettle(
            ledgerId, System.currentTimeMillis(), receivableAccountId, targetAssetId,
            advancedAmount, settledAmount, shortfallCategoryId, originalTxId, note,
        )
        val hlc = HlcClock.now()
        val (entity, postings) = toDbEntities(draft, hlc)
        dao.settleReimbursementAtomic(entity, postings, originalTxId, ReimburseStatus.SETTLED.name, hlc)
    }

    suspend fun settleReimbursementPartial(
        originalTxId: String, receivableAccountId: String, targetAssetId: String,
        remainingReceivable: Money, receivedAmount: Money,
        note: String?, ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
    ): ReimburseStatus {
        val (draft, nextStatus) = ClosedLoopEngine.reimbursePartialSettle(
            ledgerId, System.currentTimeMillis(), receivableAccountId, targetAssetId,
            remainingReceivable, receivedAmount, originalTxId, note,
        )
        val hlc = HlcClock.now()
        val (entity, postings) = toDbEntities(draft, hlc)
        dao.settleReimbursementAtomic(entity, postings, originalTxId, nextStatus.name, hlc)
        return nextStatus
    }

    suspend fun reconcileAccount(
        accountId: String, actualBalance: Money,
        note: String? = "余额对账校准", ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
    ): Boolean {
        val current = Money(dao.getAccountBalanceMinor(accountId))
        val equityAcc = dao.findAccountBySubType(ledgerId, AccountSubType.EQUITY_ADJUST.name) ?: return false
        val now = System.currentTimeMillis()
        val draft = LedgerEngine.balanceAdjustment(ledgerId, now, accountId, equityAcc.id, current, actualBalance, note)
        if (draft != null) commitDraft(draft)
        dao.insertReconciliation(ReconciliationEntity(UuidV7.next(now), accountId, now, current.minor, actualBalance.minor, draft?.id))
        return draft != null
    }

    suspend fun createAccount(input: CreateAccountInput, ledgerId: String = SeedData.DEFAULT_LEDGER_ID): String {
        val now = System.currentTimeMillis()
        val accId = UuidV7.next(now)
        dao.upsertAccount(
            AccountEntity(
                id = accId, ledgerId = ledgerId, name = input.name.trim(),
                accountType = input.subType.defaultType.name, subType = input.subType.name,
                cardLast4 = input.cardLast4?.trim()?.ifEmpty { null },
                creditLimitMinor = input.creditLimit?.minor, billingDay = input.billingDay,
                repaymentDay = input.repaymentDay, includeInNetWorth = input.includeInNetWorth,
                iconKey = input.iconKey, sortOrder = 500, updatedHlc = HlcClock.now(now),
                bankCode = input.bankCode, bankName = input.bankName,
                brandColorHex = input.brandColorHex, accountNote = input.accountNote?.trim()?.ifEmpty { null },
            )
        )
        if (!input.initialBalance.isZero) {
            dao.findAccountBySubType(ledgerId, AccountSubType.EQUITY_OPENING.name)?.let { opening ->
                val target = if (input.subType.defaultType == AccountType.LIABILITY && input.initialBalance.isPositive) {
                    -input.initialBalance
                } else {
                    input.initialBalance
                }
                LedgerEngine.balanceAdjustment(ledgerId, now, accId, opening.id, Money.ZERO, target, "建账期初余额")
                    ?.let { commitDraft(it) }
            }
        }
        return accId
    }

    suspend fun exportEncryptedBackup(passphrase: String): ByteArray {
        val qeDao = db.quickEntryDao()
        val p2Dao = db.phase2Dao()
        return EncryptedBackupCodec.encrypt(
            BackupSnapshot(
                exportedAt = System.currentTimeMillis(), ledgers = dao.dumpLedgers(), accounts = dao.dumpAccounts(),
                transactions = dao.dumpTransactions(), postings = dao.dumpPostings(),
                budgets = dao.dumpBudgets(), reconciliations = dao.dumpReconciliations(),
                categoryRules = qeDao.dumpCategoryRules(), quickTemplates = qeDao.dumpQuickTemplates(),
                recurringRules = p2Dao.dumpRecurringRules(),
            ),
            passphrase,
        )
    }

    suspend fun importEncryptedBackup(blob: ByteArray, passphrase: String) {
        val s = EncryptedBackupCodec.decrypt(blob, passphrase)
        dao.replaceAllData(s.ledgers, s.accounts, s.transactions, s.postings, s.budgets, s.reconciliations)
        val qeDao = db.quickEntryDao()
        qeDao.clearCategoryRules()
        qeDao.clearQuickTemplates()
        if (s.categoryRules.isNotEmpty()) qeDao.insertAllCategoryRules(s.categoryRules)
        if (s.quickTemplates.isNotEmpty()) qeDao.upsertQuickTemplates(s.quickTemplates)
        val p2Dao = db.phase2Dao()
        p2Dao.clearRecurringRules()
        if (s.recurringRules.isNotEmpty()) p2Dao.upsertRecurringRules(s.recurringRules)
    }

    private fun toDbEntities(draft: DraftTransaction, hlc: String): Pair<TransactionEntity, List<PostingEntity>> {
        val v = LedgerEngine.validate(draft)
        val entity = TransactionEntity(
            v.id, v.ledgerId, v.kind.name, v.occurredAt, v.postedAt, v.payee, v.note,
            v.paymentChannel.name, v.discount.minor, v.source.name, v.externalId, v.linkedTxId,
            v.reimburseStatus.name, v.excludeFromBudget, v.excludeFromStats, hlc,
        )
        val postings = v.postings.map {
            PostingEntity(it.id, v.id, it.accountId, it.amount.minor, it.currency, it.baseAmount.minor, it.exchangeRatePpm, it.memo)
        }
        return entity to postings
    }
}

private fun AccountBalanceRow.toModel() = AccountModel(
    id = account.id, name = account.name,
    type = runCatching { AccountType.valueOf(account.accountType) }.getOrDefault(AccountType.ASSET),
    subType = runCatching { AccountSubType.valueOf(account.subType) }.getOrDefault(AccountSubType.CASH),
    balance = Money(balanceMinor), cardLast4 = account.cardLast4,
    creditLimit = account.creditLimitMinor?.let(::Money), billingDay = account.billingDay,
    repaymentDay = account.repaymentDay, includeInNetWorth = account.includeInNetWorth,
    iconKey = account.iconKey, sortOrder = account.sortOrder, bankCode = account.bankCode,
    bankName = account.bankName, brandColorHex = account.brandColorHex, accountNote = account.accountNote,
)

private fun joinParts(vararg parts: String?): String = parts.filterNot { it.isNullOrBlank() }.joinToString(" · ")

private fun TransactionWithPostings.toItem(accountMap: Map<String, AccountModel>, zoneId: ZoneId): TransactionItem {
    val kind = runCatching { TransactionKind.valueOf(transaction.txKind) }.getOrDefault(TransactionKind.EXPENSE)
    val channel = runCatching { PaymentChannel.valueOf(transaction.paymentChannel) }.getOrDefault(PaymentChannel.NONE)
    val reimburse = runCatching { ReimburseStatus.valueOf(transaction.reimburseStatus) }.getOrDefault(ReimburseStatus.NONE)
    val localDate = Instant.ofEpochMilli(transaction.occurredAt).atZone(zoneId).toLocalDate()

    val postingItems = postings.map { p ->
        val acc = accountMap[p.accountId]
        PostingItem(p.accountId, acc?.displayName ?: "已归档账户", acc?.type ?: AccountType.ASSET, acc?.iconKey ?: "wallet", Money(p.amountMinor), p.memo)
    }
    val exp = postingItems.firstOrNull { it.accountType == AccountType.EXPENSE }
    val inc = postingItems.firstOrNull { it.accountType == AccountType.INCOME }
    val outAcc = postingItems.firstOrNull { (it.accountType == AccountType.ASSET || it.accountType == AccountType.LIABILITY) && it.amount.isNegative }
    val inAcc = postingItems.firstOrNull { (it.accountType == AccountType.ASSET || it.accountType == AccountType.LIABILITY) && it.amount.isPositive }
    val note = transaction.note

    val (title, subtitle, iconKey, amount, isExp, isInc) = when (kind) {
        TransactionKind.EXPENSE -> DisplayTuple(
            transaction.payee ?: exp?.accountName ?: "支出",
            joinParts(note, (outAcc?.accountName ?: "") + if (channel != PaymentChannel.NONE) " · ${channel.label}" else ""),
            exp?.iconKey ?: "dots_three", -(exp?.amount ?: Money.ZERO), true, false,
        )
        TransactionKind.INCOME -> DisplayTuple(
            transaction.payee ?: inc?.accountName ?: "收入",
            joinParts(note, inAcc?.accountName),
            inc?.iconKey ?: "plus_circle", -(inc?.amount ?: Money.ZERO), false, true,
        )
        TransactionKind.TRANSFER, TransactionKind.REPAYMENT -> DisplayTuple(
            if (kind == TransactionKind.REPAYMENT) "还款 · ${inAcc?.accountName ?: ""}" else "${outAcc?.accountName ?: ""} → ${inAcc?.accountName ?: ""}",
            joinParts(
                if (kind == TransactionKind.REPAYMENT) "从 ${outAcc?.accountName ?: ""} 支付" else null,
                exp?.let { "含手续费 ${it.amount.format()}" }, note,
            ).ifEmpty { "账户互转" },
            if (kind == TransactionKind.REPAYMENT) "credit_card" else "arrows_left_right",
            outAcc?.amount?.absolute ?: Money.ZERO, false, false,
        )
        TransactionKind.REFUND -> DisplayTuple(
            "退款 · ${exp?.accountName ?: ""}", joinParts("退回 ${inAcc?.accountName ?: ""}", note),
            "arrow_u_up_left", inAcc?.amount ?: Money.ZERO, false, true,
        )
        TransactionKind.REIMBURSE_ADVANCE -> DisplayTuple(
            transaction.payee ?: "待报销垫付",
            joinParts(if (reimburse == ReimburseStatus.SETTLED) "已核销" else "待报销", outAcc?.accountName, note),
            "receipt", outAcc?.amount?.absolute ?: Money.ZERO, false, false,
        )
        TransactionKind.REIMBURSE_SETTLE -> DisplayTuple(
            "报销入账", joinParts("入账 ${inAcc?.accountName ?: ""}", exp?.let { "自担 ${it.amount.format()}" }),
            "check_circle", inAcc?.amount ?: Money.ZERO, false, true,
        )
        TransactionKind.DEBT_LEND -> DisplayTuple(
            transaction.payee?.let { "借给 $it" } ?: "借出", "${outAcc?.accountName ?: ""} → ${inAcc?.accountName ?: ""}",
            "hand_coins", outAcc?.amount?.absolute ?: Money.ZERO, false, false,
        )
        TransactionKind.DEBT_BORROW -> DisplayTuple(
            transaction.payee?.let { "向 $it 借入" } ?: "借入", "入账 ${inAcc?.accountName ?: ""}",
            "hand_coins", inAcc?.amount ?: Money.ZERO, false, false,
        )
        TransactionKind.DEBT_SETTLE -> DisplayTuple(
            transaction.payee?.let { "$it 还款" } ?: "债务核销", "${outAcc?.accountName ?: ""} → ${inAcc?.accountName ?: ""}",
            "check_circle", inAcc?.amount ?: Money.ZERO, false, false,
        )
        TransactionKind.AA_SPLIT -> {
            val my = exp?.amount ?: Money.ZERO
            DisplayTuple(
                transaction.payee ?: "AA 分摊 · ${exp?.accountName ?: ""}",
                "实付 ${(outAcc?.amount?.absolute ?: Money.ZERO).format()} · 自担 ${my.format()} · ${outAcc?.accountName ?: ""}",
                "users", -my, true, false,
            )
        }
        TransactionKind.ADJUST -> {
            val target = postingItems.firstOrNull { it.accountType != AccountType.EQUITY }
            DisplayTuple("对账校准 · ${target?.accountName ?: ""}", note ?: "不计入收支统计", "sliders", target?.amount ?: Money.ZERO, false, false)
        }
    }

    return TransactionItem(
        transaction.id, kind, transaction.occurredAt, localDate, title, subtitle,
        exp?.accountId ?: inc?.accountId, exp?.accountName ?: inc?.accountName,
        outAcc?.accountId ?: inAcc?.accountId, outAcc?.accountName ?: inAcc?.accountName,
        iconKey, amount, isExp, isInc, channel, Money(transaction.discountMinor),
        transaction.payee, note, transaction.source, transaction.externalId, transaction.linkedTxId, reimburse,
        transaction.excludeFromBudget, transaction.excludeFromStats, postingItems,
    )
}

private data class DisplayTuple(
    val title: String, val subtitle: String, val iconKey: String,
    val amount: Money, val isExp: Boolean, val isInc: Boolean,
)

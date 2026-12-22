package app.folio.data.repo

import androidx.compose.runtime.Immutable
import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.AnalyticsEngine
import app.folio.core.ledger.AnalyticsPeriodKind
import app.folio.core.ledger.AnalyticsReport
import app.folio.core.ledger.DateRange
import app.folio.core.ledger.DraftTransaction
import app.folio.core.ledger.HlcClock
import app.folio.core.ledger.LedgerAccountMeta
import app.folio.core.ledger.LedgerEngine
import app.folio.core.ledger.LedgerPostingRecord
import app.folio.core.ledger.LedgerTxRecord
import app.folio.core.ledger.Money
import app.folio.core.ledger.NetWorthPoint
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

@Immutable
data class AccountModel(
    val id: String,
    val name: String,
    val type: AccountType,
    val subType: AccountSubType,
    val balance: Money,
    val cardLast4: String? = null,
    val creditLimit: Money? = null,
    val billingDay: Int? = null,
    val repaymentDay: Int? = null,
    val includeInNetWorth: Boolean = true,
    val iconKey: String = "wallet",
    val sortOrder: Int = 0,
    val bankCode: String? = null,
    val bankName: String? = null,
    val brandColorHex: String? = null,
    val accountNote: String? = null,
) {
    val displayName: String
        get() = if (!cardLast4.isNullOrBlank()) "$name ($cardLast4)" else name

    val resolvedBank: BankPreset?
        get() = BankCatalog.findByCode(bankCode) ?: BankCatalog.matchByName(bankName ?: name)
}

@Immutable
data class PostingItem(
    val accountId: String,
    val accountName: String,
    val accountType: AccountType,
    val iconKey: String,
    val amount: Money,
    val memo: String?,
)

@Immutable
data class TransactionItem(
    val id: String,
    val kind: TransactionKind,
    val occurredAt: Long,
    val localDate: LocalDate,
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
    val paymentChannel: PaymentChannel,
    val discount: Money,
    val payee: String?,
    val note: String?,
    val source: String,
    val linkedTxId: String?,
    val reimburseStatus: ReimburseStatus,
    val excludeFromBudget: Boolean,
    val excludeFromStats: Boolean,
    val postings: List<PostingItem>,
)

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
    val savedDiscount: Money,
    val transactions: List<TransactionItem>,
    val dailyTotals: Map<LocalDate, Pair<Money, Money>>,
    val categoryBreakdown: List<CategorySpend>,
    val incomeCategoryBreakdown: List<CategorySpend>,
    val last7DaysExpense: List<Float>,
)

@Immutable
data class CategorySpend(
    val categoryId: String,
    val categoryName: String,
    val iconKey: String,
    val amount: Money,
    val ratio: Float,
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

    fun mapTransactions(
        txList: List<TransactionWithPostings>,
        accounts: List<AccountModel>,
    ): List<TransactionItem> {
        val accountMap = accounts.associateBy { it.id }
        return txList.map { it.toItem(accountMap, zoneId) }
    }

    fun computeNetWorth(accounts: List<AccountModel>): NetWorthSummary {
        var assets = 0L
        var liabilities = 0L
        var receivables = 0L
        accounts.forEach { acc ->
            if (!acc.includeInNetWorth) return@forEach
            when (acc.type) {
                AccountType.ASSET -> {
                    assets += acc.balance.minor
                    if (acc.subType == AccountSubType.RECEIVABLE) {
                        receivables += acc.balance.minor
                    }
                }
                AccountType.LIABILITY -> {
                    liabilities += acc.balance.minor
                }
                else -> Unit
            }
        }
        return NetWorthSummary(
            netWorth = Money(assets + liabilities),
            totalAssets = Money(assets),
            totalLiabilities = Money(-liabilities),
            totalReceivables = Money(receivables),
        )
    }

    fun computeMonthlySummary(
        yearMonth: YearMonth,
        allItems: List<TransactionItem>,
        accounts: List<AccountModel>,
    ): MonthlySummary {
        val accountMap = accounts.associateBy { it.id }
        val items = allItems.filter { YearMonth.from(it.localDate) == yearMonth }
        var totalExpense = 0L
        var totalIncome = 0L
        var totalDiscount = 0L
        val dailyExp = mutableMapOf<LocalDate, Long>()
        val dailyInc = mutableMapOf<LocalDate, Long>()
        val catExp = mutableMapOf<String, Long>()
        val catInc = mutableMapOf<String, Long>()

        items.forEach { item ->
            if (item.excludeFromStats) return@forEach
            totalDiscount += item.discount.minor
            item.postings.forEach { p ->
                when (p.accountType) {
                    AccountType.EXPENSE -> {
                        totalExpense += p.amount.minor
                        dailyExp[item.localDate] = (dailyExp[item.localDate] ?: 0L) + p.amount.minor
                        catExp[p.accountId] = (catExp[p.accountId] ?: 0L) + p.amount.minor
                    }
                    AccountType.INCOME -> {
                        val inc = -p.amount.minor
                        totalIncome += inc
                        dailyInc[item.localDate] = (dailyInc[item.localDate] ?: 0L) + inc
                        catInc[p.accountId] = (catInc[p.accountId] ?: 0L) + inc
                    }
                    else -> Unit
                }
            }
        }

        val allDates = (dailyExp.keys + dailyInc.keys)
        val dailyTotals = allDates.associateWith { d ->
            Money(dailyExp[d] ?: 0L) to Money(dailyInc[d] ?: 0L)
        }

        val positiveTotalExp = totalExpense.coerceAtLeast(1L)
        val breakdown = catExp.entries
            .filter { it.value > 0L }
            .sortedByDescending { it.value }
            .map { (catId, minor) ->
                val acc = accountMap[catId]
                CategorySpend(
                    categoryId = catId,
                    categoryName = acc?.name ?: "其他",
                    iconKey = acc?.iconKey ?: "dots_three",
                    amount = Money(minor),
                    ratio = (minor.toDouble() / positiveTotalExp.toDouble()).toFloat().coerceIn(0f, 1f),
                )
            }

        val positiveTotalInc = totalIncome.coerceAtLeast(1L)
        val incomeBreakdown = catInc.entries
            .filter { it.value > 0L }
            .sortedByDescending { it.value }
            .map { (catId, minor) ->
                val acc = accountMap[catId]
                CategorySpend(
                    categoryId = catId,
                    categoryName = acc?.name ?: "其他收入",
                    iconKey = acc?.iconKey ?: "plus_circle",
                    amount = Money(minor),
                    ratio = (minor.toDouble() / positiveTotalInc.toDouble()).toFloat().coerceIn(0f, 1f),
                )
            }

        val anchor = if (yearMonth == YearMonth.now()) LocalDate.now() else yearMonth.atEndOfMonth()
        val last7 = (6 downTo 0).map { offset ->
            val d = anchor.minusDays(offset.toLong())
            ((dailyExp[d] ?: 0L).toDouble() / Money.SCALE.toDouble()).toFloat().coerceAtLeast(0f)
        }

        return MonthlySummary(
            yearMonth = yearMonth,
            expense = Money(totalExpense),
            income = Money(totalIncome),
            net = Money(totalIncome - totalExpense),
            savedDiscount = Money(totalDiscount),
            transactions = items,
            dailyTotals = dailyTotals,
            categoryBreakdown = breakdown,
            incomeCategoryBreakdown = incomeBreakdown,
            last7DaysExpense = last7,
        )
    }

    fun computeAnalyticsReport(
        periodKind: AnalyticsPeriodKind,
        anchorDate: LocalDate,
        customRange: DateRange?,
        allItems: List<TransactionItem>,
        accounts: List<AccountModel>,
    ): AnalyticsReport {
        val accountMetaMap = accounts.associate { acc ->
            acc.id to LedgerAccountMeta(
                id = acc.id,
                name = acc.name,
                type = acc.type,
                subType = acc.subType,
                iconKey = acc.iconKey,
                currentBalance = acc.balance,
                includeInNetWorth = acc.includeInNetWorth,
            )
        }
        val txRecords = allItems.map { it.toLedgerRecord() }
        val range = AnalyticsEngine.resolveRange(
            kind = periodKind,
            anchorDate = anchorDate,
            customRange = customRange,
            allDates = allItems.map { it.localDate },
        )
        return AnalyticsEngine.computeReport(
            periodKind = periodKind,
            range = range,
            allTxs = txRecords,
            accounts = accountMetaMap,
        )
    }

    fun computeNetWorthSeries(
        accounts: List<AccountModel>,
        allItems: List<TransactionItem>,
        monthsBack: Int = 6,
    ): List<NetWorthPoint> {
        val metas = accounts.map { acc ->
            LedgerAccountMeta(
                id = acc.id,
                name = acc.name,
                type = acc.type,
                subType = acc.subType,
                iconKey = acc.iconKey,
                currentBalance = acc.balance,
                includeInNetWorth = acc.includeInNetWorth,
            )
        }
        val txRecords = allItems.map { it.toLedgerRecord() }
        return AnalyticsEngine.computeNetWorthSeries(
            accounts = metas,
            allTxs = txRecords,
            monthsBack = monthsBack,
        )
    }

    private fun TransactionItem.toLedgerRecord(): LedgerTxRecord = LedgerTxRecord(
        id = id,
        localDate = localDate,
        kind = kind,
        paymentChannel = paymentChannel,
        discount = discount,
        excludeFromStats = excludeFromStats,
        postings = postings.map { p ->
            LedgerPostingRecord(
                accountId = p.accountId,
                accountType = p.accountType,
                amount = p.amount,
            )
        },
    )

    fun observeNetWorth(ledgerId: String = SeedData.DEFAULT_LEDGER_ID): Flow<NetWorthSummary> =
        observeAccounts(ledgerId).map { accounts ->
            var assets = 0L
            var liabilities = 0L
            var receivables = 0L
            accounts.forEach { acc ->
                if (!acc.includeInNetWorth) return@forEach
                when (acc.type) {
                    AccountType.ASSET -> {
                        assets += acc.balance.minor
                        if (acc.subType == AccountSubType.RECEIVABLE) {
                            receivables += acc.balance.minor
                        }
                    }
                    AccountType.LIABILITY -> {
                        liabilities += acc.balance.minor
                    }
                    else -> Unit
                }
            }
            NetWorthSummary(
                netWorth = Money(assets + liabilities),
                totalAssets = Money(assets),
                totalLiabilities = Money(-liabilities),
                totalReceivables = Money(receivables),
            )
        }

    fun observeAllTransactions(ledgerId: String = SeedData.DEFAULT_LEDGER_ID): Flow<List<TransactionItem>> =
        combine(
            dao.observeAllTransactions(ledgerId),
            observeAccounts(ledgerId),
        ) { txList, accounts ->
            val accountMap = accounts.associateBy { it.id }
            txList.map { it.toItem(accountMap, zoneId) }
        }

    fun observeMonthlySummary(
        yearMonth: YearMonth,
        ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
    ): Flow<MonthlySummary> {
        val startMs = yearMonth.atDay(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        val endMs = yearMonth.plusMonths(1).atDay(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        return combine(
            dao.observeTransactionsInRange(ledgerId, startMs, endMs),
            observeAccounts(ledgerId),
        ) { txList, accounts ->
            val accountMap = accounts.associateBy { it.id }
            val items = txList.map { it.toItem(accountMap, zoneId) }
            var totalExpense = 0L
            var totalIncome = 0L
            var totalDiscount = 0L
            val dailyExp = mutableMapOf<LocalDate, Long>()
            val dailyInc = mutableMapOf<LocalDate, Long>()
            val catExp = mutableMapOf<String, Long>()
            val catInc = mutableMapOf<String, Long>()

            items.forEach { item ->
                if (item.excludeFromStats) return@forEach
                totalDiscount += item.discount.minor
                item.postings.forEach { p ->
                    when (p.accountType) {
                        AccountType.EXPENSE -> {
                            totalExpense += p.amount.minor
                            dailyExp[item.localDate] = (dailyExp[item.localDate] ?: 0L) + p.amount.minor
                            catExp[p.accountId] = (catExp[p.accountId] ?: 0L) + p.amount.minor
                        }
                        AccountType.INCOME -> {
                            val inc = -p.amount.minor
                            totalIncome += inc
                            dailyInc[item.localDate] = (dailyInc[item.localDate] ?: 0L) + inc
                            catInc[p.accountId] = (catInc[p.accountId] ?: 0L) + inc
                        }
                        else -> Unit
                    }
                }
            }

            val allDates = (dailyExp.keys + dailyInc.keys)
            val dailyTotals = allDates.associateWith { d ->
                Money(dailyExp[d] ?: 0L) to Money(dailyInc[d] ?: 0L)
            }

            val positiveTotalExp = totalExpense.coerceAtLeast(1L)
            val breakdown = catExp.entries
                .filter { it.value > 0L }
                .sortedByDescending { it.value }
                .map { (catId, minor) ->
                    val acc = accountMap[catId]
                    CategorySpend(
                        categoryId = catId,
                        categoryName = acc?.name ?: "其他",
                        iconKey = acc?.iconKey ?: "dots_three",
                        amount = Money(minor),
                        ratio = (minor.toDouble() / positiveTotalExp.toDouble()).toFloat().coerceIn(0f, 1f),
                    )
                }

            val positiveTotalInc = totalIncome.coerceAtLeast(1L)
            val incomeBreakdown = catInc.entries
                .filter { it.value > 0L }
                .sortedByDescending { it.value }
                .map { (catId, minor) ->
                    val acc = accountMap[catId]
                    CategorySpend(
                        categoryId = catId,
                        categoryName = acc?.name ?: "其他收入",
                        iconKey = acc?.iconKey ?: "plus_circle",
                        amount = Money(minor),
                        ratio = (minor.toDouble() / positiveTotalInc.toDouble()).toFloat().coerceIn(0f, 1f),
                    )
                }

            val anchor = if (yearMonth == YearMonth.now()) LocalDate.now() else yearMonth.atEndOfMonth()
            val last7 = (6 downTo 0).map { offset ->
                val d = anchor.minusDays(offset.toLong())
                ((dailyExp[d] ?: 0L).toDouble() / Money.SCALE.toDouble()).toFloat().coerceAtLeast(0f)
            }

            MonthlySummary(
                yearMonth = yearMonth,
                expense = Money(totalExpense),
                income = Money(totalIncome),
                net = Money(totalIncome - totalExpense),
                savedDiscount = Money(totalDiscount),
                transactions = items,
                dailyTotals = dailyTotals,
                categoryBreakdown = breakdown,
                incomeCategoryBreakdown = incomeBreakdown,
                last7DaysExpense = last7,
            )
        }
    }

    fun observeMonthlyBudget(
        yearMonth: YearMonth,
        ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
    ): Flow<Money?> = dao.observeBudgets(ledgerId).map { list ->
        val ym = yearMonth.toString()
        val exact = list.firstOrNull { it.accountId == null && it.yearMonth == ym }
        val fallback = list.firstOrNull { it.accountId == null && it.yearMonth == "DEFAULT" }
        (exact ?: fallback)?.let { Money(it.limitMinor) }
    }

    suspend fun saveMonthlyBudget(
        limit: Money,
        ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
    ) {
        dao.upsertBudget(
            BudgetEntity(
                id = "budget-total-default",
                ledgerId = ledgerId,
                accountId = null,
                yearMonth = "DEFAULT",
                limitMinor = limit.minor,
                updatedHlc = HlcClock.now(),
            )
        )
    }

    suspend fun commitDraft(draft: DraftTransaction): String {
        val valid = LedgerEngine.validate(draft)
        val hlc = HlcClock.now()
        val entity = TransactionEntity(
            id = valid.id,
            ledgerId = valid.ledgerId,
            txKind = valid.kind.name,
            occurredAt = valid.occurredAt,
            postedAt = valid.postedAt,
            payee = valid.payee,
            note = valid.note,
            paymentChannel = valid.paymentChannel.name,
            discountMinor = valid.discount.minor,
            source = valid.source.name,
            externalId = valid.externalId,
            linkedTxId = valid.linkedTxId,
            reimburseStatus = valid.reimburseStatus.name,
            excludeFromBudget = valid.excludeFromBudget,
            excludeFromStats = valid.excludeFromStats,
            updatedHlc = hlc,
        )
        val postings = valid.postings.map { p ->
            PostingEntity(
                id = p.id,
                transactionId = valid.id,
                accountId = p.accountId,
                amountMinor = p.amount.minor,
                currency = p.currency,
                baseAmountMinor = p.baseAmount.minor,
                exchangeRatePpm = p.exchangeRatePpm,
                memo = p.memo,
            )
        }
        dao.saveTransaction(entity, postings)
        return valid.id
    }

    suspend fun deleteTransaction(txId: String) {
        dao.softDeleteTransaction(txId, System.currentTimeMillis(), HlcClock.now())
    }

    suspend fun restoreTransaction(txId: String) {
        dao.restoreTransaction(txId, HlcClock.now())
    }

    suspend fun settleReimbursement(
        originalTxId: String,
        receivableAccountId: String,
        targetAssetId: String,
        advancedAmount: Money,
        settledAmount: Money,
        shortfallCategoryId: String?,
        note: String?,
        ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
    ) {
        val draft = LedgerEngine.reimburseSettle(
            ledgerId = ledgerId,
            occurredAt = System.currentTimeMillis(),
            receivableAccountId = receivableAccountId,
            targetAssetId = targetAssetId,
            advancedAmount = advancedAmount,
            settledAmount = settledAmount,
            shortfallExpenseCategoryId = shortfallCategoryId,
            linkedTxId = originalTxId,
            note = note,
        )
        commitDraft(draft)
        dao.updateReimburseStatus(originalTxId, ReimburseStatus.SETTLED.name, HlcClock.now())
    }

    suspend fun reconcileAccount(
        accountId: String,
        actualBalance: Money,
        note: String? = "余额对账校准",
        ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
    ): Boolean {
        val current = Money(dao.getAccountBalanceMinor(accountId))
        val equityAcc = dao.findAccountBySubType(ledgerId, AccountSubType.EQUITY_ADJUST.name)
            ?: return false
        val now = System.currentTimeMillis()
        val draft = LedgerEngine.balanceAdjustment(
            ledgerId = ledgerId,
            occurredAt = now,
            accountId = accountId,
            equityAccountId = equityAcc.id,
            currentBalance = current,
            actualBalance = actualBalance,
            note = note,
        )
        if (draft != null) {
            commitDraft(draft)
        }
        dao.insertReconciliation(
            ReconciliationEntity(
                id = UuidV7.next(now),
                accountId = accountId,
                checkedAt = now,
                expectedMinor = current.minor,
                actualMinor = actualBalance.minor,
                adjustmentTxId = draft?.id,
            )
        )
        return draft != null
    }

    suspend fun createAccount(
        name: String,
        subType: AccountSubType,
        initialBalance: Money = Money.ZERO,
        cardLast4: String? = null,
        creditLimit: Money? = null,
        billingDay: Int? = null,
        repaymentDay: Int? = null,
        includeInNetWorth: Boolean = true,
        iconKey: String = "wallet",
        bankCode: String? = null,
        bankName: String? = null,
        brandColorHex: String? = null,
        accountNote: String? = null,
        ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
    ): String {
        val now = System.currentTimeMillis()
        val accId = UuidV7.next(now)
        val entity = AccountEntity(
            id = accId,
            ledgerId = ledgerId,
            name = name.trim(),
            accountType = subType.defaultType.name,
            subType = subType.name,
            cardLast4 = cardLast4?.trim()?.ifEmpty { null },
            creditLimitMinor = creditLimit?.minor,
            billingDay = billingDay,
            repaymentDay = repaymentDay,
            includeInNetWorth = includeInNetWorth,
            iconKey = iconKey,
            sortOrder = 500,
            updatedHlc = HlcClock.now(now),
            bankCode = bankCode,
            bankName = bankName,
            brandColorHex = brandColorHex,
            accountNote = accountNote?.trim()?.ifEmpty { null },
        )
        dao.upsertAccount(entity)
        if (!initialBalance.isZero) {
            val opening = dao.findAccountBySubType(ledgerId, AccountSubType.EQUITY_OPENING.name)
            if (opening != null) {
                val targetBalance = if (subType.defaultType == AccountType.LIABILITY && initialBalance.isPositive) {
                    -initialBalance
                } else {
                    initialBalance
                }
                val draft = LedgerEngine.balanceAdjustment(
                    ledgerId = ledgerId,
                    occurredAt = now,
                    accountId = accId,
                    equityAccountId = opening.id,
                    currentBalance = Money.ZERO,
                    actualBalance = targetBalance,
                    note = "建账期初余额",
                )
                if (draft != null) commitDraft(draft)
            }
        }
        return accId
    }

    suspend fun updateAccount(
        accountId: String,
        name: String,
        cardLast4: String?,
        creditLimit: Money?,
        billingDay: Int?,
        repaymentDay: Int?,
        includeInNetWorth: Boolean,
        bankCode: String?,
        bankName: String?,
        brandColorHex: String?,
        accountNote: String?,
    ) {
        val existing = dao.getAccountById(accountId) ?: return
        dao.upsertAccount(
            existing.copy(
                name = name.trim().ifEmpty { existing.name },
                cardLast4 = cardLast4?.trim()?.ifEmpty { null },
                creditLimitMinor = creditLimit?.minor,
                billingDay = billingDay,
                repaymentDay = repaymentDay,
                includeInNetWorth = includeInNetWorth,
                bankCode = bankCode ?: existing.bankCode,
                bankName = bankName ?: existing.bankName,
                brandColorHex = brandColorHex ?: existing.brandColorHex,
                accountNote = accountNote?.trim()?.ifEmpty { null },
                updatedHlc = HlcClock.now(),
            )
        )
    }

    suspend fun exportEncryptedBackup(passphrase: String): ByteArray {
        val snapshot = BackupSnapshot(
            exportedAt = System.currentTimeMillis(),
            ledgers = dao.dumpLedgers(),
            accounts = dao.dumpAccounts(),
            transactions = dao.dumpTransactions(),
            postings = dao.dumpPostings(),
            budgets = dao.dumpBudgets(),
            reconciliations = dao.dumpReconciliations(),
        )
        return EncryptedBackupCodec.encrypt(snapshot, passphrase)
    }

    suspend fun importEncryptedBackup(blob: ByteArray, passphrase: String) {
        val snapshot = EncryptedBackupCodec.decrypt(blob, passphrase)
        dao.replaceAllData(
            ledgers = snapshot.ledgers,
            accounts = snapshot.accounts,
            transactions = snapshot.transactions,
            postings = snapshot.postings,
            budgets = snapshot.budgets,
            reconciliations = snapshot.reconciliations,
        )
    }
}

private fun AccountBalanceRow.toModel(): AccountModel = AccountModel(
    id = account.id,
    name = account.name,
    type = runCatching { AccountType.valueOf(account.accountType) }.getOrDefault(AccountType.ASSET),
    subType = runCatching { AccountSubType.valueOf(account.subType) }.getOrDefault(AccountSubType.CASH),
    balance = Money(balanceMinor),
    cardLast4 = account.cardLast4,
    creditLimit = account.creditLimitMinor?.let(::Money),
    billingDay = account.billingDay,
    repaymentDay = account.repaymentDay,
    includeInNetWorth = account.includeInNetWorth,
    iconKey = account.iconKey,
    sortOrder = account.sortOrder,
    bankCode = account.bankCode,
    bankName = account.bankName,
    brandColorHex = account.brandColorHex,
    accountNote = account.accountNote,
)

private fun TransactionWithPostings.toItem(
    accountMap: Map<String, AccountModel>,
    zoneId: ZoneId,
): TransactionItem {
    val kind = runCatching { TransactionKind.valueOf(transaction.txKind) }.getOrDefault(TransactionKind.EXPENSE)
    val channel = runCatching { PaymentChannel.valueOf(transaction.paymentChannel) }.getOrDefault(PaymentChannel.NONE)
    val reimburse = runCatching { ReimburseStatus.valueOf(transaction.reimburseStatus) }.getOrDefault(ReimburseStatus.NONE)
    val localDate = Instant.ofEpochMilli(transaction.occurredAt).atZone(zoneId).toLocalDate()

    val postingItems = postings.map { p ->
        val acc = accountMap[p.accountId]
        PostingItem(
            accountId = p.accountId,
            accountName = acc?.displayName ?: "已归档账户",
            accountType = acc?.type ?: AccountType.ASSET,
            iconKey = acc?.iconKey ?: "wallet",
            amount = Money(p.amountMinor),
            memo = p.memo,
        )
    }

    val expPosting = postingItems.firstOrNull { it.accountType == AccountType.EXPENSE }
    val incPosting = postingItems.firstOrNull { it.accountType == AccountType.INCOME }
    val fundingOut = postingItems.firstOrNull {
        (it.accountType == AccountType.ASSET || it.accountType == AccountType.LIABILITY) && it.amount.isNegative
    }
    val fundingIn = postingItems.firstOrNull {
        (it.accountType == AccountType.ASSET || it.accountType == AccountType.LIABILITY) && it.amount.isPositive
    }

    val (title, subtitle, iconKey, amount, isExp, isInc) = when (kind) {
        TransactionKind.EXPENSE -> {
            val t = transaction.payee ?: expPosting?.accountName ?: "支出"
            val channelSuffix = if (channel != PaymentChannel.NONE) " · ${channel.label}" else ""
            val accLabel = (fundingOut?.accountName ?: "") + channelSuffix
            val sub = buildString {
                if (!transaction.note.isNullOrBlank()) {
                    append(transaction.note)
                    if (accLabel.isNotBlank()) append(" · ")
                }
                append(accLabel)
            }
            DisplayTuple(t, sub, expPosting?.iconKey ?: "dots_three", -(expPosting?.amount ?: Money.ZERO), true, false)
        }
        TransactionKind.INCOME -> {
            val t = transaction.payee ?: incPosting?.accountName ?: "收入"
            val sub = buildString {
                if (!transaction.note.isNullOrBlank()) {
                    append(transaction.note)
                    if (fundingIn != null) append(" · ")
                }
                append(fundingIn?.accountName ?: "")
            }
            DisplayTuple(t, sub, incPosting?.iconKey ?: "plus_circle", -(incPosting?.amount ?: Money.ZERO), false, true)
        }
        TransactionKind.TRANSFER, TransactionKind.REPAYMENT -> {
            val t = if (kind == TransactionKind.REPAYMENT) {
                "还款 · ${fundingIn?.accountName ?: ""}"
            } else {
                "${fundingOut?.accountName ?: ""} → ${fundingIn?.accountName ?: ""}"
            }
            val sub = buildString {
                if (kind == TransactionKind.REPAYMENT) append("从 ${fundingOut?.accountName ?: ""} 支付")
                if (expPosting != null) {
                    if (isNotEmpty()) append(" · ")
                    append("含手续费 ${expPosting.amount.format()}")
                }
                if (!transaction.note.isNullOrBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(transaction.note)
                }
            }.ifEmpty { "账户互转" }
            val amt = fundingOut?.amount?.absolute ?: Money.ZERO
            DisplayTuple(t, sub, if (kind == TransactionKind.REPAYMENT) "credit_card" else "arrows_left_right", amt, false, false)
        }
        TransactionKind.REFUND -> {
            val t = "退款 · ${expPosting?.accountName ?: ""}"
            val sub = buildString {
                append("退回 ${fundingIn?.accountName ?: ""}")
                if (!transaction.note.isNullOrBlank()) append(" · ${transaction.note}")
            }
            DisplayTuple(t, sub, "arrow_u_up_left", fundingIn?.amount ?: Money.ZERO, false, true)
        }
        TransactionKind.REIMBURSE_ADVANCE -> {
            val t = transaction.payee ?: "待报销垫付"
            val statusTag = if (reimburse == ReimburseStatus.SETTLED) "已核销" else "待报销"
            val sub = "$statusTag · ${fundingOut?.accountName ?: ""}" +
                (transaction.note?.let { " · $it" } ?: "")
            DisplayTuple(t, sub, "receipt", fundingOut?.amount?.absolute ?: Money.ZERO, false, false)
        }
        TransactionKind.REIMBURSE_SETTLE -> {
            val t = "报销入账"
            val sub = "入账 ${fundingIn?.accountName ?: ""}" +
                (expPosting?.let { " · 自担 ${it.amount.format()}" } ?: "")
            DisplayTuple(t, sub, "check_circle", fundingIn?.amount ?: Money.ZERO, false, true)
        }
        TransactionKind.DEBT_LEND -> {
            val t = transaction.payee?.let { "借给 $it" } ?: "借出"
            val sub = "${fundingOut?.accountName ?: ""} → ${fundingIn?.accountName ?: ""}"
            DisplayTuple(t, sub, "hand_coins", fundingOut?.amount?.absolute ?: Money.ZERO, false, false)
        }
        TransactionKind.DEBT_BORROW -> {
            val t = transaction.payee?.let { "向 $it 借入" } ?: "借入"
            val sub = "入账 ${fundingIn?.accountName ?: ""}"
            DisplayTuple(t, sub, "hand_coins", fundingIn?.amount ?: Money.ZERO, false, false)
        }
        TransactionKind.DEBT_SETTLE -> {
            val t = transaction.payee?.let { "$it 还款" } ?: "债务核销"
            val sub = "${fundingOut?.accountName ?: ""} → ${fundingIn?.accountName ?: ""}"
            DisplayTuple(t, sub, "check_circle", fundingIn?.amount ?: Money.ZERO, false, false)
        }
        TransactionKind.AA_SPLIT -> {
            val t = transaction.payee ?: "AA 分摊 · ${expPosting?.accountName ?: ""}"
            val my = expPosting?.amount ?: Money.ZERO
            val total = fundingOut?.amount?.absolute ?: Money.ZERO
            val sub = "实付 ${total.format()} · 自担 ${my.format()} · ${fundingOut?.accountName ?: ""}"
            DisplayTuple(t, sub, "users", -my, true, false)
        }
        TransactionKind.ADJUST -> {
            val target = postingItems.firstOrNull { it.accountType != AccountType.EQUITY }
            val t = "对账校准 · ${target?.accountName ?: ""}"
            val sub = transaction.note ?: "不计入收支统计"
            DisplayTuple(t, sub, "sliders", target?.amount ?: Money.ZERO, false, false)
        }
    }

    return TransactionItem(
        id = transaction.id,
        kind = kind,
        occurredAt = transaction.occurredAt,
        localDate = localDate,
        title = title,
        subtitle = subtitle,
        primaryCategoryId = expPosting?.accountId ?: incPosting?.accountId,
        primaryCategoryName = expPosting?.accountName ?: incPosting?.accountName,
        primaryAccountId = fundingOut?.accountId ?: fundingIn?.accountId,
        primaryAccountName = fundingOut?.accountName ?: fundingIn?.accountName,
        iconKey = iconKey,
        displayAmount = amount,
        isExpenseDisplay = isExp,
        isIncomeDisplay = isInc,
        paymentChannel = channel,
        discount = Money(transaction.discountMinor),
        payee = transaction.payee,
        note = transaction.note,
        source = transaction.source,
        linkedTxId = transaction.linkedTxId,
        reimburseStatus = reimburse,
        excludeFromBudget = transaction.excludeFromBudget,
        excludeFromStats = transaction.excludeFromStats,
        postings = postingItems,
    )
}

private data class DisplayTuple(
    val title: String,
    val subtitle: String,
    val iconKey: String,
    val amount: Money,
    val isExp: Boolean,
    val isInc: Boolean,
)

package app.folio.data.repo

import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.ClosedLoopEngine
import app.folio.core.ledger.DraftTransaction
import app.folio.core.ledger.HlcClock
import app.folio.core.ledger.LedgerEngine
import app.folio.core.ledger.Money
import app.folio.core.ledger.PaymentChannel
import app.folio.core.ledger.ReimburseStatus
import app.folio.core.ledger.UuidV7
import app.folio.data.backup.BackupSnapshot
import app.folio.data.backup.BackupPreviewInfo
import app.folio.data.backup.EncryptedBackupCodec
import app.folio.data.backup.SnapshotRestoreHelper
import app.folio.data.db.AccountEntity
import app.folio.data.db.BudgetEntity
import app.folio.data.db.FolioDatabase
import app.folio.data.db.LedgerEntity
import app.folio.data.db.PostingEntity
import app.folio.data.db.ReconciliationEntity
import app.folio.data.db.SeedData
import app.folio.data.db.TagEntity
import app.folio.data.db.TransactionEntity
import app.folio.data.db.TransactionWithPostings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class FolioRepository(
    private val db: FolioDatabase,
    private val safetyBackupDir: File? = null,
) {
    private val dao = db.dao()
    private val zoneId: ZoneId = ZoneId.systemDefault()

    suspend fun ensureSeeded(): String {
        val ledgerId = if (dao.countActiveLedgers() == 0) {
            dao.upsertLedgers(listOf(SeedData.defaultLedger()))
            dao.upsertAccounts(SeedData.defaultAccounts())
            SeedData.DEFAULT_LEDGER_ID
        } else {
            val primaryId = dao.getPrimaryLedger()?.id ?: SeedData.DEFAULT_LEDGER_ID
            for (activeId in dao.getActiveLedgerIds()) {
                val existingIds = dao.getActiveAccountIds(activeId).toHashSet()
                val missingSubs = SeedData.defaultSubcategoryAccounts(activeId).filter { sub ->
                    sub.id !in existingIds && (sub.parentId == null || sub.parentId in existingIds)
                }
                if (missingSubs.isNotEmpty()) {
                    dao.insertAccountsIgnore(missingSubs)
                }
            }
            primaryId
        }
        ensureDefaultTagsSeeded()
        return ledgerId
    }

    private suspend fun ensureDefaultTagsSeeded() {
        if (dao.countActiveTags() > 0) return
        val now = System.currentTimeMillis()
        dao.upsertTags(
            listOf(
                TagEntity("tag-business-trip", "出差", "#2E74F6", 0, now),
                TagEntity("tag-gathering", "聚餐", "#F68002", 1, now),
                TagEntity("tag-online", "网购", "#E03E86", 2, now),
                TagEntity("tag-reimburse", "可报销", "#11C251", 3, now),
                TagEntity("tag-anniversary", "纪念日", "#7C5CFF", 4, now),
            ),
        )
    }

    fun observeLedgers(): Flow<List<LedgerModel>> =
        dao.observeLedgers().map { rows ->
            rows.map { LedgerModel(it.id, it.name, it.baseCurrency, it.sortOrder) }
        }

    suspend fun createLedger(name: String): LedgerModel {
        val clean = name.trim()
        require(clean.isNotEmpty()) { "账本名称不能为空" }
        val now = System.currentTimeMillis()
        val id = "ledger-${UuidV7.next(now)}"
        val count = dao.countActiveLedgers()
        val entity = LedgerEntity(
            id = id,
            name = clean.take(16),
            baseCurrency = "CNY",
            sortOrder = count,
            archived = false,
            updatedHlc = HlcClock.now(now),
        )
        dao.upsertLedgers(listOf(entity))
        dao.upsertAccounts(SeedData.defaultAccounts(id))
        return LedgerModel(entity.id, entity.name, entity.baseCurrency, entity.sortOrder)
    }

    suspend fun renameLedger(ledgerId: String, newName: String) {
        val clean = newName.trim()
        require(clean.isNotEmpty()) { "账本名称不能为空" }
        dao.renameLedger(ledgerId, clean.take(16), HlcClock.now())
    }

    suspend fun deleteLedger(ledgerId: String) {
        val activeCount = dao.countActiveLedgers()
        require(activeCount > 1) { "至少需要保留一个账本" }
        val now = System.currentTimeMillis()
        dao.softDeleteLedger(ledgerId, now, HlcClock.now(now))
    }

    fun observeAccounts(ledgerId: String = SeedData.DEFAULT_LEDGER_ID): Flow<List<AccountModel>> =
        dao.observeAccountsWithBalance(ledgerId).map { rows -> rows.map { it.toModel() } }

    fun observeAllAccounts(ledgerId: String = SeedData.DEFAULT_LEDGER_ID): Flow<List<AccountModel>> =
        dao.observeAllAccountsWithBalance(ledgerId).map { rows -> rows.map { it.toModel() } }

    suspend fun setAccountArchived(accountId: String, archived: Boolean) {
        dao.setAccountArchived(accountId, archived, HlcClock.now())
    }

    suspend fun renameAccount(accountId: String, newName: String) {
        val clean = newName.trim()
        require(clean.isNotEmpty()) { "账户名称不能为空" }
        dao.renameAccount(accountId, clean.take(24), HlcClock.now())
    }

    fun observeRawTransactions(ledgerId: String = SeedData.DEFAULT_LEDGER_ID): Flow<List<TransactionWithPostings>> =
        dao.observeAllTransactions(ledgerId)

    fun observeBudgets(ledgerId: String = SeedData.DEFAULT_LEDGER_ID): Flow<List<BudgetEntity>> =
        dao.observeBudgets(ledgerId)

    fun observeTags(): Flow<List<TagModel>> =
        dao.observeTags().map { rows -> rows.map { it.toModel() } }

    fun observeTransactionTagMap(): Flow<Map<String, List<String>>> =
        dao.observeTransactionTags().map { rows ->
            rows.groupBy({ it.transactionId }, { it.tagId })
        }

    suspend fun createTag(name: String, colorHex: String): TagModel {
        val clean = name.trim()
        require(clean.isNotEmpty()) { "标签名称不能为空" }
        val now = System.currentTimeMillis()
        val entity = TagEntity(
            id = UuidV7.next(now),
            name = clean.take(12),
            colorHex = colorHex,
            sortOrder = 100,
            updatedAt = now,
        )
        dao.upsertTag(entity)
        return entity.toModel()
    }

    suspend fun deleteTag(tagId: String) {
        dao.softDeleteTag(tagId, System.currentTimeMillis())
    }

    fun mapTransactions(
        txList: List<TransactionWithPostings>,
        accounts: List<AccountModel>,
        tags: List<TagModel> = emptyList(),
        txTagMap: Map<String, List<String>> = emptyMap(),
    ): List<TransactionItem> {
        val accountMap = accounts.associateBy { it.id }
        val tagMap = tags.associateBy { it.id }
        return txList.map { row ->
            val resolvedTags = txTagMap[row.transaction.id].orEmpty().mapNotNull { tagMap[it] }
            row.toItem(accountMap, zoneId, resolvedTags)
        }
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

    suspend fun commitDraft(draft: DraftTransaction, tagIds: List<String> = emptyList()): String {
        val (entity, postings) = toDbEntities(draft, HlcClock.now())
        dao.saveTransaction(entity, postings)
        if (tagIds.isNotEmpty()) {
            dao.setTagsForTransaction(entity.id, tagIds)
        }
        return entity.id
    }

    suspend fun deleteTransaction(txId: String) = dao.softDeleteTransaction(txId, System.currentTimeMillis(), HlcClock.now())
    suspend fun restoreTransaction(txId: String) = dao.restoreTransaction(txId, HlcClock.now())

    suspend fun deleteTransactionWithRefunds(txId: String): List<String> =
        dao.softDeleteWithRefunds(txId, System.currentTimeMillis(), HlcClock.now())

    suspend fun restoreTransactionsBatch(txIds: List<String>) = dao.restoreTransactionsBatch(txIds, HlcClock.now())

    suspend fun updateTransaction(draft: DraftTransaction, tagIds: List<String>) {
        val existing = dao.getTransactionEntityById(draft.id)
            ?: throw IllegalStateException("该账单不存在或已被删除")
        check(existing.deletedAt == null) { "该账单已被删除，无法编辑" }
        val hlc = HlcClock.now()
        val (built, postings) = toDbEntities(draft.copy(ledgerId = existing.ledgerId, paymentChannel = PaymentChannel.NONE), hlc)
        val merged = built.copy(
            ledgerId = existing.ledgerId,
            postedAt = existing.postedAt,
            paymentChannel = PaymentChannel.NONE.name,
            source = existing.source,
            externalId = existing.externalId,
            linkedTxId = existing.linkedTxId,
            reimburseStatus = existing.reimburseStatus,
            excludeFromBudget = existing.excludeFromBudget,
            excludeFromStats = existing.excludeFromStats,
        )
        dao.updateTransactionWithTags(merged, postings, tagIds)
    }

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
        note: String? = "余额调整", ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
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
            ),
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

    suspend fun exportEncryptedBackup(passphrase: String): ByteArray =
        EncryptedBackupCodec.encrypt(SnapshotRestoreHelper.captureSnapshot(db), passphrase)

    suspend fun importEncryptedBackup(blob: ByteArray, passphrase: String) {
        val s = EncryptedBackupCodec.decrypt(blob, passphrase)
        applyBackupSnapshot(s)
    }

    suspend fun importPlainJsonBackup(bytes: ByteArray) {
        applyBackupSnapshot(decodePlainJsonBackup(bytes))
    }

    fun previewPlainJsonBackup(bytes: ByteArray): BackupPreviewInfo =
        SnapshotRestoreHelper.buildPreviewInfo(decodePlainJsonBackup(bytes))

    fun previewEncryptedBackup(blob: ByteArray, passphrase: String): BackupPreviewInfo =
        SnapshotRestoreHelper.buildPreviewInfo(EncryptedBackupCodec.decrypt(blob, passphrase))

    suspend fun applyVerifiedBackup(snapshot: BackupSnapshot) = applyBackupSnapshot(snapshot)

    private fun decodePlainJsonBackup(bytes: ByteArray): BackupSnapshot {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        return json.decodeFromString<BackupSnapshot>(String(bytes, Charsets.UTF_8))
    }

    private suspend fun applyBackupSnapshot(s: BackupSnapshot) {
        val dir = safetyBackupDir
        if (dir != null) {
            SnapshotRestoreHelper.saveLocalSafetyBackup(dir, SnapshotRestoreHelper.captureSnapshot(db))
        }
        SnapshotRestoreHelper.replaceAllTablesAtomically(db, s)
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

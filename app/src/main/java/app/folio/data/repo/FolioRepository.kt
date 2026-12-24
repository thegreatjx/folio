package app.folio.data.repo

import androidx.room.withTransaction
import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.ClosedLoopEngine
import app.folio.core.ledger.DraftTransaction
import app.folio.core.ledger.HlcClock
import app.folio.core.ledger.LedgerEngine
import app.folio.core.ledger.LedgerValidationException
import app.folio.core.ledger.Money
import app.folio.core.ledger.PaymentChannel
import app.folio.core.ledger.ReimburseStatus
import app.folio.core.ledger.UuidV7
import app.folio.data.backup.BackupPreviewInfo
import app.folio.data.backup.BackupSnapshot
import app.folio.data.backup.EncryptedBackupCodec
import app.folio.data.backup.LocalSafetyBackupInfo
import app.folio.data.backup.LocalSafetyRestoreOutcome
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

    suspend fun getActiveLedgerIds(): List<String> = dao.getActiveLedgerIds()

    suspend fun createLedger(name: String): LedgerModel {
        val clean = name.trim()
        require(clean.isNotEmpty()) { "账本名称不能为空" }
        val now = System.currentTimeMillis()
        val id = "ledger-${UuidV7.next(now)}"
        return db.withTransaction {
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
            LedgerModel(entity.id, entity.name, entity.baseCurrency, entity.sortOrder)
        }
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

    fun computeNetWorth(accounts: List<AccountModel>): NetWorthSummary =
        FolioRepositorySupport.computeNetWorth(accounts)

    fun computeMonthlySummary(yearMonth: YearMonth, allItems: List<TransactionItem>): MonthlySummary =
        FolioRepositorySupport.computeMonthlySummary(yearMonth, allItems)

    suspend fun commitDraft(draft: DraftTransaction, tagIds: List<String> = emptyList()): String =
        db.withTransaction {
            saveDraftInTx(draft, tagIds, HashMap())
        }

    suspend fun commitDraftsBatch(drafts: List<DraftTransaction>, tagIds: List<String> = emptyList()): List<String> {
        if (drafts.isEmpty()) return emptyList()
        return db.withTransaction {
            val batchRefundedByOrig = HashMap<String, Long>()
            val ids = ArrayList<String>(drafts.size)
            for (draft in drafts) {
                ids.add(saveDraftInTx(draft, tagIds, batchRefundedByOrig))
            }
            ids
        }
    }

    suspend fun deleteTransaction(txId: String) {
        dao.softDeleteWithRefunds(txId, System.currentTimeMillis(), HlcClock.now())
    }

    suspend fun restoreTransaction(txId: String) {
        dao.restoreTransactionsBatch(listOf(txId), HlcClock.now())
    }

    suspend fun deleteTransactionWithRefunds(txId: String): List<String> =
        dao.softDeleteWithRefunds(txId, System.currentTimeMillis(), HlcClock.now())

    suspend fun deleteTransactionsBatch(txIds: List<String>): List<String> =
        dao.softDeleteTransactionsBatch(txIds, System.currentTimeMillis(), HlcClock.now())

    suspend fun restoreTransactionsBatch(txIds: List<String>) =
        dao.restoreTransactionsBatch(txIds, HlcClock.now())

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
    ): Boolean = db.withTransaction {
        val current = Money(dao.getAccountBalanceMinor(accountId))
        val equityAcc = dao.findAccountBySubType(ledgerId, AccountSubType.EQUITY_ADJUST.name) ?: return@withTransaction false
        val now = System.currentTimeMillis()
        val draft = LedgerEngine.balanceAdjustment(ledgerId, now, accountId, equityAcc.id, current, actualBalance, note)
        if (draft != null) saveDraftInTx(draft, emptyList(), HashMap())
        dao.insertReconciliation(ReconciliationEntity(UuidV7.next(now), accountId, now, current.minor, actualBalance.minor, draft?.id))
        draft != null
    }

    suspend fun createAccount(input: CreateAccountInput, ledgerId: String = SeedData.DEFAULT_LEDGER_ID): String {
        val now = System.currentTimeMillis()
        val accId = UuidV7.next(now)
        return db.withTransaction {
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
                        ?.let { saveDraftInTx(it, emptyList(), HashMap()) }
                }
            }
            accId
        }
    }

    suspend fun exportEncryptedBackup(passphrase: String): ByteArray =
        EncryptedBackupCodec.encrypt(SnapshotRestoreHelper.captureSnapshot(db), passphrase)

    suspend fun importEncryptedBackup(blob: ByteArray, passphrase: String) {
        FolioRepositorySupport.checkBackupPayloadSize(blob, label = "加密备份")
        FolioRepositorySupport.applyBackupSnapshot(db, safetyBackupDir, EncryptedBackupCodec.decrypt(blob, passphrase))
    }

    suspend fun importPlainJsonBackup(bytes: ByteArray) {
        FolioRepositorySupport.applyBackupSnapshot(db, safetyBackupDir, FolioRepositorySupport.decodePlainJsonBackup(bytes))
    }

    fun previewPlainJsonBackup(bytes: ByteArray): BackupPreviewInfo =
        SnapshotRestoreHelper.buildPreviewInfo(FolioRepositorySupport.decodePlainJsonBackup(bytes))

    fun previewEncryptedBackup(blob: ByteArray, passphrase: String): BackupPreviewInfo {
        FolioRepositorySupport.checkBackupPayloadSize(blob, label = "加密备份")
        return SnapshotRestoreHelper.buildPreviewInfo(EncryptedBackupCodec.decrypt(blob, passphrase))
    }

    suspend fun applyVerifiedBackup(snapshot: BackupSnapshot) =
        FolioRepositorySupport.applyBackupSnapshot(db, safetyBackupDir, snapshot)

    fun listLocalSafetyBackups(): List<LocalSafetyBackupInfo> =
        FolioRepositorySupport.listLocalSafetyBackups(safetyBackupDir)

    fun previewLocalSafetyBackup(fileName: String): BackupPreviewInfo =
        FolioRepositorySupport.previewLocalSafetyBackup(safetyBackupDir, fileName)

    suspend fun restoreLocalSafetyBackup(fileName: String): LocalSafetyRestoreOutcome =
        FolioRepositorySupport.restoreLocalSafetyBackup(db, safetyBackupDir, fileName)

    private suspend fun saveDraftInTx(
        draft: DraftTransaction,
        tagIds: List<String>,
        batchRefundedByOrig: MutableMap<String, Long>,
    ): String {
        val (entity, postings) = toDbEntities(draft, HlcClock.now())
        FolioRepositorySupport.validateLinkedRefundInDb(dao, draft, batchRefundedByOrig)
        dao.saveTransaction(entity, postings)
        if (tagIds.isNotEmpty()) {
            dao.setTagsForTransaction(entity.id, tagIds)
        }
        return entity.id
    }

    private suspend fun toDbEntities(draft: DraftTransaction, hlc: String): Pair<TransactionEntity, List<PostingEntity>> {
        val v = LedgerEngine.validate(draft)
        val neededIds = v.postings.mapTo(HashSet()) { it.accountId }
        val foundIds = dao.findAccountIdsInLedger(v.ledgerId, neededIds.toList()).toHashSet()
        val foreignIds = neededIds.filter { it !in foundIds }
        if (foreignIds.isNotEmpty()) {
            throw LedgerValidationException("分录账户不属于当前账本：${foreignIds.joinToString()}")
        }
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

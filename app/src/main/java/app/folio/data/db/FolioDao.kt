package app.folio.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface FolioDao {
    @Query("SELECT COUNT(*) FROM ledgers WHERE deleted_at IS NULL")
    suspend fun countActiveLedgers(): Int

    @Query("SELECT * FROM ledgers WHERE deleted_at IS NULL ORDER BY sort_order ASC LIMIT 1")
    suspend fun getPrimaryLedger(): LedgerEntity?

    @Query("SELECT * FROM ledgers WHERE deleted_at IS NULL ORDER BY sort_order ASC, id ASC")
    fun observeLedgers(): Flow<List<LedgerEntity>>

    @Query("UPDATE ledgers SET name = :name, updated_hlc = :hlc WHERE id = :ledgerId")
    suspend fun renameLedger(ledgerId: String, name: String, hlc: String)

    @Query("UPDATE ledgers SET deleted_at = :deletedAt, updated_hlc = :hlc WHERE id = :ledgerId")
    suspend fun softDeleteLedger(ledgerId: String, deletedAt: Long, hlc: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLedgers(items: List<LedgerEntity>)

    @Query("SELECT id FROM ledgers WHERE deleted_at IS NULL")
    suspend fun getActiveLedgerIds(): List<String>

    @Query("SELECT id FROM accounts WHERE ledger_id = :ledgerId AND deleted_at IS NULL")
    suspend fun getActiveAccountIds(ledgerId: String): List<String>

    @Query("SELECT id FROM accounts WHERE ledger_id = :ledgerId AND deleted_at IS NULL AND id IN (:accountIds)")
    suspend fun findAccountIdsInLedger(ledgerId: String, accountIds: List<String>): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAccountsIgnore(items: List<AccountEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAccounts(items: List<AccountEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAccount(item: AccountEntity)

    @Query(
        """
        SELECT a.*, COALESCE(SUM(CASE WHEN t.deleted_at IS NULL AND t.ledger_id = a.ledger_id THEN p.amount_minor ELSE 0 END), 0) AS balance_minor
        FROM accounts a
        LEFT JOIN postings p ON p.account_id = a.id
        LEFT JOIN transactions t ON t.id = p.transaction_id
        WHERE a.ledger_id = :ledgerId AND a.deleted_at IS NULL AND a.archived = 0
        GROUP BY a.id
        ORDER BY a.sort_order ASC, a.name ASC
        """
    )
    fun observeAccountsWithBalance(ledgerId: String): Flow<List<AccountBalanceRow>>

    @Query(
        """
        SELECT a.*, COALESCE(SUM(CASE WHEN t.deleted_at IS NULL AND t.ledger_id = a.ledger_id THEN p.amount_minor ELSE 0 END), 0) AS balance_minor
        FROM accounts a
        LEFT JOIN postings p ON p.account_id = a.id
        LEFT JOIN transactions t ON t.id = p.transaction_id
        WHERE a.ledger_id = :ledgerId AND a.deleted_at IS NULL
        GROUP BY a.id
        ORDER BY a.sort_order ASC, a.name ASC
        """
    )
    fun observeAllAccountsWithBalance(ledgerId: String): Flow<List<AccountBalanceRow>>

    @Query("UPDATE accounts SET archived = :archived, updated_hlc = :hlc WHERE id = :accountId")
    suspend fun setAccountArchived(accountId: String, archived: Boolean, hlc: String)

    @Query("UPDATE accounts SET name = :name, updated_hlc = :hlc WHERE id = :accountId")
    suspend fun renameAccount(accountId: String, name: String, hlc: String)

    @Query(
        """
        SELECT COALESCE(SUM(p.amount_minor), 0)
        FROM postings p
        INNER JOIN accounts a ON a.id = p.account_id
        INNER JOIN transactions t ON t.id = p.transaction_id
        WHERE p.account_id = :accountId AND t.deleted_at IS NULL AND t.ledger_id = a.ledger_id
        """
    )
    suspend fun getAccountBalanceMinor(accountId: String): Long

    @Query("SELECT * FROM accounts WHERE ledger_id = :ledgerId AND sub_type = :subType AND deleted_at IS NULL LIMIT 1")
    suspend fun findAccountBySubType(ledgerId: String, subType: String): AccountEntity?

    @Transaction
    @Query("SELECT * FROM transactions WHERE ledger_id = :ledgerId AND deleted_at IS NULL ORDER BY occurred_at DESC, id DESC")
    fun observeAllTransactions(ledgerId: String): Flow<List<TransactionWithPostings>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransaction(tx: TransactionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPostings(postings: List<PostingEntity>)

    @Query("DELETE FROM postings WHERE transaction_id = :txId")
    suspend fun deletePostingsForTransaction(txId: String)

    @Transaction
    suspend fun saveTransaction(tx: TransactionEntity, postings: List<PostingEntity>) {
        insertTransaction(tx)
        deletePostingsForTransaction(tx.id)
        insertPostings(postings)
    }

    @Query("SELECT * FROM transactions WHERE id = :txId")
    suspend fun getTransactionEntityById(txId: String): TransactionEntity?

    @Transaction
    suspend fun updateTransactionWithTags(tx: TransactionEntity, postings: List<PostingEntity>, tagIds: List<String>) {
        saveTransaction(tx, postings)
        setTagsForTransaction(tx.id, tagIds)
    }

    @Transaction
    suspend fun saveTransactionsBatch(items: List<Pair<TransactionEntity, List<PostingEntity>>>) {
        if (items.isEmpty()) return
        for ((tx, postings) in items) {
            insertTransaction(tx)
            deletePostingsForTransaction(tx.id)
            insertPostings(postings)
        }
    }

    @Query("SELECT external_id FROM transactions WHERE ledger_id = :ledgerId AND deleted_at IS NULL AND external_id IS NOT NULL")
    suspend fun getAllExternalIds(ledgerId: String): List<String>

    @Transaction
    suspend fun settleReimbursementAtomic(
        tx: TransactionEntity,
        postings: List<PostingEntity>,
        originalTxId: String,
        status: String,
        hlc: String,
    ) {
        saveTransaction(tx, postings)
        updateReimburseStatus(originalTxId, status, hlc)
    }

    @Query("UPDATE transactions SET deleted_at = :deletedAt, updated_hlc = :hlc WHERE id = :txId")
    suspend fun softDeleteTransaction(txId: String, deletedAt: Long, hlc: String)

    @Query("UPDATE transactions SET deleted_at = NULL, updated_hlc = :hlc WHERE id = :txId")
    suspend fun restoreTransaction(txId: String, hlc: String)

    @Query("SELECT id FROM transactions WHERE linked_tx_id = :originalTxId AND tx_kind = 'REFUND' AND deleted_at IS NULL")
    suspend fun findActiveRefundIdsForOriginal(originalTxId: String): List<String>

    @Query("SELECT id FROM transactions WHERE linked_tx_id = :originalTxId AND tx_kind IN ('REFUND', 'REIMBURSE_SETTLE') AND deleted_at IS NULL")
    suspend fun findActiveLinkedChildIds(originalTxId: String): List<String>

    @Query("SELECT * FROM transactions WHERE id IN (:txIds)")
    suspend fun getTransactionsByIds(txIds: List<String>): List<TransactionEntity>

    @Query("SELECT id FROM transactions WHERE ledger_id = :ledgerId AND external_id = :externalId AND deleted_at IS NULL LIMIT 1")
    suspend fun findActiveTxIdByExternalId(ledgerId: String, externalId: String): String?

    @Query(
        """
        SELECT COALESCE(SUM(p.amount_minor), 0)
        FROM postings p
        INNER JOIN accounts a ON a.id = p.account_id
        WHERE p.transaction_id = :advanceTxId AND a.account_type = 'ASSET' AND p.amount_minor > 0
        """
    )
    suspend fun getReimburseAdvanceAmountMinor(advanceTxId: String): Long

    @Query(
        """
        SELECT COALESCE(SUM(-p.amount_minor), 0)
        FROM postings p
        INNER JOIN transactions t ON t.id = p.transaction_id
        INNER JOIN accounts a ON a.id = p.account_id
        WHERE t.linked_tx_id = :advanceTxId
          AND t.tx_kind = 'REIMBURSE_SETTLE'
          AND t.deleted_at IS NULL
          AND a.account_type = 'ASSET'
          AND p.amount_minor < 0
        """
    )
    suspend fun getActiveReimburseSettledMinor(advanceTxId: String): Long

    @Query(
        """
        SELECT COALESCE(SUM(p.amount_minor), 0)
        FROM postings p
        INNER JOIN accounts a ON a.id = p.account_id
        WHERE p.transaction_id = :txId AND a.account_type = 'EXPENSE' AND p.amount_minor > 0
        """
    )
    suspend fun getExpensePostingMinor(txId: String): Long

    @Query(
        """
        SELECT COALESCE(SUM(-p.amount_minor), 0)
        FROM postings p
        INNER JOIN transactions t ON t.id = p.transaction_id
        INNER JOIN accounts a ON a.id = p.account_id
        WHERE t.linked_tx_id = :originalTxId
          AND t.tx_kind = 'REFUND'
          AND t.deleted_at IS NULL
          AND a.account_type = 'EXPENSE'
          AND p.amount_minor < 0
        """
    )
    suspend fun getActiveRefundedMinor(originalTxId: String): Long

    @Query("UPDATE transactions SET deleted_at = NULL, updated_hlc = :hlc WHERE id IN (:txIds)")
    suspend fun restoreTransactionsByIds(txIds: List<String>, hlc: String)

    @Transaction
    suspend fun recomputeReimburseAdvanceStatus(advanceTxId: String, hlc: String) {
        val advance = getTransactionEntityById(advanceTxId) ?: return
        if (advance.txKind != "REIMBURSE_ADVANCE" || advance.deletedAt != null) return
        val advMinor = getReimburseAdvanceAmountMinor(advanceTxId)
        val clearedMinor = getActiveReimburseSettledMinor(advanceTxId)
        val nextStatus = when {
            advMinor > 0L && clearedMinor >= advMinor -> "SETTLED"
            clearedMinor > 0L -> "PARTIAL"
            else -> "PENDING"
        }
        updateReimburseStatus(advanceTxId, nextStatus, hlc)
    }

    @Transaction
    suspend fun softDeleteWithRefunds(originalTxId: String, deletedAt: Long, hlc: String): List<String> {
        val target = getTransactionEntityById(originalTxId)
        val childIds = when (target?.txKind) {
            "REIMBURSE_ADVANCE" -> findActiveLinkedChildIds(originalTxId)
            else -> findActiveRefundIdsForOriginal(originalTxId)
        }
        softDeleteTransaction(originalTxId, deletedAt, hlc)
        for (id in childIds) softDeleteTransaction(id, deletedAt, hlc)
        if (target?.txKind == "REIMBURSE_SETTLE" && target.linkedTxId != null) {
            recomputeReimburseAdvanceStatus(target.linkedTxId, hlc)
        }
        return listOf(originalTxId) + childIds
    }

    @Transaction
    suspend fun softDeleteTransactionsBatch(txIds: List<String>, deletedAt: Long, hlc: String): List<String> {
        if (txIds.isEmpty()) return emptyList()
        val deleted = LinkedHashSet<String>()
        val affectedAdvances = LinkedHashSet<String>()
        for (txId in txIds) {
            val target = getTransactionEntityById(txId)
            val childIds = when (target?.txKind) {
                "REIMBURSE_ADVANCE" -> findActiveLinkedChildIds(txId)
                else -> findActiveRefundIdsForOriginal(txId)
            }
            softDeleteTransaction(txId, deletedAt, hlc)
            deleted.add(txId)
            for (cid in childIds) {
                softDeleteTransaction(cid, deletedAt, hlc)
                deleted.add(cid)
            }
            if (target?.txKind == "REIMBURSE_SETTLE" && target.linkedTxId != null) {
                affectedAdvances.add(target.linkedTxId)
            }
        }
        for (advId in affectedAdvances) {
            recomputeReimburseAdvanceStatus(advId, hlc)
        }
        return deleted.toList()
    }

    @Transaction
    suspend fun restoreTransactionsBatch(txIds: List<String>, hlc: String) {
        if (txIds.isEmpty()) return
        val restored = ArrayList<TransactionEntity>(txIds.size)
        for (chunk in txIds.distinct().chunked(500)) {
            restoreTransactionsByIds(chunk, hlc)
            restored.addAll(getTransactionsByIds(chunk))
        }
        val affectedAdvances = LinkedHashSet<String>()
        for (tx in restored) {
            if (tx.txKind == "REIMBURSE_SETTLE" && tx.linkedTxId != null) {
                affectedAdvances.add(tx.linkedTxId)
            } else if (tx.txKind == "REIMBURSE_ADVANCE") {
                affectedAdvances.add(tx.id)
            }
        }
        for (advId in affectedAdvances) {
            recomputeReimburseAdvanceStatus(advId, hlc)
        }
    }

    @Query("UPDATE transactions SET reimburse_status = :status, updated_hlc = :hlc WHERE id = :txId")
    suspend fun updateReimburseStatus(txId: String, status: String, hlc: String)

    @Query("SELECT * FROM budgets WHERE ledger_id = :ledgerId AND deleted_at IS NULL")
    fun observeBudgets(ledgerId: String): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM budgets WHERE id = :id LIMIT 1")
    suspend fun findBudgetById(id: String): BudgetEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBudget(budget: BudgetEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReconciliation(item: ReconciliationEntity)

    @Query("SELECT * FROM tags WHERE deleted_at IS NULL ORDER BY sort_order ASC, updated_at ASC")
    fun observeTags(): Flow<List<TagEntity>>

    @Query("SELECT * FROM transaction_tags")
    fun observeTransactionTags(): Flow<List<TransactionTagEntity>>

    @Query("SELECT COUNT(*) FROM tags WHERE deleted_at IS NULL")
    suspend fun countActiveTags(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTag(tag: TagEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTags(tags: List<TagEntity>)

    @Query("UPDATE tags SET deleted_at = :deletedAt, updated_at = :deletedAt WHERE id = :tagId")
    suspend fun softDeleteTag(tagId: String, deletedAt: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransactionTags(items: List<TransactionTagEntity>)

    @Query("DELETE FROM transaction_tags WHERE transaction_id = :txId")
    suspend fun deleteTransactionTagsForTx(txId: String)

    @Transaction
    suspend fun setTagsForTransaction(txId: String, tagIds: List<String>) {
        deleteTransactionTagsForTx(txId)
        if (tagIds.isNotEmpty()) {
            insertTransactionTags(tagIds.distinct().map { TransactionTagEntity(txId, it) })
        }
    }

    @Query("SELECT * FROM ledgers") suspend fun dumpLedgers(): List<LedgerEntity>
    @Query("SELECT * FROM accounts") suspend fun dumpAccounts(): List<AccountEntity>
    @Query("SELECT * FROM transactions") suspend fun dumpTransactions(): List<TransactionEntity>
    @Query("SELECT * FROM postings") suspend fun dumpPostings(): List<PostingEntity>
    @Query("SELECT * FROM budgets") suspend fun dumpBudgets(): List<BudgetEntity>
    @Query("SELECT * FROM reconciliations") suspend fun dumpReconciliations(): List<ReconciliationEntity>
    @Query("SELECT * FROM tags") suspend fun dumpTags(): List<TagEntity>
    @Query("SELECT * FROM transaction_tags") suspend fun dumpTransactionTags(): List<TransactionTagEntity>

    @Query("DELETE FROM transaction_tags") suspend fun clearTransactionTags()
    @Query("DELETE FROM tags") suspend fun clearTags()
    @Query("DELETE FROM postings") suspend fun clearPostings()
    @Query("DELETE FROM transactions") suspend fun clearTransactions()
    @Query("DELETE FROM budgets") suspend fun clearBudgets()
    @Query("DELETE FROM reconciliations") suspend fun clearReconciliations()
    @Query("DELETE FROM accounts") suspend fun clearAccounts()
    @Query("DELETE FROM ledgers") suspend fun clearLedgers()

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAllTransactions(items: List<TransactionEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAllBudgets(items: List<BudgetEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAllReconciliations(items: List<ReconciliationEntity>)

    @Transaction
    suspend fun replaceAllData(
        ledgers: List<LedgerEntity>,
        accounts: List<AccountEntity>,
        transactions: List<TransactionEntity>,
        postings: List<PostingEntity>,
        budgets: List<BudgetEntity>,
        reconciliations: List<ReconciliationEntity>,
        tags: List<TagEntity> = emptyList(),
        transactionTags: List<TransactionTagEntity> = emptyList(),
    ) {
        clearTransactionTags(); clearTags()
        clearPostings(); clearTransactions(); clearBudgets(); clearReconciliations(); clearAccounts(); clearLedgers()
        upsertLedgers(ledgers); upsertAccounts(accounts); insertAllTransactions(transactions)
        insertPostings(postings); insertAllBudgets(budgets); insertAllReconciliations(reconciliations)
        if (tags.isNotEmpty()) upsertTags(tags)
        if (transactionTags.isNotEmpty()) insertTransactionTags(transactionTags)
    }
}

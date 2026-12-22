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

    @Query("SELECT * FROM ledgers WHERE deleted_at IS NULL ORDER BY sort_order ASC")
    fun observeLedgers(): Flow<List<LedgerEntity>>

    @Query("SELECT * FROM ledgers WHERE deleted_at IS NULL ORDER BY sort_order ASC LIMIT 1")
    suspend fun getPrimaryLedger(): LedgerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLedgers(items: List<LedgerEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAccounts(items: List<AccountEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAccount(item: AccountEntity)

    @Query(
        """
        SELECT a.*, COALESCE(SUM(CASE WHEN t.deleted_at IS NULL THEN p.amount_minor ELSE 0 END), 0) AS balance_minor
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
        SELECT COALESCE(SUM(p.amount_minor), 0)
        FROM postings p
        INNER JOIN transactions t ON t.id = p.transaction_id
        WHERE p.account_id = :accountId AND t.deleted_at IS NULL
        """
    )
    suspend fun getAccountBalanceMinor(accountId: String): Long

    @Query("SELECT * FROM accounts WHERE id = :accountId LIMIT 1")
    suspend fun getAccountById(accountId: String): AccountEntity?

    @Query("SELECT * FROM accounts WHERE ledger_id = :ledgerId AND sub_type = :subType AND deleted_at IS NULL LIMIT 1")
    suspend fun findAccountBySubType(ledgerId: String, subType: String): AccountEntity?

    @Transaction
    @Query(
        """
        SELECT * FROM transactions
        WHERE ledger_id = :ledgerId AND deleted_at IS NULL
        ORDER BY occurred_at DESC, id DESC
        """
    )
    fun observeAllTransactions(ledgerId: String): Flow<List<TransactionWithPostings>>

    @Transaction
    @Query(
        """
        SELECT * FROM transactions
        WHERE ledger_id = :ledgerId AND deleted_at IS NULL
          AND occurred_at >= :startMs AND occurred_at < :endMs
        ORDER BY occurred_at DESC, id DESC
        """
    )
    fun observeTransactionsInRange(
        ledgerId: String,
        startMs: Long,
        endMs: Long,
    ): Flow<List<TransactionWithPostings>>

    @Transaction
    @Query("SELECT * FROM transactions WHERE id = :txId LIMIT 1")
    suspend fun getTransactionWithPostings(txId: String): TransactionWithPostings?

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

    @Query("UPDATE transactions SET deleted_at = :deletedAt, updated_hlc = :hlc WHERE id = :txId")
    suspend fun softDeleteTransaction(txId: String, deletedAt: Long, hlc: String)

    @Query("UPDATE transactions SET deleted_at = NULL, updated_hlc = :hlc WHERE id = :txId")
    suspend fun restoreTransaction(txId: String, hlc: String)

    @Query("UPDATE transactions SET reimburse_status = :status, updated_hlc = :hlc WHERE id = :txId")
    suspend fun updateReimburseStatus(txId: String, status: String, hlc: String)

    @Query("UPDATE accounts SET archived = 1, updated_hlc = :hlc WHERE id = :accountId")
    suspend fun archiveAccount(accountId: String, hlc: String)

    @Query("SELECT * FROM budgets WHERE ledger_id = :ledgerId AND deleted_at IS NULL")
    fun observeBudgets(ledgerId: String): Flow<List<BudgetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBudget(budget: BudgetEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReconciliation(item: ReconciliationEntity)

    @Query("SELECT * FROM reconciliations WHERE account_id = :accountId ORDER BY checked_at DESC LIMIT 1")
    suspend fun getLatestReconciliation(accountId: String): ReconciliationEntity?

    @Query("SELECT * FROM ledgers")
    suspend fun dumpLedgers(): List<LedgerEntity>

    @Query("SELECT * FROM accounts")
    suspend fun dumpAccounts(): List<AccountEntity>

    @Query("SELECT * FROM transactions")
    suspend fun dumpTransactions(): List<TransactionEntity>

    @Query("SELECT * FROM postings")
    suspend fun dumpPostings(): List<PostingEntity>

    @Query("SELECT * FROM budgets")
    suspend fun dumpBudgets(): List<BudgetEntity>

    @Query("SELECT * FROM reconciliations")
    suspend fun dumpReconciliations(): List<ReconciliationEntity>

    @Query("DELETE FROM postings")
    suspend fun clearPostings()

    @Query("DELETE FROM transactions")
    suspend fun clearTransactions()

    @Query("DELETE FROM budgets")
    suspend fun clearBudgets()

    @Query("DELETE FROM reconciliations")
    suspend fun clearReconciliations()

    @Query("DELETE FROM accounts")
    suspend fun clearAccounts()

    @Query("DELETE FROM ledgers")
    suspend fun clearLedgers()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllTransactions(items: List<TransactionEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllBudgets(items: List<BudgetEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllReconciliations(items: List<ReconciliationEntity>)

    @Transaction
    suspend fun replaceAllData(
        ledgers: List<LedgerEntity>,
        accounts: List<AccountEntity>,
        transactions: List<TransactionEntity>,
        postings: List<PostingEntity>,
        budgets: List<BudgetEntity>,
        reconciliations: List<ReconciliationEntity>,
    ) {
        clearPostings()
        clearTransactions()
        clearBudgets()
        clearReconciliations()
        clearAccounts()
        clearLedgers()
        upsertLedgers(ledgers)
        upsertAccounts(accounts)
        insertAllTransactions(transactions)
        insertPostings(postings)
        insertAllBudgets(budgets)
        insertAllReconciliations(reconciliations)
    }
}

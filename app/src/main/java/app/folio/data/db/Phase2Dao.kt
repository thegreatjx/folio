package app.folio.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface Phase2Dao {
    @Query("SELECT * FROM recurring_rules WHERE ledger_id = :ledgerId ORDER BY day_of_month ASC, name ASC")
    fun observeRecurringRules(ledgerId: String): Flow<List<RecurringRuleEntity>>

    @Query("SELECT * FROM recurring_rules WHERE ledger_id = :ledgerId ORDER BY day_of_month ASC, name ASC")
    suspend fun getRecurringRules(ledgerId: String): List<RecurringRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecurringRule(rule: RecurringRuleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecurringRules(rules: List<RecurringRuleEntity>)

    @Query("UPDATE recurring_rules SET enabled = :enabled, updated_at = :updatedAt WHERE id = :id")
    suspend fun setRecurringRuleEnabled(id: String, enabled: Boolean, updatedAt: Long)

    @Query("DELETE FROM recurring_rules WHERE id = :id")
    suspend fun deleteRecurringRule(id: String)

    @Query("SELECT external_id FROM transactions WHERE ledger_id = :ledgerId AND deleted_at IS NULL AND external_id LIKE :prefix")
    suspend fun findExternalIdsByPrefix(ledgerId: String, prefix: String): List<String>

    @Query("DELETE FROM budgets WHERE id = :id")
    suspend fun deleteBudgetById(id: String)

    @Query("SELECT * FROM recurring_rules")
    suspend fun dumpRecurringRules(): List<RecurringRuleEntity>

    @Query("DELETE FROM recurring_rules")
    suspend fun clearRecurringRules()
}

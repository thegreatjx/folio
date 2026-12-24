package app.folio.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface QuickEntryDao {
    @Query("SELECT * FROM category_rules WHERE ledger_id = :ledgerId ORDER BY hit_count DESC, updated_at DESC")
    fun observeCategoryRules(ledgerId: String): Flow<List<CategoryRuleEntity>>

    @Query("SELECT * FROM category_rules WHERE ledger_id = :ledgerId ORDER BY hit_count DESC, updated_at DESC")
    suspend fun getCategoryRules(ledgerId: String): List<CategoryRuleEntity>

    @Query("SELECT * FROM category_rules WHERE ledger_id = :ledgerId AND keyword = :keyword LIMIT 1")
    suspend fun findCategoryRule(ledgerId: String, keyword: String): CategoryRuleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategoryRule(rule: CategoryRuleEntity)

    @Query("SELECT * FROM quick_templates WHERE ledger_id = :ledgerId ORDER BY sort_order ASC, updated_at ASC")
    fun observeQuickTemplates(ledgerId: String): Flow<List<QuickTemplateEntity>>

    @Query("SELECT COUNT(*) FROM quick_templates WHERE ledger_id = :ledgerId")
    suspend fun countQuickTemplates(ledgerId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQuickTemplate(template: QuickTemplateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQuickTemplates(templates: List<QuickTemplateEntity>)

    @Query("DELETE FROM quick_templates WHERE id = :id")
    suspend fun deleteQuickTemplate(id: String)

    @Query("SELECT * FROM category_rules")
    suspend fun dumpCategoryRules(): List<CategoryRuleEntity>

    @Query("SELECT * FROM quick_templates")
    suspend fun dumpQuickTemplates(): List<QuickTemplateEntity>

    @Query("DELETE FROM category_rules")
    suspend fun clearCategoryRules()

    @Query("DELETE FROM quick_templates")
    suspend fun clearQuickTemplates()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllCategoryRules(items: List<CategoryRuleEntity>)
}

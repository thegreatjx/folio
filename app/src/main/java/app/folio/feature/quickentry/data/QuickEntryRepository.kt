package app.folio.feature.quickentry.data

import androidx.compose.runtime.Immutable
import app.folio.core.ledger.Money
import app.folio.core.ledger.ParserCategoryRule
import app.folio.core.ledger.UuidV7
import app.folio.data.db.CategoryRuleEntity
import app.folio.data.db.FolioDatabase
import app.folio.data.db.QuickTemplateEntity
import app.folio.data.db.SeedData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Immutable
data class QuickTemplateModel(
    val id: String,
    val label: String,
    val amount: Money,
    val categoryId: String,
    val accountId: String? = null,
    val isIncome: Boolean = false,
)

class QuickEntryRepository(private val db: FolioDatabase) {
    private val dao = db.quickEntryDao()

    fun observeCategoryRules(): Flow<List<ParserCategoryRule>> =
        dao.observeCategoryRules().map { list ->
            list.map { ParserCategoryRule(it.keyword, it.categoryId, it.hitCount) }
        }

    fun observeTemplates(): Flow<List<QuickTemplateModel>> =
        dao.observeQuickTemplates().map { list ->
            list.map {
                QuickTemplateModel(
                    id = it.id,
                    label = it.label,
                    amount = Money(it.amountMinor),
                    categoryId = it.categoryId,
                    accountId = it.accountId,
                    isIncome = it.isIncome,
                )
            }
        }

    suspend fun ensureDefaultTemplatesSeeded() {
        if (dao.countQuickTemplates() > 0) return
        val now = System.currentTimeMillis()
        dao.upsertQuickTemplates(
            listOf(
                QuickTemplateEntity("tpl-metro", "地铁", Money.ofYuan(3).minor, SeedData.CAT_EXP_TRANS_TRANSIT, null, false, 10, now),
                QuickTemplateEntity("tpl-breakfast", "早餐", Money.ofYuan(12).minor, SeedData.CAT_EXP_FOOD_MEAL, null, false, 20, now),
                QuickTemplateEntity("tpl-coffee", "咖啡", Money.ofYuan(15).minor, SeedData.CAT_EXP_FOOD_DRINK, null, false, 30, now),
                QuickTemplateEntity("tpl-lunch", "午饭", Money.ofYuan(25).minor, SeedData.CAT_EXP_FOOD_MEAL, null, false, 40, now),
            )
        )
    }

    suspend fun learnCategoryRule(rawKeyword: String, categoryId: String) {
        val kw = rawKeyword.trim().lowercase()
        if (kw.isEmpty() || categoryId.isBlank()) return
        val existing = dao.findCategoryRule(kw)
        val nextCount = if (existing != null && existing.categoryId == categoryId) existing.hitCount + 1 else 1
        dao.upsertCategoryRule(CategoryRuleEntity(kw, categoryId, nextCount, System.currentTimeMillis()))
    }

    suspend fun saveTemplate(
        label: String,
        amount: Money,
        categoryId: String,
        accountId: String?,
        isIncome: Boolean = false,
        existingId: String? = null,
    ) {
        val cleanLabel = label.trim()
        require(cleanLabel.isNotEmpty()) { "模板名称不能为空" }
        require(amount.isPositive) { "模板金额必须大于 0" }
        val now = System.currentTimeMillis()
        dao.upsertQuickTemplate(
            QuickTemplateEntity(
                id = existingId ?: UuidV7.next(now),
                label = cleanLabel,
                amountMinor = amount.minor,
                categoryId = categoryId,
                accountId = accountId,
                isIncome = isIncome,
                sortOrder = 100,
                updatedAt = now,
            )
        )
    }

    suspend fun deleteTemplate(id: String) = dao.deleteQuickTemplate(id)
}

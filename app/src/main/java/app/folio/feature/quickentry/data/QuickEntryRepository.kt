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

    fun observeCategoryRules(ledgerId: String = SeedData.DEFAULT_LEDGER_ID): Flow<List<ParserCategoryRule>> =
        dao.observeCategoryRules(ledgerId).map { list ->
            list.map { ParserCategoryRule(it.keyword, it.categoryId, it.hitCount) }
        }

    fun observeTemplates(ledgerId: String = SeedData.DEFAULT_LEDGER_ID): Flow<List<QuickTemplateModel>> =
        dao.observeQuickTemplates(ledgerId).map { list ->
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

    suspend fun ensureDefaultTemplatesSeeded(ledgerId: String = SeedData.DEFAULT_LEDGER_ID) {
        if (dao.countQuickTemplates(ledgerId) > 0) return
        val now = System.currentTimeMillis()
        val prefix = if (ledgerId == SeedData.DEFAULT_LEDGER_ID) "" else "$ledgerId:"
        dao.upsertQuickTemplates(
            listOf(
                QuickTemplateEntity("${prefix}tpl-metro", "地铁", Money.ofYuan(3).minor, "${prefix}${SeedData.CAT_EXP_TRANS_TRANSIT}", null, false, 10, now, ledgerId),
                QuickTemplateEntity("${prefix}tpl-breakfast", "早餐", Money.ofYuan(12).minor, "${prefix}${SeedData.CAT_EXP_FOOD_MEAL}", null, false, 20, now, ledgerId),
                QuickTemplateEntity("${prefix}tpl-coffee", "咖啡", Money.ofYuan(15).minor, "${prefix}${SeedData.CAT_EXP_FOOD_DRINK}", null, false, 30, now, ledgerId),
                QuickTemplateEntity("${prefix}tpl-lunch", "午饭", Money.ofYuan(25).minor, "${prefix}${SeedData.CAT_EXP_FOOD_MEAL}", null, false, 40, now, ledgerId),
            )
        )
    }

    suspend fun learnCategoryRule(
        rawKeyword: String,
        categoryId: String,
        ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
    ) {
        val kw = rawKeyword.trim().lowercase()
        if (kw.isEmpty() || categoryId.isBlank()) return
        val existing = dao.findCategoryRule(ledgerId, kw)
        val nextCount = if (existing != null && existing.categoryId == categoryId) existing.hitCount + 1 else 1
        dao.upsertCategoryRule(CategoryRuleEntity(kw, categoryId, nextCount, System.currentTimeMillis(), ledgerId))
    }

    suspend fun saveTemplate(
        label: String,
        amount: Money,
        categoryId: String,
        accountId: String?,
        isIncome: Boolean = false,
        existingId: String? = null,
        ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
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
                ledgerId = ledgerId,
            )
        )
    }

    suspend fun deleteTemplate(id: String) = dao.deleteQuickTemplate(id)
}

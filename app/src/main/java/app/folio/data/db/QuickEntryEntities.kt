package app.folio.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "category_rules",
    primaryKeys = ["ledger_id", "keyword"],
)
data class CategoryRuleEntity(
    val keyword: String,
    @ColumnInfo(name = "category_id") val categoryId: String,
    @ColumnInfo(name = "hit_count") val hitCount: Int = 1,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "ledger_id") val ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
)

@Serializable
@Entity(
    tableName = "quick_templates",
    indices = [Index("ledger_id")],
)
data class QuickTemplateEntity(
    @PrimaryKey val id: String,
    val label: String,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    @ColumnInfo(name = "category_id") val categoryId: String,
    @ColumnInfo(name = "account_id") val accountId: String? = null,
    @ColumnInfo(name = "is_income") val isIncome: Boolean = false,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "ledger_id") val ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
)

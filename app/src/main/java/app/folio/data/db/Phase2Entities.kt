package app.folio.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "recurring_rules",
    indices = [Index("ledger_id")],
)
data class RecurringRuleEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "ledger_id") val ledgerId: String,
    val name: String,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    @ColumnInfo(name = "category_id") val categoryId: String,
    @ColumnInfo(name = "account_id") val accountId: String,
    @ColumnInfo(name = "day_of_month") val dayOfMonth: Int,
    val enabled: Boolean = true,
    @ColumnInfo(name = "auto_post") val autoPost: Boolean = false,
    @ColumnInfo(name = "start_year_month") val startYearMonth: String,
    @ColumnInfo(name = "end_year_month") val endYearMonth: String? = null,
    val note: String? = null,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

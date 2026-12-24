package app.folio.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "ledgers")
data class LedgerEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "base_currency") val baseCurrency: String = "CNY",
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    val archived: Boolean = false,
    @ColumnInfo(name = "updated_hlc") val updatedHlc: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
)

@Serializable
@Entity(
    tableName = "accounts",
    indices = [
        Index("ledger_id"),
        Index("account_type"),
    ],
)
data class AccountEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "ledger_id") val ledgerId: String,
    @ColumnInfo(name = "parent_id") val parentId: String? = null,
    val name: String,
    @ColumnInfo(name = "account_type") val accountType: String,
    @ColumnInfo(name = "sub_type") val subType: String,
    val currency: String = "CNY",
    @ColumnInfo(name = "card_last4") val cardLast4: String? = null,
    @ColumnInfo(name = "credit_limit_minor") val creditLimitMinor: Long? = null,
    @ColumnInfo(name = "shared_limit_group") val sharedLimitGroup: String? = null,
    @ColumnInfo(name = "billing_day") val billingDay: Int? = null,
    @ColumnInfo(name = "repayment_day") val repaymentDay: Int? = null,
    @ColumnInfo(name = "include_in_net_worth") val includeInNetWorth: Boolean = true,
    @ColumnInfo(name = "icon_key") val iconKey: String = "wallet",
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    val archived: Boolean = false,
    @ColumnInfo(name = "updated_hlc") val updatedHlc: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    @ColumnInfo(name = "bank_code") val bankCode: String? = null,
    @ColumnInfo(name = "bank_name") val bankName: String? = null,
    @ColumnInfo(name = "brand_color_hex") val brandColorHex: String? = null,
    @ColumnInfo(name = "account_note") val accountNote: String? = null,
)

@Serializable
@Entity(
    tableName = "transactions",
    indices = [
        Index(value = ["ledger_id", "occurred_at"]),
        Index(value = ["linked_tx_id"]),
    ],
)
data class TransactionEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "ledger_id") val ledgerId: String,
    @ColumnInfo(name = "tx_kind") val txKind: String,
    @ColumnInfo(name = "occurred_at") val occurredAt: Long,
    @ColumnInfo(name = "posted_at") val postedAt: Long,
    val payee: String? = null,
    val note: String? = null,
    @ColumnInfo(name = "payment_channel") val paymentChannel: String = "NONE",
    @ColumnInfo(name = "discount_minor") val discountMinor: Long = 0L,
    val source: String = "MANUAL",
    @ColumnInfo(name = "external_id") val externalId: String? = null,
    @ColumnInfo(name = "linked_tx_id") val linkedTxId: String? = null,
    @ColumnInfo(name = "reimburse_status") val reimburseStatus: String = "NONE",
    @ColumnInfo(name = "exclude_from_budget") val excludeFromBudget: Boolean = false,
    @ColumnInfo(name = "exclude_from_stats") val excludeFromStats: Boolean = false,
    @ColumnInfo(name = "updated_hlc") val updatedHlc: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
)

@Serializable
@Entity(
    tableName = "postings",
    foreignKeys = [
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["transaction_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("transaction_id"),
        Index("account_id"),
    ],
)
data class PostingEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "transaction_id") val transactionId: String,
    @ColumnInfo(name = "account_id") val accountId: String,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    val currency: String = "CNY",
    @ColumnInfo(name = "base_amount_minor") val baseAmountMinor: Long,
    @ColumnInfo(name = "exchange_rate_ppm") val exchangeRatePpm: Long = 1_000_000L,
    val memo: String? = null,
)

@Serializable
@Entity(
    tableName = "budgets",
    indices = [Index(value = ["ledger_id", "year_month"])],
)
data class BudgetEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "ledger_id") val ledgerId: String,
    @ColumnInfo(name = "account_id") val accountId: String? = null,
    @ColumnInfo(name = "year_month") val yearMonth: String,
    @ColumnInfo(name = "limit_minor") val limitMinor: Long,
    @ColumnInfo(name = "updated_hlc") val updatedHlc: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    @ColumnInfo(name = "rollover_enabled") val rolloverEnabled: Boolean = false,
    @ColumnInfo(name = "effective_from_ym") val effectiveFromYm: String? = null,
)

@Serializable
@Entity(
    tableName = "reconciliations",
    indices = [Index("account_id")],
)
data class ReconciliationEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "account_id") val accountId: String,
    @ColumnInfo(name = "checked_at") val checkedAt: Long,
    @ColumnInfo(name = "expected_minor") val expectedMinor: Long,
    @ColumnInfo(name = "actual_minor") val actualMinor: Long,
    @ColumnInfo(name = "adjustment_tx_id") val adjustmentTxId: String?,
)

@Serializable
@Entity(tableName = "tags")
data class TagEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "color_hex") val colorHex: String,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
)

@Serializable
@Entity(
    tableName = "transaction_tags",
    primaryKeys = ["transaction_id", "tag_id"],
    foreignKeys = [
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["transaction_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TagEntity::class,
            parentColumns = ["id"],
            childColumns = ["tag_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("transaction_id"),
        Index("tag_id"),
    ],
)
data class TransactionTagEntity(
    @ColumnInfo(name = "transaction_id") val transactionId: String,
    @ColumnInfo(name = "tag_id") val tagId: String,
)

data class AccountBalanceRow(
    @Embedded val account: AccountEntity,
    @ColumnInfo(name = "balance_minor") val balanceMinor: Long,
)

data class TransactionWithPostings(
    @Embedded val transaction: TransactionEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "transaction_id",
    )
    val postings: List<PostingEntity>,
)

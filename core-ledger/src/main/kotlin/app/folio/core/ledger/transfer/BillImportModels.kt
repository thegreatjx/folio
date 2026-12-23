package app.folio.core.ledger.transfer

import app.folio.core.ledger.Money
import app.folio.core.ledger.ParserAccountHint
import app.folio.core.ledger.ParserCategoryHint
import app.folio.core.ledger.ParserCategoryRule
import java.time.Instant
import java.time.ZoneId

enum class BillSourceTemplate(val displayName: String) {
    WECHAT("微信账单"),
    ALIPAY("支付宝账单"),
    YIMU("一木记账"),
    QIANJI("钱迹"),
    SHILI_CSV("拾厘标准 CSV"),
    CUSTOM("自定义映射"),
}

enum class ImportedTxDirection(val label: String) {
    EXPENSE("支出"),
    INCOME("收入"),
    REFUND("退款"),
    TRANSFER("转账"),
    IGNORE("跳过"),
}

enum class BillFileKind {
    CSV,
    XLSX,
    ZIP,
    UNKNOWN,
}

data class RawBillTable(
    val sheetName: String,
    val rows: List<List<String>>,
    val sourceTemplate: BillSourceTemplate? = null,
    val headerRowIndex: Int = 0,
)

data class BillColumnMapping(
    val headerRowIndex: Int = 0,
    val dateCol: Int,
    val amountCol: Int,
    val directionCol: Int? = null,
    val categoryCol: Int? = null,
    val accountCol: Int? = null,
    val toAccountCol: Int? = null,
    val payeeCol: Int? = null,
    val noteCol: Int? = null,
    val tradeIdCol: Int? = null,
    val treatNegativeAsExpense: Boolean = true,
)

data class ParsedImportRow(
    val occurredAt: Long,
    val direction: ImportedTxDirection,
    val amount: Money,
    val rawCategory: String? = null,
    val rawAccount: String? = null,
    val rawToAccount: String? = null,
    val payee: String? = null,
    val note: String? = null,
    val externalId: String,
    val isDuplicate: Boolean = false,
    val dedupeReason: String? = null,
    val matchedCategoryId: String? = null,
    val matchedCategoryName: String? = null,
    val matchedAccountId: String? = null,
    val matchedToAccountId: String? = null,
)

data class BillImportContext(
    val ledgerId: String,
    val accounts: List<ParserAccountHint>,
    val categories: List<ParserCategoryHint>,
    val categoryRules: List<ParserCategoryRule> = emptyList(),
    val existingExternalIds: Set<String> = emptySet(),
    val existingFingerprints: Set<String> = emptySet(),
    val defaultAccountId: String? = null,
    val defaultExpenseCategoryId: String? = null,
    val defaultIncomeCategoryId: String? = null,
    val zoneId: ZoneId = ZoneId.systemDefault(),
) {
    fun offsetSecondsAt(epochMillis: Long): Int =
        zoneId.rules.getOffset(Instant.ofEpochMilli(epochMillis)).totalSeconds
}

sealed interface BillImportResult {
    data class Ready(
        val template: BillSourceTemplate,
        val fileName: String,
        val rows: List<ParsedImportRow>,
        val totalParsed: Int,
        val duplicateCount: Int,
        val skippedCount: Int,
    ) : BillImportResult {
        val importableCount: Int get() = rows.count { !it.isDuplicate && it.direction != ImportedTxDirection.IGNORE }
    }

    data class NeedsMapping(
        val fileName: String,
        val table: RawBillTable,
        val headers: List<String>,
        val previewRows: List<List<String>>,
        val totalDataRows: Int,
        val suggestedMapping: BillColumnMapping? = null,
    ) : BillImportResult

    data class NeedsZipPassword(
        val fileName: String,
        val entryName: String,
        val wrongPassword: Boolean = false,
        val unsupportedAes: Boolean = false,
        val message: String,
    ) : BillImportResult

    data class Failure(val message: String) : BillImportResult
}

data class ExportCsvRow(
    val dateTime: String,
    val kindLabel: String,
    val amount: String,
    val category: String,
    val account: String,
    val toAccount: String,
    val payee: String,
    val note: String,
    val channel: String,
    val externalId: String,
)

interface BillXmlEventHandler {
    fun onStartElement(localName: String, attributes: Map<String, String>)
    fun onText(text: String)
    fun onEndElement(localName: String)
}

interface BillXmlReader {
    fun parse(input: java.io.InputStream, handler: BillXmlEventHandler)
}

interface BillImportParser {
    fun inspectAndParse(
        fileName: String,
        bytes: ByteArray,
        password: String?,
        context: BillImportContext,
    ): BillImportResult

    fun parseWithMapping(
        fileName: String,
        table: RawBillTable,
        mapping: BillColumnMapping,
        context: BillImportContext,
    ): BillImportResult
}

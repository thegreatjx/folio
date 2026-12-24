package app.folio.core.ledger.transfer

import app.folio.core.ledger.DraftTransaction
import app.folio.core.ledger.LedgerEngine
import app.folio.core.ledger.TransactionSource

internal data class ResolvedDraftRow(
    val fromAccountId: String,
    val categoryId: String?,
    val toAccountId: String?,
)

class DefaultBillImportParser(
    private val xmlReader: BillXmlReader = SaxBillXmlReader(),
) : BillImportParser {

    override fun inspectAndParse(
        fileName: String,
        bytes: ByteArray,
        password: String?,
        context: BillImportContext,
    ): BillImportResult {
        if (bytes.isEmpty()) return BillImportResult.Failure("所选文件为空")

        return when (detectFileKind(fileName, bytes)) {
            BillFileKind.CSV -> parseCsvTable(fileName, bytes, context)
            BillFileKind.XLSX -> parseXlsxTable(fileName, bytes, context)
            BillFileKind.ZIP -> parseZipPackage(fileName, bytes, password, context)
            BillFileKind.UNKNOWN -> BillImportResult.Failure("仅支持 .csv、.xlsx 或 .zip 格式的账单文件")
        }
    }

    override fun parseWithMapping(
        fileName: String,
        table: RawBillTable,
        mapping: BillColumnMapping,
        context: BillImportContext,
    ): BillImportResult = runCatching {
        BillTemplateParsers.parseWithCustomMapping(fileName, table, mapping, context)
    }.getOrElse {
        BillImportResult.Failure(it.message ?: "列映射解析失败")
    }

    private fun parseZipPackage(
        fileName: String,
        zipBytes: ByteArray,
        password: String?,
        context: BillImportContext,
    ): BillImportResult {
        return when (val extracted = ZipBillExtractor.extractFirstBillFile(zipBytes, password)) {
            is ZipExtractResult.Encrypted -> BillImportResult.NeedsZipPassword(
                fileName = fileName,
                entryName = extracted.entryName,
                wrongPassword = extracted.wrongPassword,
                unsupportedAes = extracted.unsupportedAes,
                message = extracted.message,
            )
            is ZipExtractResult.Failure -> BillImportResult.Failure(extracted.message)
            is ZipExtractResult.Extracted -> {
                val entryName = extracted.entryName
                if (entryName.lowercase().endsWith(".xlsx")) {
                    parseXlsxTable("$fileName / $entryName", extracted.bytes, context)
                } else {
                    parseCsvTable("$fileName / $entryName", extracted.bytes, context)
                }
            }
        }
    }

    private fun parseCsvTable(fileName: String, bytes: ByteArray, context: BillImportContext): BillImportResult {
        val rows = runCatching { CsvCodec.parseBytes(bytes) }
            .getOrElse { return BillImportResult.Failure("CSV 解码失败：${it.message ?: "格式异常"}") }
        return routeRowsToResult(fileName, RawBillTable(sheetName = "CSV", rows = rows), context)
    }

    private fun parseXlsxTable(fileName: String, bytes: ByteArray, context: BillImportContext): BillImportResult {
        val table = runCatching { XlsxStreamReader.readFirstSheet(bytes, xmlReader) }
            .getOrElse { return BillImportResult.Failure("XLSX 解析失败：${it.message ?: "文件损坏或不受支持"}") }
        return routeRowsToResult(fileName, table, context)
    }

    private fun routeRowsToResult(
        fileName: String,
        table: RawBillTable,
        context: BillImportContext,
    ): BillImportResult {
        if (table.rows.size < 2) {
            return BillImportResult.Failure("未在文件中检测到有效的账单数据行")
        }
        val detected = BillTemplateParsers.detectTemplate(table.rows)
        if (detected != null) {
            return BillTemplateParsers.parseWithTemplate(fileName, table.rows, detected, context)
        }
        val headerIdx = BillTemplateParsers.detectHeaderRowForCustom(table.rows)
        val headers = table.rows.getOrNull(headerIdx).orEmpty()
        val dataRows = if (headerIdx + 1 < table.rows.size) table.rows.subList(headerIdx + 1, table.rows.size) else emptyList()
        val preview = dataRows.take(3)
        return BillImportResult.NeedsMapping(
            fileName = fileName,
            table = table.copy(headerRowIndex = headerIdx),
            headers = headers,
            previewRows = preview,
            totalDataRows = dataRows.size,
            suggestedMapping = BillTemplateParsers.suggestMapping(headers, headerIdx),
        )
    }

    companion object {
        fun detectFileKind(fileName: String, bytes: ByteArray): BillFileKind {
            val lower = fileName.lowercase()
            val isZipMagic = bytes.size >= 4 &&
                bytes[0] == 0x50.toByte() &&
                bytes[1] == 0x4B.toByte() &&
                (bytes[2] == 0x03.toByte() || bytes[2] == 0x05.toByte() || bytes[2] == 0x07.toByte())
            return when {
                lower.endsWith(".xlsx") -> if (isZipMagic) BillFileKind.XLSX else BillFileKind.UNKNOWN
                lower.endsWith(".csv") || lower.endsWith(".txt") -> BillFileKind.CSV
                lower.endsWith(".zip") -> if (isZipMagic) BillFileKind.ZIP else BillFileKind.UNKNOWN
                isZipMagic -> if (XlsxStreamReader.isXlsxZip(bytes)) BillFileKind.XLSX else BillFileKind.ZIP
                else -> BillFileKind.CSV
            }
        }

        fun buildDrafts(
            rows: List<ParsedImportRow>,
            context: BillImportContext,
            skipDuplicates: Boolean = true,
        ): List<DraftTransaction> {
            val drafts = ArrayList<DraftTransaction>(rows.size)
            for (row in rows) {
                if (skipDuplicates && row.isDuplicate) continue
                val resolved = resolveDraftRow(row, context) ?: continue
                val draft = when (row.direction) {
                    ImportedTxDirection.EXPENSE -> {
                        val cat = resolved.categoryId ?: continue
                        LedgerEngine.expense(
                            ledgerId = context.ledgerId,
                            occurredAt = row.occurredAt,
                            paymentAccountId = resolved.fromAccountId,
                            expenseCategoryId = cat,
                            amount = row.amount,
                            payee = row.payee,
                            note = row.note ?: row.rawCategory,
                        )
                    }
                    ImportedTxDirection.INCOME -> {
                        val cat = resolved.categoryId ?: continue
                        LedgerEngine.income(
                            ledgerId = context.ledgerId,
                            occurredAt = row.occurredAt,
                            targetAccountId = resolved.fromAccountId,
                            incomeCategoryId = cat,
                            amount = row.amount,
                            payee = row.payee,
                            note = row.note ?: row.rawCategory,
                        )
                    }
                    ImportedTxDirection.REFUND -> {
                        val cat = resolved.categoryId ?: continue
                        LedgerEngine.refund(
                            ledgerId = context.ledgerId,
                            occurredAt = row.occurredAt,
                            refundToAccountId = resolved.fromAccountId,
                            originalExpenseCategoryId = cat,
                            amount = row.amount,
                            note = row.note ?: row.payee?.let { "退款：$it" } ?: "导入退款",
                        )
                    }
                    ImportedTxDirection.TRANSFER -> {
                        val toAcc = resolved.toAccountId ?: continue
                        LedgerEngine.transfer(
                            ledgerId = context.ledgerId,
                            occurredAt = row.occurredAt,
                            fromAccountId = resolved.fromAccountId,
                            toAccountId = toAcc,
                            amount = row.amount,
                            note = row.note ?: row.payee ?: "账户转账",
                        )
                    }
                    ImportedTxDirection.IGNORE -> continue
                }
                drafts.add(draft.copy(source = TransactionSource.IMPORT, externalId = row.externalId))
            }
            return drafts
        }

        internal fun resolveDraftRow(row: ParsedImportRow, context: BillImportContext): ResolvedDraftRow? {
            if (row.direction == ImportedTxDirection.IGNORE) return null
            val fromAcc = row.matchedAccountId ?: context.defaultAccountId ?: return null
            return when (row.direction) {
                ImportedTxDirection.EXPENSE -> {
                    val categoryId = row.matchedCategoryId ?: context.defaultExpenseCategoryId ?: return null
                    if (fromAcc == categoryId) null else ResolvedDraftRow(fromAcc, categoryId, null)
                }
                ImportedTxDirection.INCOME -> {
                    val categoryId = row.matchedCategoryId ?: context.defaultIncomeCategoryId ?: return null
                    if (fromAcc == categoryId) null else ResolvedDraftRow(fromAcc, categoryId, null)
                }
                ImportedTxDirection.REFUND -> {
                    val categoryId = row.matchedCategoryId ?: context.defaultExpenseCategoryId ?: return null
                    if (fromAcc == categoryId) null else ResolvedDraftRow(fromAcc, categoryId, null)
                }
                ImportedTxDirection.TRANSFER -> {
                    val toAcc = row.matchedToAccountId ?: return null
                    if (fromAcc == toAcc) null else ResolvedDraftRow(fromAcc, null, toAcc)
                }
                ImportedTxDirection.IGNORE -> null
            }
        }
    }
}

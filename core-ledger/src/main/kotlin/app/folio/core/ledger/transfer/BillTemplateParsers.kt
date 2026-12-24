package app.folio.core.ledger.transfer

import app.folio.core.ledger.CategoryMatcher
import app.folio.core.ledger.Money
import app.folio.core.ledger.ParserAccountHint
import app.folio.core.ledger.ParserCategoryHint

internal object BillTemplateParsers {

    fun detectTemplate(rows: List<List<String>>): DetectedTemplate? = BillTemplateSpecs.detectTemplate(rows)
    fun detectHeaderRowForCustom(rows: List<List<String>>): Int = BillTemplateSpecs.detectHeaderRowForCustom(rows)
    fun suggestMapping(headers: List<String>, headerRowIndex: Int): BillColumnMapping? =
        BillTemplateSpecs.suggestMapping(headers, headerRowIndex)

    fun parseWithTemplate(
        fileName: String,
        rows: List<List<String>>,
        detected: DetectedTemplate,
        context: BillImportContext,
    ): BillImportResult.Ready = parseRows(
        fileName = fileName,
        template = detected.template,
        rows = rows,
        headerRowIndex = detected.headerRowIndex,
        spec = BillTemplateSpecs.buildSpec(detected.template, rows[detected.headerRowIndex]),
        context = context,
    )

    fun parseWithCustomMapping(
        fileName: String,
        table: RawBillTable,
        mapping: BillColumnMapping,
        context: BillImportContext,
    ): BillImportResult.Ready = parseRows(
        fileName = fileName,
        template = BillSourceTemplate.CUSTOM,
        rows = table.rows,
        headerRowIndex = mapping.headerRowIndex,
        spec = ColumnSpec(
            dateCol = mapping.dateCol,
            amountCol = mapping.amountCol,
            directionCol = mapping.directionCol,
            categoryCol = mapping.categoryCol,
            accountCol = mapping.accountCol,
            toAccountCol = mapping.toAccountCol,
            payeeCol = mapping.payeeCol,
            noteCol = mapping.noteCol,
            tradeIdCol = mapping.tradeIdCol,
            treatNegativeAsExpense = mapping.treatNegativeAsExpense,
        ),
        context = context,
    )

    private fun parseRows(
        fileName: String,
        template: BillSourceTemplate,
        rows: List<List<String>>,
        headerRowIndex: Int,
        spec: ColumnSpec,
        context: BillImportContext,
    ): BillImportResult.Ready {
        val parsed = ArrayList<ParsedImportRow>()
        val seenIds = HashSet<String>(context.existingExternalIds)
        val seenFingerprints = HashSet<String>(context.existingFingerprints)
        var skipped = 0
        var duplicates = 0

        for (i in headerRowIndex + 1 until rows.size) {
            val row = rows[i]
            val dateRaw = cell(row, spec.dateCol)
            val amountRaw = cell(row, spec.amountCol)
            if (dateRaw.isBlank() || amountRaw.isBlank()) {
                skipped++
                continue
            }
            val occurredAt = BillDateAndMoneyParser.parseDateMillis(dateRaw, context.zoneId)
            val signedAmount = BillDateAndMoneyParser.parseMoney(amountRaw)
            if (occurredAt == null || signedAmount == null || signedAmount.isZero) {
                skipped++
                continue
            }

            val dirRaw = spec.directionCol?.let { cell(row, it) }.orEmpty()
            val tradeTypeRaw = spec.tradeTypeCol?.let { cell(row, it) }.orEmpty()
            val statusRaw = spec.statusCol?.let { cell(row, it) }.orEmpty()
            val payee = spec.payeeCol?.let { cell(row, it) }?.ifBlank { null }
            val noteRaw = spec.noteCol?.let { cell(row, it) }?.ifBlank { null }
            val rawCategory = combineCategory(
                spec.categoryCol?.let { cell(row, it) },
                spec.subCategoryCol?.let { cell(row, it) },
            )
            val rawAccount = spec.accountCol?.let { cell(row, it) }?.ifBlank { null }
            val rawToAccount = spec.toAccountCol?.let { cell(row, it) }?.ifBlank { null }
            val tradeIdRaw = spec.tradeIdCol?.let { cell(row, it) }?.trim()?.ifBlank { null }

            val direction = resolveDirection(
                template, dirRaw, tradeTypeRaw, statusRaw, noteRaw, signedAmount, spec.treatNegativeAsExpense,
            )
            if (direction == ImportedTxDirection.IGNORE) {
                skipped++
                continue
            }

            val absAmount = signedAmount.absolute
            val fp = BillDateAndMoneyParser.computeFingerprint(occurredAt, direction, absAmount, payee, noteRaw, context.zoneId)
            val externalId = if (!tradeIdRaw.isNullOrBlank() && tradeIdRaw != "/") {
                if (template == BillSourceTemplate.SHILI_CSV) tradeIdRaw else "${template.name.lowercase()}:$tradeIdRaw"
            } else {
                fp
            }

            val dupReason = when {
                externalId in seenIds -> "交易单号重复"
                fp in seenFingerprints -> "特征哈希重复"
                else -> null
            }
            val isDuplicate = dupReason != null
            if (isDuplicate) duplicates++
            seenIds.add(externalId)
            seenFingerprints.add(fp)

            val matchedCat = matchCategory(direction, rawCategory, payee, noteRaw, context)
            val (matchedFromAcc, matchedToAcc) = matchAccounts(direction, rawAccount, rawToAccount, context)

            val candidate = ParsedImportRow(
                occurredAt = occurredAt,
                direction = direction,
                amount = absAmount,
                rawCategory = rawCategory,
                rawAccount = rawAccount,
                rawToAccount = rawToAccount,
                payee = payee,
                note = noteRaw,
                externalId = externalId,
                isDuplicate = isDuplicate,
                dedupeReason = dupReason,
                matchedCategoryId = matchedCat?.id,
                matchedCategoryName = matchedCat?.name,
                matchedAccountId = matchedFromAcc,
                matchedToAccountId = matchedToAcc,
            )
            val buildable = DefaultBillImportParser.resolveDraftRow(candidate, context) != null
            if (!buildable) skipped++
            parsed.add(if (buildable) candidate else candidate.copy(direction = ImportedTxDirection.IGNORE))
        }

        return BillImportResult.Ready(template, fileName, parsed, parsed.size, duplicates, skipped)
    }

    private fun resolveDirection(
        template: BillSourceTemplate,
        dirRaw: String,
        tradeTypeRaw: String,
        statusRaw: String,
        noteRaw: String?,
        signedAmount: Money,
        treatNegativeAsExpense: Boolean,
    ): ImportedTxDirection {
        if (statusRaw.contains("交易关闭") || statusRaw.contains("已关闭") || statusRaw.contains("支付失败")) {
            return ImportedTxDirection.IGNORE
        }
        val combined = "$dirRaw $tradeTypeRaw $statusRaw".lowercase()
        val isRefundText = combined.contains("退款") || noteRaw?.contains("退款") == true

        if (template == BillSourceTemplate.WECHAT || template == BillSourceTemplate.ALIPAY) {
            if (dirRaw.contains("支出")) return ImportedTxDirection.EXPENSE
            if (dirRaw.contains("收入")) return if (isRefundText) ImportedTxDirection.REFUND else ImportedTxDirection.INCOME
            if (statusRaw.contains("退款成功") || tradeTypeRaw.contains("退款")) return ImportedTxDirection.REFUND
            if (dirRaw.contains("不计收支") || dirRaw == "/") {
                return if (combined.contains("转账") || combined.contains("提现") || combined.contains("还款")) {
                    ImportedTxDirection.TRANSFER
                } else {
                    ImportedTxDirection.IGNORE
                }
            }
        }

        return when {
            dirRaw.contains("退款") || tradeTypeRaw.contains("退款") -> ImportedTxDirection.REFUND
            dirRaw.contains("转账") || dirRaw.contains("还款") || dirRaw.contains("转入") -> ImportedTxDirection.TRANSFER
            dirRaw.contains("收入") || dirRaw.contains("报销入账") || dirRaw.contains("借入") -> ImportedTxDirection.INCOME
            dirRaw.contains("支出") || dirRaw.contains("消费") || dirRaw.contains("付款") || dirRaw.contains("借出") -> ImportedTxDirection.EXPENSE
            dirRaw.contains("不计收支") -> ImportedTxDirection.IGNORE
            treatNegativeAsExpense && signedAmount.isNegative -> ImportedTxDirection.EXPENSE
            treatNegativeAsExpense && signedAmount.isPositive && dirRaw.isBlank() -> ImportedTxDirection.INCOME
            else -> ImportedTxDirection.EXPENSE
        }
    }

    private fun matchCategory(
        direction: ImportedTxDirection,
        rawCategory: String?,
        payee: String?,
        note: String?,
        context: BillImportContext,
    ): ParserCategoryHint? {
        if (direction == ImportedTxDirection.TRANSFER || direction == ImportedTxDirection.IGNORE) return null
        val isIncome = direction == ImportedTxDirection.INCOME
        val pool = context.categories.filter { it.isIncome == isIncome }
        if (pool.isEmpty()) return null

        // L1 user learning rules should override generic template labels (like "商户消费") when payee/note matches.
        val textLower = listOfNotNull(rawCategory, payee, note).joinToString(" ").lowercase()
        val l1Match = context.categoryRules
            .filter { r ->
                val kw = r.keyword.trim().lowercase()
                kw.isNotEmpty() && textLower.contains(kw)
            }
            .sortedWith(compareByDescending<app.folio.core.ledger.ParserCategoryRule> { it.keyword.length }.thenByDescending { it.hitCount })
            .firstNotNullOfOrNull { r -> pool.firstOrNull { it.id == r.categoryId } }
        if (l1Match != null) return l1Match

        if (!rawCategory.isNullOrBlank()) {
            val parts = rawCategory.split('-', '/', '>').map { it.trim() }.filter { it.isNotEmpty() }.reversed()
            for (part in parts) {
                pool.firstOrNull { it.name.equals(part, ignoreCase = true) }?.let { return it }
            }
            for (part in parts) {
                pool.firstOrNull { part.contains(it.name, ignoreCase = true) || it.name.contains(part, ignoreCase = true) }
                    ?.let { return it }
            }
        }

        val matched = CategoryMatcher.match(textLower, isIncome, context.categories, context.categoryRules).category
        if (matched != null) return matched

        val fallbackId = if (isIncome) context.defaultIncomeCategoryId else context.defaultExpenseCategoryId
        return pool.firstOrNull { it.id == fallbackId } ?: pool.first()
    }

    private fun matchAccounts(
        direction: ImportedTxDirection,
        rawAccount: String?,
        rawToAccount: String?,
        context: BillImportContext,
    ): Pair<String?, String?> {
        val fromId = matchSingleAccount(rawAccount, context.accounts) ?: context.defaultAccountId
        val toId = if (direction == ImportedTxDirection.TRANSFER) {
            matchSingleAccount(rawToAccount, context.accounts)
        } else {
            null
        }
        return fromId to toId
    }

    private fun matchSingleAccount(raw: String?, accounts: List<ParserAccountHint>): String? {
        if (raw.isNullOrBlank() || accounts.isEmpty()) return null
        val lower = raw.lowercase()
        accounts.firstOrNull { it.name.equals(raw, ignoreCase = true) }?.let { return it.id }
        accounts.firstOrNull { lower.contains(it.name.lowercase()) || it.name.lowercase().contains(lower) }?.let { return it.id }
        return when {
            lower.contains("零钱通") -> accounts.firstOrNull { it.name.contains("零钱通") }?.id
            lower.contains("微信") || lower.contains("零钱") -> accounts.firstOrNull { it.name.contains("微信") }?.id
            lower.contains("余额宝") -> accounts.firstOrNull { it.name.contains("余额宝") }?.id
            lower.contains("花呗") -> accounts.firstOrNull { it.name.contains("花呗") }?.id
            lower.contains("支付宝") -> accounts.firstOrNull { it.name.contains("支付宝") }?.id
            lower.contains("招商") || lower.contains("招行") -> accounts.firstOrNull { it.name.contains("招商") || it.bankName?.contains("招商") == true }?.id
            lower.contains("信用卡") -> accounts.firstOrNull { it.isLiability }?.id
            lower.contains("现金") -> accounts.firstOrNull { it.name.contains("现金") }?.id
            else -> null
        }
    }

    private fun cell(row: List<String>, index: Int): String = if (index in row.indices) row[index].trim() else ""

    private fun combineCategory(primary: String?, secondary: String?): String? {
        val p = primary?.trim()?.ifBlank { null }
        val s = secondary?.trim()?.ifBlank { null }
        return when {
            p != null && s != null && p != s -> "$p-$s"
            p != null -> p
            else -> s
        }
    }
}

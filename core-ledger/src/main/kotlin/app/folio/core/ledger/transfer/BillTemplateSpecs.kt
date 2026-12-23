package app.folio.core.ledger.transfer

internal data class DetectedTemplate(
    val template: BillSourceTemplate,
    val headerRowIndex: Int,
)

internal data class ColumnSpec(
    val dateCol: Int,
    val amountCol: Int,
    val directionCol: Int? = null,
    val categoryCol: Int? = null,
    val accountCol: Int? = null,
    val toAccountCol: Int? = null,
    val payeeCol: Int? = null,
    val noteCol: Int? = null,
    val tradeTypeCol: Int? = null,
    val statusCol: Int? = null,
    val tradeIdCol: Int? = null,
    val subCategoryCol: Int? = null,
    val treatNegativeAsExpense: Boolean = true,
)

internal object BillTemplateSpecs {

    fun detectTemplate(rows: List<List<String>>): DetectedTemplate? {
        val scanLimit = minOf(rows.size, 45)
        for (i in 0 until scanLimit) {
            val h = rows[i].map(::normHeader)
            if (h.size < 3) continue
            when {
                isShiliHeader(h) -> return DetectedTemplate(BillSourceTemplate.SHILI_CSV, i)
                isWeChatHeader(h) -> return DetectedTemplate(BillSourceTemplate.WECHAT, i)
                isAlipayHeader(h) -> return DetectedTemplate(BillSourceTemplate.ALIPAY, i)
                isQianjiHeader(h) -> return DetectedTemplate(BillSourceTemplate.QIANJI, i)
                isYimuHeader(h) -> return DetectedTemplate(BillSourceTemplate.YIMU, i)
            }
        }
        return null
    }

    fun detectHeaderRowForCustom(rows: List<List<String>>): Int {
        val limit = minOf(rows.size, 15)
        var bestIdx = 0
        var bestCols = 0
        for (i in 0 until limit) {
            val nonEmpty = rows[i].count { it.isNotBlank() }
            if (nonEmpty > bestCols) {
                bestCols = nonEmpty
                bestIdx = i
            }
        }
        return bestIdx
    }

    fun suggestMapping(headers: List<String>, headerRowIndex: Int): BillColumnMapping? {
        val h = headers.map(::normHeader)
        val dateCol = findCol(h, "日期时间", "交易时间", "交易创建时间", "时间", "日期", "date") ?: return null
        val amountCol = findCol(h, "金额(元)", "金额（元）", "金额", "amount", "发生额") ?: return null
        return BillColumnMapping(
            headerRowIndex = headerRowIndex,
            dateCol = dateCol,
            amountCol = amountCol,
            directionCol = findCol(h, "收/支", "收支类型", "收支", "类型", "direction", "type"),
            categoryCol = findCol(h, "分类", "类别", "一级分类", "交易分类", "category"),
            accountCol = findCol(h, "账户1", "账户", "支付方式", "收/付款方式", "付款方式", "account"),
            toAccountCol = findCol(h, "账户2", "转入账户", "目标账户"),
            payeeCol = findCol(h, "交易对方", "对方", "商户", "payee"),
            noteCol = findCol(h, "备注", "商品说明", "商品名称", "商品", "说明", "note", "memo"),
            tradeIdCol = findCol(h, "交易单号", "交易订单号", "交易号", "订单号"),
        )
    }

    fun buildSpec(template: BillSourceTemplate, rawHeaders: List<String>): ColumnSpec {
        val h = rawHeaders.map(::normHeader)
        return when (template) {
            BillSourceTemplate.WECHAT -> ColumnSpec(
                dateCol = findCol(h, "交易时间") ?: 0,
                amountCol = findCol(h, "金额(元)", "金额（元）", "金额") ?: 5,
                directionCol = findCol(h, "收/支"),
                categoryCol = findCol(h, "交易类型"),
                accountCol = findCol(h, "支付方式"),
                payeeCol = findCol(h, "交易对方"),
                noteCol = findCol(h, "商品", "备注"),
                tradeTypeCol = findCol(h, "交易类型"),
                statusCol = findCol(h, "当前状态"),
                tradeIdCol = findCol(h, "交易单号"),
            )
            BillSourceTemplate.ALIPAY -> ColumnSpec(
                dateCol = findCol(h, "交易时间", "交易创建时间", "付款时间") ?: 0,
                amountCol = findCol(h, "金额", "金额(元)", "金额（元）") ?: 6,
                directionCol = findCol(h, "收/支", "资金状态"),
                categoryCol = findCol(h, "交易分类"),
                accountCol = findCol(h, "收/付款方式", "付款方式"),
                payeeCol = findCol(h, "交易对方"),
                noteCol = findCol(h, "商品说明", "商品名称", "备注"),
                tradeTypeCol = findCol(h, "交易分类", "类型"),
                statusCol = findCol(h, "交易状态"),
                tradeIdCol = findCol(h, "交易订单号", "交易号"),
            )
            BillSourceTemplate.YIMU -> ColumnSpec(
                dateCol = findCol(h, "日期", "时间", "日期时间") ?: 0,
                amountCol = findCol(h, "金额") ?: 2,
                directionCol = findCol(h, "收支类型", "类型", "收支"),
                categoryCol = findCol(h, "类别", "一级分类", "分类"),
                subCategoryCol = findCol(h, "二级分类"),
                accountCol = findCol(h, "账户", "付款账户"),
                toAccountCol = findCol(h, "转入账户", "目标账户"),
                noteCol = findCol(h, "备注", "说明"),
                tradeIdCol = findCol(h, "交易单号", "订单号"),
            )
            BillSourceTemplate.QIANJI -> ColumnSpec(
                dateCol = findCol(h, "时间", "日期", "日期时间") ?: 0,
                amountCol = findCol(h, "金额") ?: 3,
                directionCol = findCol(h, "类型", "收支"),
                categoryCol = findCol(h, "分类", "类别"),
                subCategoryCol = findCol(h, "二级分类"),
                accountCol = findCol(h, "账户1", "账户"),
                toAccountCol = findCol(h, "账户2", "转入账户"),
                noteCol = findCol(h, "备注", "账单标记"),
                tradeIdCol = findCol(h, "交易单号", "id"),
            )
            BillSourceTemplate.SHILI_CSV -> ColumnSpec(
                dateCol = findCol(h, "日期时间") ?: 0,
                directionCol = findCol(h, "类型"),
                amountCol = findCol(h, "金额") ?: 2,
                categoryCol = findCol(h, "分类"),
                accountCol = findCol(h, "账户"),
                toAccountCol = findCol(h, "转入账户"),
                payeeCol = findCol(h, "交易对方"),
                noteCol = findCol(h, "备注"),
                tradeIdCol = findCol(h, "交易单号"),
            )
            BillSourceTemplate.CUSTOM -> ColumnSpec(dateCol = 0, amountCol = 1)
        }
    }

    private fun isShiliHeader(h: List<String>): Boolean =
        h.contains("日期时间") && h.contains("类型") && h.contains("金额") && h.contains("交易单号")

    private fun isWeChatHeader(h: List<String>): Boolean =
        h.contains("交易时间") && h.contains("交易类型") && h.contains("交易对方") && (h.contains("商品") || h.contains("当前状态"))

    private fun isAlipayHeader(h: List<String>): Boolean =
        (h.contains("交易时间") || h.contains("交易创建时间")) &&
            (h.contains("交易订单号") || h.contains("交易号") || h.contains("交易分类")) &&
            (h.contains("商品说明") || h.contains("商品名称"))

    private fun isQianjiHeader(h: List<String>): Boolean =
        h.contains("时间") && h.contains("分类") && h.contains("类型") && h.contains("金额") && h.contains("账户1")

    private fun isYimuHeader(h: List<String>): Boolean =
        (h.contains("日期") || h.contains("时间")) &&
            h.contains("收支类型") &&
            h.contains("金额") &&
            (h.contains("类别") || h.contains("一级分类"))

    private fun findCol(headers: List<String>, vararg candidates: String): Int? {
        val normCandidates = candidates.map(::normHeader)
        for (c in normCandidates) {
            val idx = headers.indexOfFirst { it == c }
            if (idx >= 0) return idx
        }
        for (c in normCandidates) {
            val idx = headers.indexOfFirst { it.contains(c) }
            if (idx >= 0) return idx
        }
        return null
    }

    private fun normHeader(raw: String): String =
        raw.trim().removePrefix("\uFEFF").replace("（", "(").replace("）", ")").replace(" ", "").lowercase()
}

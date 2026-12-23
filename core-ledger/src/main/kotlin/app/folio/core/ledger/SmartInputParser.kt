package app.folio.core.ledger

import java.time.LocalDate

enum class ParsedEntryKind { EXPENSE, INCOME, TRANSFER, REPAYMENT, REFUND, REIMBURSE, LEND, BORROW, AA }
enum class ParsedField { AMOUNT, CATEGORY, ACCOUNT, DATE }

data class ParserAccountHint(
    val id: String,
    val name: String,
    val bankName: String? = null,
    val cardLast4: String? = null,
    val isLiability: Boolean = false,
)

data class ParserCategoryHint(val id: String, val name: String, val isIncome: Boolean)

data class ParsedEntry(
    val kind: ParsedEntryKind,
    val amount: Money?,
    val categoryId: String?,
    val categoryName: String?,
    val accountId: String?,
    val toAccountId: String?,
    val date: LocalDate,
    val note: String,
    val rawSegment: String,
    val confidence: Map<ParsedField, Float>,
    val suggestAa: Boolean = false,
) {
    fun isLowConfidence(field: ParsedField): Boolean = (confidence[field] ?: 1f) < 0.6f
}

private class ConfidenceMap(
    private val amt: Float,
    private val cat: Float,
    private val acc: Float,
    private val date: Float,
) : AbstractMap<ParsedField, Float>() {
    override val size: Int get() = 4
    override fun containsKey(key: ParsedField): Boolean = true
    override fun get(key: ParsedField): Float = when (key) {
        ParsedField.AMOUNT -> amt; ParsedField.CATEGORY -> cat; ParsedField.ACCOUNT -> acc; ParsedField.DATE -> date
    }
    override val entries: Set<Map.Entry<ParsedField, Float>>
        get() = setOf(
            java.util.AbstractMap.SimpleImmutableEntry(ParsedField.AMOUNT, amt),
            java.util.AbstractMap.SimpleImmutableEntry(ParsedField.CATEGORY, cat),
            java.util.AbstractMap.SimpleImmutableEntry(ParsedField.ACCOUNT, acc),
            java.util.AbstractMap.SimpleImmutableEntry(ParsedField.DATE, date),
        )
}

object SmartInputParser {

    private const val BIT_REPAY = 1
    private const val BIT_REIMBURSE = 2
    private const val BIT_LEND = 4
    private const val BIT_BORROW = 8
    private const val BIT_TRANSFER = 16
    private const val BIT_INCOME = 32
    private const val BIT_AA_HINT = 64
    private const val BIT_AA_KIND = 128
    private const val BIT_REFUND = 256

    private val triggerTable = FastKeywordTable(buildList {
        fun add(bit: Int, vararg ws: String) { for (w in ws) add(w to bit) }
        add(BIT_REPAY, "还信用卡", "信用卡还款", "还花呗", "还白条", "还款")
        add(BIT_REIMBURSE, "报销", "垫付", "公司垫付", "代垫")
        add(BIT_LEND, "借给", "借出")
        add(BIT_BORROW, "借入", "借了")
        add(BIT_TRANSFER, "转到", "转给", "转入", "转账", "提现", "充值到", "存到")
        add(BIT_REFUND, "退款", "退回", "退钱", "退货", "退费", "退单")
        add(BIT_INCOME, "工资", "发薪", "收到", "入账", "奖金", "年终奖", "提成", "分红", "收益", "兼职", "卖二手", "闲鱼", "收到红包")
        add(BIT_AA_HINT, "和朋友", "跟朋友", "和同事", "聚餐", "平摊", "aa")
        add(BIT_AA_KIND, "aa分摊", "aa制")
    })

    fun extractLearningKeyword(note: String, rawSegment: String = ""): String? {
        val candidate = note.ifBlank { rawSegment }.trim()
        if (candidate.isEmpty()) return null
        val sb = StringBuilder(candidate.length)
        for (c in candidate) {
            if (c > ' ' && c !in '0'..'9' && c != '.' && c != '+' && c != '¥' && c != '￥' &&
                c != ',' && c != '，' && c != '。' && c != '！' && c != '!' && c != '？' && c != '?'
            ) {
                sb.append(c)
            }
        }
        val cleaned = sb.toString().trim()
        return if (cleaned.length in 1..16) cleaned else cleaned.take(16).ifEmpty { null }
    }

    fun parse(
        input: String,
        accounts: List<ParserAccountHint>,
        categories: List<ParserCategoryHint>,
        defaultAccountId: String?,
        today: LocalDate = LocalDate.now(),
        userRules: List<ParserCategoryRule> = emptyList(),
    ): List<ParsedEntry> {
        val raw = input.trim()
        if (raw.isEmpty()) return emptyList()

        var working = raw
        var globalAccountHint: String? = null
        val gmIdx = SmartInputAccountResolver.findGlobalModifier(working)
        if (gmIdx >= 0) {
            globalAccountHint = working.substring((gmIdx ushr 16) + 1)
            working = working.substring(0, gmIdx and 0xFFFF).trim()
        }
        if (working.isEmpty()) return emptyList()

        val results = ArrayList<ParsedEntry>(4)
        var carry = today
        for (chunk in splitExplicitChunks(working)) {
            val ends = findMultiAmountEnds(chunk)
            if (ends == null) {
                val (e, nc) = parseSegment(chunk, carry, today, globalAccountHint, accounts, categories, defaultAccountId, userRules)
                carry = nc
                results.add(e)
            } else {
                var cursor = 0
                for (idx in ends.indices) {
                    val segEnd = if (idx == ends.lastIndex) chunk.length else ends[idx]
                    if (segEnd <= cursor) continue
                    val piece = trimCommasAndSpace(chunk, cursor, segEnd)
                    if (piece.isNotEmpty()) {
                        val (e, nc) = parseSegment(piece, carry, today, globalAccountHint, accounts, categories, defaultAccountId, userRules)
                        carry = nc
                        results.add(e)
                    }
                    cursor = segEnd
                }
            }
        }
        return results
    }

    private fun parseSegment(
        rawSegment: String,
        carryDate: LocalDate,
        today: LocalDate,
        globalAccountHint: String?,
        accounts: List<ParserAccountHint>,
        categories: List<ParserCategoryHint>,
        defaultAccountId: String?,
        userRules: List<ParserCategoryRule>,
    ): Pair<ParsedEntry, LocalDate> {
        var parsedDate = carryDate
        var hasExplicitDate = false
        var textWithoutDate = rawSegment
        SmartInputScanners.extractDateRange(rawSegment, today)?.let { dRes ->
            parsedDate = dRes.date
            hasExplicitDate = true
            textWithoutDate = removeRangeTrimmed(rawSegment, dRes.start, dRes.end)
        }
        val nextCarry = if (hasExplicitDate) parsedDate else carryDate
        val lower = SmartInputAccountResolver.toLowerFast(textWithoutDate)

        var explicitLast4: String? = null
        var textNoCard = textWithoutDate
        val cardIdx = SmartInputAccountResolver.findCardLast4(textWithoutDate)
        if (cardIdx >= 0) {
            val dStart = cardIdx ushr 16
            explicitLast4 = textWithoutDate.substring(dStart, dStart + 4)
            textNoCard = textWithoutDate.substring(0, cardIdx and 0xFFFF) + textWithoutDate.substring(dStart + 4)
        }

        val (amount, textNoAmount, hasPlusSign) = extractAmount(textNoCard)
        val bits = triggerTable.matchBitmask(lower)
        val kind = resolveKind(bits, textNoAmount, lower, hasPlusSign)
        val isIncome = kind == ParsedEntryKind.INCOME

        val accRes = SmartInputAccountResolver.resolve(
            kind, textNoAmount, globalAccountHint, explicitLast4, accounts, defaultAccountId,
        )
        val catMatch = CategoryMatcher.match(
            SmartInputAccountResolver.toLowerFast(textNoAmount), isIncome, categories, userRules,
        )
        var note = SmartInputAccountResolver.cleanNote(textNoAmount, accRes.matchedWord)
        if (note.isEmpty() && catMatch.category != null) note = catMatch.category.name

        val entry = ParsedEntry(
            kind = kind,
            amount = amount,
            categoryId = catMatch.category?.id,
            categoryName = catMatch.category?.name,
            accountId = accRes.fromId,
            toAccountId = accRes.toId,
            date = parsedDate,
            note = note,
            rawSegment = rawSegment,
            confidence = ConfidenceMap(
                if (amount != null) 0.98f else 0.2f,
                catMatch.confidence,
                accRes.conf,
                if (hasExplicitDate) 0.98f else 0.85f,
            ),
            suggestAa = kind == ParsedEntryKind.EXPENSE && (bits and BIT_AA_HINT) != 0,
        )
        return entry to nextCarry
    }

    private fun extractAmount(textNoCard: String): Triple<Money?, String, Boolean> {
        var amtMinor = 0L
        var amtStart = -1
        var amtEnd = -1
        var hasPlusSign = false
        val len = textNoCard.length
        var i = 0
        while (i < len) {
            val c = textNoCard[i]
            if (c == '+' || c == '¥' || c == '￥' || c in '0'..'9') {
                val end = SmartInputScanners.scanNumericEnd(textNoCard, i)
                if (end > i) {
                    val m = SmartInputScanners.lastScannedMinor
                    if (m > 0L) {
                        amtMinor = m; amtStart = i; amtEnd = end; hasPlusSign = (c == '+'); break
                    }
                    i = end; continue
                }
            }
            i++
        }
        if (amtMinor <= 0L) {
            i = 0
            while (i < len) {
                if (SmartInputScanners.isChineseNumChar(textNoCard[i])) {
                    val end = SmartInputScanners.scanChineseEnd(textNoCard, i)
                    if (end > i && SmartInputScanners.lastScannedMinor > 0L) {
                        amtMinor = SmartInputScanners.lastScannedMinor; amtStart = i; amtEnd = end; break
                    }
                }
                i++
            }
        }
        val amount = if (amtMinor > 0L) Money(amtMinor) else null
        val textNoAmount = if (amtStart >= 0) removeRangeTrimmed(textNoCard, amtStart, amtEnd) else textNoCard.trim()
        return Triple(amount, textNoAmount, hasPlusSign)
    }

    private fun resolveKind(bits: Int, textNoAmount: String, lower: String, hasPlusSign: Boolean): ParsedEntryKind = when {
        (bits and BIT_REPAY) != 0 || hasRepayPattern(textNoAmount) -> ParsedEntryKind.REPAYMENT
        (bits and BIT_REFUND) != 0 -> ParsedEntryKind.REFUND
        (bits and BIT_REIMBURSE) != 0 -> ParsedEntryKind.REIMBURSE
        (bits and BIT_LEND) != 0 -> ParsedEntryKind.LEND
        (bits and BIT_BORROW) != 0 || hasBorrowPattern(textNoAmount) -> ParsedEntryKind.BORROW
        (bits and BIT_TRANSFER) != 0 -> ParsedEntryKind.TRANSFER
        (bits and BIT_AA_KIND) != 0 || lower.startsWith("aa") -> ParsedEntryKind.AA
        hasPlusSign || (bits and BIT_INCOME) != 0 -> ParsedEntryKind.INCOME
        else -> ParsedEntryKind.EXPENSE
    }

    private fun splitExplicitChunks(working: String): List<String> {
        val out = ArrayList<String>(4)
        var start = 0
        for (i in 0..working.length) {
            if (i == working.length || working[i] == '\n' || working[i] == ';' || working[i] == '；' || working[i] == '、') {
                if (i > start) {
                    val piece = working.substring(start, i).trim()
                    if (piece.isNotEmpty()) out.add(piece)
                }
                start = i + 1
            }
        }
        return out
    }

    private fun findMultiAmountEnds(chunk: String): IntArray? {
        val len = chunk.length
        var ends: IntArray? = null
        var count = 0
        var i = 0
        while (i < len) {
            val c = chunk[i]
            if (c == '+' || c == '¥' || c == '￥' || c in '0'..'9') {
                val e = SmartInputScanners.scanNumericEnd(chunk, i)
                if (e > i) {
                    val isDateOrCard = (e < len && (chunk[e] == '月' || chunk[e] == '日' || chunk[e] == '号')) ||
                        (i >= 2 && (chunk.startsWith("尾号", i - 2) || chunk.startsWith("卡号", i - 2))) ||
                        (e - i == 4 && hasCardPrefix(chunk, i))
                    if (!isDateOrCard) {
                        if (ends == null) ends = IntArray(4)
                        if (count == ends.size) ends = ends.copyOf(count * 2)
                        ends[count++] = e
                    }
                    i = e; continue
                }
            } else if (SmartInputScanners.isChineseNumChar(c)) {
                val e = SmartInputScanners.scanChineseEnd(chunk, i)
                if (e > i) {
                    if (ends == null) ends = IntArray(4)
                    if (count == ends.size) ends = ends.copyOf(count * 2)
                    ends[count++] = e
                    i = e; continue
                }
            }
            i++
        }
        return if (count <= 1) null else ends!!.copyOf(count)
    }

    private fun hasCardPrefix(s: String, idx: Int): Boolean {
        for (i in (idx - 3).coerceAtLeast(0) until idx) if (s[i] == '卡' || s[i] == '行') return true
        return false
    }

    private fun hasRepayPattern(t: String): Boolean {
        var idx = t.indexOf('还')
        while (idx >= 0) {
            for (j in idx + 1..(idx + 7).coerceAtMost(t.length)) {
                if (t.startsWith("信用卡", j) || t.startsWith("花呗", j) || t.startsWith("白条", j)) return true
            }
            idx = t.indexOf('还', idx + 1)
        }
        return false
    }

    private fun hasBorrowPattern(t: String): Boolean {
        var idx = t.indexOf('向')
        while (idx >= 0) {
            for (j in idx + 2..(idx + 5).coerceAtMost(t.length - 1)) if (t[j] == '借') return true
            idx = t.indexOf('向', idx + 1)
        }
        return false
    }

    private fun trimCommasAndSpace(s: String, start: Int, end: Int): String {
        var a = start; var b = end
        while (a < b && (s[a] <= ' ' || s[a] == ',' || s[a] == '，')) a++
        while (b > a && (s[b - 1] <= ' ' || s[b - 1] == ',' || s[b - 1] == '，')) b--
        return if (a >= b) "" else s.substring(a, b)
    }

    private fun removeRangeTrimmed(s: String, start: Int, end: Int): String = when {
        start == 0 -> s.substring(end).trim()
        end == s.length -> s.substring(0, start).trim()
        else -> (s.substring(0, start) + s.substring(end)).trim()
    }
}

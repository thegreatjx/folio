package app.folio.core.ledger.ai

import app.folio.core.ledger.ParsedEntry

data class AiComplexitySignal(
    val tier: AiRoutingTier,
    val reasons: List<String>,
) {
    val isComplex: Boolean get() = tier != AiRoutingTier.LOCAL_ONLY
    val isTakeover: Boolean get() = tier == AiRoutingTier.TAKEOVER
}

object AiComplexityDetector {
    const val SOFT_LENGTH_THRESHOLD = 18
    const val TAKEOVER_PARSE_FAIL_LENGTH = 10

    private val takeoverTermRegex = Regex(
        """((?<![a-z])(?:aa|a\.a\.)(?![a-z])|平摊|均摊|人均|满\s*\d+\s*减\s*\d+|满减|减了|立减|抵扣|打\s*\d(?:\.\d)?\s*折|打折|折后|折扣|一半|帮.{0,6}垫|替.{0,6}垫|代垫|垫付|帮.{0,6}付|替.{0,6}付|转我|还我|借给|借出|借入|借了|分期|报销)""",
        RegexOption.IGNORE_CASE,
    )
    private val refundTermRegex = Regex("""(退货|退款|退了|退费|refund)""", RegexOption.IGNORE_CASE)
    private val isoDateRegex = Regex("""(?<!\d)\d{4}[-/](?:0?[1-9]|1[0-2])[-/](?:0?[1-9]|[12]\d|3[01])(?!\d)""")
    private val shortDateRegex = Regex("""(?<![\d.])(?:0?[1-9]|1[0-2])[-/](?:0[1-9]|[12]\d|3[01])(?![\d.])""")
    private val takeoverMathRegex = Regex("""(\d\s*[+\-*×÷/=]\s*\d|[=*×÷])""")
    private val foreignCurrencyRegex = Regex(
        """((?<![a-z])(?:usd|hkd|jpy|eur)(?![a-z])|美元|美金|港币|日元|欧元|英镑|台币|\$)""",
        RegexOption.IGNORE_CASE,
    )
    private val softHintRegex = Regex("""(顺便|另外|还有|又买|买了.{1,12}又)""")
    private val multiNumberRegex = Regex("""\d+(?:\.\d+)?""")

    fun evaluate(
        input: String,
        localEntries: List<ParsedEntry>,
    ): AiComplexitySignal {
        val text = input.trim()
        if (text.isEmpty()) return AiComplexitySignal(AiRoutingTier.LOCAL_ONLY, emptyList())

        val textWithoutDates = shortDateRegex.replace(isoDateRegex.replace(text, " "), " ")
        val multiNumberCount = multiNumberRegex.findAll(textWithoutDates).count()
        val takeoverReasons = ArrayList<String>(4)
        if (takeoverTermRegex.containsMatchIn(text)) {
            takeoverReasons.add("含AA/满减/往来等复杂语义")
        }
        if (refundTermRegex.containsMatchIn(text) && (localEntries.size > 1 || multiNumberCount >= 2)) {
            takeoverReasons.add("多笔中含退货退款")
        }
        if (takeoverMathRegex.containsMatchIn(textWithoutDates)) {
            takeoverReasons.add("含算式符号")
        }
        if (foreignCurrencyRegex.containsMatchIn(text)) {
            takeoverReasons.add("含外币")
        }

        val hasValidAmount = localEntries.any { it.amount?.isPositive == true }
        val hasLongParseFailure = text.length >= TAKEOVER_PARSE_FAIL_LENGTH && !hasValidAmount
        val hasGarbledEntry = localEntries.any { entry ->
            val badSplit = localEntries.size > 1 && (entry.amount == null || !entry.amount.isPositive)
            badSplit || entry.rawSegment.contains('\uFFFD') || entry.note.contains('\uFFFD')
        }
        if (hasLongParseFailure || hasGarbledEntry) {
            takeoverReasons.add("长句无法准确识别")
        }
        if (takeoverReasons.isNotEmpty()) {
            return AiComplexitySignal(AiRoutingTier.TAKEOVER, takeoverReasons)
        }

        val softReasons = ArrayList<String>(3)
        if (text.length > SOFT_LENGTH_THRESHOLD) {
            softReasons.add("长备注")
        }
        if (softHintRegex.containsMatchIn(text)) {
            softReasons.add("可能含多笔")
        }
        if (multiNumberCount >= 2) {
            softReasons.add("含多笔金额")
        }
        return if (softReasons.isNotEmpty()) {
            AiComplexitySignal(AiRoutingTier.SOFT_REVIEW, softReasons)
        } else {
            AiComplexitySignal(AiRoutingTier.LOCAL_ONLY, emptyList())
        }
    }
}

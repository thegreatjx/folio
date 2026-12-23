package app.folio.core.ledger.ai

import app.folio.core.ledger.ParsedEntry
import app.folio.core.ledger.ParsedField

data class AiComplexitySignal(
    val tier: AiRoutingTier,
    val reasons: List<String>,
) {
    val isComplex: Boolean get() = tier != AiRoutingTier.LOCAL_ONLY
    val isTakeover: Boolean get() = tier == AiRoutingTier.TAKEOVER
}

object AiComplexityDetector {
    const val SOFT_LENGTH_THRESHOLD = 18

    private val takeoverTermRegex = Regex(
        """(aa|a\.a\.|平摊|人均|满\s*\d+\s*减\s*\d+|满减|减了|立减|抵扣|打\s*\d(\.\d)?\s*折|折后|折扣|一半|帮.{0,6}垫|替.{0,6}垫|代垫|垫付|帮.{0,6}付|替.{0,6}付|转我|还我|退货|退款|退了|借给|借出|借了|分期|报销)""",
        RegexOption.IGNORE_CASE,
    )
    private val takeoverMathRegex = Regex("""(\d\s*[+\-*×÷/=]\s*\d|[=*×÷])""")
    private val foreignCurrencyRegex = Regex("""(美元|美金|港币|日元|欧元|英镑|台币|usd|hkd|jpy|eur)""", RegexOption.IGNORE_CASE)
    private val softHintRegex = Regex("""(顺便|另外|还有|又买|买了.{1,12}又)""")
    private val multiNumberRegex = Regex("""\d+(?:\.\d+)?""")

    fun evaluate(
        input: String,
        localEntries: List<ParsedEntry>,
    ): AiComplexitySignal {
        val text = input.trim()
        if (text.isEmpty()) return AiComplexitySignal(AiRoutingTier.LOCAL_ONLY, emptyList())

        val takeoverReasons = ArrayList<String>(4)
        if (takeoverTermRegex.containsMatchIn(text)) {
            takeoverReasons.add("含复杂账务或AA/优惠词")
        }
        if (takeoverMathRegex.containsMatchIn(text)) {
            takeoverReasons.add("含算式符号")
        }
        if (foreignCurrencyRegex.containsMatchIn(text)) {
            takeoverReasons.add("含外币")
        }
        val hasLowConfidence = localEntries.isEmpty() ||
            localEntries.any { e ->
                e.amount == null ||
                    !e.amount.isPositive ||
                    e.isLowConfidence(ParsedField.CATEGORY) ||
                    e.isLowConfidence(ParsedField.ACCOUNT)
            }
        if (hasLowConfidence) {
            takeoverReasons.add("本地置信度较低")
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
        if (multiNumberRegex.findAll(text).count() >= 2) {
            softReasons.add("含多笔金额")
        }
        return if (softReasons.isNotEmpty()) {
            AiComplexitySignal(AiRoutingTier.SOFT_REVIEW, softReasons)
        } else {
            AiComplexitySignal(AiRoutingTier.LOCAL_ONLY, emptyList())
        }
    }
}

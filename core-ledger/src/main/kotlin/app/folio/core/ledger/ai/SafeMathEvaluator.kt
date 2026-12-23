package app.folio.core.ledger.ai

import app.folio.core.ledger.Money
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

object SafeMathEvaluator {
    private const val MAX_EXPR_LENGTH = 80
    private const val MAX_PAREN_DEPTH = 12
    private val allowedCharsRegex = Regex("""^[0-9+\-*/().\s]+$""")
    private val mathContext = MathContext(16, RoundingMode.HALF_UP)

    fun evaluateToMoney(rawExpr: String?): Money? {
        val decimal = evaluate(rawExpr) ?: return null
        if (decimal.signum() <= 0) return null
        val scaled = decimal.setScale(2, RoundingMode.HALF_UP)
        if (scaled.signum() <= 0) return null
        return Money.parse(scaled.toPlainString())?.takeIf { it.isPositive }
    }

    fun evaluate(rawExpr: String?): BigDecimal? {
        if (rawExpr.isNullOrBlank()) return null
        val normalized = rawExpr.trim()
            .replace('×', '*')
            .replace('÷', '/')
            .replace('（', '(')
            .replace('）', ')')
            .replace("¥", "")
            .replace("￥", "")
            .replace(",", "")
        if (normalized.isEmpty() || normalized.length > MAX_EXPR_LENGTH) return null
        if (!allowedCharsRegex.matches(normalized)) return null

        val compact = buildString(normalized.length) {
            for (c in normalized) if (!c.isWhitespace()) append(c)
        }
        if (compact.isEmpty()) return null
        var depth = 0
        for (c in compact) {
            when (c) {
                '(' -> {
                    depth++
                    if (depth > MAX_PAREN_DEPTH) return null
                }
                ')' -> {
                    depth--
                    if (depth < 0) return null
                }
            }
        }
        if (depth != 0) return null

        return runCatching {
            val parser = ExprParser(compact)
            val value = parser.parseExpression()
            if (!parser.isAtEnd()) return null
            value
        }.getOrNull()
    }

    private class ExprParser(private val s: String) {
        private var pos = 0

        fun isAtEnd(): Boolean = pos >= s.length

        fun parseExpression(): BigDecimal {
            var left = parseTerm()
            while (pos < s.length) {
                when (s[pos]) {
                    '+' -> { pos++; left = left.add(parseTerm(), mathContext) }
                    '-' -> { pos++; left = left.subtract(parseTerm(), mathContext) }
                    else -> return left
                }
            }
            return left
        }

        private fun parseTerm(): BigDecimal {
            var left = parseFactor()
            while (pos < s.length) {
                when (s[pos]) {
                    '*' -> { pos++; left = left.multiply(parseFactor(), mathContext) }
                    '/' -> {
                        pos++
                        val divisor = parseFactor()
                        if (divisor.compareTo(BigDecimal.ZERO) == 0) {
                            throw ArithmeticException("Division by zero")
                        }
                        left = left.divide(divisor, mathContext)
                    }
                    else -> return left
                }
            }
            return left
        }

        private fun parseFactor(): BigDecimal {
            if (pos >= s.length) throw IllegalArgumentException("Unexpected end")
            return when (s[pos]) {
                '+' -> { pos++; parseFactor() }
                '-' -> { pos++; parseFactor().negate() }
                '(' -> {
                    pos++
                    val value = parseExpression()
                    if (pos >= s.length || s[pos] != ')') {
                        throw IllegalArgumentException("Missing closing paren")
                    }
                    pos++
                    value
                }
                else -> parseNumber()
            }
        }

        private fun parseNumber(): BigDecimal {
            val start = pos
            var dotSeen = false
            while (pos < s.length) {
                val c = s[pos]
                if (c in '0'..'9') {
                    pos++
                } else if (c == '.' && !dotSeen) {
                    dotSeen = true
                    pos++
                } else {
                    break
                }
            }
            if (pos == start) throw IllegalArgumentException("Expected number")
            val token = s.substring(start, pos)
            if (token == ".") throw IllegalArgumentException("Lone dot")
            return BigDecimal(token)
        }
    }
}

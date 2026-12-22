package app.folio.core.ledger

import java.math.BigDecimal
import java.math.RoundingMode

object CalculatorEvaluator {

    private const val FP_SCALE = 1_000_000L
    private const val SAFE_MUL_LIMIT = 3_000_000_000L
    private val POW10 = longArrayOf(1L, 10L, 100L, 1_000L, 10_000L, 100_000L, 1_000_000L)
    private const val INVALID = Long.MIN_VALUE
    private const val FALLBACK = Long.MIN_VALUE + 1L

    fun evaluate(expression: String): Money? {
        var end = expression.length
        while (end > 0) {
            val ch = expression[end - 1]
            if (ch == ' ' || ch == '+' || ch == '-' || ch == '*' || ch == '/' || ch == '×' || ch == '÷') end-- else break
        }
        var start = 0
        while (start < end && expression[start] == ' ') start++
        if (start >= end) return null

        val fast = evaluateFast(expression, start, end)
        if (fast != FALLBACK) return if (fast == INVALID || fast < 0L) null else Money(fast)
        return evaluateBigDecimal(expression, start, end)
    }

    private fun evaluateFast(expr: String, start: Int, end: Int): Long {
        var pos = start; var sum = 0L; var sumAdd = true; var term = 0L
        var hasTerm = false; var expectingNum = true; var pendingMul = 0

        while (pos < end) {
            val ch = expr[pos]
            if (ch == ' ') { pos++; continue }
            if (expectingNum) {
                var neg = false
                if (ch == '-' && !hasTerm && pendingMul == 0 && sumAdd && sum == 0L) {
                    neg = true; pos++
                    while (pos < end && expr[pos] == ' ') pos++
                    if (pos >= end) return INVALID
                }
                var intPart = 0L; var fracPart = 0L; var fracDigits = 0
                var sawDot = false; var sawDigit = false
                while (pos < end) {
                    val c = expr[pos]
                    if (c in '0'..'9') {
                        sawDigit = true
                        val d = (c - '0').toLong()
                        if (!sawDot) {
                            if (intPart > 900_000_000_000L) return FALLBACK
                            intPart = intPart * 10L + d
                        } else {
                            if (fracDigits >= 6) return FALLBACK
                            fracPart = fracPart * 10L + d; fracDigits++
                        }
                        pos++
                    } else if (c == '.') {
                        if (sawDot) return INVALID
                        sawDot = true; pos++
                    } else if (c == ' ') { pos++ } else break
                }
                if (!sawDigit) return INVALID
                var v = intPart * FP_SCALE + fracPart * POW10[6 - fracDigits]
                if (neg) v = -v
                when (pendingMul) {
                    0 -> { term = v; hasTerm = true }
                    1 -> {
                        if ((if (term < 0L) -term else term) > SAFE_MUL_LIMIT || (if (v < 0L) -v else v) > SAFE_MUL_LIMIT) return FALLBACK
                        term = divHalfUp(term * v, FP_SCALE)
                    }
                    else -> {
                        if (v == 0L) return INVALID
                        if ((if (term < 0L) -term else term) > Long.MAX_VALUE / FP_SCALE) return FALLBACK
                        term = divHalfUp(term * FP_SCALE, v)
                    }
                }
                pendingMul = 0; expectingNum = false
            } else {
                when (ch) {
                    '*', '×' -> pendingMul = 1
                    '/', '÷' -> pendingMul = 2
                    '+' -> { sum = if (sumAdd) sum + term else sum - term; sumAdd = true; hasTerm = false }
                    '-' -> { sum = if (sumAdd) sum + term else sum - term; sumAdd = false; hasTerm = false }
                    else -> return INVALID
                }
                pos++; expectingNum = true
            }
        }
        if (expectingNum) return INVALID
        val total = if (sumAdd) sum + term else sum - term
        return if (total < 0L) INVALID else (total + 50L) / 100L
    }

    private fun divHalfUp(num: Long, den: Long): Long {
        val q = num / den
        val r = num - q * den
        return if ((if (r < 0L) -r else r) shl 1 >= (if (den < 0L) -den else den)) {
            if ((num xor den) >= 0L) q + 1L else q - 1L
        } else q
    }

    // Compact zero-token-list BigDecimal fallback for extreme precision/magnitude
    private fun evaluateBigDecimal(expr: String, start: Int, end: Int): Money? {
        return try {
            var pos = start
            fun skipSpaces() { while (pos < end && expr[pos] == ' ') pos++ }
            fun readNum(allowLeadMinus: Boolean): BigDecimal? {
                skipSpaces()
                val s = pos
                val sb = StringBuilder()
                if (allowLeadMinus && pos < end && expr[pos] == '-') { sb.append('-'); pos++; skipSpaces() }
                while (pos < end) {
                    val c = expr[pos]
                    if (c in '0'..'9' || c == '.') { sb.append(c); pos++ } else if (c == ' ') pos++ else break
                }
                if (pos == s || sb.isEmpty()) return null
                return BigDecimal(sb.toString())
            }
            var sum = BigDecimal.ZERO; var sumAdd = true
            var term = readNum(allowLeadMinus = true) ?: return null
            while (true) {
                skipSpaces()
                if (pos >= end) break
                val op = expr[pos++]
                when (op) {
                    '*', '×' -> term = term.multiply(readNum(false) ?: return null)
                    '/', '÷' -> {
                        val rhs = readNum(false) ?: return null
                        if (rhs.compareTo(BigDecimal.ZERO) == 0) return null
                        term = term.divide(rhs, 6, RoundingMode.HALF_UP)
                    }
                    '+', '-' -> {
                        sum = if (sumAdd) sum.add(term) else sum.subtract(term)
                        sumAdd = op == '+'
                        term = readNum(false) ?: return null
                    }
                    else -> return null
                }
            }
            val res = if (sumAdd) sum.add(term) else sum.subtract(term)
            if (res < BigDecimal.ZERO) null else Money.ofBigDecimal(res)
        } catch (_: Exception) { null }
    }
}

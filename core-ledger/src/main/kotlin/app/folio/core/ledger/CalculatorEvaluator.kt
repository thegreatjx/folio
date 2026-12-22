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
            if (ch == ' ' || ch == '+' || ch == '-' || ch == '*' || ch == '/' || ch == '×' || ch == '÷') {
                end--
            } else {
                break
            }
        }
        var start = 0
        while (start < end && expression[start] == ' ') start++
        if (start >= end) return null

        val fast = evaluateFast(expression, start, end)
        if (fast != FALLBACK) {
            return if (fast == INVALID || fast < 0L) null else Money(fast)
        }
        return evaluateBigDecimal(expression, start, end)
    }

    private fun evaluateFast(expr: String, start: Int, end: Int): Long {
        var pos = start
        var sum = 0L
        var sumAdd = true
        var term = 0L
        var hasTerm = false
        var expectingNum = true
        var pendingMul = 0 // 0=none, 1=mul, 2=div

        while (pos < end) {
            val ch = expr[pos]
            if (ch == ' ') { pos++; continue }

            if (expectingNum) {
                var neg = false
                if (ch == '-' && !hasTerm && pendingMul == 0 && sumAdd && sum == 0L) {
                    neg = true
                    pos++
                    while (pos < end && expr[pos] == ' ') pos++
                    if (pos >= end) return INVALID
                }
                var intPart = 0L
                var fracPart = 0L
                var fracDigits = 0
                var sawDot = false
                var sawDigit = false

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
                            fracPart = fracPart * 10L + d
                            fracDigits++
                        }
                        pos++
                    } else if (c == '.') {
                        if (sawDot) return INVALID
                        sawDot = true
                        pos++
                    } else if (c == ' ') {
                        pos++
                    } else {
                        break
                    }
                }
                if (!sawDigit) return INVALID

                var v = intPart * FP_SCALE + fracPart * POW10[6 - fracDigits]
                if (neg) v = -v

                when (pendingMul) {
                    0 -> { term = v; hasTerm = true }
                    1 -> {
                        val absT = if (term < 0L) -term else term
                        val absV = if (v < 0L) -v else v
                        if (absT > SAFE_MUL_LIMIT || absV > SAFE_MUL_LIMIT) return FALLBACK
                        term = divHalfUp(term * v, FP_SCALE)
                    }
                    else -> {
                        if (v == 0L) return INVALID
                        val absT = if (term < 0L) -term else term
                        if (absT > Long.MAX_VALUE / FP_SCALE) return FALLBACK
                        term = divHalfUp(term * FP_SCALE, v)
                    }
                }
                pendingMul = 0
                expectingNum = false
            } else {
                when (ch) {
                    '*', '×' -> pendingMul = 1
                    '/', '÷' -> pendingMul = 2
                    '+' -> {
                        sum = if (sumAdd) sum + term else sum - term
                        sumAdd = true
                        hasTerm = false
                    }
                    '-' -> {
                        sum = if (sumAdd) sum + term else sum - term
                        sumAdd = false
                        hasTerm = false
                    }
                    else -> return INVALID
                }
                pos++
                expectingNum = true
            }
        }

        if (expectingNum) return INVALID
        val total = if (sumAdd) sum + term else sum - term
        if (total < 0L) return INVALID
        return (total + 50L) / 100L
    }

    private fun divHalfUp(num: Long, den: Long): Long {
        val q = num / den
        val r = num - q * den
        val absR = if (r < 0L) -r else r
        val absD = if (den < 0L) -den else den
        return if (absR shl 1 >= absD) {
            if ((num xor den) >= 0L) q + 1L else q - 1L
        } else {
            q
        }
    }

    private fun evaluateBigDecimal(expression: String, start: Int, end: Int): Money? {
        val normalized = buildString(end - start) {
            for (i in start until end) {
                when (val c = expression[i]) {
                    ' ' -> Unit
                    '×' -> append('*')
                    '÷' -> append('/')
                    else -> append(c)
                }
            }
        }
        return try {
            val tokens = tokenize(normalized) ?: return null
            val result = compute(tokens) ?: return null
            if (result < BigDecimal.ZERO) return null
            Money.ofBigDecimal(result)
        } catch (_: ArithmeticException) {
            null
        } catch (_: NumberFormatException) {
            null
        }
    }

    private fun tokenize(expr: String): List<String>? {
        val out = mutableListOf<String>()
        val num = StringBuilder()
        for (i in expr.indices) {
            val ch = expr[i]
            when {
                ch.isDigit() || ch == '.' -> num.append(ch)
                ch == '+' || ch == '-' || ch == '*' || ch == '/' -> {
                    if (num.isEmpty()) {
                        if (ch == '-' && out.isEmpty()) {
                            num.append(ch)
                            continue
                        }
                        return null
                    }
                    out.add(num.toString())
                    num.clear()
                    out.add(ch.toString())
                }
                else -> return null
            }
        }
        if (num.isNotEmpty()) out.add(num.toString())
        return if (out.isEmpty()) null else out
    }

    private fun compute(tokens: List<String>): BigDecimal? {
        val values = mutableListOf<BigDecimal>()
        val ops = mutableListOf<String>()
        var i = 0
        while (i < tokens.size) {
            val token = tokens[i]
            if (token == "*" || token == "/") {
                val left = values.removeAt(values.lastIndex)
                val right = BigDecimal(tokens.getOrNull(i + 1) ?: return null)
                if (token == "/") {
                    if (right.compareTo(BigDecimal.ZERO) == 0) return null
                    values.add(left.divide(right, 6, RoundingMode.HALF_UP))
                } else {
                    values.add(left.multiply(right))
                }
                i += 2
            } else if (token == "+" || token == "-") {
                ops.add(token)
                i += 1
            } else {
                values.add(BigDecimal(token))
                i += 1
            }
        }
        if (values.isEmpty()) return null
        var acc = values[0]
        for (idx in ops.indices) {
            val rhs = values.getOrNull(idx + 1) ?: return null
            acc = if (ops[idx] == "+") acc.add(rhs) else acc.subtract(rhs)
        }
        return acc
    }
}

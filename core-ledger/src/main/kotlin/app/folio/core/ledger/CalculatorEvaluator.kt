package app.folio.core.ledger

import java.math.BigDecimal
import java.math.RoundingMode

object CalculatorEvaluator {

    fun evaluate(expression: String): Money? {
        val normalized = expression
            .replace("×", "*")
            .replace("÷", "/")
            .replace(" ", "")
            .trimEnd('+', '-', '*', '/')
        if (normalized.isEmpty()) return null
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
                ch in charArrayOf('+', '-', '*', '/') -> {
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

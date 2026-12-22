package app.folio.core.ledger

import java.math.BigDecimal
import java.math.RoundingMode

@JvmInline
value class Money(val minor: Long) : Comparable<Money> {

    val isZero: Boolean get() = minor == 0L
    val isPositive: Boolean get() = minor > 0L
    val isNegative: Boolean get() = minor < 0L
    val absolute: Money get() = Money(if (minor < 0L) Math.negateExact(minor) else minor)

    operator fun plus(other: Money): Money = Money(Math.addExact(minor, other.minor))
    operator fun minus(other: Money): Money = Money(Math.subtractExact(minor, other.minor))
    operator fun unaryMinus(): Money = Money(Math.negateExact(minor))
    override fun compareTo(other: Money): Int = minor.compareTo(other.minor)

    fun toYuanBigDecimal(): BigDecimal =
        BigDecimal.valueOf(minor).divide(SCALE_BD, 4, RoundingMode.HALF_UP)

    fun format(
        showSign: Boolean = false,
        symbol: String = "¥",
        withGrouping: Boolean = true,
    ): String {
        if (minor == Long.MIN_VALUE) {
            return if (withGrouping) "-${symbol}922,337,203,685,477.58" else "-${symbol}922337203685477.58"
        }
        val neg = minor < 0L
        val mag = if (neg) -minor else minor
        val cents = (mag + 50L) / 100L
        var yuan = cents / 100L
        val frac = (cents - yuan * 100L).toInt()

        val symLen = symbol.length
        val buf = CharArray(28 + symLen)
        var pos = buf.size
        buf[--pos] = DIGIT_ONES[frac]
        buf[--pos] = DIGIT_TENS[frac]
        buf[--pos] = '.'

        if (withGrouping) {
            while (yuan >= 1000L) {
                val q = yuan / 1000L
                val r = (yuan - q * 1000L).toInt()
                val r2 = r % 100
                buf[--pos] = DIGIT_ONES[r2]
                buf[--pos] = DIGIT_TENS[r2]
                buf[--pos] = ('0'.code + (r / 100)).toChar()
                buf[--pos] = ','
                yuan = q
            }
        }
        while (yuan >= 100L) {
            val q = yuan / 100L
            val r = (yuan - q * 100L).toInt()
            buf[--pos] = DIGIT_ONES[r]
            buf[--pos] = DIGIT_TENS[r]
            yuan = q
        }
        val rem = yuan.toInt()
        if (rem >= 10) {
            buf[--pos] = DIGIT_ONES[rem]
            buf[--pos] = DIGIT_TENS[rem]
        } else {
            buf[--pos] = ('0'.code + rem).toChar()
        }

        if (symLen == 1) {
            buf[--pos] = symbol[0]
        } else if (symLen > 1) {
            for (i in symLen - 1 downTo 0) buf[--pos] = symbol[i]
        }
        if (neg) {
            buf[--pos] = '-'
        } else if (showSign && minor > 0L) {
            buf[--pos] = '+'
        }
        return String(buf, pos, buf.size - pos)
    }

    fun formatPlainInput(): String {
        if (minor == Long.MIN_VALUE) return "-922337203685477.5808"
        val neg = minor < 0L
        val mag = if (neg) -minor else minor
        var yuan = mag / 10_000L
        var frac = (mag - yuan * 10_000L).toInt()

        val buf = CharArray(26)
        var pos = buf.size
        if (frac != 0) {
            var digits = 4
            while (frac % 10 == 0) {
                frac /= 10
                digits--
            }
            var f = frac
            repeat(digits) {
                buf[--pos] = ('0'.code + (f % 10)).toChar()
                f /= 10
            }
            buf[--pos] = '.'
        }
        do {
            buf[--pos] = ('0'.code + (yuan % 10L).toInt()).toChar()
            yuan /= 10L
        } while (yuan != 0L)
        if (neg) buf[--pos] = '-'
        return String(buf, pos, buf.size - pos)
    }

    companion object {
        const val SCALE: Long = 10_000L
        private val SCALE_BD = BigDecimal.valueOf(SCALE)
        private val DIGIT_TENS = CharArray(100) { ('0'.code + it / 10).toChar() }
        private val DIGIT_ONES = CharArray(100) { ('0'.code + it % 10).toChar() }
        private val POW10 = longArrayOf(1L, 10L, 100L, 1_000L, 10_000L)
        val ZERO = Money(0L)

        fun ofCents(cents: Long): Money = Money(Math.multiplyExact(cents, 100L))

        fun ofYuan(yuan: Long): Money = Money(Math.multiplyExact(yuan, SCALE))

        fun ofBigDecimal(value: BigDecimal): Money =
            Money(value.multiply(SCALE_BD).setScale(0, RoundingMode.HALF_UP).longValueExact())

        fun parse(raw: String): Money? {
            val len = raw.length
            var i = 0
            while (i < len && raw[i] <= ' ') i++
            var end = len
            while (end > i && raw[end - 1] <= ' ') end--
            if (i >= end) return null

            var neg = false
            var sawSign = false
            var intPart = 0L
            var fracPart = 0L
            var fracDigits = 0
            var roundUp = false
            var sawDot = false
            var sawDigit = false
            var fallback = false

            var idx = i
            while (idx < end) {
                val c = raw[idx++]
                when {
                    c == ',' || c == '¥' || c == '￥' -> continue
                    c == '-' || c == '+' -> {
                        if (sawSign || sawDigit || sawDot) { fallback = true; break }
                        sawSign = true
                        neg = c == '-'
                    }
                    c == '.' -> {
                        if (sawDot) return null
                        sawDot = true
                    }
                    c in '0'..'9' -> {
                        sawDigit = true
                        val d = (c - '0').toLong()
                        if (!sawDot) {
                            if (intPart > 92_233_720_368_547L) { fallback = true; break }
                            intPart = intPart * 10L + d
                        } else if (fracDigits < 4) {
                            fracPart = fracPart * 10L + d
                            fracDigits++
                        } else if (fracDigits == 4) {
                            if (d >= 5L) roundUp = true
                            fracDigits++
                        }
                    }
                    else -> { fallback = true; break }
                }
            }
            if (!fallback) {
                if (!sawDigit) return null
                val mag = intPart * SCALE + fracPart * POW10[4 - fracDigits] + if (roundUp) 1L else 0L
                return Money(if (neg) -mag else mag)
            }

            val cleaned = raw.trim().replace(",", "").replace("¥", "").replace("￥", "")
            if (cleaned.isEmpty()) return null
            return try {
                ofBigDecimal(BigDecimal(cleaned))
            } catch (_: NumberFormatException) {
                null
            } catch (_: ArithmeticException) {
                null
            }
        }
    }
}

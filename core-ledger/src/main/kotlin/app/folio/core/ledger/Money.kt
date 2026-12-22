package app.folio.core.ledger

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import kotlin.math.abs

@JvmInline
value class Money(val minor: Long) : Comparable<Money> {

    val isZero: Boolean get() = minor == 0L
    val isPositive: Boolean get() = minor > 0L
    val isNegative: Boolean get() = minor < 0L
    val absolute: Money get() = Money(abs(minor))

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
        val bd = BigDecimal.valueOf(abs(minor))
            .divide(SCALE_BD, 2, RoundingMode.HALF_UP)
        val pattern = if (withGrouping) "#,##0.00" else "0.00"
        val formatted = DecimalFormat(pattern).format(bd)
        val sign = when {
            minor < 0L -> "-"
            showSign && minor > 0L -> "+"
            else -> ""
        }
        return "$sign$symbol$formatted"
    }

    fun formatPlainInput(): String {
        val bd = BigDecimal.valueOf(minor)
            .divide(SCALE_BD, 4, RoundingMode.HALF_UP)
            .stripTrailingZeros()
        return if (bd.scale() < 0) bd.setScale(0).toPlainString() else bd.toPlainString()
    }

    companion object {
        const val SCALE: Long = 10_000L
        private val SCALE_BD = BigDecimal.valueOf(SCALE)
        val ZERO = Money(0L)

        fun ofCents(cents: Long): Money = Money(Math.multiplyExact(cents, 100L))

        fun ofYuan(yuan: Long): Money = Money(Math.multiplyExact(yuan, SCALE))

        fun ofBigDecimal(value: BigDecimal): Money =
            Money(value.multiply(SCALE_BD).setScale(0, RoundingMode.HALF_UP).longValueExact())

        fun parse(raw: String): Money? {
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

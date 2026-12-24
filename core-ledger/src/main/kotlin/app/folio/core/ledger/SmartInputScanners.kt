package app.folio.core.ledger

import java.time.LocalDate

internal object SmartInputScanners {

    private val POW10 = longArrayOf(1L, 10L, 100L, 1_000L, 10_000L)

    private val tlMinor = ThreadLocal.withInitial { LongArray(1) }
    var lastScannedMinor: Long
        get() = tlMinor.get()[0]
        set(v) { tlMinor.get()[0] = v }

    fun extractDateRange(text: String, today: LocalDate): DateHit? =
        SmartInputDateScanner.extractDateRange(text, today)

    fun scanProtectedDateEnd(s: String, start: Int): Int =
        SmartInputDateScanner.scanProtectedDateEnd(s, start)

    fun scanNumericEnd(s: String, startPos: Int): Int {
        val len = s.length
        var i = startPos
        if (i > 0 && (s[i - 1] in '0'..'9' || s[i - 1] == '.')) return -1
        var hasCurrencyPrefix = false
        if (s[i] == '+') {
            hasCurrencyPrefix = true
            i++
            while (i < len && s[i] <= ' ') i++
            if (i >= len) return -1
        }
        if (s[i] == '¥' || s[i] == '￥') {
            hasCurrencyPrefix = true
            i++
            while (i < len && s[i] <= ' ') i++
            if (i >= len || s[i] !in '0'..'9') return -1
        }
        var intPart = 0L
        var intDigits = 0
        while (i < len && s[i] in '0'..'9') {
            intPart = intPart * 10L + (s[i] - '0')
            if (++intDigits > 8) return -1
            i++
        }
        if (intDigits == 0) return -1
        var fracPart = 0L
        var fracDigits = 0
        var sawDot = false
        if (i < len && s[i] == '.') {
            if (i + 1 < len && s[i + 1] in '0'..'9') {
                sawDot = true
                i++
                while (i < len && s[i] in '0'..'9') {
                    if (++fracDigits > 4) return -1
                    fracPart = fracPart * 10L + (s[i] - '0')
                    i++
                }
            } else return -1
        }
        if (i < len && (s[i] in '0'..'9' || s[i] == '.')) return -1

        var end = i
        var j = i
        while (j < len && s[j] <= ' ') j++
        var mult = 1L
        var div = 1L
        var hasCurrencyUnit = false
        if (j < len) when (s[j]) {
            '万' -> { mult = 10_000L; j++; end = j; hasCurrencyUnit = true }
            '千' -> { mult = 1_000L; j++; end = j; hasCurrencyUnit = true }
            'w', 'W' -> if (j + 1 >= len || !isAsciiLetter(s[j + 1])) { mult = 10_000L; j++; end = j; hasCurrencyUnit = true }
            'k', 'K' -> if (j + 1 >= len || !isAsciiLetter(s[j + 1])) { mult = 1_000L; j++; end = j; hasCurrencyUnit = true }
        }
        var k = j
        while (k < len && s[k] <= ' ') k++
        var subMinor = 0L
        if (k < len) {
            val u2 = s[k]
            if (u2 == '元' || u2 == '块') {
                hasCurrencyUnit = true
                end = k + 1
                var mPos = k + 1
                while (mPos < len && s[mPos] <= ' ') mPos++
                if (mPos < len && s[mPos] in '0'..'9') {
                    val mStart = mPos
                    var mVal = 0L
                    var mDigits = 0
                    while (mPos < len && s[mPos] in '0'..'9' && mDigits < 2) {
                        mVal = mVal * 10L + (s[mPos] - '0')
                        mDigits++
                        mPos++
                    }
                    if (mPos >= len || (s[mPos] !in '0'..'9' && s[mPos] != '.')) {
                        var mEnd = mPos
                        while (mEnd < len && s[mEnd] <= ' ') mEnd++
                        val hasJiaoUnit = mEnd < len && (s[mEnd] == '毛' || s[mEnd] == '角')
                        if (u2 == '块' || hasJiaoUnit) {
                            if (!sawDot && mult == 1L) subMinor = if (mDigits == 1) mVal * 1_000L else mVal * 100L
                            end = if (hasJiaoUnit) mEnd + 1 else mPos
                        }
                    } else if (u2 == '块') {
                        end = mStart
                    }
                }
            } else if (mult == 1L && isJiaoUnitAt(s, k)) {
                hasCurrencyUnit = true
                div = 10L
                end = k + 1
                if (!sawDot && end + 1 < len && s[end] in '0'..'9' && s[end + 1] == '分') {
                    subMinor = (s[end] - '0').toLong() * 100L
                    end += 2
                }
                if (end < len && s[end] == '钱') end++
            } else if (mult == 1L && isFenUnitAt(s, k)) {
                hasCurrencyUnit = true
                div = 100L
                end = k + 1
                if (end < len && s[end] == '钱') end++
            } else if ((u2 == 'r' || u2 == 'R') && k + 2 < len &&
                (s[k + 1] == 'm' || s[k + 1] == 'M') && (s[k + 2] == 'b' || s[k + 2] == 'B')
            ) {
                hasCurrencyUnit = true
                end = k + 3
            }
        }
        if (end < len && (s[end] in '0'..'9' || s[end] == '.')) return -1
        if (!hasCurrencyPrefix && !hasCurrencyUnit && isNonAmountUnitAt(s, end)) return -1

        var minor = intPart * Money.SCALE + fracPart * POW10[4 - fracDigits]
        if (mult != 1L) {
            if (minor > Long.MAX_VALUE / mult) { lastScannedMinor = 0L; return end }
            minor *= mult
        } else if (div != 1L) {
            minor /= div
        }
        lastScannedMinor = minor + subMinor
        return end
    }

    fun scanChineseEnd(s: String, startPos: Int): Int {
        val len = s.length
        var i = startPos
        while (i < len && isChineseNumChar(s[i])) i++
        val numEnd = i
        if (numEnd == startPos) return -1
        while (i < len && s[i] <= ' ') i++
        if (i >= len) return -1
        val unit = s[i]
        val div: Long
        var end: Int
        when {
            unit == '块' || unit == '元' -> { div = 1L; end = i + 1 }
            isJiaoUnitAt(s, i) -> {
                div = 10L
                end = i + 1
                if (end < len && s[end] == '钱') end++
            }
            unit == '分' && i + 1 < len && s[i + 1] == '钱' -> {
                div = 100L
                end = i + 2
            }
            else -> return -1
        }
        val minor = parseChineseNumber(s, startPos, numEnd) ?: return -1
        val scaled = minor / div
        if (scaled <= 0L) return -1
        lastScannedMinor = scaled
        return end
    }

    fun isChineseNumChar(ch: Char): Boolean = ch == '零' || ch == '一' || ch == '二' || ch == '两' || ch == '三' ||
        ch == '四' || ch == '五' || ch == '六' || ch == '七' || ch == '八' || ch == '九' || ch == '十' ||
        ch == '百' || ch == '千' || ch == '万' || ch == '点'

    fun isNonAmountUnitAt(s: String, pos: Int): Boolean {
        if (pos < 0 || pos >= s.length) return false
        return when (s[pos]) {
            '杯', '份', '个', '瓶', '张', '件', '盒', '袋', '次', '天', '人', '斤', '支',
            '年', '月', '日', '号', -> true
            '分' -> pos + 1 < s.length && (s[pos + 1] == '钟' || s[pos + 1] == '期')
            '小' -> pos + 1 < s.length && s[pos + 1] == '时'
            '公' -> pos + 1 < s.length && (s[pos + 1] == '里' || s[pos + 1] == '斤')
            else -> false
        }
    }

    private fun isJiaoUnitAt(s: String, pos: Int): Boolean {
        val c = s[pos]
        if (c == '毛') return true
        return c == '角' && (pos + 1 >= s.length || (s[pos + 1] != '形' && s[pos + 1] != '度'))
    }

    private fun isFenUnitAt(s: String, pos: Int): Boolean {
        if (s[pos] != '分') return false
        if (pos + 1 >= s.length) return true
        val next = s[pos + 1]
        return next != '钟' && next != '期' && next != '类' && next != '享'
    }

    private fun isAsciiLetter(c: Char): Boolean = (c in 'a'..'z') || (c in 'A'..'Z')

    private fun parseChineseNumber(raw: String, start: Int, end: Int): Long? {
        var dotIdx = -1
        for (i in start until end) if (raw[i] == '点') { dotIdx = i; break }
        val intEnd = if (dotIdx >= 0) dotIdx else end
        val fracStart = if (dotIdx >= 0) dotIdx + 1 else end
        if (intEnd == start && fracStart == end) return null
        var total = 0L
        var cur = 0L
        var lastU = 1L
        var sawU = false
        var sawZ = false
        for (i in start until intEnd) {
            val ch = raw[i]
            val d = when (ch) {
                '零' -> 0; '一' -> 1; '二', '两' -> 2; '三' -> 3; '四' -> 4
                '五' -> 5; '六' -> 6; '七' -> 7; '八' -> 8; '九' -> 9; else -> -1
            }
            if (d >= 0) { if (d == 0) { sawZ = true; cur = 0L } else cur = d.toLong(); continue }
            val u = when (ch) { '十' -> 10L; '百' -> 100L; '千' -> 1_000L; '万' -> 10_000L; else -> 0L }
            if (u == 0L) return null
            sawU = true; sawZ = false
            if (cur == 0L && u == 10L) cur = 1L
            total = try {
                if (u == 10_000L) Math.multiplyExact(Math.addExact(total, cur), 10_000L)
                else Math.addExact(total, Math.multiplyExact(cur, u))
            } catch (_: ArithmeticException) { return null }
            lastU = u; cur = 0L
        }
        if (cur > 0L) {
            total = try {
                Math.addExact(total, if (sawU && !sawZ && lastU >= 100L) cur * (lastU / 10L) else cur)
            } catch (_: ArithmeticException) { return null }
        }
        var fracMinor = 0L
        var place = 1_000L
        for (i in fracStart until end) {
            val d = when (raw[i]) {
                '零' -> 0; '一' -> 1; '二', '两' -> 2; '三' -> 3; '四' -> 4
                '五' -> 5; '六' -> 6; '七' -> 7; '八' -> 8; '九' -> 9; else -> -1
            }
            if (d < 0) return null
            if (place > 0L) { fracMinor += d * place; place /= 10L }
        }
        val minor = try { Math.addExact(Math.multiplyExact(total, Money.SCALE), fracMinor) } catch (_: ArithmeticException) { return null }
        return if (minor > 0L) minor else null
    }
}

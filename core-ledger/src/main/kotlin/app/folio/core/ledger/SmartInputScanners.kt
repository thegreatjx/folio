package app.folio.core.ledger

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

internal class DateHit(val date: LocalDate, val start: Int, val end: Int)

internal object SmartInputScanners {

    private val relativeDateOffsets = longArrayOf(-3L, -2L, -1L, -1L, -1L, 0L, 0L, 0L, 0L, 0L)
    private val relativeDateTable = FastKeywordTable(
        listOf("大前天", "前天", "昨晚", "昨天", "昨日", "今天", "今日", "今晚", "早上", "刚才").mapIndexed { i, w -> w to i }
    )
    private val POW10 = longArrayOf(1L, 10L, 100L, 1_000L, 10_000L)

    private val tlMinor = ThreadLocal.withInitial { LongArray(1) }
    var lastScannedMinor: Long
        get() = tlMinor.get()[0]
        set(v) { tlMinor.get()[0] = v }

    fun scanNumericEnd(s: String, startPos: Int): Int {
        val len = s.length
        var i = startPos
        if (i > 0 && (s[i - 1] in '0'..'9' || s[i - 1] == '.')) return -1
        if (s[i] == '+') {
            i++
            while (i < len && s[i] <= ' ') i++
            if (i >= len) return -1
        }
        if (s[i] == '¥' || s[i] == '￥') {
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
                    if (++fracDigits > 2) return -1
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
        if (j < len) when (s[j]) {
            '万', 'w', 'W' -> { mult = 10_000L; j++; end = j }
            '千', 'k', 'K' -> { mult = 1_000L; j++; end = j }
        }
        var k = j
        while (k < len && s[k] <= ' ') k++
        var maoMinor = 0L
        if (k < len) {
            val u2 = s[k]
            if (u2 == '元') {
                end = k + 1
            } else if (u2 == '块') {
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
                        if (!sawDot && mult == 1L) maoMinor = if (mDigits == 1) mVal * 1_000L else mVal * 100L
                        var mEnd = mPos
                        while (mEnd < len && s[mEnd] <= ' ') mEnd++
                        end = if (mEnd < len && s[mEnd] == '毛') mEnd + 1 else mPos
                    } else end = mStart
                }
            } else if ((u2 == 'r' || u2 == 'R') && k + 2 < len && (s[k + 1] == 'm' || s[k + 1] == 'M') && (s[k + 2] == 'b' || s[k + 2] == 'B')) {
                end = k + 3
            }
        }
        if (end < len && (s[end] in '0'..'9' || s[end] == '.')) return -1
        var minor = intPart * Money.SCALE + fracPart * POW10[4 - fracDigits]
        if (mult != 1L) {
            if (minor > Long.MAX_VALUE / mult) { lastScannedMinor = 0L; return end }
            minor *= mult
        }
        lastScannedMinor = minor + maoMinor
        return end
    }

    fun scanChineseEnd(s: String, startPos: Int): Int {
        val len = s.length
        var i = startPos
        while (i < len && isChineseNumChar(s[i])) i++
        val numEnd = i
        if (numEnd == startPos) return -1
        while (i < len && s[i] <= ' ') i++
        if (i >= len || (s[i] != '块' && s[i] != '元')) return -1
        val minor = parseChineseNumber(s, startPos, numEnd) ?: return -1
        lastScannedMinor = minor
        return i + 1
    }

    fun isChineseNumChar(ch: Char): Boolean = ch == '零' || ch == '一' || ch == '二' || ch == '两' || ch == '三' ||
        ch == '四' || ch == '五' || ch == '六' || ch == '七' || ch == '八' || ch == '九' || ch == '十' ||
        ch == '百' || ch == '千' || ch == '万' || ch == '点'

    fun extractDateRange(text: String, today: LocalDate): DateHit? {
        val len = text.length
        var mIdx = -1
        var hIdx = -1
        var hasRel = false
        var hasWk = false
        for (i in 0 until len) {
            when (text[i]) {
                '月' -> if (mIdx < 0) mIdx = i
                '号' -> if (hIdx < 0) hIdx = i
                '周', '星' -> hasWk = true
                '大', '前', '昨', '今', '早', '刚' -> hasRel = true
            }
        }
        if (mIdx > 0 && text[mIdx - 1] in '0'..'9') {
            var mStart = mIdx - 1
            if (mStart > 0 && text[mStart - 1] in '0'..'9') mStart--
            var dEnd = mIdx + 1
            if (dEnd < len && text[dEnd] in '0'..'9') {
                dEnd++
                if (dEnd < len && text[dEnd] in '0'..'9') dEnd++
                val month = parseSmallInt(text, mStart, mIdx).coerceIn(1, 12)
                val day = parseSmallInt(text, mIdx + 1, dEnd).coerceIn(1, LocalDate.of(today.year, month, 1).lengthOfMonth())
                val fullEnd = if (dEnd < len && (text[dEnd] == '日' || text[dEnd] == '号')) dEnd + 1 else dEnd
                return DateHit(LocalDate.of(today.year, month, day), mStart, fullEnd)
            }
        }
        if (hasRel) {
            val packed = relativeDateTable.matchPosAndEntry(text)
            if (packed >= 0) {
                val idx = packed ushr 16
                val entry = packed and 0xFFFF
                val w = relativeDateTable.keywordAt(entry)
                return DateHit(today.plusDays(relativeDateOffsets[relativeDateTable.valueAt(entry)]), idx, idx + w.length)
            }
        }
        if (hasWk) {
            for (i in 0 until len - 1) {
                val dp = when {
                    text[i] == '周' -> i + 1
                    text[i] == '星' && i + 2 < len && text[i + 1] == '期' -> i + 2
                    else -> -1
                }
                if (dp in 1 until len) {
                    val dow = when (text[dp]) {
                        '一' -> DayOfWeek.MONDAY; '二' -> DayOfWeek.TUESDAY; '三' -> DayOfWeek.WEDNESDAY
                        '四' -> DayOfWeek.THURSDAY; '五' -> DayOfWeek.FRIDAY; '六' -> DayOfWeek.SATURDAY
                        '日', '天' -> DayOfWeek.SUNDAY; else -> null
                    }
                    if (dow != null) {
                        val isLast = i > 0 && text[i - 1] == '上'
                        var target = today.with(TemporalAdjusters.previousOrSame(dow))
                        if (isLast) target = target.minusWeeks(1)
                        return DateHit(target, if (isLast) i - 1 else i, dp + 1)
                    }
                }
            }
        }
        if (hIdx > 0 && text[hIdx - 1] in '0'..'9') {
            var dStart = hIdx - 1
            if (dStart > 0 && text[dStart - 1] in '0'..'9') dStart--
            if (dStart == 0 || text[dStart - 1] !in '0'..'9') {
                return DateHit(today.withDayOfMonth(parseSmallInt(text, dStart, hIdx).coerceIn(1, today.lengthOfMonth())), dStart, hIdx + 1)
            }
        }
        return null
    }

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

    private fun parseSmallInt(s: String, start: Int, end: Int): Int {
        var v = 0
        for (i in start until end) v = v * 10 + (s[i] - '0')
        return v
    }
}

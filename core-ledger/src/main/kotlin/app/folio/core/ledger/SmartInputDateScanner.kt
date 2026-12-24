package app.folio.core.ledger

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

internal class DateHit(val date: LocalDate, val start: Int, val end: Int)

internal object SmartInputDateScanner {

    private val relativeDateOffsets = longArrayOf(-3L, -2L, -1L, -1L, -1L, 0L, 0L, 0L, 0L, 0L)
    private val relativeDateTable = FastKeywordTable(
        listOf("大前天", "前天", "昨晚", "昨天", "昨日", "今天", "今日", "今晚", "早上", "刚才").mapIndexed { i, w -> w to i }
    )

    fun scanProtectedDateEnd(s: String, start: Int): Int {
        val fullEnd = scanFullNumericDateEnd(s, start)
        if (fullEnd > start) return fullEnd
        val shortEnd = scanShortNumericDateEnd(s, start, requireStrictCalendar = false)
        if (shortEnd > start) return shortEnd
        return -1
    }

    fun extractDateRange(text: String, today: LocalDate): DateHit? {
        extractFullNumericDate(text)?.let { return it }
        extractChineseMonthDay(text, today)?.let { return it }
        extractShortNumericDate(text, today)?.let { return it }
        extractRelativeDate(text, today)?.let { return it }
        extractWeekdayDate(text, today)?.let { return it }
        extractStandaloneDayOfMonth(text, today)?.let { return it }
        return null
    }

    private fun extractFullNumericDate(text: String): DateHit? {
        val len = text.length
        var i = 0
        while (i < len) {
            if (text[i] in '0'..'9') {
                val hit = parseFullNumericDateAt(text, i)
                if (hit != null) return hit
                while (i < len && text[i] in '0'..'9') i++
                continue
            }
            i++
        }
        return null
    }

    private fun parseFullNumericDateAt(s: String, start: Int): DateHit? {
        if (start > 0 && (s[start - 1] in '0'..'9' || s[start - 1] == '.' || isDateBlockingPrefix(s[start - 1]))) return null
        val len = s.length
        if (start + 8 > len) return null
        var i = start
        var year = 0
        repeat(4) {
            if (s[i] !in '0'..'9') return null
            year = year * 10 + (s[i] - '0')
            i++
        }
        if (year !in 1900..2100 || i >= len || (s[i] != '-' && s[i] != '/')) return null
        val sep = s[i++]
        val mStart = i
        var month = 0
        while (i < len && s[i] in '0'..'9' && i - mStart < 2) {
            month = month * 10 + (s[i] - '0')
            i++
        }
        if (i == mStart || i >= len || s[i] != sep || month !in 1..12) return null
        i++
        val dStart = i
        var day = 0
        while (i < len && s[i] in '0'..'9' && i - dStart < 2) {
            day = day * 10 + (s[i] - '0')
            i++
        }
        if (i == dStart) return null
        if (i < len && (s[i] in '0'..'9' || s[i] == '.' || s[i] == '-' || s[i] == '/')) return null
        val maxDay = YearMonth.of(year, month).lengthOfMonth()
        if (day !in 1..maxDay) return null
        val end = scanOptionalTimeEnd(s, i)
        return DateHit(LocalDate.of(year, month, day), start, end)
    }

    private fun scanFullNumericDateEnd(s: String, start: Int): Int {
        if (start > 0 && (s[start - 1] in '0'..'9' || s[start - 1] == '.')) return -1
        val len = s.length
        if (start + 4 > len) return -1
        var i = start
        repeat(4) {
            if (s[i] !in '0'..'9') return -1
            i++
        }
        if (i >= len || (s[i] != '-' && s[i] != '/')) return -1
        val sep = s[i++]
        val mStart = i
        var month = 0
        while (i < len && s[i] in '0'..'9' && i - mStart < 2) {
            month = month * 10 + (s[i] - '0')
            i++
        }
        if (i == mStart || (i < len && s[i] in '0'..'9') || month !in 1..12) return -1
        if (i < len && s[i] == sep) {
            i++
            val dStart = i
            var day = 0
            while (i < len && s[i] in '0'..'9' && i - dStart < 2) {
                day = day * 10 + (s[i] - '0')
                i++
            }
            if (i == dStart || (i < len && s[i] in '0'..'9') || day !in 1..31) return -1
            return scanOptionalTimeEnd(s, i)
        }
        return i
    }

    private fun extractShortNumericDate(text: String, today: LocalDate): DateHit? {
        val len = text.length
        var i = 0
        while (i < len) {
            if (text[i] in '0'..'9') {
                val end = scanShortNumericDateEnd(text, i, requireStrictCalendar = true, today = today)
                if (end > i) {
                    val sepIdx = if (i + 1 < end && (text[i + 1] == '-' || text[i + 1] == '/')) i + 1 else i + 2
                    val month = parseSmallInt(text, i, sepIdx)
                    val day = parseSmallInt(text, sepIdx + 1, end)
                    val resolved = resolveMonthDay(month, day, today)
                    if (resolved != null) return DateHit(resolved, i, end)
                }
                while (i < len && text[i] in '0'..'9') i++
                continue
            }
            i++
        }
        return null
    }

    private fun scanShortNumericDateEnd(
        s: String,
        start: Int,
        requireStrictCalendar: Boolean,
        today: LocalDate? = null,
    ): Int {
        if (start > 0 && (s[start - 1] in '0'..'9' || s[start - 1] == '.' || isDateBlockingPrefix(s[start - 1]))) return -1
        val len = s.length
        var i = start
        val mStart = i
        var month = 0
        while (i < len && s[i] in '0'..'9' && i - mStart < 2) {
            month = month * 10 + (s[i] - '0')
            i++
        }
        val mDigits = i - mStart
        if (mDigits == 0 || month !in 1..12 || i >= len) return -1
        val sep = s[i]
        if (sep != '-' && sep != '/') return -1
        i++
        val dStart = i
        var day = 0
        while (i < len && s[i] in '0'..'9' && i - dStart < 2) {
            day = day * 10 + (s[i] - '0')
            i++
        }
        val dDigits = i - dStart
        if (dDigits == 0 || day !in 1..31) return -1
        if (i < len) {
            val next = s[i]
            if (next in '0'..'9' || next == '.' || isArithmeticOp(next)) return -1
        }
        val hasLeadingZero = (mDigits == 2 && s[mStart] == '0') || (dDigits == 2 && s[dStart] == '0')
        val isUnambiguousDate = hasLeadingZero || (sep == '-' && month < day)
        if (!isUnambiguousDate && !hasOtherAmountOutside(s, start, i)) return -1
        if (requireStrictCalendar && today != null && resolveMonthDay(month, day, today) == null) return -1
        return i
    }

    private fun extractChineseMonthDay(text: String, today: LocalDate): DateHit? {
        val len = text.length
        for (mIdx in 1 until len) {
            if (text[mIdx] != '月' || text[mIdx - 1] !in '0'..'9') continue
            var mStart = mIdx - 1
            if (mStart > 0 && text[mStart - 1] in '0'..'9') mStart--
            if (mStart > 0 && text[mStart - 1] in '0'..'9') continue

            var dEnd = mIdx + 1
            if (dEnd >= len || text[dEnd] !in '0'..'9') continue
            dEnd++
            if (dEnd < len && text[dEnd] in '0'..'9') dEnd++
            if (dEnd < len && text[dEnd] in '0'..'9') continue

            val month = parseSmallInt(text, mStart, mIdx)
            val day = parseSmallInt(text, mIdx + 1, dEnd)
            if (month !in 1..12 || day !in 1..31) continue

            var fullStart = mStart
            var explicitYear: Int? = null
            if (mStart >= 5 && text[mStart - 1] == '年' &&
                text[mStart - 2] in '0'..'9' && text[mStart - 3] in '0'..'9' &&
                text[mStart - 4] in '0'..'9' && text[mStart - 5] in '0'..'9' &&
                (mStart == 5 || text[mStart - 6] !in '0'..'9')
            ) {
                val parsedYear = parseSmallInt(text, mStart - 5, mStart - 1)
                if (parsedYear in 1900..2100) {
                    explicitYear = parsedYear
                    fullStart = mStart - 5
                }
            }

            val date = if (explicitYear != null) {
                if (day > YearMonth.of(explicitYear, month).lengthOfMonth()) continue
                LocalDate.of(explicitYear, month, day)
            } else {
                resolveMonthDay(month, day, today) ?: continue
            }
            val fullEnd = if (dEnd < len && (text[dEnd] == '日' || text[dEnd] == '号')) dEnd + 1 else dEnd
            return DateHit(date, fullStart, fullEnd)
        }
        return null
    }

    private fun extractRelativeDate(text: String, today: LocalDate): DateHit? {
        val packed = relativeDateTable.matchPosAndEntry(text)
        if (packed < 0) return null
        val idx = packed ushr 16
        val entry = packed and 0xFFFF
        val w = relativeDateTable.keywordAt(entry)
        return DateHit(today.plusDays(relativeDateOffsets[relativeDateTable.valueAt(entry)]), idx, idx + w.length)
    }

    private fun extractWeekdayDate(text: String, today: LocalDate): DateHit? {
        val len = text.length
        for (i in 0 until len - 1) {
            val dp = when {
                text[i] == '周' -> i + 1
                text[i] == '星' && i + 2 < len && text[i + 1] == '期' -> i + 2
                else -> -1
            }
            if (dp !in 1 until len) continue
            val dow = when (text[dp]) {
                '一' -> DayOfWeek.MONDAY
                '二' -> DayOfWeek.TUESDAY
                '三' -> DayOfWeek.WEDNESDAY
                '四' -> DayOfWeek.THURSDAY
                '五' -> DayOfWeek.FRIDAY
                '六' -> DayOfWeek.SATURDAY
                '日', '天' -> DayOfWeek.SUNDAY
                else -> null
            } ?: continue
            val prev = if (i > 0) text[i - 1] else '\u0000'
            val target = when (prev) {
                '下' -> {
                    val nextMonday = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
                    nextMonday.plusDays((dow.value - DayOfWeek.MONDAY.value).toLong())
                }
                '上' -> today.with(TemporalAdjusters.previousOrSame(dow)).minusWeeks(1)
                else -> today.with(TemporalAdjusters.previousOrSame(dow))
            }
            val start = if (prev == '上' || prev == '下') i - 1 else i
            return DateHit(target, start, dp + 1)
        }
        return null
    }

    private fun extractStandaloneDayOfMonth(text: String, today: LocalDate): DateHit? {
        val len = text.length
        for (hIdx in 1 until len) {
            if (text[hIdx] != '号' || text[hIdx - 1] !in '0'..'9') continue
            var dStart = hIdx - 1
            if (dStart > 0 && text[dStart - 1] in '0'..'9') dStart--
            if (dStart > 0 && text[dStart - 1] in '0'..'9') continue

            var fullStart = dStart
            val leftOk = when {
                dStart == 0 || isDateSeparator(text[dStart - 1]) -> true
                dStart >= 3 && text.startsWith("这个月", dStart - 3) -> { fullStart = dStart - 3; true }
                dStart >= 2 && (text.startsWith("本月", dStart - 2) || text.startsWith("这月", dStart - 2)) -> {
                    fullStart = dStart - 2
                    true
                }
                else -> false
            }
            val rightOk = hIdx + 1 == len || isDateSeparator(text[hIdx + 1])
            if (!leftOk || !rightOk) continue

            val day = parseSmallInt(text, dStart, hIdx)
            if (day !in 1..today.lengthOfMonth()) continue
            return DateHit(today.withDayOfMonth(day), fullStart, hIdx + 1)
        }
        return null
    }

    private fun resolveMonthDay(month: Int, day: Int, today: LocalDate): LocalDate? {
        if (month !in 1..12 || day !in 1..31) return null
        var year = today.year
        if (day > YearMonth.of(year, month).lengthOfMonth()) return null
        val candidate = LocalDate.of(year, month, day)
        // Bookkeeping cross-year rule: a yearless date >6 months in the future (e.g. "12-28" in Jan) maps to prior year.
        if (candidate.isAfter(today.plusMonths(6))) {
            year -= 1
            if (day > YearMonth.of(year, month).lengthOfMonth()) return null
            return LocalDate.of(year, month, day)
        }
        return candidate
    }

    private fun hasOtherAmountOutside(s: String, excludeStart: Int, excludeEnd: Int): Boolean {
        val len = s.length
        var i = 0
        while (i < len) {
            if (i in excludeStart until excludeEnd) {
                i = excludeEnd
                continue
            }
            val c = s[i]
            if (c in '0'..'9') {
                val fullDateEnd = scanFullNumericDateEnd(s, i)
                if (fullDateEnd > i) { i = fullDateEnd; continue }
                if (hasCardLabelBefore(s, i)) {
                    while (i < len && (s[i] in '0'..'9' || s[i] == '-')) i++
                    continue
                }
                val savedMinor = SmartInputScanners.lastScannedMinor
                val numEnd = SmartInputScanners.scanNumericEnd(s, i)
                val scanned = SmartInputScanners.lastScannedMinor
                SmartInputScanners.lastScannedMinor = savedMinor
                if (numEnd > i && scanned > 0L) {
                    if (isSyntacticShortDate(s, i, numEnd)) {
                        i = numEnd
                        continue
                    }
                    return true
                }
            } else if (c == '+' || c == '¥' || c == '￥') {
                val savedMinor = SmartInputScanners.lastScannedMinor
                val numEnd = SmartInputScanners.scanNumericEnd(s, i)
                val scanned = SmartInputScanners.lastScannedMinor
                SmartInputScanners.lastScannedMinor = savedMinor
                if (numEnd > i && scanned > 0L) return true
            } else if (SmartInputScanners.isChineseNumChar(c)) {
                val savedMinor = SmartInputScanners.lastScannedMinor
                val cnEnd = SmartInputScanners.scanChineseEnd(s, i)
                val scanned = SmartInputScanners.lastScannedMinor
                SmartInputScanners.lastScannedMinor = savedMinor
                if (cnEnd > i && scanned > 0L) return true
            }
            i++
        }
        return false
    }

    private fun isSyntacticShortDate(s: String, start: Int, firstEnd: Int): Boolean {
        if (firstEnd >= s.length || (s[firstEnd] != '-' && s[firstEnd] != '/')) return false
        val mDigits = firstEnd - start
        if (mDigits !in 1..2) return false
        val month = parseSmallInt(s, start, firstEnd)
        if (month !in 1..12) return false
        var j = firstEnd + 1
        val dStart = j
        while (j < s.length && s[j] in '0'..'9' && j - dStart < 2) j++
        if (j == dStart || (j < s.length && (s[j] in '0'..'9' || isArithmeticOp(s[j])))) return false
        val day = parseSmallInt(s, dStart, j)
        return day in 1..31
    }

    private fun scanOptionalTimeEnd(s: String, dateEnd: Int): Int {
        var i = dateEnd
        while (i < s.length && s[i] <= ' ') i++
        val hourStart = i
        while (i < s.length && s[i] in '0'..'9' && i - hourStart < 2) i++
        val hourDigits = i - hourStart
        if (hourDigits == 0 || i >= s.length || s[i] != ':') return dateEnd
        i++
        val minuteStart = i
        var minute = 0
        while (i < s.length && s[i] in '0'..'9' && i - minuteStart < 2) {
            minute = minute * 10 + (s[i] - '0')
            i++
        }
        if (i - minuteStart != 2 || minute !in 0..59) return dateEnd
        if (i < s.length && s[i] == ':') {
            val secondStart = i + 1
            var j = secondStart
            var second = 0
            while (j < s.length && s[j] in '0'..'9' && j - secondStart < 2) {
                second = second * 10 + (s[j] - '0')
                j++
            }
            if (j - secondStart == 2 && second in 0..59) i = j
        }
        return i
    }

    private fun hasCardLabelBefore(s: String, start: Int): Boolean {
        var i = start - 1
        while (i >= 0 && s[i] <= ' ') i--
        return i >= 1 && s[i] == '号' && (s[i - 1] == '尾' || s[i - 1] == '卡')
    }

    private fun isDateBlockingPrefix(c: Char): Boolean =
        c == '¥' || c == '￥' || isArithmeticOp(c)

    private fun isArithmeticOp(c: Char): Boolean =
        c == '+' || c == '-' || c == '*' || c == '/' || c == '×' || c == '÷' || c == '='

    private fun isDateSeparator(c: Char): Boolean =
        c <= ' ' || c == ',' || c == '，' || c == ';' || c == '；' || c == ':' || c == '：' || c == '、'

    private fun parseSmallInt(s: String, start: Int, end: Int): Int {
        var v = 0
        for (i in start until end) v = v * 10 + (s[i] - '0')
        return v
    }
}

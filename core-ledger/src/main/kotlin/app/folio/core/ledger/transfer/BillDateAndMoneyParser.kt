package app.folio.core.ledger.transfer

import app.folio.core.ledger.Money
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.temporal.ChronoField
import kotlin.math.roundToLong

object BillDateAndMoneyParser {

    private val EXCEL_1900_EPOCH = LocalDate.of(1899, 12, 30)
    private val EXCEL_1904_EPOCH = LocalDate.of(1904, 1, 1)

    private val dateTimeFormatters = listOf(
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
        DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm"),
        DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm"),
        DateTimeFormatter.ofPattern("yyyy-M-d H:m:s"),
        DateTimeFormatter.ofPattern("yyyy/M/d H:m:s"),
        DateTimeFormatter.ofPattern("yyyy-M-d H:m"),
        DateTimeFormatter.ofPattern("yyyy/M/d H:m"),
        DateTimeFormatter.ofPattern("yyyy年M月d日 H:m:s"),
        DateTimeFormatter.ofPattern("yyyy年M月d日 H:m"),
        DateTimeFormatter.ofPattern("yyyy年M月d日HH:mm"),
        DateTimeFormatter.ofPattern("yyyy年M月d日"),
        DateTimeFormatter.ofPattern("yyyyMMddHHmmss"),
        DateTimeFormatterBuilder()
            .appendPattern("yyyy-M-d")
            .optionalStart().appendLiteral('T').appendPattern("H:m:s").optionalEnd()
            .parseDefaulting(ChronoField.HOUR_OF_DAY, 0)
            .parseDefaulting(ChronoField.MINUTE_OF_HOUR, 0)
            .parseDefaulting(ChronoField.SECOND_OF_MINUTE, 0)
            .toFormatter(),
    )

    private val dateOnlyFormatters = listOf(
        DateTimeFormatter.ofPattern("yyyy-M-d"),
        DateTimeFormatter.ofPattern("yyyy/M/d"),
        DateTimeFormatter.ofPattern("yyyy.M.d"),
        DateTimeFormatter.ofPattern("yyyyMMdd"),
        DateTimeFormatter.ofPattern("M/d/yyyy"),
        DateTimeFormatter.ofPattern("M-d-yyyy"),
    )

    private val exportFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    fun formatExportDateTime(epochMillis: Long, zoneId: ZoneId): String =
        Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDateTime().format(exportFormatter)

    fun excelSerialToDateTimeString(serial: Double, is1904: Boolean = false): String? {
        if (!serial.isFinite() || serial < 0.0 || serial > 2_958_465.0) return null
        val wholeDays = serial.toLong()
        val frac = (serial - wholeDays).coerceIn(0.0, 0.999999)
        var secondsInDay = (frac * 86_400.0).roundToLong()
        var extraDays = 0L
        if (secondsInDay >= 86_400L) {
            secondsInDay -= 86_400L
            extraDays = 1L
        }
        val baseDate = if (is1904) {
            EXCEL_1904_EPOCH.plusDays(wholeDays + extraDays)
        } else {
            // In 1900 Excel system, serial 60 is the non-existent 1900-02-29; epoch 1899-12-30 aligns all serials >= 61.
            val adjusted = if (wholeDays in 1L..59L) wholeDays + 1L else wholeDays
            EXCEL_1900_EPOCH.plusDays(adjusted + extraDays)
        }
        val dateTime = baseDate.atStartOfDay().plusSeconds(secondsInDay)
        return dateTime.format(exportFormatter)
    }

    fun parseDateMillis(raw: String, zoneId: ZoneId = ZoneId.systemDefault()): Long? {
        val cleaned = raw.trim()
            .removePrefix("\t")
            .replace('\u00A0', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isEmpty()) return null

        // Handle plain Excel serial number string (e.g. 45321.5234)
        cleaned.toDoubleOrNull()?.let { num ->
            if (num in 20_000.0..80_000.0 && !cleaned.contains('-') && !cleaned.contains('/')) {
                excelSerialToDateTimeString(num, is1904 = false)?.let { converted ->
                    return parseDateMillis(converted, zoneId)
                }
            }
        }

        // Strip trailing fractional seconds (e.g. ".000")
        val normalized = cleaned.replace(Regex("(\\.\\d{1,6})$"), "")
        for (fmt in dateTimeFormatters) {
            val parsed = runCatching { LocalDateTime.parse(normalized, fmt) }.getOrNull()
            if (parsed != null) return parsed.atZone(zoneId).toInstant().toEpochMilli()
        }
        for (fmt in dateOnlyFormatters) {
            val parsed = runCatching { LocalDate.parse(normalized, fmt) }.getOrNull()
            if (parsed != null) return parsed.atTime(12, 0).atZone(zoneId).toInstant().toEpochMilli()
        }
        return null
    }

    fun parseMoney(raw: String): Money? {
        val cleaned = raw.trim()
            .replace("\u00A0", "")
            .replace("RMB", "", ignoreCase = true)
            .replace("CNY", "", ignoreCase = true)
            .replace("元", "")
            .replace("¥", "")
            .replace("￥", "")
            .replace("$", "")
            .replace(",", "")
            .replace(" ", "")
            .trim()
        if (cleaned.isEmpty() || cleaned == "/") return null
        return Money.parse(cleaned)
    }

    fun computeFingerprint(
        occurredAt: Long,
        direction: ImportedTxDirection,
        amount: Money,
        payee: String?,
        note: String?,
        zoneId: ZoneId,
    ): String {
        val date = Instant.ofEpochMilli(occurredAt).atZone(zoneId).toLocalDate()
        val normPayee = (payee ?: "").trim().lowercase().replace(Regex("\\s+"), "")
        val normNote = (note ?: "").trim().lowercase().replace(Regex("\\s+"), "").take(24)
        val payload = "${date}|${direction.name}|${amount.minor}|$normPayee|$normNote"
        return "fp:" + sha256Hex(payload).take(24)
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        val chars = CharArray(digest.size * 2)
        val hex = "0123456789abcdef"
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            chars[i * 2] = hex[v ushr 4]
            chars[i * 2 + 1] = hex[v and 0x0F]
        }
        return String(chars)
    }
}

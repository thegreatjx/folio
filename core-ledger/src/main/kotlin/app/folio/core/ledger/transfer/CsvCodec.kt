package app.folio.core.ledger.transfer

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

object CsvCodec {
    private val UTF8_BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    private val UTF16LE_BOM = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
    private val UTF16BE_BOM = byteArrayOf(0xFE.toByte(), 0xFF.toByte())

    private val EXPORT_HEADERS = listOf(
        "日期时间", "类型", "金额", "分类", "账户", "转入账户", "交易对方", "备注", "渠道", "交易单号",
    )

    fun decodeBytesToText(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        if (bytes.size >= 3 && bytes[0] == UTF8_BOM[0] && bytes[1] == UTF8_BOM[1] && bytes[2] == UTF8_BOM[2]) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == UTF16LE_BOM[0] && bytes[1] == UTF16LE_BOM[1]) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == UTF16BE_BOM[0] && bytes[1] == UTF16BE_BOM[1]) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        val utf8Decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            utf8Decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: Exception) {
            val gbk = runCatching { Charset.forName("GB18030") }
                .recoverCatching { Charset.forName("GBK") }
                .getOrDefault(Charsets.UTF_8)
            String(bytes, gbk)
        }
    }

    fun parse(text: String): List<List<String>> {
        if (text.isEmpty()) return emptyList()
        val clean = if (text[0] == '\uFEFF') text.substring(1) else text
        val rows = ArrayList<List<String>>()
        val currentRow = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val len = clean.length

        while (i < len) {
            val c = clean[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < len && clean[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(c)
                }
            } else {
                when (c) {
                    '"' -> if (field.isEmpty()) inQuotes = true else field.append(c)
                    ',' -> {
                        currentRow.add(cleanCell(field))
                        field.setLength(0)
                    }
                    '\r' -> {
                        if (i + 1 < len && clean[i + 1] == '\n') i++
                        currentRow.add(cleanCell(field))
                        field.setLength(0)
                        if (currentRow.any { it.isNotEmpty() }) rows.add(currentRow.toList())
                        currentRow.clear()
                    }
                    '\n' -> {
                        currentRow.add(cleanCell(field))
                        field.setLength(0)
                        if (currentRow.any { it.isNotEmpty() }) rows.add(currentRow.toList())
                        currentRow.clear()
                    }
                    else -> field.append(c)
                }
            }
            i++
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(cleanCell(field))
            if (currentRow.any { it.isNotEmpty() }) rows.add(currentRow.toList())
        }
        return rows
    }

    fun parseBytes(bytes: ByteArray): List<List<String>> = parse(decodeBytesToText(bytes))

    fun encodeRows(rows: List<List<String>>, withUtf8Bom: Boolean = true): ByteArray {
        val sb = StringBuilder(rows.size * 64)
        if (withUtf8Bom) sb.append('\uFEFF')
        for (row in rows) {
            for (idx in row.indices) {
                if (idx > 0) sb.append(',')
                appendEscaped(sb, row[idx])
            }
            sb.append("\r\n")
        }
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    fun encodeExportCsv(items: List<ExportCsvRow>): ByteArray {
        val rows = ArrayList<List<String>>(items.size + 1)
        rows.add(EXPORT_HEADERS)
        for (item in items) {
            rows.add(
                listOf(
                    item.dateTime,
                    item.kindLabel,
                    item.amount,
                    item.category,
                    item.account,
                    item.toAccount,
                    item.payee,
                    item.note,
                    item.channel,
                    item.externalId,
                ),
            )
        }
        return encodeRows(rows, withUtf8Bom = true)
    }

    private fun cleanCell(sb: StringBuilder): String {
        var start = 0
        var end = sb.length
        while (start < end && (sb[start] == ' ' || sb[start] == '\t' || sb[start] == '\u3000')) start++
        while (end > start && (sb[end - 1] == ' ' || sb[end - 1] == '\t' || sb[end - 1] == '\u3000')) end--
        return sb.substring(start, end)
    }

    private fun appendEscaped(sb: StringBuilder, value: String) {
        val needsQuote = value.any { it == ',' || it == '"' || it == '\r' || it == '\n' }
        if (!needsQuote) {
            sb.append(value)
            return
        }
        sb.append('"')
        for (c in value) {
            if (c == '"') sb.append("\"\"") else sb.append(c)
        }
        sb.append('"')
    }
}

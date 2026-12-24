package app.folio.core.ledger.transfer

import app.folio.core.ledger.sync.BoundedIo
import app.folio.core.ledger.sync.PayloadTooLargeException
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

class SaxBillXmlReader : BillXmlReader {
    override fun parse(input: InputStream, handler: BillXmlEventHandler) {
        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = true
        }
        val saxParser = factory.newSAXParser()
        saxParser.parse(input, object : DefaultHandler() {
            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                val name = localName?.takeIf { it.isNotEmpty() } ?: qName?.substringAfter(':') ?: ""
                val map = if (attributes != null && attributes.length > 0) {
                    buildMap(attributes.length) {
                        for (i in 0 until attributes.length) {
                            val attrName = attributes.getLocalName(i).takeIf { it.isNotEmpty() }
                                ?: attributes.getQName(i).substringAfter(':')
                            put(attrName, attributes.getValue(i))
                        }
                    }
                } else {
                    emptyMap()
                }
                handler.onStartElement(name, map)
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (length > 0) handler.onText(String(ch, start, length))
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                val name = localName?.takeIf { it.isNotEmpty() } ?: qName?.substringAfter(':') ?: ""
                handler.onEndElement(name)
            }
        })
    }
}

object XlsxStreamReader {
    private val BUILTIN_DATE_NUM_FMTS = setOf(
        14, 15, 16, 17, 18, 19, 20, 21, 22,
        27, 28, 29, 30, 31, 32, 33, 34, 35, 36,
        45, 46, 47,
        50, 51, 52, 53, 54, 55, 56, 57, 58,
    )

    fun isXlsxZip(zipBytes: ByteArray): Boolean {
        return runCatching {
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val name = entry.name.lowercase()
                    if (name == "xl/workbook.xml" || name.startsWith("xl/worksheets/")) return true
                    entry = zis.nextEntry
                }
                false
            }
        }.getOrDefault(false)
    }

    fun readFirstSheet(
        bytes: ByteArray,
        xmlReader: BillXmlReader = SaxBillXmlReader(),
        maxEntryBytes: Long = BoundedIo.MAX_BILL_IMPORT_BYTES,
    ): RawBillTable {
        if (bytes.size.toLong() > maxEntryBytes) {
            throw PayloadTooLargeException(maxEntryBytes, BoundedIo.limitExceededMessage(maxEntryBytes, "XLSX 账单文件"))
        }
        val sharedStrings = ArrayList<String>()
        var is1904 = false
        val customDateFmtIds = HashSet<Int>()
        val cellXfNumFmtIds = ArrayList<Int>()
        var sheetBytes: ByteArray? = null
        var sheetEntryName = "Sheet1"

        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val lower = entry.name.lowercase()
                val declared = entry.size.takeIf { it >= 0L }
                when {
                    lower == "xl/sharedstrings.xml" -> parseSharedStrings(
                        BoundedIo.limitInputStream(zis, maxEntryBytes, label = "XLSX 共享字符串表"),
                        xmlReader,
                        sharedStrings,
                    )
                    lower == "xl/workbook.xml" -> is1904 = parseWorkbookIs1904(
                        BoundedIo.limitInputStream(zis, maxEntryBytes, label = "XLSX 工作簿配置"),
                        xmlReader,
                    )
                    lower == "xl/styles.xml" -> parseStyles(
                        BoundedIo.limitInputStream(zis, maxEntryBytes, label = "XLSX 样式表"),
                        xmlReader,
                        customDateFmtIds,
                        cellXfNumFmtIds,
                    )
                    lower == "xl/worksheets/sheet1.xml" -> {
                        sheetBytes = BoundedIo.readBytesLimited(zis, maxEntryBytes, declaredLength = declared, label = "XLSX 工作表")
                        sheetEntryName = entry.name
                    }
                    sheetBytes == null && lower.startsWith("xl/worksheets/") && lower.endsWith(".xml") -> {
                        sheetBytes = BoundedIo.readBytesLimited(zis, maxEntryBytes, declaredLength = declared, label = "XLSX 工作表")
                        sheetEntryName = entry.name
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val targetSheet = sheetBytes ?: throw IllegalArgumentException("XLSX 文件中未找到工作表")
        val dateStyleIndices = HashSet<Int>()
        cellXfNumFmtIds.forEachIndexed { styleIdx, numFmtId ->
            if (numFmtId in BUILTIN_DATE_NUM_FMTS || numFmtId in customDateFmtIds) {
                dateStyleIndices.add(styleIdx)
            }
        }

        val rows = parseWorksheet(ByteArrayInputStream(targetSheet), xmlReader, sharedStrings, dateStyleIndices, is1904)
        return RawBillTable(sheetName = sheetEntryName.substringAfterLast('/').removeSuffix(".xml"), rows = rows)
    }

    private fun parseSharedStrings(input: InputStream, reader: BillXmlReader, out: MutableList<String>) {
        var inSi = false
        var inT = false
        var inPhonetic = false
        val sb = StringBuilder()
        reader.parse(input, object : BillXmlEventHandler {
            override fun onStartElement(localName: String, attributes: Map<String, String>) {
                when (localName) {
                    "si" -> { inSi = true; sb.setLength(0) }
                    "rPh" -> inPhonetic = true
                    "t" -> if (inSi && !inPhonetic) inT = true
                }
            }

            override fun onText(text: String) {
                if (inSi && inT && !inPhonetic) sb.append(text)
            }

            override fun onEndElement(localName: String) {
                when (localName) {
                    "t" -> inT = false
                    "rPh" -> inPhonetic = false
                    "si" -> { inSi = false; out.add(sb.toString()) }
                }
            }
        })
    }

    private fun parseWorkbookIs1904(input: InputStream, reader: BillXmlReader): Boolean {
        var is1904 = false
        reader.parse(input, object : BillXmlEventHandler {
            override fun onStartElement(localName: String, attributes: Map<String, String>) {
                if (localName == "workbookPr") {
                    val v = attributes["date1904"]?.trim()?.lowercase()
                    is1904 = v == "1" || v == "true"
                }
            }
            override fun onText(text: String) = Unit
            override fun onEndElement(localName: String) = Unit
        })
        return is1904
    }

    private fun parseStyles(
        input: InputStream,
        reader: BillXmlReader,
        customDateFmtIds: MutableSet<Int>,
        cellXfNumFmtIds: MutableList<Int>,
    ) {
        var inCellXfs = false
        reader.parse(input, object : BillXmlEventHandler {
            override fun onStartElement(localName: String, attributes: Map<String, String>) {
                when (localName) {
                    "numFmt" -> {
                        val id = attributes["numFmtId"]?.toIntOrNull() ?: return
                        val code = attributes["formatCode"].orEmpty()
                        if (isDateFormatCode(code)) customDateFmtIds.add(id)
                    }
                    "cellXfs" -> inCellXfs = true
                    "xf" -> if (inCellXfs) {
                        cellXfNumFmtIds.add(attributes["numFmtId"]?.toIntOrNull() ?: 0)
                    }
                }
            }
            override fun onText(text: String) = Unit
            override fun onEndElement(localName: String) {
                if (localName == "cellXfs") inCellXfs = false
            }
        })
    }

    private fun parseWorksheet(
        input: InputStream,
        reader: BillXmlReader,
        sharedStrings: List<String>,
        dateStyleIndices: Set<Int>,
        is1904: Boolean,
    ): List<List<String>> {
        val rows = ArrayList<List<String>>()
        val currentRow = ArrayList<String>()
        var cellType = ""
        var cellStyleIdx = -1
        var cellColIdx = -1
        var inValue = false
        var inInlineText = false
        val valueBuf = StringBuilder()

        reader.parse(input, object : BillXmlEventHandler {
            override fun onStartElement(localName: String, attributes: Map<String, String>) {
                when (localName) {
                    "row" -> currentRow.clear()
                    "c" -> {
                        cellType = attributes["t"].orEmpty()
                        cellStyleIdx = attributes["s"]?.toIntOrNull() ?: -1
                        cellColIdx = parseColumnIndex(attributes["r"]) ?: currentRow.size
                        valueBuf.setLength(0)
                    }
                    "v" -> { inValue = true; valueBuf.setLength(0) }
                    "t" -> if (cellType == "inlineStr") { inInlineText = true; valueBuf.setLength(0) }
                }
            }

            override fun onText(text: String) {
                if (inValue || inInlineText) valueBuf.append(text)
            }

            override fun onEndElement(localName: String) {
                when (localName) {
                    "v" -> inValue = false
                    "t" -> inInlineText = false
                    "c" -> {
                        val raw = valueBuf.toString()
                        val resolved = resolveCellValue(raw, cellType, cellStyleIdx, sharedStrings, dateStyleIndices, is1904)
                        if (cellColIdx >= 0 && cellColIdx < 256) {
                            while (currentRow.size <= cellColIdx) currentRow.add("")
                            currentRow[cellColIdx] = resolved
                        }
                        cellType = ""
                        cellStyleIdx = -1
                        cellColIdx = -1
                    }
                    "row" -> {
                        var lastNonEmpty = currentRow.lastIndex
                        while (lastNonEmpty >= 0 && currentRow[lastNonEmpty].isBlank()) lastNonEmpty--
                        if (lastNonEmpty >= 0) {
                            rows.add(currentRow.subList(0, lastNonEmpty + 1).toList())
                        }
                    }
                }
            }
        })
        return rows
    }

    private fun resolveCellValue(
        raw: String,
        cellType: String,
        styleIdx: Int,
        sharedStrings: List<String>,
        dateStyleIndices: Set<Int>,
        is1904: Boolean,
    ): String {
        val trimmed = raw.trim()
        return when (cellType) {
            "s" -> trimmed.toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty().trim()
            "inlineStr", "str" -> trimmed
            "b" -> if (trimmed == "1") "TRUE" else "FALSE"
            else -> {
                if (styleIdx in dateStyleIndices) {
                    val serial = trimmed.toDoubleOrNull()
                    if (serial != null) {
                        return BillDateAndMoneyParser.excelSerialToDateTimeString(serial, is1904) ?: trimmed
                    }
                }
                trimmed
            }
        }
    }

    internal fun parseColumnIndex(ref: String?): Int? {
        if (ref.isNullOrEmpty()) return null
        var idx = 0
        var sawLetter = false
        for (c in ref) {
            val u = c.uppercaseChar()
            if (u in 'A'..'Z') {
                sawLetter = true
                idx = idx * 26 + (u - 'A' + 1)
            } else {
                break
            }
        }
        return if (sawLetter) idx - 1 else null
    }

    internal fun isDateFormatCode(formatCode: String): Boolean {
        val stripped = StringBuilder(formatCode.length)
        var inQuote = false
        var inBracket = false
        var escaped = false
        for (c in formatCode) {
            when {
                escaped -> escaped = false
                c == '\\' -> escaped = true
                c == '"' -> inQuote = !inQuote
                c == '[' && !inQuote -> inBracket = true
                c == ']' && inBracket -> inBracket = false
                !inQuote && !inBracket -> stripped.append(c.lowercaseChar())
            }
        }
        val clean = stripped.toString()
        if (clean.isEmpty() || clean == "general") return false
        return clean.any { it == 'y' || it == 'd' || it == 'h' || it == 's' } || clean.contains("m/") || clean.contains("/m")
    }
}

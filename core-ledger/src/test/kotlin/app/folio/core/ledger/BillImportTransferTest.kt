package app.folio.core.ledger

import app.folio.core.ledger.transfer.BillColumnMapping
import app.folio.core.ledger.transfer.BillDateAndMoneyParser
import app.folio.core.ledger.transfer.BillImportContext
import app.folio.core.ledger.transfer.BillImportResult
import app.folio.core.ledger.transfer.BillSourceTemplate
import app.folio.core.ledger.transfer.CsvCodec
import app.folio.core.ledger.transfer.DefaultBillImportParser
import app.folio.core.ledger.transfer.ExportCsvRow
import app.folio.core.ledger.transfer.ImportedTxDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.time.ZoneId
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BillImportTransferTest {

    private val parser = DefaultBillImportParser()
    private val zone = ZoneId.of("Asia/Shanghai")

    private val accounts = listOf(
        ParserAccountHint("acc-cmb", "招商银行储蓄卡", "招商银行"),
        ParserAccountHint("acc-wx", "微信零钱", "微信支付"),
        ParserAccountHint("acc-ali", "支付宝余额", "支付宝"),
        ParserAccountHint("acc-cash", "现金", "现金钱包"),
        ParserAccountHint("acc-credit", "招商银行信用卡", "招商银行", isLiability = true),
    )

    private val categories = listOf(
        ParserCategoryHint("cat-food", "餐饮", false),
        ParserCategoryHint("cat-coffee", "咖啡饮品", false),
        ParserCategoryHint("cat-trans", "交通", false),
        ParserCategoryHint("cat-shop", "购物", false),
        ParserCategoryHint("cat-other-exp", "其他", false),
        ParserCategoryHint("cat-salary", "工资", true),
        ParserCategoryHint("cat-other-inc", "其他收入", true),
    )

    private fun ctx(
        existingIds: Set<String> = emptySet(),
        existingFps: Set<String> = emptySet(),
        rules: List<ParserCategoryRule> = emptyList(),
    ) = BillImportContext(
        ledgerId = "ledger-1",
        accounts = accounts,
        categories = categories,
        categoryRules = rules,
        existingExternalIds = existingIds,
        existingFingerprints = existingFps,
        defaultAccountId = "acc-cmb",
        defaultExpenseCategoryId = "cat-other-exp",
        defaultIncomeCategoryId = "cat-other-inc",
        zoneId = zone,
    )

    @Test
    fun parsesWeChatCsvWithBomRefundAndDuplicateDedupe() {
        val csv = """
            微信支付账单明细
            导出时间：2026-12-01 08:00:00
            ----------------------微信支付账单明细列表--------------------
            交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号,商户单号,备注
            2026-11-28 08:30:00,商户消费,瑞幸咖啡,生椰拿铁,支出,¥18.50,零钱,支付成功,WX1001,M1,/
            2026-11-28 08:30:00,商户消费,瑞幸咖啡,生椰拿铁,支出,¥18.50,零钱,支付成功,WX1001,M1,/
            2026-11-29 12:00:00,商户消费-退款,美团外卖,午餐退款,收入,¥25.00,招商银行信用卡,已全额退款,WX1002,M2,/
            2026-11-29 18:00:00,二维码收款,张三,收款,收入,¥100.00,零钱,已存入零钱,WX1003,M3,/
            2026-11-30 09:00:00,商户消费,某店,取消订单,支出,¥50.00,零钱,已关闭,WX1004,M4,/
        """.trimIndent()
        val bomBytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + csv.toByteArray(Charsets.UTF_8)

        val result = parser.inspectAndParse(
            "wechat.csv",
            bomBytes,
            null,
            ctx(rules = listOf(ParserCategoryRule("瑞幸", "cat-coffee", hitCount = 3))),
        ) as BillImportResult.Ready

        assertEquals(BillSourceTemplate.WECHAT, result.template)
        assertEquals(4, result.totalParsed)
        assertEquals(1, result.duplicateCount)
        assertEquals(1, result.skippedCount)

        val first = result.rows[0]
        assertEquals(ImportedTxDirection.EXPENSE, first.direction)
        assertEquals(Money.parse("18.50"), first.amount)
        assertEquals("cat-coffee", first.matchedCategoryId)
        assertEquals("acc-wx", first.matchedAccountId)
        assertFalse(first.isDuplicate)

        assertTrue(result.rows[1].isDuplicate)
        assertEquals(ImportedTxDirection.REFUND, result.rows[2].direction)
        assertEquals(ImportedTxDirection.INCOME, result.rows[3].direction)

        val drafts = DefaultBillImportParser.buildDrafts(result.rows, ctx(), skipDuplicates = true)
        assertEquals(3, drafts.size)
        assertTrue(drafts.all { it.source == TransactionSource.IMPORT && it.externalId != null })
    }

    @Test
    fun parsesGbkAlipayCsvWithTransferAndRefund() {
        val gbk = Charset.forName("GB18030")
        val csv = """
            支付宝交易记录明细
            交易时间,交易分类,交易对方,对方账号,商品说明,收/支,金额,收/付款方式,交易状态,交易订单号,商家订单号,备注
            2026-11-20 12:10:05,餐饮美食,麦当劳,mc@alipay,午餐套餐,支出,36.80,支付宝余额,交易成功,ALI9001,S1,
            2026-11-21 09:00:00,退款,淘宝店铺,tb@alipay,退款-外套,不计收支,199.00,支付宝余额,退款成功,ALI9002,S2,
            2026-11-22 10:00:00,转账红包,招商银行,cmb,提现转账,不计收支,500.00,支付宝余额,交易成功,ALI9003,S3,
            2026-11-23 11:00:00,其他,某商户,x,关闭订单,支出,20.00,支付宝余额,交易关闭,ALI9004,S4,
        """.trimIndent()

        val result = parser.inspectAndParse(
            "alipay.csv",
            csv.toByteArray(gbk),
            null,
            ctx(existingIds = setOf("alipay:ALI9001")),
        ) as BillImportResult.Ready

        assertEquals(BillSourceTemplate.ALIPAY, result.template)
        assertEquals(3, result.totalParsed)
        assertEquals(1, result.duplicateCount)
        assertEquals(2, result.skippedCount)
        assertTrue(result.rows[0].isDuplicate)
        assertEquals("cat-food", result.rows[0].matchedCategoryId)
        assertEquals(ImportedTxDirection.REFUND, result.rows[1].direction)
        assertEquals(ImportedTxDirection.IGNORE, result.rows[2].direction)
        assertNull(result.rows[2].matchedToAccountId)
    }

    @Test
    fun parsesYimuCsv() {
        val csv = """
            日期,收支类型,金额,类别,二级分类,账户,账本,备注
            2026-11-10 08:15,支出,14.00,餐饮,早餐,现金,日常,豆浆油条
            2026-11-11 18:00,收入,12000.00,工资,,招商银行储蓄卡,日常,11月薪资
            2026-11-12 09:30,转账,2000.00,转账,,招商银行储蓄卡,日常,转出
        """.trimIndent()

        val result = parser.inspectAndParse("yimu.csv", csv.toByteArray(Charsets.UTF_8), null, ctx())
            as BillImportResult.Ready

        assertEquals(BillSourceTemplate.YIMU, result.template)
        assertEquals(3, result.totalParsed)
        assertEquals("cat-food", result.rows[0].matchedCategoryId)
        assertEquals("acc-cash", result.rows[0].matchedAccountId)
        assertEquals("cat-salary", result.rows[1].matchedCategoryId)
        assertEquals(ImportedTxDirection.IGNORE, result.rows[2].direction)
        assertNull(result.rows[2].matchedToAccountId)
    }

    @Test
    fun parsesQianjiCsv() {
        val csv = """
            时间,分类,类型,金额,账户1,账户2,备注,账单标记
            2026-11-15 19:20:00,餐饮,支出,68.50,微信零钱,,晚饭火锅,
            2026-11-16 09:10:00,交通,退款,12.00,支付宝余额,,地铁扣错退回,
            2026-11-16 14:00:00,转账,转账,800.00,招商银行储蓄卡,支付宝余额,转入余额,
        """.trimIndent()

        val result = parser.inspectAndParse("qianji.csv", csv.toByteArray(Charsets.UTF_8), null, ctx())
            as BillImportResult.Ready

        assertEquals(BillSourceTemplate.QIANJI, result.template)
        assertEquals(3, result.totalParsed)
        assertEquals("cat-food", result.rows[0].matchedCategoryId)
        assertEquals(ImportedTxDirection.REFUND, result.rows[1].direction)
        assertEquals(ImportedTxDirection.TRANSFER, result.rows[2].direction)
        assertEquals("acc-cmb", result.rows[2].matchedAccountId)
        assertEquals("acc-ali", result.rows[2].matchedToAccountId)
    }

    @Test
    fun returnsNeedsMappingWithThreePreviewRowsAndParsesCustomMapping() {
        val csv = """
            RecordDate,Flow,Cost,Tag,Memo
            2026-11-01,out,33.2,餐饮,午饭
            2026-11-02,in,999,工资,奖金
            2026-11-03,out,15.0,交通,地铁
            2026-11-04,out,8.0,零食,可乐
        """.trimIndent()

        val needs = parser.inspectAndParse("legacy.csv", csv.toByteArray(Charsets.UTF_8), null, ctx())
            as BillImportResult.NeedsMapping

        assertEquals(3, needs.previewRows.size)
        assertEquals(4, needs.totalDataRows)

        val mapped = parser.parseWithMapping(
            "legacy.csv",
            needs.table,
            BillColumnMapping(
                headerRowIndex = needs.table.headerRowIndex,
                dateCol = 0,
                amountCol = 2,
                directionCol = 1,
                categoryCol = 3,
                noteCol = 4,
            ),
            ctx(),
        ) as BillImportResult.Ready

        assertEquals(BillSourceTemplate.CUSTOM, mapped.template)
        assertEquals(4, mapped.totalParsed)
        assertEquals("cat-food", mapped.rows[0].matchedCategoryId)
    }

    @Test
    fun unknownTransferTargetIsSkippedAndImportableCountMatchesDrafts() {
        val csv = """
            时间,分类,类型,金额,账户1,账户2,备注
            2026-11-15 19:20:00,转账,转账,800.00,招商银行储蓄卡,支付宝余额,转入余额
            2026-11-16 10:00:00,转账,转账,120.00,招商银行储蓄卡,未知银行,转入未知
        """.trimIndent()

        val result = parser.inspectAndParse("qianji_unknown_transfer.csv", csv.toByteArray(Charsets.UTF_8), null, ctx())
            as BillImportResult.Ready

        assertEquals(2, result.totalParsed)
        assertEquals(1, result.skippedCount)
        assertEquals(ImportedTxDirection.TRANSFER, result.rows[0].direction)
        assertEquals("acc-ali", result.rows[0].matchedToAccountId)
        assertEquals(ImportedTxDirection.IGNORE, result.rows[1].direction)
        assertNull(result.rows[1].matchedToAccountId)
        assertEquals(1, result.importableCount)

        val drafts = DefaultBillImportParser.buildDrafts(result.rows, ctx())
        assertEquals(result.importableCount, drafts.size)
        assertEquals(1, drafts.size)
    }

    @Test
    fun parsesXlsxWithSharedStringsSparseColumnsAndExcelDateSerials() {
        // 2026-01-15 12:00:00 in Excel 1900 serial system
        val serial1900 = BillDateAndMoneyParser.excelSerialToDateTimeString(46037.5, is1904 = false)
        assertEquals("2026-01-15 12:00:00", serial1900)
        // 1904 system check (1904-01-01 + 10 days = 1904-01-11)
        assertEquals("1904-01-11 06:00:00", BillDateAndMoneyParser.excelSerialToDateTimeString(10.25, is1904 = true))

        val xlsxBytes = buildSampleXlsx(is1904 = false)
        val result = parser.inspectAndParse("qianji_export.xlsx", xlsxBytes, null, ctx())
            as BillImportResult.Ready

        assertEquals(BillSourceTemplate.QIANJI, result.template)
        assertEquals(1, result.totalParsed)
        assertEquals(Money.parse("42.50"), result.rows[0].amount)
        assertEquals("cat-food", result.rows[0].matchedCategoryId)
        assertEquals(
            "2026-01-15 12:00:00",
            BillDateAndMoneyParser.formatExportDateTime(result.rows[0].occurredAt, zone),
        )
    }

    @Test
    fun extractsPlainZipAndHandlesZipCryptoAndAesFlags() {
        val qianjiCsv = """
            时间,分类,类型,金额,账户1,账户2,备注
            2026-11-18 12:00:00,餐饮,支出,29.90,微信零钱,,面条
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val plainZip = buildZip(mapOf("__MACOSX/._ignore.csv" to byteArrayOf(1), "bill.csv" to qianjiCsv))
        val plainRes = parser.inspectAndParse("bills.zip", plainZip, null, ctx()) as BillImportResult.Ready
        assertEquals(1, plainRes.totalParsed)
        assertEquals(Money.parse("29.90"), plainRes.rows[0].amount)

        val encryptedZip = buildSingleEntryZipCryptoZip("secret.csv", qianjiCsv, "246810")
        val askPwd = parser.inspectAndParse("secret.zip", encryptedZip, null, ctx())
            as BillImportResult.NeedsZipPassword
        assertFalse(askPwd.wrongPassword)
        assertFalse(askPwd.unsupportedAes)

        val wrongPwd = parser.inspectAndParse("secret.zip", encryptedZip, "000000", ctx())
            as BillImportResult.NeedsZipPassword
        assertTrue(wrongPwd.wrongPassword)

        val unlocked = parser.inspectAndParse("secret.zip", encryptedZip, "246810", ctx())
            as BillImportResult.Ready
        assertEquals(1, unlocked.totalParsed)
        assertEquals(Money.parse("29.90"), unlocked.rows[0].amount)

        val aesZip = buildSingleEntryZipWithAesFlag("aes.csv", qianjiCsv)
        val aesRes = parser.inspectAndParse("aes.zip", aesZip, "1234", ctx())
            as BillImportResult.NeedsZipPassword
        assertTrue(aesRes.unsupportedAes)
    }

    @Test
    fun exportsUtf8BomCsvWithEscapingAndRoundTrips() {
        val rows = listOf(
            ExportCsvRow(
                dateTime = "2026-12-01 09:15:00",
                kindLabel = "支出",
                amount = "28.50",
                category = "餐饮",
                account = "微信零钱",
                toAccount = "",
                payee = "A,B\"咖啡",
                note = "早饭\n加蛋",
                channel = "微信支付",
                externalId = "shili-tx-001",
            ),
        )
        val bytes = CsvCodec.encodeExportCsv(rows)
        assertEquals(0xEF.toByte(), bytes[0])
        assertEquals(0xBB.toByte(), bytes[1])
        assertEquals(0xBF.toByte(), bytes[2])

        val reimported = parser.inspectAndParse("shili_export.csv", bytes, null, ctx()) as BillImportResult.Ready
        assertEquals(BillSourceTemplate.SHILI_CSV, reimported.template)
        assertEquals(1, reimported.totalParsed)
        assertEquals("A,B\"咖啡", reimported.rows[0].payee)
        assertEquals("早饭\n加蛋", reimported.rows[0].note)
        assertEquals("shili-tx-001", reimported.rows[0].externalId)

        val dupCheck = parser.inspectAndParse(
            "shili_export.csv",
            bytes,
            null,
            ctx(existingIds = setOf("shili-tx-001")),
        ) as BillImportResult.Ready
        assertEquals(1, dupCheck.duplicateCount)
    }

    private fun buildSampleXlsx(is1904: Boolean): ByteArray {
        val sharedStrings = """
            <?xml version="1.0" encoding="UTF-8"?>
            <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <si><t>时间</t></si>
              <si><t>分类</t></si>
              <si><t>类型</t></si>
              <si><t>金额</t></si>
              <si><t>账户1</t></si>
              <si><t>备注</t></si>
              <si><t>餐饮</t></si>
              <si><t>支出</t></si>
              <si><t>微信零钱</t></si>
            </sst>
        """.trimIndent()
        val workbook = """
            <?xml version="1.0" encoding="UTF-8"?>
            <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <workbookPr date1904="${if (is1904) "1" else "0"}"/>
              <sheets><sheet name="Sheet1" sheetId="1" r:id="rId1" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"/></sheets>
            </workbook>
        """.trimIndent()
        val styles = """
            <?xml version="1.0" encoding="UTF-8"?>
            <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <numFmts><numFmt numFmtId="164" formatCode="yyyy-mm-dd hh:mm:ss"/></numFmts>
              <cellXfs>
                <xf numFmtId="0"/>
                <xf numFmtId="164"/>
              </cellXfs>
            </styleSheet>
        """.trimIndent()
        val sheet1 = """
            <?xml version="1.0" encoding="UTF-8"?>
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <sheetData>
                <row r="1">
                  <c r="A1" t="s"><v>0</v></c>
                  <c r="B1" t="s"><v>1</v></c>
                  <c r="C1" t="s"><v>2</v></c>
                  <c r="D1" t="s"><v>3</v></c>
                  <c r="E1" t="s"><v>4</v></c>
                  <c r="F1" t="s"><v>5</v></c>
                </row>
                <row r="2">
                  <c r="A2" s="1"><v>46037.5</v></c>
                  <c r="B2" t="s"><v>6</v></c>
                  <c r="C2" t="s"><v>7</v></c>
                  <c r="D2"><v>42.5</v></c>
                  <c r="E2" t="s"><v>8</v></c>
                  <c r="F2" t="inlineStr"><is><t>牛肉面</t></is></c>
                </row>
              </sheetData>
            </worksheet>
        """.trimIndent()
        return buildZip(
            mapOf(
                "xl/sharedStrings.xml" to sharedStrings.toByteArray(Charsets.UTF_8),
                "xl/workbook.xml" to workbook.toByteArray(Charsets.UTF_8),
                "xl/styles.xml" to styles.toByteArray(Charsets.UTF_8),
                "xl/worksheets/sheet1.xml" to sheet1.toByteArray(Charsets.UTF_8),
            ),
        )
    }

    private fun buildZip(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            for ((name, data) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun buildSingleEntryZipCryptoZip(name: String, plain: ByteArray, password: String): ByteArray {
        val nameBytes = name.toByteArray(Charsets.UTF_8)
        val crc = CRC32().apply { update(plain) }.value
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true).apply {
            setInput(plain); finish()
        }
        val compressed = ByteArrayOutputStream().apply {
            val buf = ByteArray(1024)
            while (!deflater.finished()) write(buf, 0, deflater.deflate(buf))
            deflater.end()
        }.toByteArray()

        val encHeader = ByteArray(12) { idx -> if (idx == 11) ((crc ushr 24) and 0xFF).toByte() else (idx + 1).toByte() }
        val payload = encryptZipCrypto(encHeader + compressed, password.toByteArray(Charsets.UTF_8))
        return assembleSingleZip(nameBytes, flags = 0x0801, method = 8, crc = crc, comp = payload, uncompSize = plain.size, extra = ByteArray(0))
    }

    private fun buildSingleEntryZipWithAesFlag(name: String, plain: ByteArray): ByteArray {
        val aesExtra = byteArrayOf(0x01, 0x99.toByte(), 0x07, 0x00, 0x02, 0x00, 'A'.code.toByte(), 'E'.code.toByte(), 0x03, 0x08, 0x00)
        return assembleSingleZip(name.toByteArray(Charsets.UTF_8), flags = 0x0801, method = 99, crc = 0, comp = plain, uncompSize = plain.size, extra = aesExtra)
    }

    private fun assembleSingleZip(
        nameBytes: ByteArray,
        flags: Int,
        method: Int,
        crc: Long,
        comp: ByteArray,
        uncompSize: Int,
        extra: ByteArray,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        fun putInt(v: Int) = out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array())
        fun putShort(v: Int) = out.write(ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(v.toShort()).array())

        // Local file header
        putInt(0x04034B50); putShort(20); putShort(flags); putShort(method); putShort(0); putShort(0)
        putInt(crc.toInt()); putInt(comp.size); putInt(uncompSize); putShort(nameBytes.size); putShort(extra.size)
        out.write(nameBytes); out.write(extra); out.write(comp)
        val cdOffset = out.size()

        // Central directory header
        putInt(0x02014B50); putShort(20); putShort(20); putShort(flags); putShort(method); putShort(0); putShort(0)
        putInt(crc.toInt()); putInt(comp.size); putInt(uncompSize); putShort(nameBytes.size); putShort(extra.size)
        putShort(0); putShort(0); putShort(0); putInt(0); putInt(0)
        out.write(nameBytes); out.write(extra)
        val cdSize = out.size() - cdOffset

        // End of central directory
        putInt(0x06054B50); putShort(0); putShort(0); putShort(1); putShort(1)
        putInt(cdSize); putInt(cdOffset); putShort(0)
        return out.toByteArray()
    }

    private fun encryptZipCrypto(data: ByteArray, password: ByteArray): ByteArray {
        val crcTable = IntArray(256) { n ->
            var c = n
            repeat(8) { c = if ((c and 1) != 0) -306674912 xor (c ushr 1) else c ushr 1 }
            c
        }
        var k0 = 305419896
        var k1 = 591751049
        var k2 = 878082192
        fun update(b: Int) {
            k0 = (k0 ushr 8) xor crcTable[(k0 xor b) and 0xFF]
            k1 = (k1 + (k0 and 0xFF)) * 134775813 + 1
            k2 = (k2 ushr 8) xor crcTable[(k2 xor (k1 ushr 24)) and 0xFF]
        }
        fun nextByte(): Int {
            val t = (k2 or 2) and 0xFFFF
            return ((t * (t xor 1)) ushr 8) and 0xFF
        }
        for (b in password) update(b.toInt() and 0xFF)
        return ByteArray(data.size) { i ->
            val p = data[i].toInt() and 0xFF
            val c = (p xor nextByte()).toByte()
            update(p)
            c
        }
    }
}

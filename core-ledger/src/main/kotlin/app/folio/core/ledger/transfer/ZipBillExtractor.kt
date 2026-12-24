package app.folio.core.ledger.transfer

import app.folio.core.ledger.sync.BoundedIo
import app.folio.core.ledger.sync.PayloadTooLargeException
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.util.zip.CRC32
import java.util.zip.Inflater
import java.util.zip.ZipInputStream

sealed interface ZipExtractResult {
    data class Extracted(val entryName: String, val bytes: ByteArray) : ZipExtractResult
    data class Encrypted(
        val entryName: String,
        val wrongPassword: Boolean = false,
        val unsupportedAes: Boolean = false,
        val message: String,
    ) : ZipExtractResult
    data class Failure(val message: String) : ZipExtractResult
}

internal object ZipBillExtractor {
    private const val CD_SIG = 0x02014B50
    private const val EOCD_SIG = 0x06054B50
    private const val LFH_SIG = 0x04034B50
    private const val FLAG_ENCRYPTED = 0x0001
    private const val FLAG_UTF8 = 0x0800
    private const val METHOD_STORED = 0
    private const val METHOD_DEFLATED = 8
    private const val METHOD_WINZIP_AES = 99

    private data class CdEntry(
        val name: String,
        val flags: Int,
        val method: Int,
        val crc32: Long,
        val compressedSize: Long,
        val uncompressedSize: Long,
        val localHeaderOffset: Int,
        val isAesEncrypted: Boolean,
    )

    fun extractFirstBillFile(
        zipBytes: ByteArray,
        password: String?,
        maxEntryBytes: Long = BoundedIo.MAX_BILL_IMPORT_BYTES,
    ): ZipExtractResult {
        if (zipBytes.size.toLong() > maxEntryBytes) {
            return ZipExtractResult.Failure(BoundedIo.limitExceededMessage(maxEntryBytes, "账单压缩包"))
        }
        val entries = parseCentralDirectory(zipBytes)
        if (entries.isEmpty()) return extractFallback(zipBytes, maxEntryBytes)

        val candidates = entries.filter { isSupportedBillEntry(it.name) }
        val target = candidates.firstOrNull { !it.name.startsWith("__MACOSX/") }
            ?: return ZipExtractResult.Failure("压缩包内未找到 .csv 或 .xlsx 账单文件")

        if (target.uncompressedSize > maxEntryBytes) {
            return ZipExtractResult.Failure(BoundedIo.limitExceededMessage(maxEntryBytes, "压缩包内账单文件"))
        }

        val encrypted = (target.flags and FLAG_ENCRYPTED) != 0
        if (encrypted) {
            if (target.isAesEncrypted || target.method == METHOD_WINZIP_AES) {
                return ZipExtractResult.Encrypted(
                    entryName = target.name,
                    unsupportedAes = true,
                    message = "检测到 AES 加密压缩包，暂不支持直接解密；请先在系统文件管理器解压后选择其中的 CSV 或 XLSX 导入。",
                )
            }
            if (password.isNullOrEmpty()) {
                return ZipExtractResult.Encrypted(
                    entryName = target.name,
                    wrongPassword = false,
                    message = "该 ZIP 压缩包受密码保护，请输入解压密码后继续。",
                )
            }
            return decryptZipCryptoEntry(zipBytes, target, password, maxEntryBytes)
        }

        val dataOffset = localDataOffset(zipBytes, target.localHeaderOffset)
            ?: return ZipExtractResult.Failure("压缩包结构损坏，无法定位账单内容")
        val endOffset = dataOffset + target.compressedSize.toInt()
        if (endOffset > zipBytes.size || endOffset < dataOffset) {
            return ZipExtractResult.Failure("压缩包数据不完整")
        }
        val rawPayload = zipBytes.copyOfRange(dataOffset, endOffset)
        return decompressEntry(target.name, target.method, rawPayload, target.crc32, maxEntryBytes)
    }

    private fun decryptZipCryptoEntry(
        zipBytes: ByteArray,
        entry: CdEntry,
        password: String,
        maxEntryBytes: Long,
    ): ZipExtractResult {
        val dataOffset = localDataOffset(zipBytes, entry.localHeaderOffset)
            ?: return ZipExtractResult.Failure("压缩包结构损坏，无法读取加密条目")
        val totalSize = entry.compressedSize.toInt()
        if (totalSize < 12 || dataOffset + totalSize > zipBytes.size) {
            return ZipExtractResult.Failure("加密账单数据不完整")
        }
        val cipher = ZipCryptoCipher(password.toByteArray(Charsets.UTF_8))
        val header = ByteArray(12)
        for (i in 0 until 12) {
            header[i] = cipher.decryptByte(zipBytes[dataOffset + i])
        }
        val payload = ByteArray(totalSize - 12)
        for (i in payload.indices) {
            payload[i] = cipher.decryptByte(zipBytes[dataOffset + 12 + i])
        }
        val checkByte = ((entry.crc32 ushr 24) and 0xFF).toInt()
        // When password is wrong, either the check byte mismatches or decompression/CRC fails.
        val decompressed = decompressEntry(entry.name, entry.method, payload, entry.crc32, maxEntryBytes)
        if (decompressed is ZipExtractResult.Extracted) {
            return decompressed
        }
        val hint = if ((header[11].toInt() and 0xFF) != checkByte) {
            "解压密码不正确，请核对后重试（如微信/支付宝导出的邮件解压码）。"
        } else {
            "解压密码不正确或压缩包加密方式不受支持。"
        }
        return ZipExtractResult.Encrypted(entryName = entry.name, wrongPassword = true, message = hint)
    }

    private fun decompressEntry(
        name: String,
        method: Int,
        payload: ByteArray,
        expectedCrc: Long,
        maxEntryBytes: Long,
    ): ZipExtractResult {
        val out = try {
            when (method) {
                METHOD_STORED -> {
                    if (payload.size.toLong() > maxEntryBytes) {
                        throw PayloadTooLargeException(maxEntryBytes, BoundedIo.limitExceededMessage(maxEntryBytes, "解压后的账单文件"))
                    }
                    payload
                }
                METHOD_DEFLATED -> inflateRaw(payload, maxEntryBytes)
                else -> return ZipExtractResult.Failure("不支持的 ZIP 压缩算法（method=$method）")
            }
        } catch (e: PayloadTooLargeException) {
            return ZipExtractResult.Failure(e.message ?: BoundedIo.limitExceededMessage(maxEntryBytes, "解压后的账单文件"))
        } catch (_: Exception) {
            return ZipExtractResult.Failure("解压账单失败，请检查文件是否损坏或密码是否正确")
        }
        if (out.size.toLong() > maxEntryBytes) {
            return ZipExtractResult.Failure(BoundedIo.limitExceededMessage(maxEntryBytes, "解压后的账单文件"))
        }
        if (expectedCrc != 0L) {
            val actual = CRC32().apply { update(out) }.value
            if (actual != expectedCrc) {
                return ZipExtractResult.Failure("文件校验失败，可能是密码错误或文件已损坏")
            }
        }
        return ZipExtractResult.Extracted(name, out)
    }

    private fun inflateRaw(payload: ByteArray, maxEntryBytes: Long): ByteArray {
        val inflater = Inflater(true)
        return try {
            inflater.setInput(payload)
            val buf = ByteArray(8192)
            val out = ByteArrayOutputStream(minOf(payload.size * 2, 65_536))
            while (!inflater.finished()) {
                val count = inflater.inflate(buf)
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    out.write(buf, 0, count)
                    if (out.size().toLong() > maxEntryBytes) {
                        throw PayloadTooLargeException(maxEntryBytes, BoundedIo.limitExceededMessage(maxEntryBytes, "解压后的账单文件"))
                    }
                }
            }
            out.toByteArray()
        } finally {
            inflater.end()
        }
    }

    internal fun extractFallback(
        zipBytes: ByteArray,
        maxEntryBytes: Long = BoundedIo.MAX_BILL_IMPORT_BYTES,
    ): ZipExtractResult = try {
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && isSupportedBillEntry(entry.name) && !entry.name.startsWith("__MACOSX/")) {
                    val declared = entry.size.takeIf { it >= 0L }
                    val extracted = BoundedIo.readBytesLimited(
                        input = zis,
                        maxBytes = maxEntryBytes,
                        declaredLength = declared,
                        label = "解压后的账单文件",
                    )
                    return ZipExtractResult.Extracted(entry.name, extracted)
                }
                entry = zis.nextEntry
            }
            ZipExtractResult.Failure("压缩包内未找到 .csv 或 .xlsx 账单文件")
        }
    } catch (e: PayloadTooLargeException) {
        ZipExtractResult.Failure(e.message ?: BoundedIo.limitExceededMessage(maxEntryBytes, "解压后的账单文件"))
    } catch (e: Exception) {
        val msg = e.message.orEmpty()
        if (msg.contains("encrypted", ignoreCase = true)) {
            ZipExtractResult.Encrypted(
                entryName = "",
                message = "该 ZIP 压缩包受密码保护，请先在系统文件管理器解压后再选择内部账单文件导入。",
            )
        } else {
            ZipExtractResult.Failure("无法读取压缩包：$msg")
        }
    }

    private fun parseCentralDirectory(bytes: ByteArray): List<CdEntry> {
        val eocdOffset = findEocdOffset(bytes) ?: return emptyList()
        if (eocdOffset + 22 > bytes.size) return emptyList()
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val totalEntries = buf.getShort(eocdOffset + 10).toInt() and 0xFFFF
        var pos = buf.getInt(eocdOffset + 16)
        if (pos < 0 || pos >= bytes.size) return emptyList()

        val result = ArrayList<CdEntry>(minOf(totalEntries, 64))
        repeat(totalEntries) {
            if (pos + 46 > bytes.size || buf.getInt(pos) != CD_SIG) return@repeat
            val flags = buf.getShort(pos + 8).toInt() and 0xFFFF
            val method = buf.getShort(pos + 10).toInt() and 0xFFFF
            val crc = buf.getInt(pos + 16).toLong() and 0xFFFFFFFFL
            val compSize = buf.getInt(pos + 20).toLong() and 0xFFFFFFFFL
            val uncompSize = buf.getInt(pos + 24).toLong() and 0xFFFFFFFFL
            val nameLen = buf.getShort(pos + 28).toInt() and 0xFFFF
            val extraLen = buf.getShort(pos + 30).toInt() and 0xFFFF
            val commentLen = buf.getShort(pos + 32).toInt() and 0xFFFF
            val localOffset = buf.getInt(pos + 42)
            val nameStart = pos + 46
            val extraStart = nameStart + nameLen
            val nextPos = extraStart + extraLen + commentLen
            if (nextPos > bytes.size) return result

            val nameCharset = if ((flags and FLAG_UTF8) != 0) Charsets.UTF_8 else {
                runCatching { Charset.forName("GB18030") }.getOrDefault(Charsets.UTF_8)
            }
            val name = String(bytes, nameStart, nameLen, nameCharset)
            val hasAes = hasWinZipAesExtraField(bytes, extraStart, extraLen)
            result.add(CdEntry(name, flags, method, crc, compSize, uncompSize, localOffset, hasAes))
            pos = nextPos
        }
        return result
    }

    private fun hasWinZipAesExtraField(bytes: ByteArray, start: Int, len: Int): Boolean {
        var pos = start
        val end = start + len
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        while (pos + 4 <= end) {
            val id = buf.getShort(pos).toInt() and 0xFFFF
            val size = buf.getShort(pos + 2).toInt() and 0xFFFF
            if (id == 0x9901) return true
            pos += 4 + size
        }
        return false
    }

    private fun localDataOffset(bytes: ByteArray, localHeaderOffset: Int): Int? {
        if (localHeaderOffset < 0 || localHeaderOffset + 30 > bytes.size) return null
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (buf.getInt(localHeaderOffset) != LFH_SIG) return null
        val nameLen = buf.getShort(localHeaderOffset + 26).toInt() and 0xFFFF
        val extraLen = buf.getShort(localHeaderOffset + 28).toInt() and 0xFFFF
        val dataOffset = localHeaderOffset + 30 + nameLen + extraLen
        return if (dataOffset <= bytes.size) dataOffset else null
    }

    private fun findEocdOffset(bytes: ByteArray): Int? {
        val minOffset = (bytes.size - 65_557).coerceAtLeast(0)
        for (i in bytes.size - 22 downTo minOffset) {
            if (bytes[i] == 0x50.toByte() &&
                bytes[i + 1] == 0x4B.toByte() &&
                bytes[i + 2] == 0x05.toByte() &&
                bytes[i + 3] == 0x06.toByte()
            ) {
                return i
            }
        }
        return null
    }

    internal fun isSupportedBillEntry(name: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".csv") || lower.endsWith(".xlsx")
    }

    private class ZipCryptoCipher(password: ByteArray) {
        private var k0 = 305419896
        private var k1 = 591751049
        private var k2 = 878082192

        init {
            for (b in password) updateKeys(b.toInt() and 0xFF)
        }

        fun decryptByte(cipherByte: Byte): Byte {
            val plain = (cipherByte.toInt() xor nextMask()) and 0xFF
            updateKeys(plain)
            return plain.toByte()
        }

        private fun nextMask(): Int {
            val temp = (k2 or 2) and 0xFFFF
            return ((temp * (temp xor 1)) ushr 8) and 0xFF
        }

        private fun updateKeys(b: Int) {
            k0 = crc32Step(k0, b)
            k1 = (k1 + (k0 and 0xFF)) * 134775813 + 1
            k2 = crc32Step(k2, (k1 ushr 24) and 0xFF)
        }

        private fun crc32Step(crc: Int, b: Int): Int = (crc ushr 8) xor CRC_TABLE[(crc xor b) and 0xFF]

        companion object {
            private val CRC_TABLE = IntArray(256) { n ->
                var c = n
                repeat(8) {
                    c = if ((c and 1) != 0) -306674912 xor (c ushr 1) else c ushr 1
                }
                c
            }
        }
    }
}

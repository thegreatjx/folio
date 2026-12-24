package app.folio.core.ledger.sync

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

class PayloadTooLargeException(
    val maxBytes: Long,
    message: String = BoundedIo.limitExceededMessage(maxBytes),
) : IOException(message)

object BoundedIo {
    const val MAX_BILL_IMPORT_BYTES: Long = 32L * 1024L * 1024L
    const val MAX_BACKUP_BYTES: Long = 64L * 1024L * 1024L
    const val MAX_ERROR_BODY_BYTES: Long = 256L * 1024L

    fun readBytesLimited(
        input: InputStream,
        maxBytes: Long,
        declaredLength: Long? = null,
        label: String = "文件",
    ): ByteArray {
        require(maxBytes > 0L) { "maxBytes must be positive" }
        if (declaredLength != null && declaredLength > maxBytes) {
            throw PayloadTooLargeException(maxBytes, limitExceededMessage(maxBytes, label))
        }
        val initialCap = minOf(declaredLength?.takeIf { it > 0L } ?: 8_192L, maxBytes, 64L * 1024L).toInt()
        val out = ByteArrayOutputStream(initialCap)
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            if (read == 0) continue
            total += read
            if (total > maxBytes) {
                throw PayloadTooLargeException(maxBytes, limitExceededMessage(maxBytes, label))
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    fun readFileBytesLimited(
        file: File,
        maxBytes: Long,
        label: String = "文件",
    ): ByteArray {
        val len = file.length()
        if (len > maxBytes) {
            throw PayloadTooLargeException(maxBytes, limitExceededMessage(maxBytes, label))
        }
        return file.inputStream().use {
            readBytesLimited(it, maxBytes, declaredLength = len, label = label)
        }
    }

    fun limitInputStream(
        input: InputStream,
        maxBytes: Long,
        label: String = "文件",
        closeDelegate: Boolean = false,
    ): InputStream {
        require(maxBytes > 0L) { "maxBytes must be positive" }
        return BoundedInputStream(input, maxBytes, label, closeDelegate)
    }

    fun limitExceededMessage(maxBytes: Long, label: String = "文件"): String {
        val sizeText = when {
            maxBytes >= 1024L * 1024L && maxBytes % (1024L * 1024L) == 0L -> "${maxBytes / (1024L * 1024L)} MB"
            maxBytes >= 1024L && maxBytes % 1024L == 0L -> "${maxBytes / 1024L} KB"
            else -> "$maxBytes 字节"
        }
        return "${label}大小超过上限（$sizeText）"
    }

    private class BoundedInputStream(
        private val delegate: InputStream,
        private val maxBytes: Long,
        private val label: String,
        private val closeDelegate: Boolean,
    ) : InputStream() {
        private var total: Long = 0L

        override fun read(): Int {
            val b = delegate.read()
            if (b != -1) {
                total++
                if (total > maxBytes) {
                    throw PayloadTooLargeException(maxBytes, limitExceededMessage(maxBytes, label))
                }
            }
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val count = delegate.read(b, off, len)
            if (count > 0) {
                total += count
                if (total > maxBytes) {
                    throw PayloadTooLargeException(maxBytes, limitExceededMessage(maxBytes, label))
                }
            }
            return count
        }

        override fun close() {
            if (closeDelegate) delegate.close()
        }
    }
}

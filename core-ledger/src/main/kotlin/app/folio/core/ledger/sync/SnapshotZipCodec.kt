package app.folio.core.ledger.sync

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object SnapshotZipCodec {
    const val ENTRY_NAME = "snapshot.json"
    private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    fun packPlainZip(jsonBytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(jsonBytes.size / 2 + 128)
        ZipOutputStream(out).use { zos ->
            zos.setLevel(Deflater.DEFAULT_COMPRESSION)
            val entry = ZipEntry(ENTRY_NAME)
            zos.putNextEntry(entry)
            zos.write(jsonBytes)
            zos.closeEntry()
        }
        return out.toByteArray()
    }

    fun unpackToJsonBytes(rawBytes: ByteArray): ByteArray {
        require(rawBytes.isNotEmpty()) { "云端快照内容为空" }
        if (!looksLikeZip(rawBytes)) return rawBytes

        ZipInputStream(ByteArrayInputStream(rawBytes)).use { zis ->
            var fallback: ByteArray? = null
            while (true) {
                val entry = zis.nextEntry ?: break
                if (!entry.isDirectory) {
                    val name = entry.name.lowercase()
                    val data = zis.readBytes()
                    if (name == ENTRY_NAME || name.endsWith("/$ENTRY_NAME")) {
                        return data
                    }
                    if (fallback == null && name.endsWith(".json")) {
                        fallback = data
                    }
                }
                zis.closeEntry()
            }
            return fallback ?: throw IllegalArgumentException("ZIP 快照中未找到 snapshot.json")
        }
    }

    fun looksLikeZip(bytes: ByteArray): Boolean =
        bytes.size >= ZIP_MAGIC.size &&
            bytes[0] == ZIP_MAGIC[0] && bytes[1] == ZIP_MAGIC[1] &&
            bytes[2] == ZIP_MAGIC[2] && bytes[3] == ZIP_MAGIC[3]
}

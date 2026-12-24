package app.folio.ui.settings

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream

internal const val MAX_BACKUP_FILE_BYTES: Long = 64L * 1024L * 1024L
internal const val MAX_BILL_IMPORT_BYTES: Long = 32L * 1024L * 1024L

internal fun queryDisplayName(context: Context, uri: Uri, fallback: String = "bill_import"): String {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) cursor.getString(idx)?.takeIf { it.isNotBlank() }?.let { return it }
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: fallback
}

internal fun readUriBytesLimited(context: Context, uri: Uri, maxBytes: Long): ByteArray {
    queryDeclaredSize(context, uri)?.let { declared ->
        require(declared <= maxBytes) { sizeLimitMessage(maxBytes) }
    }
    val input = context.contentResolver.openInputStream(uri) ?: error("无法读取所选文件")
    return input.use { it.readBytesLimited(maxBytes) }
}

internal suspend fun writeUriBytes(context: Context, uri: Uri, bytes: ByteArray) {
    withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("无法写入目标文件")
    }
}

private fun queryDeclaredSize(context: Context, uri: Uri): Long? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx).takeIf { it >= 0L } else null
        } else {
            null
        }
    }
}.getOrNull()

private fun InputStream.readBytesLimited(maxBytes: Long): ByteArray {
    val out = ByteArrayOutputStream(minOf(maxBytes, 64L * 1024L).toInt())
    val buffer = ByteArray(32 * 1024)
    var total = 0L
    while (true) {
        val read = read(buffer)
        if (read == -1) break
        if (read == 0) continue
        total += read
        if (total > maxBytes) error(sizeLimitMessage(maxBytes))
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}

private fun sizeLimitMessage(maxBytes: Long): String =
    "文件大小超过上限（${maxBytes / (1024L * 1024L)} MB），请压缩或拆分后再导入"

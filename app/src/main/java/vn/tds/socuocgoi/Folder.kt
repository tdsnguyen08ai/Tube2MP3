package vn.tds.socuocgoi

import android.content.ContentResolver
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.File

/** Đọc thư mục ghi âm mà người dùng đã chọn. Chỉ đọc, trừ delete() khi người dùng xác nhận. */
object Folder {
    private val AUDIO = setOf("m4a", "mp3", "amr", "3gp", "3gpp", "wav", "ogg", "aac", "opus", "mp4", "awb")
    private const val DEPTH = 4

    /** Nơi các hãng thường lưu, để mở sẵn đúng chỗ khi chọn thư mục. */
    fun guess(): Uri {
        val maker = Build.MANUFACTURER.lowercase()
        val path = when {
            "xiaomi" in maker || "redmi" in maker || "poco" in maker -> "MIUI/sound_recorder/call_rec"
            "oppo" in maker || "realme" in maker || "oneplus" in maker -> "Music/Recordings/Call Recordings"
            else -> "Recordings/Call"
        }
        return DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:$path")
    }

    fun label(tree: Uri): String =
        DocumentsContract.getTreeDocumentId(tree).substringAfter(':').ifBlank { "Bộ nhớ trong" }

    /** @throws SecurityException nếu quyền đọc thư mục đã bị thu hồi. */
    fun list(resolver: ContentResolver, tree: Uri): List<Found> {
        val found = mutableListOf<Found>()
        fun walk(documentId: String, depth: Int) {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)
            val columns = arrayOf(
                Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
                Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED
            )
            val cursor = resolver.query(children, columns, null, null, null)
                ?: throw SecurityException("no access")
            cursor.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    val name = c.getString(1).orEmpty()
                    val mime = c.getString(2).orEmpty()
                    if (mime == Document.MIME_TYPE_DIR) {
                        if (depth < DEPTH && !name.startsWith(".")) walk(id, depth + 1)
                    } else if (mime.startsWith("audio/") || name.substringAfterLast('.', "").lowercase() in AUDIO) {
                        found += Found(
                            DocumentsContract.buildDocumentUriUsingTree(tree, id).toString(),
                            name, c.getLong(3), c.getLong(4)
                        )
                    }
                }
            }
        }
        walk(DocumentsContract.getTreeDocumentId(tree), 0)
        // File vừa đổi trong vài giây qua có thể vẫn đang được ghi; để lần quét sau.
        val settled = System.currentTimeMillis() - 5000
        return found.filter { it.size > 0 && it.modified < settled }
    }

    fun duration(context: Context, uri: String): Long {
        val reader = MediaMetadataRetriever()
        return try {
            reader.setDataSource(context, Uri.parse(uri))
            reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
        } catch (e: Exception) {
            0
        } finally {
            runCatching { reader.release() }
        }
    }

    fun delete(context: Context, rec: Rec): Boolean = runCatching {
        if (rec.own) File(Uri.parse(rec.uri).path!!).let { it.delete() || !it.exists() }
        else DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(rec.uri))
    }.getOrDefault(false)
}

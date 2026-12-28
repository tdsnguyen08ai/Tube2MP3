package vn.tds.tube2mp3

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume

data class Track(
    val uri: Uri,
    val name: String,
    val artist: String,
    val seconds: Long,
    val bytes: Long,
    val path: String?
) {
    /** Dùng để nhớ bài nào đã lên Drive. */
    val key get() = "$name|$bytes"
}

/** Lưu, liệt kê và xóa MP3 trong Music/Tube2MP3. */
@Suppress("DEPRECATION")
object Library {
    private const val FOLDER = "Tube2MP3"
    private val scoped get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    private fun legacyDir() = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), FOLDER
    )

    suspend fun save(context: Context, source: File, title: String): Uri? {
        val name = Text.safeFileName(title)
        return if (scoped) saveScoped(context, source, name) else saveLegacy(context, source, name)
    }

    private fun saveScoped(
        context: Context,
        source: File,
        name: String,
        folder: String = "${Environment.DIRECTORY_MUSIC}/$FOLDER"
    ): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.mp3")
            put(MediaStore.MediaColumns.MIME_TYPE, "audio/mpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: throw IOException("insert failed")
        try {
            val output = resolver.openOutputStream(uri) ?: throw IOException("open failed")
            output.use { out -> source.inputStream().use { it.copyTo(out) } }
            val publish = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, publish, null, null)
            return uri
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    private suspend fun saveLegacy(
        context: Context,
        source: File,
        name: String,
        dir: File = legacyDir()
    ): Uri? {
        if (!dir.exists() && !dir.mkdirs()) throw UserError("App chưa có quyền lưu file vào máy.")
        var target = File(dir, "$name.mp3")
        var n = 1
        while (target.exists()) target = File(dir, "$name (${n++}).mp3")
        try {
            source.copyTo(target)
        } catch (e: Exception) {
            target.delete()
            throw e
        }
        return suspendCancellableCoroutine { done ->
            MediaScannerConnection.scanFile(
                context, arrayOf(target.absolutePath), arrayOf("audio/mpeg")
            ) { _, uri -> if (done.isActive) done.resume(uri) }
        }
    }

    /** Thêm một bản vào thư mục nhạc chuông để chọn được trong Cài đặt của máy. */
    suspend fun saveRingtone(context: Context, source: File, title: String) {
        val name = Text.safeFileName(title)
        if (scoped) {
            saveScoped(context, source, name, Environment.DIRECTORY_RINGTONES)
        } else {
            saveLegacy(
                context, source, name,
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_RINGTONES)
            )
        }
    }

    fun list(context: Context): List<Track> {
        val column = if (scoped) MediaStore.MediaColumns.RELATIVE_PATH else MediaStore.MediaColumns.DATA
        val pattern = if (scoped) "${Environment.DIRECTORY_MUSIC}/$FOLDER/%" else "${legacyDir().absolutePath}/%"
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.Audio.Media.DURATION,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATA,
            MediaStore.Audio.Media.ARTIST
        )
        val base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val tracks = mutableListOf<Track>()
        context.contentResolver.query(
            base, projection, "$column LIKE ?", arrayOf(pattern),
            "${MediaStore.MediaColumns.DATE_ADDED} DESC"
        )?.use { c ->
            while (c.moveToNext()) {
                tracks += Track(
                    uri = ContentUris.withAppendedId(base, c.getLong(0)),
                    name = c.getString(1).orEmpty().removeSuffix(".mp3"),
                    artist = c.getString(5).orEmpty().takeIf { it != MediaStore.UNKNOWN_STRING }.orEmpty(),
                    seconds = c.getLong(2) / 1000,
                    bytes = c.getLong(3),
                    path = c.getString(4)
                )
            }
        }
        return tracks
    }

    fun delete(context: Context, track: Track) {
        context.contentResolver.delete(track.uri, null, null)
        if (!scoped) track.path?.let { File(it).delete() }
    }
}

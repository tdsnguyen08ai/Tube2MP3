package vn.tds.socuocgoi

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Các lệnh gọi Google Drive mà app cần. host đổi được để test với máy chủ giả. */
class DriveApi(private val token: String, host: String = "https://www.googleapis.com") {
    class Rejected(val status: Int, val body: String) : IOException("HTTP $status")

    private val api = "$host/drive/v3"
    private val uploads = "$host/upload/drive/v3"

    fun email(): String? = JSONObject(read(open("$api/about?fields=user(emailAddress)")))
        .optJSONObject("user")?.optString("emailAddress")?.ifBlank { null }

    fun folder(): String =
        find("name='$FOLDER' and mimeType='$FOLDER_TYPE' and trashed=false").firstOrNull()
            ?: create(JSONObject().put("name", FOLDER).put("mimeType", FOLDER_TYPE))

    /** @return mã file trên Drive. */
    fun upload(folder: String, name: String, input: InputStream, size: Long): String {
        val start = open("$uploads/files?uploadType=resumable&fields=id", "POST")
        start.setRequestProperty("X-Upload-Content-Length", size.toString())
        send(start, JSONObject().put("name", name).put("parents", JSONArray().put(folder)).toString())
        read(start)
        val put = open(start.getHeaderField("Location") ?: throw IOException("no upload session"), "PUT")
        put.doOutput = true
        put.setFixedLengthStreamingMode(size)
        put.setRequestProperty("Content-Type", "application/octet-stream")
        put.outputStream.use { input.copyTo(it) }
        return JSONObject(read(put)).getString("id")
    }

    fun download(id: String, target: File) {
        val connection = open("$api/files/$id?alt=media")
        if (connection.responseCode !in 200..299) read(connection)
        val part = File(target.path + ".part")
        connection.inputStream.use { from -> part.outputStream().use { from.copyTo(it) } }
        if (!part.renameTo(target)) throw IOException("rename failed")
    }

    /** Sổ đang nằm trên Drive. */
    fun readBook(folder: String): Book {
        val id = bookFile(folder) ?: return Book()
        val text = read(open("$api/files/$id?alt=media"))
        return if (text.isBlank()) Book() else Book.fromJson(text)
    }

    fun writeBook(folder: String, book: Book) {
        val id = bookFile(folder) ?: create(
            JSONObject().put("name", BOOK).put("mimeType", "application/json").put("parents", JSONArray().put(folder))
        )
        // HttpURLConnection không gửi PATCH được trên mọi máy, nên gửi POST kèm tên lệnh thật.
        val write = open("$uploads/files/$id?uploadType=media&fields=id", "POST")
        write.setRequestProperty("X-HTTP-Method-Override", "PATCH")
        send(write, book.toJson())
        read(write)
    }

    private fun bookFile(folder: String) = find("name='$BOOK' and '$folder' in parents and trashed=false").firstOrNull()

    private fun find(query: String): List<String> {
        val q = URLEncoder.encode(query, "UTF-8")
        val files = JSONObject(read(open("$api/files?orderBy=createdTime&fields=files(id)&q=$q")))
            .optJSONArray("files") ?: return emptyList()
        return (0 until files.length()).map { files.getJSONObject(it).getString("id") }
    }

    private fun create(metadata: JSONObject): String {
        val connection = open("$api/files?fields=id", "POST")
        send(connection, metadata.toString())
        return JSONObject(read(connection)).getString("id")
    }

    private fun open(url: String, method: String = "GET") = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = method
        connectTimeout = 20_000
        readTimeout = 60_000
        setRequestProperty("Authorization", "Bearer $token")
    }

    private fun send(connection: HttpURLConnection, body: String) {
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        connection.outputStream.use { it.write(body.toByteArray()) }
    }

    private fun read(connection: HttpURLConnection): String {
        val status = connection.responseCode
        if (status in 200..299) return connection.inputStream.bufferedReader().use { it.readText() }
        throw Rejected(status, connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty())
    }

    companion object {
        const val FOLDER = "So cuoc goi"
        const val BOOK = "so-cuoc-goi.json"
        private const val FOLDER_TYPE = "application/vnd.google-apps.folder"

        /** Sổ ghi lên Drive: bản máy này được ưu tiên, nhưng giữ các mục chỉ còn trên Drive. */
        fun forDrive(local: Book, remote: Book): Book {
            val mine = local.recs.filter { it.driveId.isNotEmpty() }
            val ids = mine.mapTo(HashSet()) { it.driveId }
            return Book(mine + remote.recs.filter { it.driveId.isNotEmpty() && it.driveId !in ids })
        }

        /** Các mục trên Drive mà máy này chưa có. */
        fun toRestore(local: Book, remote: Book): List<Rec> {
            val ids = local.recs.mapTo(HashSet()) { it.driveId }
            val files = local.recs.mapTo(HashSet()) { it.fileName to it.size }
            return remote.recs.filter {
                it.driveId.isNotEmpty() && it.driveId !in ids && (it.fileName to it.size) !in files
            }
        }

        /** File gốc đã có trên máy mới nhưng chưa có ghi chú: lấy ghi chú từ Drive về. */
        fun withRemoteNotes(local: Book, remote: Book): Book {
            val byFile = remote.recs.associateBy { it.fileName to it.size }
            return local.copy(recs = local.recs.map { rec ->
                val r = byFile[rec.fileName to rec.size]
                if (r == null || rec.driveId.isNotEmpty()) rec
                else if (rec.note.isEmpty() && rec.tags.isEmpty() && rec.marks.isEmpty() && !rec.important) rec.copy(
                    name = r.name, number = r.number, time = r.time, note = r.note,
                    tags = r.tags, marks = r.marks, important = r.important, driveId = r.driveId
                )
                else rec.copy(driveId = r.driveId)
            })
        }
    }
}

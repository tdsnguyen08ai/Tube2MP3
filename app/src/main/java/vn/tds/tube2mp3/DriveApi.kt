package vn.tds.tube2mp3

import org.json.JSONArray
import org.json.JSONObject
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

    /** Thư mục Tube2MP3 trên Drive, chưa có thì tạo. */
    fun folder(): String =
        find("name='Tube2MP3' and mimeType='$FOLDER_TYPE' and trashed=false").firstOrNull()
            ?: create(JSONObject().put("name", "Tube2MP3").put("mimeType", FOLDER_TYPE))

    fun upload(folder: String, name: String, input: InputStream, size: Long) {
        val start = open("$uploads/files?uploadType=resumable&fields=id", "POST")
        start.setRequestProperty("X-Upload-Content-Type", "audio/mpeg")
        start.setRequestProperty("X-Upload-Content-Length", size.toString())
        send(start, JSONObject().put("name", name).put("parents", JSONArray().put(folder)).toString())
        read(start)
        val put = open(start.getHeaderField("Location") ?: throw IOException("no upload session"), "PUT")
        put.doOutput = true
        put.setFixedLengthStreamingMode(size)
        put.setRequestProperty("Content-Type", "audio/mpeg")
        put.outputStream.use { input.copyTo(it) }
        read(put)
    }

    /** Lấy bản trên Drive, gộp với máy này bằng exchange, rồi ghi lại nếu có gì khác. */
    fun sync(exchange: (Doc) -> Doc) {
        val folder = folder()
        val files = find("name='$SYNC_FILE' and '$folder' in parents and trashed=false")
        // Hai máy đăng nhập cùng lúc có thể tạo hai file; đọc cả hai, ghi vào file cũ nhất.
        val docs = files.map { id ->
            val text = read(open("$api/files/$id?alt=media"))
            if (text.isBlank()) emptyMap() else SyncDoc.fromJson(text)
        }
        val now = System.currentTimeMillis()
        val merged = exchange(docs.fold(emptyMap()) { a, b -> SyncDoc.merge(a, b, now) })
        if (docs.firstOrNull() == merged) return
        val id = files.firstOrNull() ?: create(
            JSONObject().put("name", SYNC_FILE).put("mimeType", "application/json")
                .put("parents", JSONArray().put(folder))
        )
        // HttpURLConnection không gửi PATCH được trên mọi máy, nên gửi POST kèm tên lệnh thật.
        val write = open("$uploads/files/$id?uploadType=media&fields=id", "POST")
        write.setRequestProperty("X-HTTP-Method-Override", "PATCH")
        send(write, SyncDoc.toJson(merged))
        read(write)
    }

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

    private fun open(url: String, method: String = "GET") =
        (URL(url).openConnection() as HttpURLConnection).apply {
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

    private companion object {
        const val SYNC_FILE = "Tube2MP3-dong-bo.json"
        const val FOLDER_TYPE = "application/vnd.google-apps.folder"
    }
}

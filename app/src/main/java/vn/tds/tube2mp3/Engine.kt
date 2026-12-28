package vn.tds.tube2mp3

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.UUID

data class Video(
    val id: String,
    val title: String,
    val channel: String,
    val seconds: Long,
    val views: Long = -1,
    val live: Boolean = false,
    val description: String = ""
) {
    val thumbnail get() = "https://i.ytimg.com/vi/$id/hqdefault.jpg"

    companion object {
        private val ID = Regex("[A-Za-z0-9_-]{11}")

        /** Đọc một video từ JSON của yt-dlp; null nếu không phải video xem được. */
        fun from(json: JSONObject): Video? {
            // optString trả về chữ "null" khi giá trị là null, nên phải kiểm tra trước.
            fun text(key: String) = if (json.isNull(key)) "" else json.optString(key)
            val id = text("id")
            if (!ID.matches(id)) return null
            val title = text("title")
            if (title == "[Private video]" || title == "[Deleted video]") return null
            val status = text("live_status")
            return Video(
                id = id,
                title = title.ifBlank { "Không có tên" },
                channel = text("channel").ifBlank { text("uploader") },
                seconds = json.optDouble("duration", 0.0).let { if (it.isNaN()) 0L else it.toLong() },
                views = if (json.isNull("view_count")) -1 else json.optLong("view_count", -1),
                live = status == "is_live" || status == "is_upcoming" || json.optBoolean("is_live"),
                description = text("description")
            )
        }

        /** yt-dlp in mỗi video một dòng JSON; bỏ qua dòng hỏng thay vì hỏng cả danh sách. */
        fun lines(output: String): List<Video> = output.lineSequence()
            .filter { it.startsWith("{") }
            .mapNotNull { line -> runCatching { from(JSONObject(line)) }.getOrNull() }
            .distinctBy { it.id }
            .toList()
    }
}

/** Lỗi đã có sẵn câu tiếng Việt để hiện cho người dùng. */
class UserError(message: String) : Exception(message)

/** Như runCatching nhưng không nuốt lệnh hủy của coroutine. */
suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}

fun Throwable.friendly(): String = (this as? UserError)?.message ?: Text.friendlyError(toString())

/**
 * Bọc yt-dlp + FFmpeg. Nhiều việc chạy song song được (vừa tải vừa tìm),
 * riêng cập nhật bộ tải thì phải chờ lúc không có việc nào.
 */
object Engine {
    private const val DAY = 24 * 60 * 60 * 1000L
    private const val PERMITS = 4
    private lateinit var app: Context
    private val gate = Semaphore(PERMITS)
    private var ready = false
    private val prefs get() = app.getSharedPreferences("engine", Context.MODE_PRIVATE)

    fun attach(context: Context) { app = context.applicationContext }

    fun version(): String? = YoutubeDL.version(app)

    @Synchronized
    private fun prepare() {
        if (ready) return
        YoutubeDL.init(app)
        FFmpeg.init(app)
        ready = true
    }

    /** Chạy khi không có việc nào khác; trả về null nếu đang bận. */
    private suspend fun <T : Any> alone(block: suspend () -> T): T? {
        var taken = 0
        try {
            while (taken < PERMITS && gate.tryAcquire()) taken++
            return if (taken == PERMITS) block() else null
        } finally {
            repeat(taken) { gate.release() }
        }
    }

    /** Tự cập nhật tối đa một lần mỗi ngày; lỗi thì bỏ qua và dùng bản đang có. */
    suspend fun autoUpdate() = withContext(Dispatchers.IO) {
        alone {
            prepare()
            val now = System.currentTimeMillis()
            if (now - prefs.getLong("updated", 0) > DAY) {
                runCatching { YoutubeDL.updateYoutubeDL(app, YoutubeDL.UpdateChannel.STABLE) }
                    .onSuccess { prefs.edit().putLong("updated", now).apply() }
            }
        }
        Unit
    }

    /** @return true nếu vừa cài bản mới, false nếu đang là bản mới nhất. */
    suspend fun update(): Boolean = withContext(Dispatchers.IO) {
        alone {
            prepare()
            val status = YoutubeDL.updateYoutubeDL(app, YoutubeDL.UpdateChannel.STABLE)
            prefs.edit().putLong("updated", System.currentTimeMillis()).apply()
            status == YoutubeDL.UpdateStatus.DONE
        } ?: throw UserError("Bộ tải đang bận, hãy thử lại sau")
    }

    /** Chạy yt-dlp lấy chữ; hủy coroutine thì tắt luôn tiến trình. */
    private suspend fun output(request: YoutubeDLRequest): String = gate.withPermit {
        val id = UUID.randomUUID().toString()
        coroutineScope {
            val work = async(Dispatchers.IO) {
                prepare()
                YoutubeDL.execute(request, id, null).out
            }
            try {
                work.await()
            } catch (e: CancellationException) {
                withContext(NonCancellable + Dispatchers.IO) { YoutubeDL.destroyProcessById(id) }
                throw e
            }
        }
    }

    suspend fun info(id: String): Video {
        val request = YoutubeDLRequest(Text.watchUrl(id))
            .addOption("--dump-json")
            .addOption("--no-playlist")
            .addOption("--socket-timeout", 20)
        return Video.lines(output(request)).firstOrNull()
            ?: throw UserError("Không đọc được thông tin video này.")
    }

    /** Tìm video, lấy kết quả từ vị trí first đến last (tính từ 1). */
    suspend fun search(query: String, first: Int, last: Int): List<Video> =
        flat("ytsearch$last:$query", first, last)

    /** Video liên quan, lấy từ danh sách Mix mà YouTube tạo cho video đó. */
    suspend fun related(video: Video): List<Video> {
        val mix = attempt { flat("${Text.watchUrl(video.id)}&list=RD${video.id}", 1, 25) }
        val found = mix.getOrDefault(emptyList()).filter { it.id != video.id }
        if (found.isNotEmpty() || video.title.isBlank()) return found
        return search(video.title, 1, 15).filter { it.id != video.id }
    }

    private suspend fun flat(target: String, first: Int, last: Int): List<Video> = Video.lines(
        output(
            YoutubeDLRequest(target)
                .addOption("--flat-playlist")
                .addOption("--yes-playlist")
                .addOption("--dump-json")
                .addOption("--playlist-items", "$first:$last")
                .addOption("--socket-timeout", 20)
        )
    )

    /** Cắt một đoạn MP3 thành file mới. */
    suspend fun cut(input: File, output: File, startMs: Long, endMs: Long, title: String, artist: String) =
        withContext(Dispatchers.IO) {
            prepare()
            val packages = File(app.noBackupFilesDir, "youtubedl-android/packages")
            fun seconds(ms: Long) = String.format(Locale.US, "%.3f", ms / 1000.0)
            val process = ProcessBuilder(
                File(app.applicationInfo.nativeLibraryDir, "libffmpeg.so").absolutePath,
                "-hide_banner", "-nostdin", "-y",
                "-ss", seconds(startMs), "-t", seconds(endMs - startMs),
                "-i", input.absolutePath,
                "-map", "0:a:0", "-c:a", "libmp3lame", "-b:a", "192k",
                "-metadata", "title=$title", "-metadata", "artist=$artist",
                output.absolutePath
            ).redirectErrorStream(true).apply {
                environment()["LD_LIBRARY_PATH"] =
                    listOf("python", "ffmpeg").joinToString(":") { "$packages/$it/usr/lib" }
                environment()["TMPDIR"] = app.cacheDir.absolutePath
            }.start()
            val log = process.inputStream.bufferedReader().use { it.readText() }
            if (process.waitFor() != 0 || output.length() == 0L) throw IOException(log.takeLast(500))
        }

    /** Tải và chuyển sang MP3 trong thư mục tạm. onLine nhận (phần trăm, dòng log). */
    suspend fun mp3(
        video: Video,
        kbps: Int,
        dir: File,
        processId: String,
        isCancelled: () -> Boolean,
        onLine: (Float, String) -> Unit
    ): File = withContext(Dispatchers.IO) {
        gate.withPermit {
            prepare()
            if (isCancelled()) throw YoutubeDL.CanceledException()
            val request = YoutubeDLRequest(Text.watchUrl(video.id))
                .addOption("--no-playlist")
                .addOption("--no-mtime")
                .addOption("--newline")
                .addOption("--socket-timeout", 20)
                .addOption("-f", "bestaudio/best")
                .addOption("-x")
                .addOption("--audio-format", "mp3")
                .addOption("--audio-quality", "${kbps}K")
                .addOption("--embed-metadata")
                .addOption("--embed-thumbnail")
                .addOption("--convert-thumbnails", "jpg")
                .addOption("-o", File(dir, "audio.%(ext)s").absolutePath)
            val result = File(dir, "audio.mp3")
            if (BuildConfig.SMOKE) return@withPermit sample(result, isCancelled)
            try {
                YoutubeDL.execute(request, processId, { percent: Float, _: Long, line: String ->
                    onLine(percent, line)
                })
            } catch (e: YoutubeDL.CanceledException) {
                throw e
            } catch (e: Exception) {
                // Chỉ hỏng bước gắn ảnh bìa thì vẫn giữ file nhạc đã chuyển xong.
                val coverOnly = e.message.orEmpty().lowercase().let {
                    "thumbnail" in it && "postprocessing" in it
                }
                if (isCancelled() || !coverOnly || result.length() == 0L) throw e
            }
            if (result.length() == 0L) throw UserError("Không tạo được file MP3. Hãy thử lại.")
            result
        }
    }

    /** Chỉ có trong bản chạy thử trên GitHub, nơi YouTube chặn tải: giả một lượt tải 20 giây. */
    private fun sample(result: File, isCancelled: () -> Boolean): File {
        repeat(20) {
            if (isCancelled()) throw YoutubeDL.CanceledException()
            Thread.sleep(1000)
        }
        app.assets.open("smoke.mp3").use { from -> result.outputStream().use { from.copyTo(it) } }
        return result
    }

    fun cancel(processId: String) { YoutubeDL.destroyProcessById(processId) }
}

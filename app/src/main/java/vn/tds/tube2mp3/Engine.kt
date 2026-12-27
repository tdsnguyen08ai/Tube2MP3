package vn.tds.tube2mp3

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

data class Video(
    val id: String,
    val title: String,
    val channel: String,
    val seconds: Long
) {
    val thumbnail get() = "https://i.ytimg.com/vi/$id/hqdefault.jpg"
}

/** Lỗi đã có sẵn câu tiếng Việt để hiện cho người dùng. */
class UserError(message: String) : Exception(message)

/** Bọc yt-dlp + FFmpeg. Mutex bảo đảm mỗi lúc chỉ chạy một việc. */
object Engine {
    private const val DAY = 24 * 60 * 60 * 1000L
    private const val INFO_PROCESS = "info"
    private lateinit var app: Context
    private val lock = Mutex()
    private var ready = false
    private val prefs get() = app.getSharedPreferences("engine", Context.MODE_PRIVATE)

    fun attach(context: Context) { app = context.applicationContext }

    fun version(): String? = YoutubeDL.version(app)

    private fun prepare() {
        if (ready) return
        YoutubeDL.init(app)
        FFmpeg.init(app)
        ready = true
    }

    /** Tự cập nhật tối đa một lần mỗi ngày; lỗi thì bỏ qua và dùng bản đang có. */
    suspend fun autoUpdate() = withContext(Dispatchers.IO) {
        lock.withLock {
            prepare()
            val now = System.currentTimeMillis()
            if (now - prefs.getLong("updated", 0) > DAY) {
                runCatching { YoutubeDL.updateYoutubeDL(app, YoutubeDL.UpdateChannel.STABLE) }
                    .onSuccess { prefs.edit().putLong("updated", now).apply() }
            }
        }
    }

    /** @return true nếu vừa cài bản mới, false nếu đang là bản mới nhất. */
    suspend fun update(): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            prepare()
            val status = YoutubeDL.updateYoutubeDL(app, YoutubeDL.UpdateChannel.STABLE)
            prefs.edit().putLong("updated", System.currentTimeMillis()).apply()
            status == YoutubeDL.UpdateStatus.DONE
        }
    }

    suspend fun info(id: String): Video = withContext(Dispatchers.IO) {
        lock.withLock {
            prepare()
            val request = YoutubeDLRequest(Text.watchUrl(id))
                .addOption("--dump-json")
                .addOption("--no-playlist")
                .addOption("--socket-timeout", 20)
            val json = JSONObject(YoutubeDL.execute(request, INFO_PROCESS, null).out.trim())
            if (json.optBoolean("is_live")) {
                throw UserError("Video đang phát trực tiếp nên chưa tải được.")
            }
            Video(
                id = id,
                title = json.optString("title", "Không có tên"),
                channel = json.optString("channel", json.optString("uploader", "")),
                seconds = json.optDouble("duration", 0.0).let { if (it.isNaN()) 0L else it.toLong() }
            )
        }
    }

    fun cancelInfo() { YoutubeDL.destroyProcessById(INFO_PROCESS) }

    /** Tải và chuyển sang MP3 trong thư mục tạm. onLine nhận (phần trăm, dòng log). */
    suspend fun mp3(
        video: Video,
        kbps: Int,
        dir: File,
        processId: String,
        isCancelled: () -> Boolean,
        onLine: (Float, String) -> Unit
    ): File = withContext(Dispatchers.IO) {
        lock.withLock {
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

    fun cancel(processId: String) { YoutubeDL.destroyProcessById(processId) }
}

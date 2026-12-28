package vn.tds.tube2mp3

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID
import kotlin.concurrent.thread

sealed interface Status {
    data object Waiting : Status
    data class Running(val percent: Int?, val step: String) : Status
    data object Done : Status
    data class Failed(val message: String) : Status
}

data class Download(val video: Video, val kbps: Int, val status: Status) {
    val active get() = status is Status.Waiting || status is Status.Running
}

/** Hàng chờ tải. DownloadService lấy từng bài ra xử lý. */
object Downloads {
    class Current(val videoId: String) {
        val processId = UUID.randomUUID().toString()
        @Volatile var cancelled = false
    }

    private val _items = MutableStateFlow<List<Download>>(emptyList())
    val items = _items.asStateFlow()
    @Volatile private var current: Current? = null

    val hasWaiting get() = _items.value.any { it.status is Status.Waiting }

    fun add(context: Context, video: Video, kbps: Int) {
        if (_items.value.any { it.video.id == video.id && it.active }) return
        _items.update { list ->
            list.filterNot { it.video.id == video.id } + Download(video, kbps, Status.Waiting)
        }
        runCatching {
            ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
        }.onFailure { set(video.id, Status.Failed("Android không cho chạy nền lúc này. Hãy thử lại.")) }
    }

    /** Lấy bài chờ lâu nhất và đánh dấu đang tải. */
    @Synchronized
    fun next(): Pair<Download, Current>? {
        val item = _items.value.firstOrNull { it.status is Status.Waiting } ?: return null
        val job = Current(item.video.id)
        current = job
        set(item.video.id, Status.Running(null, "Đang chuẩn bị"))
        return item to job
    }

    fun set(id: String, status: Status) = _items.update { list ->
        list.map { if (it.video.id == id) it.copy(status = status) else it }
    }

    @Synchronized
    fun finish(job: Current, status: Status?) {
        if (current === job) current = null
        if (status == null) remove(job.videoId) else set(job.videoId, status)
    }

    @Synchronized
    fun cancel(id: String) {
        val job = current
        if (job != null && job.videoId == id) {
            job.cancelled = true
            // Dừng tiến trình có thể mất chút thời gian, không làm trên luồng giao diện.
            thread { Engine.cancel(job.processId) }
        } else {
            remove(id)
        }
    }

    fun cancelCurrent() { current?.let { cancel(it.videoId) } }

    /** Android buộc dừng: báo lỗi các bài chưa xong để người dùng bấm thử lại. */
    fun failRemaining(message: String) = _items.update { list ->
        list.map { if (it.active) it.copy(status = Status.Failed(message)) else it }
    }

    fun remove(id: String) = _items.update { list -> list.filterNot { it.video.id == id } }

    fun clearFinished() = _items.update { list -> list.filter { it.active } }
}

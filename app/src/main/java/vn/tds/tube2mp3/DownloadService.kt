package vn.tds.tube2mp3

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import kotlin.concurrent.thread

sealed interface Job {
    data object Idle : Job
    data class Running(val video: Video, val percent: Int?, val step: String) : Job
    data class Done(val video: Video) : Job
    data class Failed(val video: Video, val message: String) : Job
}

/** Tải trong nền: tắt màn hình hoặc chuyển app khác vẫn chạy tiếp. */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var wakeLock: PowerManager.WakeLock? = null
    @Volatile private var processId: String? = null
    @Volatile private var cancelled = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            cancelJob()
            if (processId == null) {
                _state.value = Job.Idle
                stopSelf()
            }
            return START_NOT_STICKY
        }
        val videoId = intent?.getStringExtra("id")
        if (intent == null || videoId == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        val video = Video(
            videoId,
            intent.getStringExtra("title").orEmpty(),
            intent.getStringExtra("channel").orEmpty(),
            intent.getLongExtra("seconds", 0)
        )
        ServiceCompat.startForeground(
            this, NOTIFY_PROGRESS, progressNotification(video.title, null, "Đang chuẩn bị"),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
        if (processId == null) {
            processId = UUID.randomUUID().toString()
            cancelled = false
            val kbps = intent.getIntExtra("kbps", 192)
            scope.launch { run(video, kbps) }
        }
        return START_NOT_STICKY
    }

    private suspend fun run(video: Video, kbps: Int) {
        val id = processId ?: return
        val root = File(cacheDir, "jobs")
        val dir = File(root, id)
        acquireWakeLock()
        try {
            root.deleteRecursively()
            if (!dir.mkdirs()) throw UserError("Không tạo được thư mục tạm. Hãy kiểm tra bộ nhớ máy.")
            report(video, null, "Đang chuẩn bị")
            var lastPercent = -1
            var converting = false
            val file = Engine.mp3(video, kbps, dir, id, { cancelled }) { percent, line ->
                // Bấm Hủy đúng lúc tiến trình vừa khởi động.
                if (cancelled) Engine.cancel(id)
                when {
                    "[ExtractAudio]" in line -> {
                        converting = true
                        report(video, null, "Đang chuyển sang MP3")
                    }
                    !converting && line.startsWith("[download]") && percent >= 0 -> {
                        val p = percent.toInt().coerceIn(0, 100)
                        if (p != lastPercent) {
                            lastPercent = p
                            report(video, p, "Đang tải")
                        }
                    }
                }
            }
            if (cancelled) throw YoutubeDL.CanceledException()
            report(video, null, "Đang lưu vào máy")
            val saved = Library.save(this, file, video.title)
            val drive = Drive.state.value
            if (saved != null && drive.connected && drive.auto) runCatching {
                val id = ContentUris.parseId(saved)
                Drive.enqueue(Library.list(this).filter { ContentUris.parseId(it.uri) == id })
            }
            _state.value = Job.Done(video)
            finishNotification("Đã lưu vào Music/Tube2MP3", video.title)
        } catch (e: Exception) {
            if (cancelled || e is YoutubeDL.CanceledException) {
                _state.value = Job.Idle
            } else {
                val message = (e as? UserError)?.message ?: Text.friendlyError(e.toString())
                _state.value = Job.Failed(video, message)
                finishNotification("Tải không thành công", message)
            }
        } finally {
            dir.deleteRecursively()
            processId = null
            releaseWakeLock()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun report(video: Video, percent: Int?, step: String) {
        if (cancelled) return
        _state.value = Job.Running(video, percent, step)
        notifySafely(NOTIFY_PROGRESS, progressNotification(video.title, percent, step))
    }

    private fun cancelJob() {
        cancelled = true
        // Dừng tiến trình có thể mất chút thời gian, không làm trên luồng giao diện.
        processId?.let { id -> thread { Engine.cancel(id) } }
    }

    // Android 15+ giới hạn thời gian chạy nền của loại dataSync (6 giờ mỗi ngày).
    override fun onTimeout(startId: Int, fgsType: Int) = cancelJob()

    override fun onDestroy() {
        if (processId != null) {
            cancelJob()
            _state.value = Job.Idle
        }
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }

    private fun acquireWakeLock() {
        val power = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tube2mp3:download")
            .apply { acquire(2 * 60 * 60 * 1000L) }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun progressNotification(title: String, percent: Int?, step: String): Notification {
        val cancel = PendingIntent.getService(
            this, 1, Intent(this, DownloadService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, App.CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_note)
            .setContentTitle(title)
            .setContentText(if (percent == null) step else "$step $percent%")
            .setProgress(100, percent ?: 0, percent == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp())
            .addAction(0, "Hủy", cancel)
            .build()
    }

    private fun finishNotification(title: String, text: String) = notifySafely(
        NOTIFY_DONE,
        NotificationCompat.Builder(this, App.CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_note)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openApp())
            .build()
    )

    @SuppressLint("MissingPermission")
    private fun notifySafely(id: Int, notification: Notification) {
        val manager = NotificationManagerCompat.from(this)
        if (manager.areNotificationsEnabled()) runCatching { manager.notify(id, notification) }
    }

    companion object {
        private const val ACTION_CANCEL = "cancel"
        private const val NOTIFY_PROGRESS = 1
        private const val NOTIFY_DONE = 2
        private val _state = MutableStateFlow<Job>(Job.Idle)
        val state: StateFlow<Job> = _state.asStateFlow()

        fun start(context: Context, video: Video, kbps: Int) {
            if (_state.value is Job.Running) return
            _state.value = Job.Running(video, null, "Đang chuẩn bị")
            val intent = Intent(context, DownloadService::class.java)
                .putExtra("id", video.id)
                .putExtra("title", video.title)
                .putExtra("channel", video.channel)
                .putExtra("seconds", video.seconds)
                .putExtra("kbps", kbps)
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure { _state.value = Job.Failed(video, "Android không cho chạy nền lúc này. Hãy thử lại.") }
        }

        fun cancel(context: Context) {
            runCatching {
                context.startService(Intent(context, DownloadService::class.java).setAction(ACTION_CANCEL))
            }
        }

        fun reset() { if (_state.value !is Job.Running) _state.value = Job.Idle }
    }
}

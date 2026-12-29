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
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Tải lần lượt hàng chờ trong nền: tắt màn hình hoặc chuyển app khác vẫn chạy tiếp. */
class DownloadService : Service() {
    // Vòng lặp chạy trên luồng chính nên không chạy đua với onStartCommand.
    private val scope = MainScope()
    private var wakeLock: PowerManager.WakeLock? = null
    private var working = false
    private var lastStart = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStart = startId
        if (intent?.action == ACTION_CANCEL) {
            Downloads.cancelCurrent()
            if (!working) stopSelf(startId)
            return START_NOT_STICKY
        }
        if (!working) {
            // startForegroundService bắt buộc phải gọi startForeground ngay.
            ServiceCompat.startForeground(
                this, NOTIFY_PROGRESS, progressNotification("Tube2MP3", null, "Đang chuẩn bị"),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
            working = true
            scope.launch { work() }
        }
        return START_NOT_STICKY
    }

    private suspend fun work() {
        withContext(Dispatchers.IO) { File(cacheDir, "jobs").deleteRecursively() }
        while (true) {
            val (item, job) = Downloads.next() ?: break
            acquireWakeLock()
            try {
                withContext(Dispatchers.IO) { process(item, job) }
            } finally {
                releaseWakeLock()
            }
        }
        working = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        // Không dừng nếu vừa có lệnh tải mới đang chờ giao tới.
        stopSelf(lastStart)
    }

    private suspend fun process(item: Download, job: Downloads.Current) {
        val video = item.video
        val dir = File(cacheDir, "jobs/${job.processId}")
        fun report(percent: Int?, step: String) {
            if (job.cancelled) return
            Downloads.set(video.id, Status.Running(percent, step))
            notifySafely(NOTIFY_PROGRESS, progressNotification(video.title, percent, step))
        }
        try {
            if (!dir.mkdirs()) throw UserError("Không tạo được thư mục tạm. Hãy kiểm tra bộ nhớ máy.")
            report(null, "Đang chuẩn bị")
            var lastPercent = -1
            var converting = false
            val file = Engine.mp3(video, item.kbps, dir, job.processId, { job.cancelled }) { percent, line ->
                // Bấm Hủy đúng lúc tiến trình vừa khởi động.
                if (job.cancelled) Engine.cancel(job.processId)
                when {
                    "[ExtractAudio]" in line -> {
                        converting = true
                        report(null, "Đang chuyển sang MP3")
                    }
                    !converting && line.startsWith("[download]") && percent >= 0 -> {
                        val p = percent.toInt().coerceIn(0, 100)
                        if (p != lastPercent) {
                            lastPercent = p
                            report(p, "Đang tải")
                        }
                    }
                }
            }
            if (job.cancelled) throw YoutubeDL.CanceledException()
            report(null, "Đang lưu vào máy")
            val saved = Library.save(this, file, video.title)
            if (saved != null) runCatching { remember(video, ContentUris.parseId(saved)) }
            Downloads.finish(job, Status.Done)
            finishNotification(video, "Đã lưu vào Music/Tube2MP3", video.title)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (job.cancelled || e is YoutubeDL.CanceledException) {
                Downloads.finish(job, null)
            } else {
                Downloads.finish(job, Status.Failed(e.friendly()))
                finishNotification(video, "Tải không thành công", "${video.title}: ${e.friendly()}")
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    /** Nhớ video này đã tải thành bài nào, và đưa lên Drive nếu đã bật tự tải lên. */
    private fun remember(video: Video, mediaId: Long) {
        val track = Library.list(this).find { ContentUris.parseId(it.uri) == mediaId } ?: return
        Store.change { it.downloaded(video.copy(seconds = track.seconds), track.key) }
        val drive = Drive.state.value
        if (drive.connected && drive.auto) Drive.enqueue(listOf(track))
    }

    // Android 15+ giới hạn thời gian chạy nền của loại dataSync (6 giờ mỗi ngày).
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

    override fun onDestroy() {
        if (working) {
            Downloads.cancelCurrent()
            Downloads.failRemaining("Android đã dừng việc tải. Hãy bấm thử lại.")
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
        val waiting = Downloads.items.value.count { it.status is Status.Waiting }
        val text = if (percent == null) step else "$step $percent%"
        return NotificationCompat.Builder(this, App.CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_note)
            .setContentTitle(title)
            .setContentText(if (waiting > 0) "$text · còn $waiting bài chờ" else text)
            .setProgress(100, percent ?: 0, percent == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp())
            .addAction(0, "Hủy bài này", cancel)
            .build()
    }

    private fun finishNotification(video: Video, title: String, text: String) = notifySafely(
        video.id.hashCode() or 0x10000,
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
    }
}

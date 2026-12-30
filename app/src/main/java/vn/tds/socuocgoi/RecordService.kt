package vn.tds.socuocgoi

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

sealed interface Recording {
    data object Idle : Recording
    data class Running(val test: Boolean, val ms: Long, val level: Int, val silenced: Boolean) : Recording
    /** @param recId mục đã lưu vào sổ; null nếu là lần kiểm tra máy. */
    data class Finished(
        val test: Boolean, val verdict: Verdict, val inCall: Boolean, val blocked: Boolean, val recId: String?
    ) : Recording
    data class Failed(val message: String) : Recording
}

/** Ghi bằng micro. Luôn có thông báo cố định trong suốt thời gian ghi. */
class RecordService : Service() {
    private val scope = MainScope()
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var meter = Meter()
    private var started = 0L
    private var test = false
    private var inCall = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            finish()
            return START_NOT_STICKY
        }
        if (recorder != null) return START_NOT_STICKY
        test = intent?.getBooleanExtra("test", false) ?: false
        try {
            ServiceCompat.startForeground(
                this, 1, notification(),
                if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
            )
            begin()
        } catch (e: Exception) {
            release()
            file?.delete()
            _state.value = Recording.Failed("Không mở được micro. Có thể app khác đang dùng, hãy thử lại.")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun begin() {
        val target = if (test) testFile(this)
        else File(Store.recordings, LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".m4a")
        file = target
        meter = Meter()
        inCall = false
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
        recorder = r
        r.setAudioSource(MediaRecorder.AudioSource.MIC)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        r.setAudioChannels(1)
        r.setAudioSamplingRate(44_100)
        r.setAudioEncodingBitRate(96_000)
        r.setOutputFile(target.absolutePath)
        r.setOnErrorListener { _, _, _ -> finish() }
        r.prepare()
        r.start()
        started = SystemClock.elapsedRealtime()
        scope.launch {
            r.maxAmplitude // lần đọc đầu luôn là 0
            while (isActive && recorder === r) {
                delay(200)
                if (recorder !== r) break
                val level = runCatching { r.maxAmplitude }.getOrDefault(0)
                val silenced = Build.VERSION.SDK_INT >= 29 &&
                    runCatching { r.activeRecordingConfiguration?.isClientSilenced }.getOrNull() == true
                if (isInCall(this@RecordService)) inCall = true
                meter.add(level, silenced)
                val ms = SystemClock.elapsedRealtime() - started
                _state.value = Recording.Running(test, ms, level, silenced)
                if (test && ms >= TEST_MS) finish()
            }
        }
    }

    private fun finish() {
        val r = recorder
        val target = file
        if (r == null || target == null) {
            stopSelf()
            return
        }
        recorder = null
        val ms = SystemClock.elapsedRealtime() - started
        val saved = runCatching { r.stop() }.isSuccess && target.length() > 0
        r.release()
        if (!saved) {
            target.delete()
            _state.value = Recording.Failed("Bản ghi quá ngắn nên không lưu được.")
        } else {
            val verdict = meter.verdict()
            val id = if (test) null else {
                val now = System.currentTimeMillis()
                val rec = Rec(
                    id = Rec.newId(), uri = Uri.fromFile(target).toString(), fileName = target.name,
                    size = target.length(), modified = now, time = now - ms, duration = ms,
                    silent = verdict == Verdict.SILENT
                )
                Store.change { it.add(rec) }
                rec.id
            }
            _state.value = Recording.Finished(test, verdict, inCall, meter.everBlocked, id)
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun release() {
        recorder?.release()
        recorder = null
    }

    override fun onDestroy() {
        // Bị Android dừng giữa chừng: vẫn cố lưu phần đã ghi.
        if (recorder != null) finish()
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(): Notification {
        val stop = PendingIntent.getService(
            this, 1, Intent(this, RecordService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, App.CHANNEL)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(if (test) "Đang kiểm tra micro" else "Đang ghi âm")
            .setContentText("Chạm để mở Sổ cuộc gọi")
            .setUsesChronometer(true)
            .setWhen(System.currentTimeMillis())
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(open)
            .addAction(0, "Dừng", stop)
            .build()
    }

    companion object {
        private const val STOP = "stop"
        const val TEST_MS = 10_000L
        private val _state = MutableStateFlow<Recording>(Recording.Idle)
        val state = _state.asStateFlow()

        fun testFile(context: Context) = File(context.cacheDir, "kiem-tra.m4a")

        fun start(context: Context, test: Boolean) {
            if (_state.value is Recording.Running) return
            runCatching {
                ContextCompat.startForegroundService(
                    context, Intent(context, RecordService::class.java).putExtra("test", test)
                )
            }.onFailure { _state.value = Recording.Failed("Android không cho ghi âm lúc này. Hãy mở app rồi thử lại.") }
        }

        fun stop(context: Context) {
            context.startService(Intent(context, RecordService::class.java).setAction(STOP))
        }

        fun clear() { if (_state.value !is Recording.Running) _state.value = Recording.Idle }

        private fun audio(context: Context) = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

        fun isInCall(context: Context) =
            audio(context).mode.let { it == AudioManager.MODE_IN_CALL || it == AudioManager.MODE_IN_COMMUNICATION }

        @Suppress("DEPRECATION")
        @SuppressLint("NewApi")
        fun isSpeakerOn(context: Context) = audio(context).isSpeakerphoneOn
    }
}

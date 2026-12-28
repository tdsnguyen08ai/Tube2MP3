package vn.tds.tube2mp3

import android.app.PendingIntent
import android.content.Intent
import android.os.SystemClock
import android.widget.Toast
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Sleep {
    data object Off : Sleep
    /** Thời điểm tắt, theo SystemClock.elapsedRealtime. */
    data class At(val time: Long) : Sleep
    data object EndOfTrack : Sleep
}

/**
 * "Nghe nền": chờ video này tải xong MP3 rồi phát tiếp từ startMs.
 * Trong lúc chờ, trình phát chạy một đoạn im lặng, vì Android không cho app bắt đầu
 * phát nhạc khi đã tắt màn hình; phải bắt đầu từ lúc app còn đang mở.
 */
data class Awaiting(val video: Video, val startMs: Long, val repeat: Int) {
    val mediaId get() = PREFIX + video.id

    companion object { const val PREFIX = "waiting:" }
}

fun trackItem(track: Track): MediaItem.Builder = MediaItem.Builder()
    .setMediaId(track.uri.toString())
    .setMediaMetadata(MediaMetadata.Builder().setTitle(track.name).setArtist(track.artist).build())

/** Phát nhạc nền, kèm điều khiển ở thông báo, màn hình khóa và tai nghe. */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private val scope = MainScope()

    override fun onCreate() {
        super.onCreate()
        val audio = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(audio, true) // tự dừng khi có cuộc gọi
            .setHandleAudioBecomingNoisy(true) // tự dừng khi rút tai nghe
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(open)
            .setCallback(Resolver)
            .build()

        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) sleep.value = Sleep.Off
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED && sleep.value == Sleep.EndOfTrack) sleep.value = Sleep.Off
            }
        })
        scope.launch {
            combine(awaiting, Downloads.items) { wait, items -> wait to items }.collectLatest { (wait, items) ->
                if (wait == null) return@collectLatest
                val status = items.find { it.video.id == wait.video.id }?.status
                if (status is Status.Waiting || status is Status.Running) return@collectLatest
                val track = if (status is Status.Done) withContext(Dispatchers.IO) {
                    runCatching {
                        Store.state.value.trackOf(wait.video, Library.list(this@PlaybackService))
                    }.getOrNull()
                } else null
                // Người dùng có thể đã tắt hoặc chuyển sang bài khác trong lúc chờ.
                if (player.currentMediaItem?.mediaId == wait.mediaId) {
                    player.repeatMode = wait.repeat
                    if (track != null) {
                        val start = wait.startMs.takeIf { it < track.seconds * 1000 - 5000 } ?: 0
                        player.setMediaItem(trackItem(track).setUri(track.uri).build(), start)
                        player.prepare()
                    } else {
                        player.stop()
                        player.clearMediaItems()
                        val why = (status as? Status.Failed)?.message ?: "Bài này chưa tải xong."
                        Toast.makeText(this@PlaybackService, why, Toast.LENGTH_LONG).show()
                    }
                }
                awaiting.value = null
            }
        }
        scope.launch {
            sleep.collectLatest { mode ->
                player.pauseAtEndOfMediaItems = mode == Sleep.EndOfTrack
                if (mode is Sleep.At) {
                    delay((mode.time - SystemClock.elapsedRealtime()).coerceAtLeast(0))
                    player.pause()
                    sleep.value = Sleep.Off
                }
            }
        }
    }

    /** Chỉ nhận bài nằm trong thư viện nhạc của máy; mediaId chính là địa chỉ file. */
    private object Resolver : MediaSession.Callback {
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(
            mediaItems.mapNotNull { item ->
                when {
                    item.mediaId.startsWith("content://media/") -> item.mediaId
                    item.mediaId.startsWith(Awaiting.PREFIX) ->
                        "android.resource://${BuildConfig.APPLICATION_ID}/${R.raw.silence}"
                    else -> null
                }?.let { item.buildUpon().setUri(it).build() }
            }.toMutableList()
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        sleep.value = Sleep.Off
        awaiting.value = null
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    companion object {
        /** Hẹn giờ tắt nhạc; nằm ở service nên đóng giao diện vẫn chạy. */
        val sleep = MutableStateFlow<Sleep>(Sleep.Off)
        val awaiting = MutableStateFlow<Awaiting?>(null)
    }
}

package vn.tds.tube2mp3

import android.app.PendingIntent
import android.content.Intent
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

sealed interface Sleep {
    data object Off : Sleep
    /** Thời điểm tắt, theo SystemClock.elapsedRealtime. */
    data class At(val time: Long) : Sleep
    data object EndOfTrack : Sleep
}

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
            mediaItems.filter { it.mediaId.startsWith("content://media/") }
                .map { it.buildUpon().setUri(it.mediaId).build() }
                .toMutableList()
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
    }
}

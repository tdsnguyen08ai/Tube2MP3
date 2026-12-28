package vn.tds.tube2mp3

import android.app.Application
import android.content.ComponentName
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class Playing(
    val uri: String? = null,
    val title: String = "",
    val artist: String = "",
    val cover: ByteArray? = null,
    val isPlaying: Boolean = false,
    val position: Long = 0,
    val duration: Long = 0,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val speed: Float = 1f,
    val error: String? = null
)

/** Cầu nối giữa giao diện và PlaybackService. */
class PlayerModel(app: Application) : AndroidViewModel(app) {
    private val _state = MutableStateFlow(Playing())
    val state = _state.asStateFlow()

    private var controller: MediaController? = null
    private var previewing = false
    private val future = MediaController.Builder(
        app, SessionToken(app, ComponentName(app, PlaybackService::class.java))
    ).buildAsync()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = sync()
        override fun onPlayerError(error: PlaybackException) =
            _state.update { it.copy(error = "Không phát được bài này. File có thể đã bị xóa.") }
    }

    init {
        future.addListener({
            controller = runCatching { future.get() }.getOrNull()?.also { it.addListener(listener) }
            sync()
        }, ContextCompat.getMainExecutor(app))
        viewModelScope.launch {
            while (true) {
                delay(500)
                val c = controller ?: continue
                if (c.isPlaying) _state.update { it.copy(position = c.currentPosition) }
            }
        }
    }

    private fun sync() {
        val c = controller ?: return
        val meta = c.mediaMetadata
        _state.update {
            it.copy(
                uri = c.currentMediaItem?.mediaId,
                title = meta.title?.toString().orEmpty(),
                artist = meta.artist?.toString().orEmpty(),
                cover = meta.artworkData,
                isPlaying = c.isPlaying,
                position = c.currentPosition.coerceAtLeast(0),
                duration = c.duration.let { d -> if (d == C.TIME_UNSET) 0 else d },
                shuffle = c.shuffleModeEnabled,
                repeat = c.repeatMode,
                speed = c.playbackParameters.speed,
                error = if (c.isPlaying) null else it.error
            )
        }
    }

    /** Bấm bài đang phát thì tạm dừng/phát tiếp; bài khác thì phát cả danh sách từ bài đó. */
    fun play(tracks: List<Track>, track: Track) {
        val c = controller ?: return
        val same = c.currentMediaItem?.mediaId == track.uri.toString()
        if (same && !previewing && c.playerError == null) toggle() else start(tracks, track)
    }

    fun start(tracks: List<Track>, track: Track) {
        val c = controller ?: return
        previewing = false
        c.setMediaItems(tracks.map { item(it).build() }, tracks.indexOf(track).coerceAtLeast(0), 0)
        c.prepare()
        c.play()
    }

    /** Nghe thử một đoạn trước khi cắt. */
    fun preview(track: Track, startMs: Long, endMs: Long) {
        val c = controller ?: return
        previewing = true
        val clip = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs(startMs).setEndPositionMs(endMs).build()
        c.setMediaItem(item(track).setClippingConfiguration(clip).build())
        c.prepare()
        c.play()
    }

    fun endPreview() { if (previewing) close() }

    private fun item(track: Track) = MediaItem.Builder()
        .setMediaId(track.uri.toString())
        .setMediaMetadata(MediaMetadata.Builder().setTitle(track.name).setArtist(track.artist).build())

    fun pause() { controller?.pause() }

    fun setSpeed(value: Float) { controller?.setPlaybackSpeed(value) }

    fun sleepIn(minutes: Int) {
        PlaybackService.sleep.value = Sleep.At(SystemClock.elapsedRealtime() + minutes * 60_000L)
    }

    fun toggle() {
        val c = controller ?: return
        when {
            c.isPlaying -> c.pause()
            else -> {
                if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition(0)
                if (c.playbackState == Player.STATE_IDLE) c.prepare()
                c.play()
            }
        }
    }

    fun next() { controller?.seekToNext() }
    fun previous() { controller?.seekToPrevious() }
    fun seek(ms: Long) { controller?.seekTo(ms) }
    fun toggleShuffle() { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }

    fun cycleRepeat() {
        controller?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    fun close() {
        previewing = false
        PlaybackService.sleep.value = Sleep.Off
        controller?.run { stop(); clearMediaItems() }
    }

    /** Gỡ bài sắp bị xóa khỏi danh sách phát. */
    fun forget(track: Track) {
        val c = controller ?: return
        for (i in c.mediaItemCount - 1 downTo 0) {
            if (c.getMediaItemAt(i).mediaId == track.uri.toString()) c.removeMediaItem(i)
        }
    }

    override fun onCleared() {
        controller?.removeListener(listener)
        MediaController.releaseFuture(future)
    }
}

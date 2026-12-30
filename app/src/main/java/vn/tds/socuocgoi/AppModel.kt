package vn.tds.socuocgoi

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Playback(
    val uri: String? = null, val playing: Boolean = false, val position: Long = 0,
    val duration: Long = 0, val speed: Float = 1f, val error: Boolean = false
)

data class Ui(
    val locked: Boolean = true,
    val hasPin: Boolean = false,
    val checking: Boolean = false,
    val wait: Int = 0,
    val wrong: Boolean = false,
    val biometric: Boolean = true,
    val tab: Int = 0,
    val opened: String? = null,
    val message: String? = null
)

class AppModel(private val app: Application) : AndroidViewModel(app) {
    val lock = Lock(app)
    private val _ui = MutableStateFlow(Ui(hasPin = lock.hasPin, biometric = lock.biometric))
    val ui = _ui.asStateFlow()
    private val _playback = MutableStateFlow(Playback())
    val playback = _playback.asStateFlow()
    private var awaySince = 0L

    private val player: ExoPlayer by lazy {
        ExoPlayer.Builder(app)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true
            )
            .setHandleAudioBecomingNoisy(true).build().apply {
                addListener(object : Player.Listener {
                    override fun onEvents(player: Player, events: Player.Events) = sync()
                    override fun onPlayerError(error: PlaybackException) = _playback.update { it.copy(error = true) }
                })
            }
    }

    init {
        viewModelScope.launch {
            while (true) {
                delay(250)
                if (_playback.value.playing) sync()
                val wait = lock.waitSeconds()
                if (wait != _ui.value.wait) _ui.update { it.copy(wait = wait) }
            }
        }
        refresh()
    }

    // ---- Khóa

    fun createPin(pin: String) = background { lock.set(pin); _ui.update { it.copy(hasPin = true, locked = false, wrong = false) } }

    fun unlock(pin: String) = background {
        val ok = lock.check(pin)
        _ui.update { it.copy(locked = !ok, wrong = !ok, wait = lock.waitSeconds()) }
    }

    /** Đổi PIN phải nhập đúng PIN cũ. */
    fun changePin(old: String, new: String) = background {
        if (lock.check(old)) {
            lock.set(new)
            say("Đã đổi mã PIN.")
        } else say("Mã PIN cũ không đúng.")
    }

    private fun background(block: () -> Unit) {
        if (_ui.value.checking) return
        _ui.update { it.copy(checking = true) }
        viewModelScope.launch {
            withContext(Dispatchers.Default) { block() }
            _ui.update { it.copy(checking = false) }
        }
    }

    fun unlockedByBiometric() = _ui.update { it.copy(locked = false, wrong = false) }
    fun setBiometric(on: Boolean) { lock.biometric = on; _ui.update { it.copy(biometric = on) } }

    fun left() {
        awaySince = SystemClock.elapsedRealtime()
        if (_playback.value.playing) player.pause()
        viewModelScope.launch(Dispatchers.IO) { Store.flush() }
    }

    fun returned() {
        if (awaySince > 0 && SystemClock.elapsedRealtime() - awaySince > LOCK_AFTER) _ui.update { it.copy(locked = true) }
        awaySince = 0
        refresh()
    }

    fun lockNow() {
        close()
        _ui.update { it.copy(locked = true, tab = 0) }
    }

    // ---- Điều hướng

    fun tab(index: Int) = _ui.update { it.copy(tab = index) }
    fun say(text: String?) = _ui.update { it.copy(message = text) }
    fun open(id: String) = _ui.update { it.copy(opened = id) }

    fun close() {
        if (_playback.value.uri != null) stop()
        _ui.update { it.copy(opened = null) }
    }

    fun refresh() { viewModelScope.launch { Upkeep.run(app) } }

    fun chooseFolder(uri: Uri) {
        Store.setFolder(uri)
        refresh()
    }

    fun edit(id: String, change: (Rec) -> Rec) = Store.change { it.edit(id, change) }

    fun hide(rec: Rec) {
        close()
        edit(rec.id) { it.copy(hidden = true) }
    }

    fun delete(recs: List<Rec>) {
        close()
        viewModelScope.launch {
            val gone = withContext(Dispatchers.IO) {
                recs.filter { it.missing || Folder.delete(app, it) }.map { it.id }.toSet()
            }
            Store.change { it.remove(gone) }
            val failed = recs.size - gone.size
            say(
                if (failed == 0) "Đã xóa ${gone.size} bản ghi."
                else "Có $failed file không xóa được. Hãy chọn lại thư mục trong Cài đặt rồi thử lại."
            )
        }
    }

    // ---- Nghe

    fun toggle(uri: String) {
        if (_playback.value.uri == uri && !_playback.value.error) {
            if (player.isPlaying) player.pause() else {
                if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
                player.play()
            }
            return
        }
        load(uri)
        player.play()
    }

    private fun load(uri: String) {
        _playback.update { Playback(uri = uri, speed = it.speed) }
        player.setMediaItem(MediaItem.fromUri(uri))
        player.setPlaybackSpeed(_playback.value.speed)
        player.prepare()
    }

    fun seek(uri: String, ms: Long) {
        if (_playback.value.uri != uri) load(uri)
        player.seekTo(ms.coerceAtLeast(0))
        sync()
    }

    fun skip(uri: String, ms: Long) {
        val end = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        seek(uri, (player.currentPosition + ms).coerceIn(0, end))
    }

    fun speed(value: Float) {
        _playback.update { it.copy(speed = value) }
        player.setPlaybackSpeed(value)
    }

    fun stop() {
        player.stop()
        player.clearMediaItems()
        _playback.update { Playback(speed = it.speed) }
    }

    private fun sync() = _playback.update {
        it.copy(
            playing = player.isPlaying, position = player.currentPosition.coerceAtLeast(0),
            duration = player.duration.coerceAtLeast(0)
        )
    }

    override fun onCleared() { player.release() }

    private companion object { const val LOCK_AFTER = 30_000L }
}

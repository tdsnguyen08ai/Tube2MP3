package vn.tds.tube2mp3

import android.app.Application
import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class UiState(
    val link: String = "",
    val loading: Boolean = false,
    val video: Video? = null,
    val error: String? = null,
    val kbps: Int = 192,
    val updating: Boolean = false,
    val updateNote: String? = null,
    val version: String? = null,
    val tracks: List<Track> = emptyList(),
    val playing: Uri? = null
)

class MainViewModel(private val app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("ui", Context.MODE_PRIVATE)
    private val _ui = MutableStateFlow(UiState(kbps = prefs.getInt("kbps", 192)))
    val ui = _ui.asStateFlow()
    val job = DownloadService.state

    private var player: MediaPlayer? = null
    private var requested: String? = null

    init {
        viewModelScope.launch {
            _ui.update { it.copy(updating = true) }
            val failure = runCatching { Engine.autoUpdate() }.exceptionOrNull()
            _ui.update {
                it.copy(
                    updating = false,
                    version = Engine.version(),
                    error = if (failure == null) it.error
                    else "Không khởi động được bộ tải. Hãy kiểm tra bộ nhớ trống rồi mở lại app."
                )
            }
        }
        viewModelScope.launch { job.collect { if (it is Job.Done || it is Job.Idle) refresh() } }
    }

    fun setLink(text: String) {
        val id = Text.videoId(text)
        if (id != requested && _ui.value.loading) viewModelScope.launch(Dispatchers.IO) { Engine.cancelInfo() }
        if (id != requested) DownloadService.reset()
        _ui.update { it.copy(link = text, error = null) }
        if (id == null) {
            requested = null
            _ui.update { it.copy(video = null, loading = false) }
        } else if (id != requested) {
            load(id)
        }
    }

    /** Nút Dán, nút Chia sẻ: chữ nhận được phải có link YouTube. */
    fun submit(text: String) {
        setLink(text.trim())
        if (Text.videoId(text) == null) {
            _ui.update { it.copy(error = "Không thấy link video YouTube. Hãy sao chép lại link rồi dán.") }
        }
    }

    fun retry() { Text.videoId(_ui.value.link)?.let(::load) }

    private fun load(id: String) {
        requested = id
        _ui.update { it.copy(loading = true, video = null, error = null) }
        viewModelScope.launch {
            val result = runCatching { Engine.info(id) }
            if (requested != id) return@launch
            val e = result.exceptionOrNull()
            if (e is CancellationException) throw e
            _ui.update {
                it.copy(
                    loading = false,
                    video = result.getOrNull(),
                    error = when (e) {
                        null, is YoutubeDL.CanceledException -> null
                        is UserError -> e.message
                        else -> Text.friendlyError(e.toString())
                    }
                )
            }
        }
    }

    fun setKbps(value: Int) {
        prefs.edit().putInt("kbps", value).apply()
        _ui.update { it.copy(kbps = value) }
    }

    fun download() { _ui.value.video?.let { DownloadService.start(app, it, _ui.value.kbps) } }

    fun cancel() = DownloadService.cancel(app)

    fun startOver() {
        DownloadService.reset()
        requested = null
        _ui.update { it.copy(link = "", video = null, error = null, loading = false) }
    }

    fun showError(message: String) = _ui.update { it.copy(error = message) }

    fun updateEngine() {
        if (_ui.value.updating) return
        _ui.update { it.copy(updating = true, updateNote = null) }
        viewModelScope.launch {
            val note = runCatching { Engine.update() }.fold(
                { if (it) "Đã cập nhật xong" else "Đang là bản mới nhất" },
                { "Chưa cập nhật được, hãy kiểm tra mạng" }
            )
            _ui.update { it.copy(updating = false, updateNote = note, version = Engine.version()) }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val tracks = withContext(Dispatchers.IO) {
                runCatching { Library.list(app) }.getOrDefault(emptyList())
            }
            _ui.update { it.copy(tracks = tracks) }
        }
    }

    fun toggle(track: Track) {
        val same = _ui.value.playing == track.uri
        stopPlayback()
        if (same) return
        runCatching {
            player = MediaPlayer().apply {
                setDataSource(app, track.uri)
                setOnPreparedListener { it.start() }
                setOnCompletionListener { stopPlayback() }
                setOnErrorListener { _, _, _ -> stopPlayback(); true }
                prepareAsync()
            }
            _ui.update { it.copy(playing = track.uri) }
        }.onFailure { stopPlayback() }
    }

    private fun stopPlayback() {
        player?.release()
        player = null
        _ui.update { it.copy(playing = null) }
    }

    fun delete(track: Track) {
        if (_ui.value.playing == track.uri) stopPlayback()
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { Library.delete(app, track) } }
            refresh()
        }
    }

    override fun onCleared() { player?.release() }
}

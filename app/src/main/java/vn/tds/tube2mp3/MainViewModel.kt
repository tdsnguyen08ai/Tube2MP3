package vn.tds.tube2mp3

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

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
    val tab: Int = 0,
    val cutting: Boolean = false,
    val cutNote: String? = null
)

class MainViewModel(private val app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("ui", Context.MODE_PRIVATE)
    private val _ui = MutableStateFlow(UiState(kbps = prefs.getInt("kbps", 192)))
    val ui = _ui.asStateFlow()
    private var loadJob: Job? = null

    private var requested: String? = null

    init {
        viewModelScope.launch {
            _ui.update { it.copy(updating = true) }
            val failure = attempt { Engine.autoUpdate() }.exceptionOrNull()
            _ui.update {
                it.copy(
                    updating = false,
                    version = Engine.version(),
                    error = if (failure == null) it.error
                    else "Không khởi động được bộ tải. Hãy kiểm tra bộ nhớ trống rồi mở lại app."
                )
            }
        }
        // Có bài vừa tải xong thì đọc lại thư viện.
        viewModelScope.launch {
            Downloads.items.map { list -> list.count { it.status is Status.Done } }
                .distinctUntilChanged().collect { refresh() }
        }
    }

    fun setLink(text: String) {
        val id = Text.videoId(text)
        _ui.update { it.copy(link = text, error = null) }
        if (id == null) {
            loadJob?.cancel()
            requested = null
            _ui.update { it.copy(video = null, loading = false) }
        } else if (id != requested) {
            load(id)
        }
    }

    fun tab(index: Int) = _ui.update { it.copy(tab = index) }

    /** Link từ nút Chia sẻ của app khác. */
    fun shared(text: String) {
        tab(1)
        submit(text)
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
        loadJob?.cancel()
        _ui.update { it.copy(loading = true, video = null, error = null) }
        loadJob = viewModelScope.launch {
            val result = attempt { Engine.info(id) }
            _ui.update {
                it.copy(
                    loading = false,
                    video = result.getOrNull(),
                    error = result.exceptionOrNull()?.friendly()
                )
            }
        }
    }

    fun setKbps(value: Int) {
        prefs.edit().putInt("kbps", value).apply()
        _ui.update { it.copy(kbps = value) }
    }

    fun download(video: Video) = Downloads.add(app, video, _ui.value.kbps)

    fun startOver() {
        loadJob?.cancel()
        requested = null
        _ui.update { it.copy(link = "", video = null, error = null, loading = false) }
    }

    fun showError(message: String) = _ui.update { it.copy(error = message) }

    fun updateEngine() {
        if (_ui.value.updating) return
        _ui.update { it.copy(updating = true, updateNote = null) }
        viewModelScope.launch {
            val note = attempt { Engine.update() }.fold(
                { if (it) "Đã cập nhật xong" else "Đang là bản mới nhất" },
                { (it as? UserError)?.message ?: "Chưa cập nhật được, hãy kiểm tra mạng" }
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

    fun delete(track: Track) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { Library.delete(app, track) } }
            refresh()
        }
    }

    fun clearCut() = _ui.update { it.copy(cutNote = null) }

    /** Cắt một đoạn, lưu vào thư viện và thư mục nhạc chuông của máy. */
    fun cut(track: Track, startMs: Long, endMs: Long) {
        if (_ui.value.cutting) return
        _ui.update { it.copy(cutting = true, cutNote = null) }
        viewModelScope.launch {
            val dir = File(app.cacheDir, "cut")
            val result = attempt {
                withContext(Dispatchers.IO) {
                    dir.deleteRecursively()
                    dir.mkdirs()
                    val input = File(dir, "in.mp3")
                    val output = File(dir, "out.mp3")
                    val source = app.contentResolver.openInputStream(track.uri) ?: throw IOException("open failed")
                    source.use { from -> input.outputStream().use { from.copyTo(it) } }
                    val name = "${track.name.take(80)} (cắt)"
                    Engine.cut(input, output, startMs, endMs, name, track.artist)
                    Library.save(app, output, name)
                    // Lỗi ở bước nhạc chuông không làm mất file vừa cắt.
                    runCatching { Library.saveRingtone(app, output, name) }.isSuccess
                }
            }
            withContext(Dispatchers.IO) { dir.deleteRecursively() }
            val note = result.fold(
                { ringtone ->
                    if (ringtone) "Đã lưu. Vào Cài đặt > Âm thanh > Nhạc chuông của máy để chọn."
                    else "Đã lưu vào Music/Tube2MP3."
                },
                { "Không cắt được. Hãy kiểm tra bộ nhớ máy rồi thử lại." }
            )
            _ui.update { it.copy(cutting = false, cutNote = note) }
            refresh()
        }
    }
}

package vn.tds.tube2mp3

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Length(val label: String) {
    ALL("Tất cả"), SHORT("Dưới 5 phút"), MEDIUM("5-20 phút"), LONG("Trên 20 phút");

    fun matches(video: Video): Boolean = when (this) {
        ALL -> true
        SHORT -> video.seconds in 1 until 300
        MEDIUM -> video.seconds in 300..1200
        LONG -> video.seconds > 1200
    }
}

data class SearchState(
    val text: String = "",
    /** Từ khóa của kết quả đang hiện; null khi chưa tìm. */
    val query: String? = null,
    val length: Length = Length.ALL,
    val results: List<Video> = emptyList(),
    val loading: Boolean = false,
    val end: Boolean = false,
    val error: String? = null
) {
    val shown get() = results.filter(length::matches)
}

class SearchModel : ViewModel() {
    private val _state = MutableStateFlow(SearchState())
    val state = _state.asStateFlow()
    private var job: Job? = null
    private var fetched = 0

    fun type(text: String) = _state.update { it.copy(text = text) }
    fun length(value: Length) = _state.update { it.copy(length = value) }

    fun search(text: String) {
        val query = text.trim()
        if (query.isEmpty()) return
        Store.change { it.searched(query) }
        fetched = 0
        _state.update { SearchState(text = query, query = query, length = it.length) }
        load()
    }

    /** Về màn hình lịch sử và danh sách xem sau. */
    fun clear() {
        job?.cancel()
        _state.update { SearchState(length = it.length) }
    }

    fun more() {
        val s = _state.value
        if (s.query != null && !s.loading && !s.end && s.error == null) load()
    }

    fun retry() = load()

    private fun load() {
        val query = _state.value.query ?: return
        job?.cancel()
        _state.update { it.copy(loading = true, error = null) }
        job = viewModelScope.launch {
            val last = fetched + PAGE
            attempt { Engine.search(query, fetched + 1, last) }
                .onSuccess { page ->
                    fetched = last
                    _state.update { s ->
                        val results = (s.results + page).distinctBy { it.id }
                        s.copy(
                            results = results,
                            loading = false,
                            end = results.size == s.results.size || last >= MAX
                        )
                    }
                }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.friendly()) } }
        }
    }

    private companion object {
        const val PAGE = 20
        const val MAX = 200
    }
}

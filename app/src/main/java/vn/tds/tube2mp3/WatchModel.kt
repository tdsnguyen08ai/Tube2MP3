package vn.tds.tube2mp3

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WatchState(
    /** Các video đã mở nối tiếp nhau; nút Quay lại về video trước. */
    val stack: List<Video> = emptyList(),
    val infoLoading: Boolean = false,
    val infoError: String? = null,
    val related: List<Video> = emptyList(),
    val relatedLoading: Boolean = false,
    val relatedError: String? = null
) {
    val video get() = stack.lastOrNull()
}

class WatchModel : ViewModel() {
    private val _state = MutableStateFlow(WatchState())
    val state = _state.asStateFlow()
    private var job: Job? = null

    /** Vị trí đang xem, để nghe nền tiếp từ đúng đoạn đó. */
    var positionMs = 0L

    fun open(video: Video) = show(_state.value.stack.filterNot { it.id == video.id } + video)

    fun back() {
        val rest = _state.value.stack.dropLast(1)
        if (rest.isEmpty()) close() else show(rest)
    }

    fun close() {
        job?.cancel()
        _state.value = WatchState()
    }

    fun retry() = show(_state.value.stack)

    private fun show(stack: List<Video>) {
        val video = stack.lastOrNull() ?: return
        if (video.title.isNotBlank()) Store.change { it.watched(video) }
        job?.cancel()
        if (video.id != _state.value.video?.id) positionMs = 0
        _state.value = WatchState(stack, infoLoading = true, relatedLoading = true)
        job = viewModelScope.launch {
            launch {
                attempt { Engine.info(video.id) }
                    .onSuccess { full ->
                        if (video.title.isBlank()) Store.change { it.watched(full) }
                        _state.update { it.copy(stack = it.stack.dropLast(1) + full, infoLoading = false) }
                    }
                    .onFailure { e -> _state.update { it.copy(infoLoading = false, infoError = e.friendly()) } }
            }
            launch {
                attempt { Engine.related(video) }
                    .onSuccess { list -> _state.update { it.copy(related = list, relatedLoading = false) } }
                    .onFailure { e ->
                        _state.update { it.copy(relatedLoading = false, relatedError = e.friendly()) }
                    }
            }
        }
    }
}

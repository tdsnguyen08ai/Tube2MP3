package vn.tds.tube2mp3

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text as Label
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun SearchTab(model: SearchModel, context: VideoContext, updating: Boolean) {
    val s by model.state.collectAsStateWithLifecycle()
    val resting = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    fun go(text: String) {
        // Chuyển tiêu điểm sang danh sách; chỉ bỏ tiêu điểm thì ô chữ có thể tự nhận lại và mở bàn phím.
        resting.requestFocus()
        keyboard?.hide()
        val id = Text.videoId(text)
        if (id != null) context.open(Video(id, "", "", 0)) else model.search(text)
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = s.text,
            onValueChange = model::type,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            label = { Label("Tìm trên YouTube hoặc dán link") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { go(s.text) }),
            trailingIcon = {
                Row {
                    if (s.text.isNotEmpty()) IconButton(model::clear) {
                        Icon(painterResource(R.drawable.ic_clear), "Xóa ô tìm")
                    }
                    IconButton({ go(s.text) }) { Icon(painterResource(R.drawable.ic_search), "Tìm") }
                }
            }
        )
        Column(Modifier.fillMaxSize().focusRequester(resting).focusable()) {
            if (s.query == null) Start(context, ::go) else Results(s, model, context, updating)
        }
    }
}

@Composable
private fun Results(s: SearchState, model: SearchModel, context: VideoContext, updating: Boolean) {
    val shown = s.shown
    val list = rememberLazyListState()
    LaunchedEffect(s.query, s.length) { list.scrollToItem(0) }
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Length.entries.forEach { length ->
            FilterChip(s.length == length, { model.length(length) }, label = { Label(length.label) })
        }
    }
    LazyColumn(Modifier.fillMaxSize(), state = list) {
        items(shown, key = { it.id }) { VideoRow(it, context) }
        // Đổi khóa khi có kết quả đầu tiên, để danh sách không bám theo dòng cuối mà trôi xuống.
        item(key = if (shown.isEmpty()) "first" else "end") {
            when {
                s.error != null -> ErrorBlock(s.error, model::retry)
                !s.end -> {
                    // Dòng này hiện ra nghĩa là đã cuộn tới cuối, nên lấy trang tiếp theo.
                    LaunchedEffect(s.results.size, s.loading, s.length) { model.more() }
                    Loading(
                        when {
                            updating -> "Đang chuẩn bị bộ tải…"
                            shown.isEmpty() -> "Đang tìm…"
                            else -> "Đang tải thêm…"
                        }
                    )
                }
                shown.isEmpty() -> Label(
                    if (s.results.isEmpty()) "Không tìm thấy video nào. Hãy thử từ khóa khác."
                    else "Không có video nào trong khoảng thời lượng này.",
                    Modifier.padding(16.dp)
                )
            }
        }
    }
}

@Composable
fun Loading(text: String) {
    Row(
        Modifier.fillMaxWidth().padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
        Label(text)
    }
}

/** Khi chưa tìm gì: danh sách xem sau và lịch sử tìm kiếm. */
@Composable
private fun Start(context: VideoContext, onSearch: (String) -> Unit) {
    val saved = context.saved
    LazyColumn(Modifier.fillMaxSize()) {
        if (saved.history.isEmpty() && saved.later.isEmpty() && saved.watched.isEmpty()) item {
            Label(
                "Nhập tên bài hát, ca sĩ hoặc chủ đề để bắt đầu.",
                Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (saved.history.isNotEmpty()) {
            item {
                Heading("Tìm gần đây") {
                    TextButton({ Store.change { it.copy(history = emptyList()) } }) { Label("Xóa tất cả") }
                }
            }
            items(saved.history.take(if (saved.later.isEmpty() && saved.watched.isEmpty()) Saved.MAX_HISTORY else 8), key = { "h$it" }) { text ->
                Row(
                    Modifier.fillMaxWidth().clickable { onSearch(text) }.padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painterResource(R.drawable.ic_history), null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Label(
                        text, Modifier.weight(1f).padding(horizontal = 16.dp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    IconButton({ Store.change { it.copy(history = it.history - text) } }) {
                        Icon(painterResource(R.drawable.ic_clear), "Xóa \"$text\" khỏi lịch sử")
                    }
                }
            }
        }
        if (saved.later.isNotEmpty()) {
            item { Heading("Xem sau (${saved.later.size})") {} }
            items(saved.later, key = { "l${it.id}" }) { VideoRow(it, context) }
        }
        if (saved.watched.isNotEmpty()) {
            item {
                Heading("Đã xem gần đây") {
                    TextButton({ Store.change { it.copy(watched = emptyList()) } }) { Label("Xóa tất cả") }
                }
            }
            items(saved.watched, key = { "w${it.id}" }) { VideoRow(it, context) }
        }
    }
}

@Composable
fun Heading(text: String, action: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Label(text, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        action()
    }
}

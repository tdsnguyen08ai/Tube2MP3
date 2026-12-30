package vn.tds.socuocgoi

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDateTime
import java.time.ZoneId

@Composable
fun DetailScreen(rec: Rec, allTags: List<String>, model: AppModel, actions: Actions) {
    val state by model.playback.collectAsStateWithLifecycle()
    val here = if (state.uri == rec.uri) state else Playback(speed = state.speed)
    var editing by rememberSaveable { mutableStateOf(false) }
    var tagging by rememberSaveable { mutableStateOf(false) }
    var marking by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    // Giữ chữ đang gõ tại chỗ để con trỏ không nhảy khi sổ được lưu.
    var note by rememberSaveable(rec.id) { mutableStateOf(rec.note) }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(model::close) { Icon(painterResource(R.drawable.ic_back), "Quay lại") }
            Text("", Modifier.weight(1f))
            IconButton({ model.edit(rec.id) { it.copy(important = !it.important) } }) {
                Icon(
                    painterResource(if (rec.important) R.drawable.ic_star else R.drawable.ic_star_off),
                    if (rec.important) "Bỏ quan trọng" else "Đánh dấu quan trọng", tint = MaterialTheme.colorScheme.tertiary
                )
            }
        }
        Text(rec.title, style = MaterialTheme.typography.headlineSmall)
        Text(
            listOf(if (rec.name.isBlank()) "" else rec.number, moment(rec.time)).filter { it.isNotBlank() }.joinToString(" · "),
            color = muted
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ editing = true }) { Text("Sửa tên, số, giờ") }
            OutlinedButton({ actions.pickContact(rec.id) }) { Text("Chọn từ danh bạ") }
        }
        if (rec.missing) {
            Text("File gốc không còn trong thư mục, nên không nghe được. Ghi chú vẫn được giữ.", color = MaterialTheme.colorScheme.error)
        } else {
            if (rec.silent) Text("File này im lặng, không ghi được tiếng.", color = MaterialTheme.colorScheme.error)
            Player(rec, here, model) { marking = here.position }
            if (here.error) Text("Không mở được file này.", color = MaterialTheme.colorScheme.error)
        }
        if (rec.marks.isNotEmpty()) {
            Text("Mốc ghi chú", style = MaterialTheme.typography.titleMedium)
            rec.marks.sortedBy { it.ms }.forEach { mark ->
                Row(
                    Modifier.fillMaxWidth().clickable { model.seek(rec.uri, mark.ms) },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(clock(mark.ms), color = MaterialTheme.colorScheme.primary)
                    Text(mark.text, Modifier.weight(1f))
                    IconButton({ model.edit(rec.id) { it.copy(marks = it.marks - mark) } }) {
                        Icon(painterResource(R.drawable.ic_clear), "Xóa mốc ${clock(mark.ms)}")
                    }
                }
            }
        }
        OutlinedTextField(
            note, { text -> note = text; model.edit(rec.id) { it.copy(note = text) } },
            Modifier.fillMaxWidth(), label = { Text("Ghi chú") }, minLines = 3
        )
        Row(
            Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            (allTags + rec.tags).distinct().forEach { tag ->
                FilterChip(tag in rec.tags, {
                    model.edit(rec.id) { it.copy(tags = if (tag in it.tags) it.tags - tag else it.tags + tag) }
                }, label = { Text(tag) })
            }
            TextButton({ tagging = true }) { Text("Thêm nhãn") }
        }
        HorizontalDivider()
        Text(rec.fileName, style = MaterialTheme.typography.bodySmall, color = muted)
        Row {
            if (!rec.own) TextButton({ model.hide(rec) }) { Text("Bỏ khỏi sổ") }
            TextButton({ deleting = true }) {
                Text(if (rec.missing) "Xóa mục này" else "Xóa file", color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (editing) EditDialog(rec, model) { editing = false }
    if (tagging) InputDialog("Thêm nhãn", "Tên nhãn", { tagging = false }) { text ->
        model.edit(rec.id) { it.copy(tags = (it.tags + text).distinct()) }
    }
    marking?.let { ms ->
        InputDialog("Ghi chú tại ${clock(ms)}", "Nội dung", { marking = null }) { text ->
            model.edit(rec.id) { it.copy(marks = it.marks + Mark(ms, text)) }
        }
    }
    if (deleting) Confirm(
        if (rec.missing) "Xóa mục này?" else if (rec.own) "Xóa bản ghi này?" else "Xóa file gốc?",
        (if (rec.missing) "Ghi chú và mốc sẽ mất." else "File sẽ bị xóa hẳn khỏi máy, không khôi phục được.") +
            if (rec.driveId.isNotEmpty()) " Bản trên Google Drive vẫn còn." else "",
        "Xóa", { deleting = false }
    ) { model.delete(listOf(rec)) }
}

@Composable
private fun Player(rec: Rec, state: Playback, model: AppModel, onMark: () -> Unit) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val length = maxOf(state.duration, rec.duration, 1).toFloat()
    val at = dragging ?: state.position.toFloat().coerceIn(0f, length)
    Column {
        Slider(
            at, { dragging = it }, valueRange = 0f..length,
            onValueChangeFinished = {
                dragging?.let { model.seek(rec.uri, it.toLong()) }
                dragging = null
            }
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(clock(at.toLong()), style = MaterialTheme.typography.bodySmall)
            Text(clock(length.toLong()), style = MaterialTheme.typography.bodySmall)
        }
    }
    Row(
        Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)
    ) {
        TextButton({ model.skip(rec.uri, -10_000) }) { Text("-10 giây") }
        FilledIconButton({ model.toggle(rec.uri) }, Modifier.size(64.dp)) {
            Icon(
                painterResource(if (state.playing) R.drawable.ic_pause else R.drawable.ic_play),
                if (state.playing) "Tạm dừng" else "Nghe", Modifier.size(32.dp)
            )
        }
        TextButton({ model.skip(rec.uri, 10_000) }) { Text("+10 giây") }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0.75f, 1f, 1.25f, 1.5f, 2f).forEach { speed ->
            val name = speed.toString().removeSuffix(".0").replace('.', ',') + "x"
            FilterChip(state.speed == speed, { model.speed(speed) }, label = { Text(name) })
        }
    }
    OutlinedButton(onMark, Modifier.fillMaxWidth()) { Text("Thêm ghi chú tại ${clock(state.position)}") }
}

@Composable
private fun EditDialog(rec: Rec, model: AppModel, onClose: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(rec.name) }
    var number by rememberSaveable { mutableStateOf(rec.number) }
    var time by rememberSaveable { mutableStateOf(moment(rec.time)) }
    val parsed = runCatching {
        LocalDateTime.parse(time.trim(), DATE_TIME).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }.getOrNull()
    AlertDialog(
        onDismissRequest = onClose, title = { Text("Sửa thông tin") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Tên") }, singleLine = true)
                OutlinedTextField(number, { number = it }, label = { Text("Số điện thoại") }, singleLine = true)
                OutlinedTextField(
                    time, { time = it }, label = { Text("Ngày giờ") }, singleLine = true, isError = parsed == null,
                    supportingText = { if (parsed == null) Text("Nhập theo mẫu 30/12/2026 14:05") }
                )
            }
        },
        confirmButton = {
            TextButton({
                model.edit(rec.id) {
                    // Không đổi giờ thì giữ nguyên cả phần giây.
                    val same = time.trim() == moment(it.time)
                    it.copy(name = name.trim(), number = number.trim(), time = if (same) it.time else parsed ?: it.time)
                }
                onClose()
            }, enabled = parsed != null) { Text("Lưu") }
        },
        dismissButton = { TextButton(onClose) { Text("Hủy") } }
    )
}

@Composable
private fun InputDialog(title: String, label: String, onClose: () -> Unit, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose, title = { Text(title) },
        text = { OutlinedTextField(text, { text = it }, label = { Text(label) }) },
        confirmButton = { TextButton({ onSave(text.trim()); onClose() }, enabled = text.isNotBlank()) { Text("Lưu") } },
        dismissButton = { TextButton(onClose) { Text("Hủy") } }
    )
}

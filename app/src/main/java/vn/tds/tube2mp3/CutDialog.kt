package vn.tds.tube2mp3

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text as Label
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun CutDialog(track: Track, ui: UiState, model: MainViewModel, player: PlayerModel, onClose: () -> Unit) {
    val length = track.seconds.coerceAtLeast(1).toFloat()
    var range by remember { mutableStateOf(0f..minOf(30f, length)) }
    val from = range.start.toLong()
    val to = range.endInclusive.toLong().coerceAtLeast(from + 1)
    fun set(start: Long, end: Long) {
        val a = start.coerceIn(0, (length.toLong() - 1).coerceAtLeast(0))
        range = a.toFloat()..end.coerceIn(a + 1, length.toLong().coerceAtLeast(a + 1)).toFloat()
    }
    fun close() {
        player.endPreview()
        model.clearCut()
        onClose()
    }

    AlertDialog(
        onDismissRequest = { if (!ui.cutting) close() },
        title = { Label("Cắt đoạn nhạc") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Label(track.name, color = MaterialTheme.colorScheme.onSurfaceVariant)
                RangeSlider(
                    value = range,
                    onValueChange = { set(it.start.toLong(), it.endInclusive.toLong()) },
                    valueRange = 0f..length
                )
                Step("Bắt đầu", from, { set(from - 1, to) }, { set(from + 1, to) })
                Step("Kết thúc", to, { set(from, to - 1) }, { set(from, to + 1) })
                Label("Dài ${Text.duration(to - from)}")
                OutlinedButton(
                    { player.preview(track, from * 1000, to * 1000) }, Modifier.fillMaxWidth()
                ) { Label("Nghe thử") }
                ui.cutNote?.let { Label(it) }
            }
        },
        confirmButton = {
            TextButton({ model.cut(track, from * 1000, to * 1000) }, enabled = !ui.cutting) {
                Label(if (ui.cutting) "Đang cắt…" else "Cắt và lưu")
            }
        },
        dismissButton = { TextButton({ close() }, enabled = !ui.cutting) { Label("Đóng") } }
    )
}

@Composable
private fun Step(label: String, value: Long, onLess: () -> Unit, onMore: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Label("$label ${Text.duration(value)}", Modifier.weight(1f))
        TextButton(onLess) { Label("-1 giây") }
        TextButton(onMore) { Label("+1 giây") }
    }
}

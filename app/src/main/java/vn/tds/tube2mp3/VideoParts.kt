package vn.tds.tube2mp3

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text as Label
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

/** Dữ liệu và thao tác mà mọi danh sách video đều cần. */
class VideoContext(
    val saved: Saved,
    val tracks: List<Track>,
    val downloads: List<Download>,
    val open: (Video) -> Unit,
    val download: (Video) -> Unit,
    val cancel: (Video) -> Unit,
    val listen: (Track) -> Unit,
    val background: (Video) -> Unit
)

@Composable
fun VideoRow(video: Video, context: VideoContext) {
    Row(
        Modifier.fillMaxWidth().clickable { context.open(video) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Thumbnail(video, Modifier.width(136.dp))
        Column(Modifier.weight(1f)) {
            Label(
                video.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium
            )
            Label(
                listOf(video.channel, Text.views(video.views)).filter { it.isNotBlank() }.joinToString(" · "),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            DownloadControl(video, context)
        }
    }
}

@Composable
fun Thumbnail(video: Video, modifier: Modifier) {
    Box(
        modifier.aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        AsyncImage(
            video.thumbnail, null, Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            contentScale = ContentScale.Crop
        )
        val badge = if (video.live) "Trực tiếp" else if (video.seconds > 0) Text.duration(video.seconds) else ""
        if (badge.isNotEmpty()) {
            Label(
                badge,
                Modifier.align(Alignment.BottomEnd).padding(4.dp)
                    .background(Color(0xCC000000), RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
                color = Color.White, style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

/** Nút tải đổi theo tình trạng: chưa tải, đang chờ, đang tải, đã tải, lỗi. */
@Composable
fun DownloadControl(video: Video, context: VideoContext) {
    val status = context.downloads.find { it.video.id == video.id }?.status
    val track = context.saved.trackOf(video, context.tracks)
    when {
        status is Status.Running -> TextButton({ context.cancel(video) }) {
            Label((status.percent?.let { "Đang tải $it%" } ?: status.step) + " · Hủy")
        }
        status is Status.Waiting -> TextButton({ context.cancel(video) }) { Label("Đang chờ · Hủy") }
        track != null -> Row(verticalAlignment = Alignment.CenterVertically) {
            Label(
                "Đã tải", style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton({ context.listen(track) }) { Label("Nghe") }
        }
        status is Status.Failed -> Column {
            Label(
                status.message, color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
            TextButton({ context.download(video) }) { Label("Thử tải lại") }
        }
        video.live -> Label(
            "Chưa tải được video trực tiếp", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        else -> OutlinedButton({ context.download(video) }) { Label("Tải MP3") }
    }
}

@Composable
fun ErrorBlock(message: String, onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label(message, color = MaterialTheme.colorScheme.error)
        OutlinedButton(onRetry) { Label("Thử lại") }
    }
}

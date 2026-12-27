package vn.tds.tube2mp3

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text as Label
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage

private val Light = lightColorScheme(
    primary = Color(0xFF0B6E5B), onPrimary = Color.White,
    secondaryContainer = Color(0xFFCDE8DF), onSecondaryContainer = Color(0xFF06372D),
    background = Color(0xFFF4F6F5), onBackground = Color(0xFF14201D),
    surface = Color(0xFFF4F6F5), onSurface = Color(0xFF14201D),
    surfaceVariant = Color(0xFFE2E9E6), onSurfaceVariant = Color(0xFF4A5A55),
    outline = Color(0xFF7A8A85), outlineVariant = Color(0xFFCBD5D1), error = Color(0xFFB3261E)
)
private val Dark = darkColorScheme(
    primary = Color(0xFF6FD3BB), onPrimary = Color(0xFF00382D),
    secondaryContainer = Color(0xFF1F4A3F), onSecondaryContainer = Color(0xFFCDE8DF),
    background = Color(0xFF101513), onBackground = Color(0xFFE3EAE7),
    surface = Color(0xFF101513), onSurface = Color(0xFFE3EAE7),
    surfaceVariant = Color(0xFF222B28), onSurfaceVariant = Color(0xFFA9B8B3),
    outline = Color(0xFF74847F), outlineVariant = Color(0xFF36423E), error = Color(0xFFF2B8B5)
)

@Composable
fun AppTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)

@Composable
fun MainScreen(model: MainViewModel, player: PlayerModel) {
    val ui by model.ui.collectAsStateWithLifecycle()
    val job by model.job.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }

    Scaffold(bottomBar = { MiniPlayer(player) { playerOpen = true } }) { inset ->
        Column(Modifier.fillMaxSize().padding(inset)) {
            Label(
                "Tube2MP3",
                Modifier.padding(start = 20.dp, top = 16.dp, bottom = 8.dp),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            TabRow(selectedTabIndex = tab) {
                Tab(tab == 0, { tab = 0 }, text = { Label("Chuyển đổi") })
                Tab(tab == 1, { tab = 1 }, text = {
                    Label(if (ui.tracks.isEmpty()) "Nghe nhạc" else "Nghe nhạc (${ui.tracks.size})")
                })
            }
            if (tab == 0) ConvertTab(ui, job, model) { tab = 1 } else LibraryTab(ui.tracks, model, player)
        }
    }
    if (playerOpen) PlayerScreen(player) { playerOpen = false }
}

@Composable
private fun ConvertTab(ui: UiState, job: Job, model: MainViewModel, openTracks: () -> Unit) {
    val context = LocalContext.current
    val permissions = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        // Từ chối thông báo vẫn tải được; từ chối quyền lưu file (Android 9 trở xuống) thì không.
        if (result[Manifest.permission.WRITE_EXTERNAL_STORAGE] == false) {
            model.showError("App cần quyền lưu file để tải nhạc. Hãy cấp quyền rồi thử lại.")
        } else {
            model.download()
        }
    }
    fun startDownload() {
        val missing = neededPermissions().filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) model.download() else permissions.launch(missing.toTypedArray())
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        val running = job as? Job.Running
        if (running != null) {
            VideoCard(running.video)
            Progress(running, model::cancel)
        } else {
            OutlinedTextField(
                value = ui.link,
                onValueChange = model::setLink,
                modifier = Modifier.fillMaxWidth(),
                label = { Label("Link YouTube") },
                singleLine = true,
                trailingIcon = {
                    if (ui.link.isNotEmpty()) IconButton(model::startOver) {
                        Icon(painterResource(R.drawable.ic_clear), "Xóa link")
                    }
                }
            )
            if (ui.link.isEmpty()) {
                Button(
                    { model.submit(clipboardText(context)) },
                    Modifier.fillMaxWidth().heightIn(min = 52.dp)
                ) { Label("Dán link") }
                Label(
                    "Hoặc trong app YouTube, bấm Chia sẻ rồi chọn Tube2MP3.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (ui.loading) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                    Label(if (ui.updating) "Đang chuẩn bị bộ tải…" else "Đang đọc thông tin video…")
                }
            }
            ui.error?.let { message ->
                Label(message, color = MaterialTheme.colorScheme.error)
                if (Text.videoId(ui.link) != null && ui.video == null && !ui.loading) {
                    OutlinedButton(model::retry) { Label("Thử lại") }
                }
            }
            ui.video?.let { video ->
                VideoCard(video)
                when (job) {
                    is Job.Done -> {
                        Label("Đã lưu vào Music/Tube2MP3.", fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(openTracks) { Label("Nghe file") }
                            OutlinedButton(model::startOver) { Label("Tải video khác") }
                        }
                    }
                    else -> {
                        if (job is Job.Failed) Label(job.message, color = MaterialTheme.colorScheme.error)
                        Quality(ui.kbps, model::setKbps)
                        Button(
                            { startDownload() },
                            Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        ) { Label("Tải MP3") }
                    }
                }
            }
        }
        HorizontalDivider(Modifier.padding(top = 8.dp))
        EngineRow(ui, busy = running != null || ui.loading, onUpdate = model::updateEngine)
    }
}

@Composable
private fun VideoCard(video: Video) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AsyncImage(
            model = video.thumbnail,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
        Label(
            video.title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        Label(
            listOf(video.channel, if (video.seconds > 0) Text.duration(video.seconds) else "")
                .filter { it.isNotBlank() }.joinToString(" · "),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun Quality(selected: Int, onSelect: (Int) -> Unit) {
    Column {
        Label("Chất lượng", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(128, 192, 320).forEach { kbps ->
                FilterChip(selected == kbps, { onSelect(kbps) }, label = { Label("$kbps kbps") })
            }
        }
    }
}

@Composable
private fun Progress(job: Job.Running, onCancel: () -> Unit) {
    val percent = job.percent
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Label(if (percent == null) "${job.step}…" else "${job.step} $percent%")
        if (percent == null) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator({ percent / 100f }, Modifier.fillMaxWidth())
        }
        OutlinedButton(onCancel, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Label("Hủy") }
    }
}

@Composable
private fun EngineRow(ui: UiState, busy: Boolean, onUpdate: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Label("Bộ tải yt-dlp", style = MaterialTheme.typography.labelLarge)
            Label(
                if (ui.updating) "Đang cập nhật…"
                else listOfNotNull(ui.version ?: "bản đi kèm app", ui.updateNote).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        TextButton(onUpdate, enabled = !busy && !ui.updating) { Label("Cập nhật bộ tải") }
    }
}

private fun neededPermissions(): List<String> = when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> listOf(Manifest.permission.POST_NOTIFICATIONS)
    Build.VERSION.SDK_INT <= Build.VERSION_CODES.P -> listOf(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    else -> emptyList()
}

private fun clipboardText(context: Context): String {
    val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
    return if (clip == null || clip.itemCount == 0) "" else clip.getItemAt(0).coerceToText(context).toString()
}


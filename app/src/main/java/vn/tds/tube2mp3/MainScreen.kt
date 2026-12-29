package vn.tds.tube2mp3

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text as Label
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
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
    outline = Color(0xFF7A8A85), outlineVariant = Color(0xFFCBD5D1),
    surfaceContainerLow = Color(0xFFEEF2F0), surfaceContainer = Color(0xFFE8EDEB),
    surfaceContainerHigh = Color(0xFFEEF2F0), surfaceContainerHighest = Color(0xFFDFE6E3), error = Color(0xFFB3261E)
)
private val Dark = darkColorScheme(
    primary = Color(0xFF6FD3BB), onPrimary = Color(0xFF00382D),
    secondaryContainer = Color(0xFF1F4A3F), onSecondaryContainer = Color(0xFFCDE8DF),
    background = Color(0xFF101513), onBackground = Color(0xFFE3EAE7),
    surface = Color(0xFF101513), onSurface = Color(0xFFE3EAE7),
    surfaceVariant = Color(0xFF222B28), onSurfaceVariant = Color(0xFFA9B8B3),
    outline = Color(0xFF74847F), outlineVariant = Color(0xFF36423E),
    surfaceContainerLow = Color(0xFF161C1A), surfaceContainer = Color(0xFF1A211F),
    surfaceContainerHigh = Color(0xFF222B28), surfaceContainerHighest = Color(0xFF2B3532), error = Color(0xFFF2B8B5)
)

@Composable
fun AppTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)

private class Destination(val label: String, val icon: Int)

private val destinations = listOf(
    Destination("Tìm kiếm", R.drawable.ic_search),
    Destination("Tải xuống", R.drawable.ic_download),
    Destination("Nghe nhạc", R.drawable.ic_note)
)

@Composable
fun MainScreen(model: MainViewModel, player: PlayerModel, search: SearchModel, watch: WatchModel) {
    val ui by model.ui.collectAsStateWithLifecycle()
    val saved by Store.state.collectAsStateWithLifecycle()
    val downloads by Downloads.items.collectAsStateWithLifecycle()
    val watching by watch.state.collectAsStateWithLifecycle()
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    val download = rememberDownloader(model)
    val drive by Drive.state.collectAsStateWithLifecycle()
    var accountOpen by rememberSaveable { mutableStateOf(false) }
    val context = VideoContext(
        saved = saved,
        tracks = ui.tracks,
        downloads = downloads,
        open = watch::open,
        download = { download(it) {} },
        cancel = { Downloads.cancel(it.id) },
        listen = { track ->
            watch.close()
            player.start(ui.tracks, track)
        },
        background = { video ->
            val position = watch.positionMs
            val track = saved.trackOf(video, ui.tracks)
            if (track != null) {
                watch.close()
                player.start(listOf(track), track, position)
                playerOpen = true
            } else {
                download(video) {
                    watch.close()
                    player.waitFor(video, position)
                    playerOpen = true
                }
            }
        }
    )

    Scaffold(
        bottomBar = {
            Column {
                MiniPlayer(player, downloads) { playerOpen = true }
                NavigationBar {
                    destinations.forEachIndexed { index, item ->
                        NavigationBarItem(
                            selected = ui.tab == index,
                            onClick = { model.tab(index) },
                            icon = {
                                val active = downloads.count { it.active }
                                BadgedBox({ if (index == 1 && active > 0) Badge { Label("$active") } }) {
                                    Icon(painterResource(item.icon), null)
                                }
                            },
                            label = { Label(item.label) }
                        )
                    }
                }
            }
        }
    ) { inset ->
        Column(Modifier.fillMaxSize().padding(inset)) {
            Row(
                Modifier.padding(start = 16.dp, top = 4.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Label(
                    "Tube2MP3", Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold
                )
                TextButton({ accountOpen = true }) {
                    Label(
                        when {
                            !drive.connected -> "Đăng nhập"
                            drive.message != null -> "Tài khoản: có lỗi"
                            drive.syncing -> "Đang đồng bộ"
                            else -> "Tài khoản"
                        }
                    )
                }
            }
            // Giữ vị trí cuộn của từng tab khi chuyển qua lại.
            val holder = rememberSaveableStateHolder()
            holder.SaveableStateProvider(ui.tab) {
                when (ui.tab) {
                    0 -> SearchTab(search, context, ui.updating)
                    1 -> DownloadTab(ui, model, context)
                    else -> LibraryTab(ui, saved, model, player, context)
                }
            }
        }
    }
    if (watching.video != null) {
        LaunchedEffect(Unit) { player.pause() }
        WatchScreen(watching, watch, context, onPlaying = player::pause)
    }
    if (accountOpen) AccountDialog(drive) { accountOpen = false }
    if (playerOpen) PlayerScreen(player, downloads) { playerOpen = false }
}

/** Xin quyền cần thiết, đưa video vào hàng chờ tải, rồi chạy tiếp phần theo sau. */
@Composable
private fun rememberDownloader(model: MainViewModel): (Video, () -> Unit) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val permissions = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        // Từ chối thông báo vẫn tải được; từ chối quyền lưu file (Android 9 trở xuống) thì không.
        if (result[Manifest.permission.WRITE_EXTERNAL_STORAGE] == false) {
            Toast.makeText(context, "App cần quyền lưu file để tải nhạc.", Toast.LENGTH_LONG).show()
        } else {
            pending?.invoke()
        }
        pending = null
    }
    return { video, then ->
        val run = {
            model.download(video)
            then()
        }
        val missing = neededPermissions().filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            run()
        } else {
            pending = run
            permissions.launch(missing.toTypedArray())
        }
    }
}

@Composable
private fun DownloadTab(ui: UiState, model: MainViewModel, videos: VideoContext) {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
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
            Loading(if (ui.updating) "Đang chuẩn bị bộ tải…" else "Đang đọc thông tin video…")
        }
        ui.error?.let { message ->
            Label(message, color = MaterialTheme.colorScheme.error)
            if (Text.videoId(ui.link) != null && ui.video == null && !ui.loading) {
                OutlinedButton(model::retry) { Label("Thử lại") }
            }
        }
        ui.video?.let { video ->
            VideoCard(video)
            DownloadControl(video, videos)
        }
        Quality(ui.kbps, model::setKbps)
        if (videos.downloads.isNotEmpty()) {
            HorizontalDivider()
            Queue(videos)
        }
        HorizontalDivider()
        EngineRow(ui, busy = videos.downloads.any { it.active } || ui.loading, onUpdate = model::updateEngine)
    }
}

@Composable
private fun Queue(videos: VideoContext) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val active = videos.downloads.count { it.active }
        Label(
            if (active > 0) "Đang tải ($active)" else "Vừa tải",
            Modifier.weight(1f), style = MaterialTheme.typography.titleMedium
        )
        if (videos.downloads.any { !it.active }) {
            TextButton({ Downloads.clearFinished() }) { Label("Dọn danh sách") }
        }
    }
    videos.downloads.forEach { item ->
        Column {
            Label(item.video.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val status = item.status
            if (status is Status.Running) {
                val percent = status.percent
                val bar = Modifier.fillMaxWidth().padding(top = 8.dp)
                if (percent == null) LinearProgressIndicator(bar)
                else LinearProgressIndicator({ percent / 100f }, bar)
            }
            DownloadControl(item.video, videos)
        }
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
        Label("Chất lượng MP3", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(128, 192, 320).forEach { kbps ->
                FilterChip(selected == kbps, { onSelect(kbps) }, label = { Label("$kbps kbps") })
            }
        }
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
    Build.VERSION.SDK_INT <= Build.VERSION_CODES.P -> listOf(
        Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE
    )
    else -> emptyList()
}

private fun clipboardText(context: Context): String {
    val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
    return if (clip == null || clip.itemCount == 0) "" else clip.getItemAt(0).coerceToText(context).toString()
}


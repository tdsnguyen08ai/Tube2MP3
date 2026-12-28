package vn.tds.tube2mp3

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text as Label
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import kotlinx.coroutines.launch

private const val ALL = "all"
private const val FAVORITES = "favorites"

@Composable
fun LibraryTab(ui: UiState, saved: Saved, model: MainViewModel, player: PlayerModel) {
    val tracks = ui.tracks
    val context = LocalContext.current
    val playing by player.state.collectAsStateWithLifecycle()
    val drive by Drive.state.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var chosen by rememberSaveable { mutableStateOf(ALL) }
    var sorting by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Track?>(null) }
    var cutting by remember { mutableStateOf<Track?>(null) }
    var adding by remember { mutableStateOf<Track?>(null) }
    var creating by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Playlist?>(null) }

    if (tracks.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Label(
                "Chưa có bài nào. Nhạc tải xong sẽ nằm ở đây.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }
    val playlist = saved.playlists.find { it.id == chosen }
    val source = remember(tracks, saved, chosen) {
        val byKey = tracks.associateBy { it.key }
        when {
            playlist != null -> playlist.keys.mapNotNull(byKey::get)
            chosen == FAVORITES -> saved.favorites.mapNotNull(byKey::get)
            else -> tracks
        }
    }
    val shown = remember(source, query) {
        val q = query.trim()
        if (q.isEmpty()) source
        else source.filter { it.name.contains(q, true) || it.artist.contains(q, true) }
    }
    val arranging = sorting && playlist != null && query.isBlank()
    fun pick(id: String) { chosen = id; sorting = false }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    playlist == null && chosen != FAVORITES, { pick(ALL) },
                    label = { Label("Tất cả (${tracks.size})") }
                )
                FilterChip(chosen == FAVORITES, { pick(FAVORITES) }, label = { Label("Yêu thích") })
                saved.playlists.forEach { p ->
                    FilterChip(chosen == p.id, { pick(p.id) }, label = { Label(p.name) })
                }
                AssistChip({ creating = true }, label = { Label("Tạo playlist") })
            }
        }
        if (playlist == null && chosen != FAVORITES) item { DriveCard(drive, tracks) }
        item {
            OutlinedTextField(
                query, { query = it },
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                label = { Label("Tìm bài hát, kênh") },
                singleLine = true,
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton({ query = "" }) {
                        Icon(painterResource(R.drawable.ic_clear), "Xóa ô tìm")
                    }
                }
            )
        }
        if (playlist != null) item {
            Row(Modifier.padding(horizontal = 8.dp)) {
                if (source.size > 1) TextButton({ sorting = !sorting }) {
                    Label(if (sorting) "Xong" else "Sắp xếp")
                }
                TextButton({ removing = playlist }) { Label("Xóa playlist") }
            }
        }
        playing.error?.let { message ->
            item { Label(message, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }
        }
        if (shown.isEmpty()) item {
            Label(
                when {
                    query.isNotBlank() -> "Không tìm thấy bài nào."
                    playlist != null -> "Playlist chưa có bài. Vào Tất cả, bấm dấu ba chấm cạnh bài hát để thêm."
                    else -> "Chưa có bài yêu thích. Bấm dấu ba chấm cạnh bài hát để thêm."
                },
                Modifier.padding(16.dp)
            )
        }
        itemsIndexed(shown, key = { _, it -> it.uri.toString() }) { index, track ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    TrackRow(
                        track = track,
                        current = playing.uri == track.uri.toString(),
                        isPlaying = playing.isPlaying,
                        favorite = track.key in saved.favorites,
                        playlist = playlist,
                        drive = drive,
                        onPlay = { player.play(shown, track) },
                        onUpload = {
                            if (drive.connected) Drive.enqueue(listOf(track))
                            else openInDrive(context, listOf(track))
                        },
                        onAdd = { adding = track },
                        onCut = { cutting = track },
                        onDelete = { deleting = track }
                    )
                }
                if (arranging && playlist != null) {
                    IconButton(
                        { Store.change { it.swap(playlist.id, track.key, shown[index - 1].key) } },
                        enabled = index > 0
                    ) { Icon(painterResource(R.drawable.ic_up), "Đưa lên") }
                    IconButton(
                        { Store.change { it.swap(playlist.id, track.key, shown[index + 1].key) } },
                        enabled = index < shown.lastIndex
                    ) { Icon(painterResource(R.drawable.ic_down), "Đưa xuống") }
                }
            }
            HorizontalDivider()
        }
    }

    deleting?.let { track ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Label("Xóa bài này?") },
            text = { Label("\"${track.name}\" sẽ bị xóa khỏi máy. Bản trên Drive (nếu có) vẫn còn.") },
            confirmButton = {
                TextButton({
                    player.forget(track)
                    model.delete(track)
                    deleting = null
                }) { Label("Xóa") }
            },
            dismissButton = { TextButton({ deleting = null }) { Label("Giữ lại") } }
        )
    }
    removing?.let { p ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Label("Xóa playlist \"${p.name}\"?") },
            text = { Label("Các bài hát vẫn còn trong máy.") },
            confirmButton = {
                TextButton({
                    Store.change { it.deletePlaylist(p.id) }
                    pick(ALL)
                    removing = null
                }) { Label("Xóa") }
            },
            dismissButton = { TextButton({ removing = null }) { Label("Giữ lại") } }
        )
    }
    if (creating) NameDialog({ creating = false }) { name -> Store.change { it.createPlaylist(name) } }
    adding?.let { track -> AddDialog(track, saved.playlists) { adding = null } }
    cutting?.let { track -> CutDialog(track, ui, model, player) { cutting = null } }
}

@Composable
private fun NameDialog(onClose: () -> Unit, onSave: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Label("Tạo playlist") },
        text = {
            OutlinedTextField(name, { name = it }, label = { Label("Tên playlist") }, singleLine = true)
        },
        confirmButton = {
            TextButton({ onSave(name); onClose() }, enabled = name.isNotBlank()) { Label("Tạo") }
        },
        dismissButton = { TextButton(onClose) { Label("Hủy") } }
    )
}

@Composable
private fun AddDialog(track: Track, playlists: List<Playlist>, onClose: () -> Unit) {
    if (playlists.isEmpty()) {
        NameDialog(onClose) { name -> Store.change { it.createPlaylist(name, listOf(track.key)) } }
        return
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Label("Thêm vào playlist") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                playlists.forEach { p ->
                    val inside = track.key in p.keys
                    TextButton({
                        Store.change { it.addTo(p.id, track.key) }
                        onClose()
                    }, enabled = !inside) { Label(if (inside) "${p.name} (đã có)" else p.name) }
                }
            }
        },
        confirmButton = { TextButton(onClose) { Label("Đóng") } }
    )
}

@Composable
private fun TrackRow(
    track: Track,
    current: Boolean,
    isPlaying: Boolean,
    favorite: Boolean,
    playlist: Playlist?,
    drive: DriveState,
    onPlay: () -> Unit,
    onUpload: () -> Unit,
    onAdd: () -> Unit,
    onCut: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val accent = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onPlay)
            .padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(
            painterResource(if (current && isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
            if (current && isPlaying) "Tạm dừng" else "Phát",
            tint = accent
        )
        Column(Modifier.weight(1f)) {
            Label(
                if (favorite) "♥ ${track.name}" else track.name, color = accent, maxLines = 2, overflow = TextOverflow.Ellipsis,
                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal
            )
            val cloud = when (track.key) {
                drive.uploading -> "đang tải lên Drive"
                in drive.uploaded -> "đã lên Drive"
                in drive.queue -> "chờ lên Drive"
                else -> ""
            }
            Label(
                listOf(track.artist, Text.duration(track.seconds), cloud)
                    .filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Box {
            IconButton({ menu = true }) { Icon(painterResource(R.drawable.ic_more), "Thêm") }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Label(if (favorite) "Bỏ yêu thích" else "Yêu thích") }, {
                    menu = false
                    Store.change { it.toggleFavorite(track.key) }
                })
                DropdownMenuItem({ Label("Thêm vào playlist") }, { menu = false; onAdd() })
                if (playlist != null) DropdownMenuItem({ Label("Bỏ khỏi playlist này") }, {
                    menu = false
                    Store.change { it.removeFrom(playlist.id, track.key) }
                })
                DropdownMenuItem({ Label("Cắt đoạn làm nhạc chuông") }, { menu = false; onCut() })
                DropdownMenuItem({ Label("Tải lên Drive") }, { menu = false; onUpload() })
                DropdownMenuItem({ Label("Chia sẻ") }, { menu = false; share(context, track) })
                DropdownMenuItem({ Label("Xóa") }, { menu = false; onDelete() })
            }
        }
    }
}

@Composable
private fun DriveCard(drive: DriveState, tracks: List<Track>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val consent = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            runCatching { Drive.parse(context, result.data) }
                .onSuccess { Drive.connected() }.onFailure { Drive.failed(it) }
        } else {
            runCatching { Drive.parse(context, result.data) }.onFailure { Drive.failed(it) }
        }
    }
    fun connect() {
        scope.launch {
            runCatching { Drive.authorize(context) }.onSuccess { auth ->
                val pending = auth.pendingIntent
                if (auth.hasResolution() && pending != null) {
                    consent.launch(IntentSenderRequest.Builder(pending.intentSender).build())
                } else {
                    Drive.connected()
                }
            }.onFailure { Drive.failed(it) }
        }
    }
    val waiting = tracks.filter { it.key !in drive.uploaded }

    Surface(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("Google Drive", style = MaterialTheme.typography.titleMedium)
            Label(
                when {
                    !drive.connected -> "Gửi nhạc sang app Drive, hoặc kết nối để app tự tải lên."
                    drive.queue.isNotEmpty() -> "Đang tải lên, còn ${drive.queue.size} bài."
                    waiting.isEmpty() -> "Tất cả bài đã nằm trong thư mục Tube2MP3 trên Drive."
                    else -> "Còn ${waiting.size} bài chưa lên Drive."
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            drive.message?.let { Label(it, color = MaterialTheme.colorScheme.error) }
            if (drive.connected) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label("Tự tải lên khi có bài mới", Modifier.weight(1f))
                    Switch(drive.auto, { on -> Drive.change { it.copy(auto = on) } })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (waiting.isNotEmpty() && drive.queue.isEmpty()) {
                        Button({ Drive.enqueue(waiting) }) { Label("Tải lên tất cả") }
                    }
                    TextButton({ Drive.disconnect() }) { Label("Ngắt kết nối") }
                }
            } else {
                Button({ openInDrive(context, tracks) }, Modifier.fillMaxWidth()) {
                    Label("Gửi tất cả sang app Drive")
                }
                OutlinedButton({ connect() }, Modifier.fillMaxWidth()) { Label("Kết nối để tự tải lên") }
            }
        }
    }
}

private fun progress(id: String, downloads: List<Download>): String =
    when (val status = downloads.find { it.video.id == id }?.status) {
        is Status.Running -> status.percent?.let { "${status.step} $it%" } ?: status.step
        is Status.Waiting -> "Đang chờ tải"
        else -> "Đang chuẩn bị phát"
    }

@Composable
fun MiniPlayer(player: PlayerModel, downloads: List<Download>, onOpen: () -> Unit) {
    val s by player.state.collectAsStateWithLifecycle()
    if (s.uri == null) return
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Column {
            LinearProgressIndicator(
                { if (s.duration > 0) (s.position.toFloat() / s.duration).coerceIn(0f, 1f) else 0f },
                Modifier.fillMaxWidth()
            )
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Cover(s.cover, Modifier.size(44.dp), 8.dp)
                val title = s.waitingFor?.let { "${progress(it, downloads)} · ${s.title}" } ?: s.title
                Label(title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton(player::toggle) {
                    Icon(
                        painterResource(if (s.isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
                        if (s.isPlaying) "Tạm dừng" else "Phát"
                    )
                }
                IconButton(player::next) { Icon(painterResource(R.drawable.ic_next), "Bài sau") }
                IconButton(player::close) { Icon(painterResource(R.drawable.ic_clear), "Tắt nhạc") }
            }
        }
    }
}

@Composable
fun PlayerScreen(player: PlayerModel, downloads: List<Download>, onClose: () -> Unit) {
    val s by player.state.collectAsStateWithLifecycle()
    BackHandler(onBack = onClose)
    var dragging by remember { mutableStateOf<Float?>(null) }
    val length = s.duration.coerceAtLeast(1).toFloat()
    val at = dragging ?: s.position.toFloat().coerceIn(0f, length)

    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(Modifier.fillMaxWidth()) {
                IconButton(onClose) { Icon(painterResource(R.drawable.ic_down), "Thu nhỏ") }
            }
            Cover(s.cover, Modifier.widthIn(max = 360.dp).fillMaxWidth().aspectRatio(1f), 16.dp)
            Label(
                s.title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
                maxLines = 3, overflow = TextOverflow.Ellipsis
            )
            val waiting = s.waitingFor
            if (waiting != null) {
                Label("${progress(waiting, downloads)}…")
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Label(
                    "Nhạc sẽ tự phát khi tải xong. Bạn có thể tắt màn hình ngay bây giờ.",
                    textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton({
                    player.close()
                    Downloads.cancel(waiting)
                    onClose()
                }) { Label("Hủy") }
                return@Column
            }
            Label(s.artist, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.fillMaxWidth()) {
                Slider(
                    value = at,
                    onValueChange = { dragging = it },
                    valueRange = 0f..length,
                    onValueChangeFinished = {
                        dragging?.let { player.seek(it.toLong()) }
                        dragging = null
                    }
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Label(Text.duration(at.toLong() / 1000), style = MaterialTheme.typography.bodySmall)
                    Label(Text.duration(s.duration / 1000), style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val on = MaterialTheme.colorScheme.primary
                val off = MaterialTheme.colorScheme.onSurfaceVariant
                IconButton(player::toggleShuffle) {
                    Icon(
                        painterResource(R.drawable.ic_shuffle),
                        if (s.shuffle) "Tắt trộn bài" else "Trộn bài",
                        tint = if (s.shuffle) on else off
                    )
                }
                IconButton(player::previous) { Icon(painterResource(R.drawable.ic_prev), "Bài trước") }
                FilledIconButton(player::toggle, Modifier.size(72.dp)) {
                    Icon(
                        painterResource(if (s.isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
                        if (s.isPlaying) "Tạm dừng" else "Phát",
                        Modifier.size(36.dp)
                    )
                }
                IconButton(player::next) { Icon(painterResource(R.drawable.ic_next), "Bài sau") }
                IconButton(player::cycleRepeat) {
                    Icon(
                        painterResource(R.drawable.ic_repeat), "Lặp lại",
                        tint = if (s.repeat == Player.REPEAT_MODE_OFF) off else on
                    )
                }
            }
            Label(
                when (s.repeat) {
                    Player.REPEAT_MODE_ONE -> "Lặp một bài"
                    Player.REPEAT_MODE_ALL -> "Lặp cả danh sách"
                    else -> ""
                },
                style = MaterialTheme.typography.bodySmall
            )
            SpeedAndSleep(s, player)
        }
    }
}

@Composable
private fun SpeedAndSleep(s: Playing, player: PlayerModel) {
    val sleep by PlaybackService.sleep.collectAsStateWithLifecycle()
    var speedMenu by remember { mutableStateOf(false) }
    var sleepMenu by remember { mutableStateOf(false) }
    // Cập nhật số phút còn lại mỗi khi vị trí phát thay đổi.
    val left = remember(sleep, s.position / 1000) {
        (sleep as? Sleep.At)?.let { ((it.time - SystemClock.elapsedRealtime()) / 60_000 + 1).coerceAtLeast(1) }
    }
    fun name(speed: Float) = speed.toString().removeSuffix(".0").replace('.', ',') + "x"

    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box {
            OutlinedButton({ speedMenu = true }) { Label("Tốc độ ${name(s.speed)}") }
            DropdownMenu(speedMenu, { speedMenu = false }) {
                listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { speed ->
                    DropdownMenuItem({ Label(name(speed)) }, { speedMenu = false; player.setSpeed(speed) })
                }
            }
        }
        Box {
            OutlinedButton({ sleepMenu = true }) {
                Label(
                    when {
                        left != null -> "Tắt sau $left phút"
                        sleep == Sleep.EndOfTrack -> "Tắt khi hết bài"
                        else -> "Hẹn giờ tắt"
                    }
                )
            }
            DropdownMenu(sleepMenu, { sleepMenu = false }) {
                listOf(15, 30, 60).forEach { minutes ->
                    DropdownMenuItem(
                        { Label("$minutes phút") }, { sleepMenu = false; player.sleepIn(minutes) }
                    )
                }
                DropdownMenuItem({ Label("Hết bài này") }, {
                    sleepMenu = false
                    PlaybackService.sleep.value = Sleep.EndOfTrack
                })
                if (sleep != Sleep.Off) DropdownMenuItem({ Label("Bỏ hẹn giờ") }, {
                    sleepMenu = false
                    PlaybackService.sleep.value = Sleep.Off
                })
            }
        }
    }
}

@Composable
private fun Cover(data: ByteArray?, modifier: Modifier, corner: Dp) {
    val bitmap = remember(data) {
        data?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() }
    }
    Box(
        modifier.clip(RoundedCornerShape(corner)).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(bitmap, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Icon(
                painterResource(R.drawable.ic_note), null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun share(context: Context, track: Track) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("audio/mpeg")
        .putExtra(Intent.EXTRA_STREAM, track.uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Chia sẻ MP3"))
}

/** Mở màn hình tải lên của app Google Drive, chọn được tài khoản và thư mục. */
private fun openInDrive(context: Context, tracks: List<Track>) {
    val send = if (tracks.size == 1) {
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, tracks[0].uri)
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE)
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList<Uri>(tracks.map { it.uri }))
    }
    send.setType("audio/mpeg")
        .setPackage("com.google.android.apps.docs")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(send)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "Máy chưa cài app Google Drive.", Toast.LENGTH_LONG).show()
    }
}

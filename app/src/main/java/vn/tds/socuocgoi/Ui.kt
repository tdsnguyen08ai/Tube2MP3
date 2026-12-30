package vn.tds.socuocgoi

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val Light = lightColorScheme(
    primary = Color(0xFF2F3E77), onPrimary = Color.White,
    secondaryContainer = Color(0xFFDCE1F5), onSecondaryContainer = Color(0xFF1B2650),
    tertiary = Color(0xFF9A6200), background = Color(0xFFF6F7FA), onBackground = Color(0xFF1A1D27),
    surface = Color(0xFFF6F7FA), onSurface = Color(0xFF1A1D27), surfaceVariant = Color(0xFFE4E7F0),
    onSurfaceVariant = Color(0xFF4E5468), outline = Color(0xFF7C8296), outlineVariant = Color(0xFFCDD2E0),
    surfaceContainerLow = Color(0xFFEFF1F7), surfaceContainer = Color(0xFFEAEDF5),
    surfaceContainerHigh = Color(0xFFF1F3F9), surfaceContainerHighest = Color(0xFFE0E4EF), error = Color(0xFFB3261E)
)
private val Dark = darkColorScheme(
    primary = Color(0xFFB4C1F5), onPrimary = Color(0xFF1B2650),
    secondaryContainer = Color(0xFF35406B), onSecondaryContainer = Color(0xFFDCE1F5),
    tertiary = Color(0xFFF2B84B), background = Color(0xFF12141B), onBackground = Color(0xFFE5E7F0),
    surface = Color(0xFF12141B), onSurface = Color(0xFFE5E7F0), surfaceVariant = Color(0xFF282C3A),
    onSurfaceVariant = Color(0xFFB3B8CA), outline = Color(0xFF858BA0), outlineVariant = Color(0xFF3B4052),
    surfaceContainerLow = Color(0xFF181B24), surfaceContainer = Color(0xFF1C1F2A),
    surfaceContainerHigh = Color(0xFF242835), surfaceContainerHighest = Color(0xFF2E3343), error = Color(0xFFF2B8B5)
)

@Composable
fun AppTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)

val muted @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

fun clock(ms: Long): String {
    val s = ms / 1000
    val tail = "${(s / 60 % 60).toString().padStart(2, '0')}:${(s % 60).toString().padStart(2, '0')}"
    return if (s >= 3600) "${s / 3600}:$tail" else tail
}

private val TIME = DateTimeFormatter.ofPattern("HH:mm")
val DATE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
fun moment(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DATE_TIME)

private fun dayName(day: LocalDate): String {
    val today = LocalDate.now()
    return when (day) {
        today -> "Hôm nay"
        today.minusDays(1) -> "Hôm qua"
        else -> day.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
    }
}

@Composable
fun Root(model: AppModel, actions: Actions) {
    val ui by model.ui.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize()) {
        if (ui.locked) LockScreen(ui, model, actions) else Main(ui, model, actions)
    }
    if (!ui.locked) ui.message?.let { text ->
        AlertDialog(
            onDismissRequest = { model.say(null) }, text = { Text(text) },
            confirmButton = { TextButton({ model.say(null) }) { Text("Đóng") } }
        )
    }
}

@Composable
fun PinField(value: String, label: String, onDone: () -> Unit = {}, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, { text -> onChange(text.filter { it.isDigit() }.take(8)) },
        Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() })
    )
}

@Composable
private fun LockScreen(ui: Ui, model: AppModel, actions: Actions) {
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    val biometric = ui.hasPin && ui.biometric && actions.hasBiometric
    LaunchedEffect(Unit) { if (biometric) actions.askBiometric() }
    LaunchedEffect(ui.wrong, ui.checking) { if (ui.wrong && !ui.checking) pin = "" }
    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        Text("Sổ cuộc gọi", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        if (!ui.hasPin) {
            val ready = pin.length >= 4 && pin == again && !ui.checking
            Text("Đặt mã PIN 4 đến 8 số để khóa app. App không lấy lại được PIN đã quên, nên hãy nhớ kỹ.", color = muted)
            PinField(pin, "Mã PIN mới") { pin = it }
            PinField(again, "Nhập lại mã PIN", { if (ready) model.createPin(pin) }) { again = it }
            if (again.length >= pin.length && again.isNotEmpty() && again != pin) {
                Text("Hai mã PIN chưa giống nhau.", color = MaterialTheme.colorScheme.error)
            }
            Big("Đặt mã PIN", ready) { model.createPin(pin) }
        } else {
            val ready = pin.length >= 4 && ui.wait == 0 && !ui.checking
            PinField(pin, "Mã PIN", { if (ready) model.unlock(pin) }) { pin = it }
            if (ui.wait > 0) Text("Sai nhiều lần. Hãy đợi ${ui.wait} giây.", color = MaterialTheme.colorScheme.error)
            else if (ui.wrong) Text("Mã PIN không đúng.", color = MaterialTheme.colorScheme.error)
            Big(if (ui.checking) "Đang mở…" else "Mở", ready) { model.unlock(pin) }
            if (biometric) OutlinedButton({ actions.askBiometric() }, Modifier.fillMaxWidth()) { Text("Dùng vân tay") }
        }
    }
}

@Composable
fun Big(text: String, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled) { Text(text) }

@Composable
private fun Main(ui: Ui, model: AppModel, actions: Actions) {
    val book by Store.book.collectAsStateWithLifecycle()
    val recording by RecordService.state.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    val opened = book.recs.find { it.id == ui.opened }
    if (opened != null) {
        BackHandler { model.close() }
        DetailScreen(opened, book.tags, model, actions)
        return
    }
    Scaffold(bottomBar = {
        NavigationBar {
            listOf("Cuộc gọi" to R.drawable.ic_call, "Ghi âm" to R.drawable.ic_mic, "Cài đặt" to R.drawable.ic_tune)
                .forEachIndexed { i, (label, icon) ->
                    NavigationBarItem(
                        ui.tab == i, { model.tab(i) }, { Icon(painterResource(icon), null) },
                        label = { Text(if (i == 1 && recording is Recording.Running) "Đang ghi" else label) }
                    )
                }
        }
    }) { inset ->
        Box(Modifier.fillMaxSize().padding(inset)) {
            when (ui.tab) {
                0 -> CallsTab(book, list, model, actions)
                1 -> RecordTab(recording, book, model, actions)
                else -> SettingsTab(ui, model, actions)
            }
        }
    }
}

@Composable
private fun CallsTab(book: Book, list: LazyListState, model: AppModel, actions: Actions) {
    val folder by Store.folder.collectAsStateWithLifecycle()
    val lost by Upkeep.lost.collectAsStateWithLifecycle()
    val scanning by Upkeep.scanning.collectAsStateWithLifecycle()
    val keep by Store.keepDays.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var star by rememberSaveable { mutableStateOf(false) }
    var tag by rememberSaveable { mutableStateOf<String?>(null) }
    var purge by remember { mutableStateOf<List<Rec>?>(null) }
    val all = book.visible
    val shown = remember(book, query, star, tag) {
        all.filter { (!star || it.important) && (tag == null || tag in it.tags) && it.matches(query) }
    }
    val due = remember(book, keep) { book.expired(keep, System.currentTimeMillis()).filter { !it.own } }

    LazyColumn(Modifier.fillMaxSize(), state = list) {
        item {
            Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Sổ cuộc gọi", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                if (folder != null) TextButton({ model.refresh() }, enabled = !scanning) { Text(if (scanning) "Đang quét…" else "Quét lại") }
            }
        }
        if (folder == null) item {
            Panel {
                Text("Chọn thư mục ghi âm của máy", style = MaterialTheme.typography.titleMedium)
                Text(
                    "App đọc các bản ghi mà trình gọi điện của máy đã lưu. Chỉ cần chọn một lần, file mới sẽ tự hiện ở đây.",
                    color = muted
                )
                Big("Chọn thư mục") { actions.pickFolder() }
            }
        }
        if (lost) item {
            Panel {
                Text("Không đọc được thư mục ghi âm. Có thể nó đã bị đổi tên, xóa, hoặc mất quyền.", color = MaterialTheme.colorScheme.error)
                Big("Chọn lại thư mục") { actions.pickFolder() }
            }
        }
        if (due.isNotEmpty()) item {
            Panel {
                Text("${due.size} file gốc đã quá $keep ngày", style = MaterialTheme.typography.titleMedium)
                Text("App không tự xóa file gốc của máy. Bạn muốn xóa thì xác nhận ở đây.", color = muted)
                OutlinedButton({ purge = due }) { Text("Xem và xóa") }
            }
        }
        if (all.isNotEmpty()) {
            item {
                OutlinedTextField(
                    query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    label = { Text("Tìm tên, số, ngày, ghi chú") }, singleLine = true,
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(painterResource(R.drawable.ic_clear), "Xóa ô tìm") }
                    }
                )
            }
            item {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(star, { star = !star }, label = { Text("Quan trọng") })
                    book.tags.forEach { t -> FilterChip(tag == t, { tag = if (tag == t) null else t }, label = { Text(t) }) }
                }
            }
        }
        if (shown.isEmpty() && (folder != null || all.isNotEmpty())) item {
            Text(
                when {
                    all.isNotEmpty() -> "Không có bản ghi nào khớp."
                    scanning -> "Đang quét thư mục…"
                    else -> "Thư mục này chưa có bản ghi nào. Hãy bật ghi âm trong app gọi điện của máy, hoặc chọn thư mục khác trong Cài đặt."
                },
                Modifier.padding(16.dp), color = muted
            )
        }
        var last: LocalDate? = null
        shown.forEach { rec ->
            val day = Instant.ofEpochMilli(rec.time).atZone(ZoneId.systemDefault()).toLocalDate()
            if (day != last) {
                last = day
                item(key = "d$day") {
                    Text(
                        dayName(day), Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                        style = MaterialTheme.typography.labelLarge, color = muted
                    )
                }
            }
            item(key = rec.id) { RecRow(rec) { model.open(rec.id) } }
        }
    }
    purge?.let { recs ->
        Confirm(
            "Xóa ${recs.size} file gốc?",
            "Các file này sẽ bị xóa hẳn khỏi máy, không khôi phục được: " +
                recs.take(5).joinToString(", ") { "${it.title} (${moment(it.time)})" } + if (recs.size > 5) "…" else ".",
            "Xóa", { purge = null }
        ) { model.delete(recs) }
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), content: @Composable () -> Unit) = Surface(
    modifier.fillMaxWidth(),
    shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainer
) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() } }

@Composable
fun Confirm(
    title: String, text: String, action: String, onClose: () -> Unit, cancel: String = "Giữ lại", onYes: () -> Unit
) = AlertDialog(
    onDismissRequest = onClose, title = { Text(title) }, text = { Text(text) },
    confirmButton = { TextButton({ onClose(); onYes() }) { Text(action, color = MaterialTheme.colorScheme.error) } },
    dismissButton = { TextButton(onClose) { Text(cancel) } }
)

@Composable
private fun RecRow(rec: Rec, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(rec.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
            val time = Instant.ofEpochMilli(rec.time).atZone(ZoneId.systemDefault()).format(TIME)
            Text(
                (listOf(time, if (rec.name.isBlank()) "" else rec.number, if (rec.duration > 0) clock(rec.duration) else "") + rec.tags)
                    .filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (rec.note.isNotBlank()) Text(
                rec.note, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            val problem = if (rec.missing) "File gốc không còn" else if (rec.silent) "File im lặng, không dùng được" else null
            if (problem != null) Text(problem, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        if (rec.important) Icon(painterResource(R.drawable.ic_star), "Quan trọng", tint = MaterialTheme.colorScheme.tertiary)
    }
}

@Composable
private fun RecordTab(state: Recording, book: Book, model: AppModel, actions: Actions) {
    val context = LocalContext.current
    val playback by model.playback.collectAsStateWithLifecycle()
    var asking by rememberSaveable { mutableStateOf<Boolean?>(null) }
    fun begin(test: Boolean) {
        model.stop()
        if (actions.hasMicrophone) actions.record(test) else asking = test
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Ghi âm", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (state is Recording.Running) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(14.dp).background(MaterialTheme.colorScheme.error, CircleShape))
                Text(clock(state.ms), style = MaterialTheme.typography.displaySmall)
            }
            Text(
                when {
                    state.silenced -> "Android đang tắt tiếng micro của app, bản ghi sẽ im lặng."
                    state.test -> "Hãy nói vài câu để kiểm tra."
                    else -> "Đang ghi. Nhớ bật loa ngoài."
                },
                color = if (state.silenced) MaterialTheme.colorScheme.error else muted
            )
            LinearProgressIndicator({ (state.level / 12000f).coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
            Button(
                { RecordService.stop(context) }, Modifier.fillMaxWidth().heightIn(min = 56.dp),
                colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError)
            ) { Text("Dừng") }
            return@Column
        }
        when (state) {
            is Recording.Failed -> Text(state.message, color = MaterialTheme.colorScheme.error)
            is Recording.Finished -> Result(state, book, model, playback)
            else -> Unit
        }
        Text("Ghi bằng micro của máy. Trong cuộc gọi, hãy bật loa ngoài để micro thu được tiếng bên kia.", color = muted)
        Big("Bắt đầu ghi") { begin(false) }
        HorizontalDivider()
        Text("Kiểm tra máy", style = MaterialTheme.typography.titleMedium)
        Text(
            "Android thường tắt tiếng micro của app khác trong lúc gọi, nên không phải máy nào cũng ghi được. " +
                "Hãy gọi cho một người quen, bật loa ngoài, mở lại app rồi bấm nút dưới đây.",
            color = muted
        )
        OutlinedButton({ begin(true) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Ghi thử 10 giây") }
    }
    asking?.let { test ->
        AlertDialog(
            onDismissRequest = { asking = null },
            title = { Text("Cần quyền micro") },
            text = {
                Text(
                    "App chỉ dùng micro khi bạn bấm ghi, và luôn hiện thông báo trong lúc ghi. " +
                        "Quyền thông báo dùng để hiện nút Dừng."
                )
            },
            confirmButton = { TextButton({ asking = null; actions.record(test) }) { Text("Tiếp tục") } },
            dismissButton = { TextButton({ asking = null }) { Text("Để sau") } }
        )
    }
}

@Composable
private fun Result(state: Recording.Finished, book: Book, model: AppModel, playback: Playback) {
    val context = LocalContext.current
    val rec = book.recs.find { it.id == state.recId }
    Panel(Modifier) {
        val bad = state.verdict == Verdict.SILENT
        Text(
            when (state.verdict) {
                Verdict.SILENT -> if (state.test) "Máy không thu được tiếng" else "Bản ghi im lặng, coi như chưa ghi được"
                Verdict.WEAK -> "Thu được nhưng tiếng nhỏ hoặc bị ngắt"
                Verdict.OK -> if (state.test) "Micro thu được tiếng" else "Đã ghi xong"
            },
            style = MaterialTheme.typography.titleMedium,
            color = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
        Text(
            when {
                bad && state.blocked -> "Android đã tắt tiếng micro của app trong lúc ghi. Trên máy này, hãy dùng ghi âm có sẵn của app gọi điện."
                bad -> "Hãy kiểm tra micro có bị che hoặc bị tắt trong cài đặt nhanh không, rồi thử lại."
                state.test && !state.inCall -> "Lần thử này không ở trong cuộc gọi, nên chỉ cho biết micro hoạt động. Hãy thử lại trong một cuộc gọi."
                state.test -> "Nghe lại để chắc chắn có cả tiếng bên kia."
                else -> "Đã lưu vào sổ."
            },
            color = muted
        )
        if (state.test && !bad) {
            val uri = remember { android.net.Uri.fromFile(RecordService.testFile(context)).toString() }
            OutlinedButton({ model.toggle(uri) }) {
                Text(if (playback.uri == uri && playback.playing) "Tạm dừng" else "Nghe lại")
            }
        }
        if (rec != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ model.open(rec.id) }) { Text("Mở và đặt tên") }
            if (bad) TextButton({ model.delete(listOf(rec)); RecordService.clear() }) { Text("Xóa bản này") }
        }
    }
}

@Composable
fun Setting(title: String, detail: String? = null, content: @Composable RowScope.() -> Unit = {}) = Row(
    Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
) {
    Column(Modifier.weight(1f)) {
        Text(title)
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = muted)
    }
    content()
}

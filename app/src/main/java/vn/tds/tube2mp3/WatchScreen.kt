package vn.tds.tube2mp3

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text as Label
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

@Composable
fun WatchScreen(state: WatchState, model: WatchModel, videos: VideoContext, onPlaying: () -> Unit) {
    val video = state.video ?: return
    val context = LocalContext.current
    val activity = context as? Activity
    val config = LocalConfiguration.current
    var forced by remember { mutableStateOf(false) }
    var problem by remember(video.id) { mutableStateOf<Int?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val landscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE
    // Máy tính bảng để ngang vẫn đủ chỗ hiện thông tin bên dưới.
    val full = landscape && (forced || config.screenHeightDp < 600)

    fun exitFullscreen() {
        forced = false
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
    BackHandler { if (forced) exitFullscreen() else model.back() }
    DisposableEffect(Unit) {
        onDispose { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }
    HideSystemBars(full)
    // Mở video khi đang gõ dở thì bàn phím phải đóng lại.
    val keyboard = LocalSoftwareKeyboardController.current
    val resting = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        resting.requestFocus()
        keyboard?.hide()
    }

    Surface(Modifier.fillMaxSize().focusRequester(resting).focusable()) {
        Column(
            if (full) Modifier.fillMaxSize().background(Color.Black)
            else Modifier.fillMaxSize().systemBarsPadding()
        ) {
            if (!full) Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(model::back) { Icon(painterResource(R.drawable.ic_down), "Quay lại") }
                Label(
                    if (state.stack.size > 1) "Quay lại video trước" else "Quay lại",
                    Modifier.clickable { model.back() }.padding(8.dp)
                )
            }
            Box(
                if (full) Modifier.fillMaxSize()
                else Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)
            ) {
                val code = problem
                if (code == null) {
                    key(video.id, reload) {
                        YouTubePlayer(video.id, Modifier.fillMaxSize(), { problem = it }, onPlaying) {
                            model.positionMs = it
                        }
                    }
                } else {
                    PlayerProblem(code, { openYouTube(context, video) }) {
                        problem = null
                        reload++
                    }
                }
            }
            if (!full) Details(state, video, model, videos) {
                forced = true
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        }
    }
}

@Composable
private fun PlayerProblem(code: Int, onOpen: () -> Unit, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Label(
            when (code) {
                101, 150 -> "Video này không cho phát trong app khác."
                100 -> "Video này đã bị xóa hoặc ở chế độ riêng tư."
                -1 -> "Trình phát YouTube không phản hồi. Hãy kiểm tra mạng."
                else -> "YouTube không phát được video này trong app (mã $code)."
            },
            color = Color.White
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onOpen) { Label("Mở bằng YouTube") }
            if (code != 100) Button(onRetry) { Label("Thử lại") }
        }
    }
}

@Composable
private fun Details(
    state: WatchState,
    video: Video,
    model: WatchModel,
    videos: VideoContext,
    onFullscreen: () -> Unit
) {
    val context = LocalContext.current
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(video.id) { list.scrollToItem(0) }
    var expanded by remember(video.id) { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), state = list) {
        item {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (video.title.isNotBlank()) {
                    Label(video.title, style = MaterialTheme.typography.titleMedium)
                } else if (state.infoLoading) {
                    Label("Đang đọc thông tin video…")
                }
                val line = listOf(video.channel, Text.views(video.views)).filter { it.isNotBlank() }
                if (line.isNotEmpty()) {
                    Label(line.joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                // Mở từ link mà chưa đọc được tên thì chưa cho tải, vì chưa biết đặt tên file là gì.
                if (video.title.isNotBlank()) {
                    if (!video.live) {
                        Button({ videos.background(video) }, Modifier.fillMaxWidth()) { Label("Nghe nền") }
                        Label(
                            "Tải MP3 rồi tự phát tiếp từ đoạn đang xem. Tắt màn hình vẫn nghe được.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DownloadControl(video, videos)
                }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val later = videos.saved.later.any { it.id == video.id }
                    OutlinedButton(
                        { Store.change { it.toggleLater(video) } }, enabled = later || video.title.isNotBlank()
                    ) { Label(if (later) "Bỏ khỏi Xem sau" else "Lưu xem sau") }
                    OutlinedButton({ shareVideo(context, video) }) { Label("Chia sẻ") }
                    OutlinedButton(onFullscreen) { Label("Toàn màn hình") }
                    OutlinedButton({ openYouTube(context, video) }) { Label("Mở bằng YouTube") }
                }
                if (state.infoError != null && video.title.isBlank()) {
                    Label(state.infoError, color = MaterialTheme.colorScheme.error)
                    OutlinedButton(model::retry) { Label("Thử lại") }
                }
                if (video.description.isNotBlank()) {
                    Label(
                        video.description,
                        Modifier.clickable { expanded = !expanded },
                        maxLines = if (expanded) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Label(
                        if (expanded) "Thu gọn mô tả" else "Xem hết mô tả",
                        Modifier.clickable { expanded = !expanded },
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
        item { Heading("Video liên quan") {} }
        when {
            state.relatedLoading -> item { Loading("Đang tìm video liên quan…") }
            state.relatedError != null -> item { ErrorBlock(state.relatedError, model::retry) }
            state.related.isEmpty() -> item {
                Label("Không có video liên quan.", Modifier.padding(16.dp))
            }
        }
        items(state.related, key = { it.id }) { VideoRow(it, videos) }
    }
}

@Composable
private fun HideSystemBars(hide: Boolean) {
    val view = LocalView.current
    val window = (LocalContext.current as? Activity)?.window ?: return
    DisposableEffect(hide) {
        val bars = WindowCompat.getInsetsController(window, view)
        if (hide) {
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { if (hide) bars.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

/** Nhận tin từ trang chứa trình phát. Trang chỉ gửi được mã lỗi, tín hiệu đang phát và vị trí đang xem. */
private class Bridge(
    private val onError: (Int) -> Unit,
    private val onPlaying: () -> Unit,
    private val onTime: (Long) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun error(code: Int) { main.post { onError(code) } }

    @JavascriptInterface
    fun playing() { main.post { onPlaying() } }

    @JavascriptInterface
    fun time(seconds: Double) { main.post { onTime((seconds * 1000).toLong()) } }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun YouTubePlayer(
    id: String,
    modifier: Modifier,
    onError: (Int) -> Unit,
    onPlaying: () -> Unit,
    onTime: (Long) -> Unit
) {
    val time by rememberUpdatedState(onTime)
    val error by rememberUpdatedState(onError)
    val playing by rememberUpdatedState(onPlaying)
    var web by remember { mutableStateOf<WebView?>(null) }
    val owner = LocalLifecycleOwner.current

    // Trình phát nhúng chỉ được chạy khi đang hiện trên màn hình.
    DisposableEffect(owner, web) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    web?.evaluateJavascript("if(window.player&&player.pauseVideo)player.pauseVideo()", null)
                    web?.onPause()
                }
                Lifecycle.Event.ON_START -> web?.onResume()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(android.graphics.Color.BLACK)
                keepScreenOn = true
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                addJavascriptInterface(Bridge({ error(it) }, { playing() }, { time(it) }), "App")
                webViewClient = object : WebViewClient() {
                    // Link trong trình phát mở ra ngoài, không thay trang của trình phát.
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        if (!request.isForMainFrame) return false
                        if (request.url.scheme == "https") view(view.context, request.url)
                        return true
                    }
                }
                // YouTube yêu cầu app tự khai danh tính qua Referer, lấy từ địa chỉ gốc này.
                loadDataWithBaseURL(ORIGIN, page(id), "text/html", "utf-8", null)
                web = this
            }
        },
        onRelease = { it.destroy() }
    )
}

private const val ORIGIN = "https://vn.tds.tube2mp3"

private fun page(id: String) = """
<!DOCTYPE html>
<html><head>
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="referrer" content="strict-origin-when-cross-origin">
<style>html,body,#p{margin:0;width:100%;height:100%;background:#000;overflow:hidden}</style>
</head><body><div id="p"></div>
<script>
var player, ready=false;
setTimeout(function(){if(!ready)App.error(-1)},20000);
setInterval(function(){if(ready&&player.getCurrentTime)App.time(player.getCurrentTime()||0)},1000);
function onYouTubeIframeAPIReady(){
  player=new YT.Player('p',{width:'100%',height:'100%',videoId:'$id',
    playerVars:{playsinline:1,autoplay:1,fs:0,rel:0,hl:'vi',origin:'$ORIGIN'},
    events:{
      onReady:function(){ready=true},
      onError:function(e){ready=true;App.error(e.data)},
      onStateChange:function(e){if(e.data===1)App.playing()}
    }});
}
</script>
<script src="https://www.youtube.com/iframe_api" onerror="App.error(-1)"></script>
</body></html>
""".trimIndent()

private fun view(context: Context, uri: Uri) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "Máy không có app nào mở được link này.", Toast.LENGTH_LONG).show()
    }
}

private fun openYouTube(context: Context, video: Video) = view(context, Uri.parse(Text.watchUrl(video.id)))

private fun shareVideo(context: Context, video: Video) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, "${video.title}\n${Text.watchUrl(video.id)}".trim())
    context.startActivity(Intent.createChooser(send, "Chia sẻ video"))
}

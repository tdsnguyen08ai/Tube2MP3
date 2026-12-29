package vn.tds.tube2mp3

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text as Label
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Mở bảng đăng nhập của Google. App không nhìn thấy mật khẩu. */
@Composable
fun rememberGoogleLogin(upload: Boolean): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val consent = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        busy = false
        // Người dùng bấm hủy thì parse báo lỗi, nên không cần xét resultCode riêng.
        runCatching { Drive.parse(context, result.data) }
            .onSuccess { Drive.connected(upload) }.onFailure { Drive.failed(it) }
    }
    return {
        if (!busy) {
            busy = true
            scope.launch {
                attempt { Drive.authorize(context) }.onSuccess { auth ->
                    val pending = auth.pendingIntent
                    if (auth.hasResolution() && pending != null) {
                        consent.launch(IntentSenderRequest.Builder(pending.intentSender).build())
                    } else {
                        busy = false
                        Drive.connected(upload)
                    }
                }.onFailure {
                    busy = false
                    Drive.failed(it)
                }
            }
        }
    }
}

@Composable
fun AccountDialog(drive: DriveState, onClose: () -> Unit) {
    val login = rememberGoogleLogin(upload = false)
    AlertDialog(
        onDismissRequest = onClose,
        title = { Label("Tài khoản Google") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!drive.connected) {
                    Label(
                        "Đăng nhập để lịch sử, yêu thích, xem sau và playlist giống nhau trên mọi máy. " +
                            "Dữ liệu nằm trong thư mục Tube2MP3 trên Google Drive của bạn."
                    )
                    drive.message?.let { Label(it, color = MaterialTheme.colorScheme.error) }
                    Button(login, Modifier.fillMaxWidth()) { Label("Đăng nhập Google") }
                } else {
                    drive.email?.let { Label(it, style = MaterialTheme.typography.titleMedium) }
                    Label(
                        when {
                            drive.syncing -> "Đang đồng bộ…"
                            drive.synced == 0L -> "Chưa đồng bộ lần nào."
                            else -> "Đã đồng bộ " + DateUtils.getRelativeTimeSpanString(
                                drive.synced, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS
                            )
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    drive.message?.let { Label(it, color = MaterialTheme.colorScheme.error) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Label("Tự tải MP3 mới lên Drive", Modifier.weight(1f))
                        Switch(drive.auto, { on -> Drive.change { it.copy(auto = on) } })
                    }
                    Button({ Sync.now() }, Modifier.fillMaxWidth(), enabled = !drive.syncing) {
                        Label("Đồng bộ ngay")
                    }
                    OutlinedButton({ Drive.disconnect() }, Modifier.fillMaxWidth()) { Label("Đăng xuất") }
                    Label(
                        "Đăng xuất không xóa gì trên máy này hay trên Drive.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = { TextButton(onClose) { Label("Đóng") } }
    )
}

package vn.tds.socuocgoi

import android.text.format.DateUtils
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun SettingsTab(ui: Ui, model: AppModel, actions: Actions) {
    val folder by Store.folder.collectAsStateWithLifecycle()
    val keep by Store.keepDays.collectAsStateWithLifecycle()
    val drive by Drive.state.collectAsStateWithLifecycle()
    var pin by remember { mutableStateOf(false) }
    var days by remember { mutableStateOf<Int?>(null) }
    var consent by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Cài đặt", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

        Setting("Thư mục ghi âm", folder?.let(Folder::label) ?: "Chưa chọn") {
            OutlinedButton({ actions.pickFolder() }) { Text(if (folder == null) "Chọn" else "Đổi") }
        }
        HorizontalDivider()

        Text("Khóa app", style = MaterialTheme.typography.titleMedium)
        if (actions.hasBiometric) Setting("Mở bằng vân tay") { Switch(ui.biometric, model::setBiometric) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ pin = true }) { Text("Đổi mã PIN") }
            OutlinedButton({ model.lockNow() }) { Text("Khóa ngay") }
        }
        Text(
            "PIN khóa sổ và ghi chú trong app. File gốc trong thư mục của máy vẫn mở được bằng app khác.",
            style = MaterialTheme.typography.bodySmall, color = muted
        )
        HorizontalDivider()

        Text("Tự xóa bản ghi cũ", style = MaterialTheme.typography.titleMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "Không xóa", 30 to "30 ngày", 90 to "90 ngày", 180 to "180 ngày").forEach { (value, label) ->
                FilterChip(keep == value, { if (value == 0) Store.setKeepDays(0) else if (value != keep) days = value }, label = { Text(label) })
            }
        }
        Text(
            "Bản ghi do app tạo sẽ tự xóa. File gốc của máy thì app hỏi bạn trước. Mục quan trọng luôn được giữ.",
            style = MaterialTheme.typography.bodySmall, color = muted
        )
        HorizontalDivider()

        Text("Sao lưu Google Drive", style = MaterialTheme.typography.titleMedium)
        if (!drive.enabled) {
            Text("Đang tắt. App không gửi dữ liệu đi đâu.", color = muted)
            drive.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Big("Bật sao lưu") { consent = true }
        } else {
            Text(
                drive.working?.let { "$it…" } ?: listOfNotNull(
                    drive.email,
                    if (drive.last == 0L) "Chờ sao lưu lần đầu" else "Sao lưu " + DateUtils.getRelativeTimeSpanString(
                        drive.last, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS
                    )
                ).joinToString(" · "),
                color = muted
            )
            drive.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Setting("Chỉ dùng Wi-Fi") { Switch(drive.wifiOnly, { on -> Drive.change { it.copy(wifiOnly = on) }; Backup.now() }) }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ Backup.now() }, enabled = drive.working == null) { Text("Sao lưu ngay") }
                OutlinedButton({ Backup.restore() }, enabled = drive.working == null) { Text("Khôi phục về máy này") }
            }
            TextButton({ Drive.disconnect() }) { Text("Tắt và đăng xuất") }
        }
    }

    days?.let { value ->
        val own = Store.book.value.expired(value, System.currentTimeMillis()).count { it.own }
        Confirm(
            "Tự xóa sau $value ngày?",
            if (own > 0) "Hiện có $own bản ghi do app tạo đã quá hạn và sẽ bị xóa ngay, không khôi phục được."
            else "Từ nay bản ghi do app tạo quá $value ngày sẽ bị xóa, trừ mục quan trọng.",
            "Bật tự xóa", { days = null }, "Hủy"
        ) { Store.setKeepDays(value); model.refresh() }
    }
    if (consent) AlertDialog(
        onDismissRequest = { consent = false }, title = { Text("Bật sao lưu?") },
        text = {
            Text(
                "File ghi âm, tên, số điện thoại và ghi chú sẽ được tải lên thư mục \"${DriveApi.FOLDER}\" trong Google Drive " +
                    "của bạn. Xóa trên máy không xóa bản trên Drive."
            )
        },
        confirmButton = { TextButton({ consent = false; actions.login() }) { Text("Đăng nhập Google") } },
        dismissButton = { TextButton({ consent = false }) { Text("Để sau") } }
    )
    if (pin) ChangePin({ pin = false }, model::changePin)
}

@Composable
private fun ChangePin(onClose: () -> Unit, onSave: (String, String) -> Unit) {
    var old by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose, title = { Text("Đổi mã PIN") },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PinField(old, "PIN cũ") { old = it }
                PinField(new, "PIN mới, 4 đến 8 số") { new = it }
            }
        },
        confirmButton = { TextButton({ onSave(old, new); onClose() }, enabled = old.length >= 4 && new.length >= 4) { Text("Lưu") } },
        dismissButton = { TextButton(onClose) { Text("Hủy") } }
    )
}

package vn.tds.socuocgoi

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.io.File

/** Sổ cuộc gọi, lưu thành một file trong vùng riêng của app. */
object Store {
    private lateinit var app: Context
    private val file by lazy { AtomicFile(File(app.filesDir, "book.json")) }
    private val prefs by lazy { app.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    private val _book = MutableStateFlow(Book())
    val book = _book.asStateFlow()
    private val _folder = MutableStateFlow<Uri?>(null)
    val folder = _folder.asStateFlow()
    private val _keepDays = MutableStateFlow(0)
    /** Số ngày giữ bản ghi; 0 là không tự xóa. */
    val keepDays = _keepDays.asStateFlow()

    /** Gọi khi người dùng đổi thứ cần sao lưu. */
    var onChange: () -> Unit = {}

    val recordings get() = File(app.filesDir, "recordings").apply { mkdirs() }

    fun attach(context: Context) {
        app = context.applicationContext
        runCatching { file.readFully().decodeToString() }.getOrNull()?.let { text ->
            runCatching { Book.fromJson(text) }.onSuccess { _book.value = it }.onFailure {
                // Không ghi đè file hỏng, để còn cứu được.
                file.baseFile.copyTo(File(app.filesDir, "book-hong.json"), overwrite = true)
            }
        }
        _folder.value = prefs.getString("folder", null)?.let(Uri::parse)
        _keepDays.value = prefs.getInt("keep", 0)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            _book.drop(1).collectLatest { book ->
                delay(200)
                write(book)
            }
        }
    }

    @Synchronized
    private fun write(book: Book) {
        val out = file.startWrite()
        try {
            out.write(book.toJson().toByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
        }
    }

    /** Ghi ngay, dùng khi app sắp bị đưa xuống nền. */
    fun flush() = write(_book.value)

    @Synchronized
    fun change(notify: Boolean = true, edit: (Book) -> Book) {
        val new = edit(_book.value)
        if (new == _book.value) return
        _book.value = new
        if (notify) onChange()
    }

    fun setFolder(uri: Uri) {
        prefs.edit().putString("folder", uri.toString()).apply()
        _folder.value = uri
    }

    fun setKeepDays(days: Int) {
        prefs.edit().putInt("keep", days).apply()
        _keepDays.value = days
    }
}

package vn.tds.socuocgoi

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** Quét file mới và dọn bản ghi quá hạn, khi mở app và mỗi giờ một lần. */
object Upkeep {
    private val lock = Mutex()
    val scanning = MutableStateFlow(false)
    /** Thư mục đã chọn không đọc được nữa. */
    val lost = MutableStateFlow(false)

    fun schedule(context: Context) {
        val work = PeriodicWorkRequestBuilder<UpkeepWorker>(1, TimeUnit.HOURS).build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork("upkeep", ExistingPeriodicWorkPolicy.KEEP, work)
    }

    suspend fun run(context: Context) = withContext(Dispatchers.IO) {
        lock.withLock {
            scanning.value = true
            try {
                Store.folder.value?.let { scan(context, it) }
                clean(context)
            } finally {
                scanning.value = false
            }
        }
    }

    private fun scan(context: Context, folder: android.net.Uri) {
        val files = try {
            Folder.list(context.contentResolver, folder)
        } catch (e: Exception) {
            lost.value = true
            return
        }
        lost.value = false
        Store.change { it.scanned(files) }
        // Đọc độ dài sau, để danh sách hiện ngay kể cả khi có hàng nghìn file.
        Store.book.value.recs.filter { it.duration == 0L && !it.missing && !it.hidden }.chunked(20).forEach { part ->
            val lengths = part.associate { it.id to Folder.duration(context, it.uri) }.filterValues { it > 0 }
            Store.change(notify = false) { book ->
                book.copy(recs = book.recs.map { rec -> lengths[rec.id]?.let { rec.copy(duration = it) } ?: rec })
            }
        }
    }

    /** Chỉ tự xóa file do app ghi. File gốc của máy phải được người dùng xác nhận trong app. */
    private fun clean(context: Context) {
        val due = Store.book.value.expired(Store.keepDays.value, System.currentTimeMillis()).filter { it.own }
        val gone = due.filter { Folder.delete(context, it) }.map { it.id }.toSet()
        if (gone.isNotEmpty()) Store.change { it.remove(gone) }
    }
}

class UpkeepWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Upkeep.run(applicationContext)
        return Result.success()
    }
}

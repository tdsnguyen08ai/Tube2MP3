package vn.tds.socuocgoi

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class DriveState(
    /** Mặc định tắt: chưa bật thì app không gửi gì ra ngoài. */
    val enabled: Boolean = false,
    val wifiOnly: Boolean = true,
    val email: String? = null,
    val last: Long = 0,
    val working: String? = null,
    val message: String? = null
)

/** Đăng nhập Google. Quyền drive.file: app chỉ thấy file do chính nó tạo. */
object Drive {
    private lateinit var app: Context
    private val prefs get() = app.getSharedPreferences("drive", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(DriveState())
    val state = _state.asStateFlow()

    fun attach(context: Context) {
        app = context.applicationContext
        Backup.attach(app)
        _state.value = DriveState(
            enabled = prefs.getBoolean("enabled", false), wifiOnly = prefs.getBoolean("wifi", true),
            email = prefs.getString("email", null), last = prefs.getLong("last", 0)
        )
    }

    @Synchronized
    fun change(edit: (DriveState) -> DriveState) {
        _state.update(edit)
        val s = _state.value
        prefs.edit().putBoolean("enabled", s.enabled).putBoolean("wifi", s.wifiOnly)
            .putString("email", s.email).putLong("last", s.last).apply()
    }

    suspend fun authorize(context: Context): AuthorizationResult {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.file"))).build()
        return suspendCancellableCoroutine { done ->
            Identity.getAuthorizationClient(context).authorize(request)
                .addOnSuccessListener { if (done.isActive) done.resume(it) }
                .addOnFailureListener { if (done.isActive) done.resumeWithException(it) }
        }
    }

    fun parse(context: Context, data: Intent?): AuthorizationResult =
        Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)

    fun connected() {
        change { it.copy(enabled = true, message = null) }
        Backup.now()
    }

    fun disconnect() {
        Backup.stop()
        change { DriveState(wifiOnly = it.wifiOnly) }
        // Bỏ dấu đã sao lưu: lần sau có thể là tài khoản khác.
        Store.change(notify = false) { b -> b.copy(recs = b.recs.map { it.copy(driveId = "") }) }
        runCatching { Identity.getSignInClient(app).signOut() }
    }

    fun failed(e: Throwable) {
        val code = (e as? ApiException)?.statusCode
        change {
            it.copy(
                message = when (code) {
                    16, 12501 -> "Bạn chưa cho phép kết nối."
                    7 -> "Không có mạng. Hãy thử lại."
                    else -> "Chưa đăng nhập được Google (mã ${code ?: e.javaClass.simpleName}). " +
                        "Cần đăng ký app với Google trước."
                }
            )
        }
    }
}

object Backup {
    private const val WORK = "backup"
    private lateinit var app: Context
    /** Có thay đổi trong lúc đang sao lưu, cần chạy thêm một lượt. */
    @Volatile var dirty = false

    fun attach(context: Context) { app = context }
    fun now() = schedule(0, false)
    fun restore() = schedule(0, true)

    fun soon() {
        if (Drive.state.value.working != null) dirty = true else schedule(30, false)
    }

    fun stop() { WorkManager.getInstance(app).cancelUniqueWork(WORK) }

    private fun schedule(seconds: Long, restore: Boolean) {
        if (!Drive.state.value.enabled) return
        val network = if (Drive.state.value.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        val work = OneTimeWorkRequestBuilder<BackupWorker>()
            .setInputData(workDataOf("restore" to restore))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .setInitialDelay(seconds, TimeUnit.SECONDS).build()
        WorkManager.getInstance(app).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, work)
    }
}

class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (!Drive.state.value.enabled) return@withContext Result.success()
        var token: String? = null
        Drive.change { it.copy(working = "Đang kết nối", message = null) }
        try {
            val auth = Drive.authorize(applicationContext)
            token = auth.accessToken
            if (auth.hasResolution() || token == null) {
                Drive.change { it.copy(enabled = false, message = "Google yêu cầu đăng nhập lại.") }
                return@withContext Result.failure()
            }
            val api = DriveApi(token)
            val email = runCatching { api.email() }.getOrNull()
            if (inputData.getBoolean("restore", false)) restore(api)
            do {
                Backup.dirty = false
                backup(api)
            } while (Backup.dirty && !isStopped)
            Drive.change { it.copy(email = email ?: it.email, last = System.currentTimeMillis()) }
            Result.success()
        } catch (e: DriveApi.Rejected) {
            val body = e.body.lowercase()
            when {
                "storagequota" in body -> stop("Google Drive đã đầy.")
                "accessnotconfigured" in body || "has not been used" in body -> stop("Chưa bật Google Drive API cho app.")
                runAttemptCount < 4 -> {
                    if (e.status == 401) token?.let { runCatching { GoogleAuthUtil.clearToken(applicationContext, it) } }
                    Result.retry()
                }
                else -> stop("Google Drive từ chối (mã ${e.status}). Hãy thử đăng nhập lại.")
            }
        } catch (e: IOException) {
            Result.retry()
        } catch (e: JSONException) {
            stop("Không đọc được sổ trên Drive.")
        } catch (e: ApiException) {
            if (runAttemptCount < 4) Result.retry() else {
                Drive.failed(e)
                Result.failure()
            }
        } finally {
            Drive.change { it.copy(working = null) }
        }
    }

    private fun backup(api: DriveApi) {
        val folder = api.folder()
        val remote = api.readBook(folder)
        Store.change(notify = false) { DriveApi.withRemoteNotes(it, remote) }
        val waiting = Store.book.value.recs.filter { it.driveId.isEmpty() && !it.missing && !it.hidden && !it.silent }
        waiting.forEachIndexed { i, rec ->
            if (isStopped) return
            Drive.change { it.copy(working = "Đang tải lên ${i + 1}/${waiting.size}") }
            val resolver = applicationContext.contentResolver
            val uri = Uri.parse(rec.uri)
            // Người dùng có thể vừa xóa file trong lúc chờ.
            val size = runCatching { resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull()
                ?: return@forEachIndexed
            val id = resolver.openInputStream(uri)?.use { api.upload(folder, rec.fileName, it, size) }
                ?: return@forEachIndexed
            Store.change(notify = false) { book -> book.edit(rec.id) { it.copy(driveId = id) } }
        }
        val merged = DriveApi.forDrive(Store.book.value, remote)
        if (merged != remote) api.writeBook(folder, merged)
    }

    private fun restore(api: DriveApi) {
        val remote = api.readBook(api.folder())
        val list = DriveApi.toRestore(Store.book.value, remote)
        list.forEachIndexed { i, rec ->
            if (isStopped) return
            Drive.change { it.copy(working = "Đang khôi phục ${i + 1}/${list.size}") }
            val type = rec.fileName.substringAfterLast('.', "m4a").filter { it.isLetterOrDigit() }.take(5)
            val target = File(Store.recordings, "drive-${Rec.newId()}.$type")
            api.download(rec.driveId, target)
            Store.change(notify = false) {
                it.add(rec.copy(id = Rec.newId(), uri = Uri.fromFile(target).toString(), missing = false, hidden = false))
            }
        }
    }

    private fun stop(message: String): Result {
        Drive.change { it.copy(message = message) }
        return Result.failure()
    }
}

package vn.tds.tube2mp3

import android.content.Context
import android.content.Intent
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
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
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class DriveState(
    val connected: Boolean = false,
    val auto: Boolean = false,
    val uploaded: Set<String> = emptySet(),
    val queue: Set<String> = emptySet(),
    val uploading: String? = null,
    val message: String? = null,
    val email: String? = null,
    /** Lần đồng bộ thành công gần nhất. */
    val synced: Long = 0,
    val syncing: Boolean = false
)

/** Đăng nhập Google, kết nối Drive và hàng chờ tải lên. Quyền drive.file: app chỉ thấy file do chính nó tạo. */
object Drive {
    private const val WORK = "drive-upload"
    private lateinit var app: Context
    private val prefs get() = app.getSharedPreferences("drive", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(DriveState())
    val state = _state.asStateFlow()

    fun attach(context: Context) {
        app = context.applicationContext
        Sync.attach(context)
        _state.value = DriveState(
            connected = prefs.getBoolean("connected", false),
            auto = prefs.getBoolean("auto", false),
            uploaded = prefs.getStringSet("uploaded", emptySet()).orEmpty().toSet(),
            queue = prefs.getStringSet("queue", emptySet()).orEmpty().toSet(),
            email = prefs.getString("email", null),
            synced = prefs.getLong("synced", 0)
        )
    }

    @Synchronized
    fun change(edit: (DriveState) -> DriveState) {
        _state.update(edit)
        val s = _state.value
        prefs.edit()
            .putBoolean("connected", s.connected)
            .putBoolean("auto", s.auto)
            .putStringSet("uploaded", s.uploaded)
            .putStringSet("queue", s.queue)
            .putString("email", s.email)
            .putLong("synced", s.synced)
            .apply()
    }

    suspend fun authorize(context: Context): AuthorizationResult {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.file")))
            .build()
        return suspendCancellableCoroutine { done ->
            Identity.getAuthorizationClient(context).authorize(request)
                .addOnSuccessListener { if (done.isActive) done.resume(it) }
                .addOnFailureListener { if (done.isActive) done.resumeWithException(it) }
        }
    }

    fun parse(context: Context, data: Intent?): AuthorizationResult =
        Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)

    /** @param upload true nếu người dùng kết nối để tự tải MP3 lên, không chỉ để đồng bộ. */
    fun connected(upload: Boolean) {
        change { it.copy(connected = true, auto = it.auto || upload, message = null) }
        Sync.now()
    }

    fun disconnect() {
        WorkManager.getInstance(app).cancelUniqueWork(WORK)
        Sync.stop()
        change { DriveState(uploaded = it.uploaded) }
        // Để lần đăng nhập sau được chọn lại tài khoản.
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

    fun enqueue(tracks: List<Track>) {
        val keys = tracks.map { it.key }.filter { it !in _state.value.uploaded }
        if (keys.isEmpty()) return
        change { it.copy(queue = it.queue + keys, message = null) }
        val work = OneTimeWorkRequestBuilder<UploadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(app).enqueueUniqueWork(WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, work)
    }
}

/** Token đăng nhập; null nếu Google bắt người dùng đăng nhập lại. */
private suspend fun Context.driveToken(): String? {
    val auth = Drive.authorize(this)
    if (!auth.hasResolution()) auth.accessToken?.let { return it }
    Drive.change { it.copy(connected = false, message = "Google yêu cầu đăng nhập lại.") }
    return null
}

/** Việc chạy nền với Drive: mất mạng hay lỗi tạm thời thì Android tự chạy lại sau. */
abstract class DriveWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    abstract suspend fun run(api: DriveApi)
    abstract fun stopped(message: String)
    abstract fun ended()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        var token: String? = null
        try {
            token = applicationContext.driveToken() ?: return@withContext Result.failure()
            run(DriveApi(token))
            Result.success()
        } catch (e: DriveApi.Rejected) {
            val body = e.body.lowercase()
            when {
                "storagequota" in body -> stop("Google Drive đã đầy.")
                "accessnotconfigured" in body || "has not been used" in body ->
                    stop("Chưa bật Google Drive API cho app.")
                runAttemptCount < 4 -> {
                    // Token cũ bị từ chối thì bỏ đi để lần sau lấy token mới.
                    if (e.status == 401) token?.let { runCatching { GoogleAuthUtil.clearToken(applicationContext, it) } }
                    Result.retry()
                }
                else -> stop("Google Drive từ chối (mã ${e.status}). Hãy thử đăng nhập lại.")
            }
        } catch (e: UserError) {
            stop(e.message.orEmpty())
        } catch (e: IOException) {
            Result.retry()
        } catch (e: JSONException) {
            if (runAttemptCount < 4) Result.retry() else stop("Không đọc được dữ liệu đồng bộ trên Drive.")
        } catch (e: ApiException) {
            if (runAttemptCount < 4) Result.retry() else {
                Drive.failed(e)
                Result.failure()
            }
        } finally {
            ended()
        }
    }

    private fun stop(message: String): Result {
        stopped(message)
        return Result.failure()
    }
}

/** Tải lần lượt các file trong hàng chờ. */
class UploadWorker(context: Context, params: WorkerParameters) : DriveWorker(context, params) {
    override suspend fun run(api: DriveApi) {
        val folder = api.folder()
        while (!isStopped) {
            val key = Drive.state.value.queue.firstOrNull() ?: break
            val track = Library.list(applicationContext).find { it.key == key }
            if (track != null) {
                Drive.change { it.copy(uploading = key) }
                upload(api, folder, track)
                Drive.change { it.copy(uploaded = it.uploaded + key) }
            }
            Drive.change { it.copy(queue = it.queue - key) }
        }
    }

    private fun upload(api: DriveApi, folder: String, track: Track) {
        val resolver = applicationContext.contentResolver
        val size = resolver.openAssetFileDescriptor(track.uri, "r")?.use { it.length } ?: return
        val input = resolver.openInputStream(track.uri) ?: throw IOException("open failed")
        input.use { api.upload(folder, "${track.name}.mp3", it, size) }
    }

    override fun stopped(message: String) = Drive.change { it.copy(queue = emptySet(), message = message) }
    override fun ended() = Drive.change { it.copy(uploading = null) }
}

/** Đồng bộ lịch sử, yêu thích, xem sau và playlist giữa các máy. */
class SyncWorker(context: Context, params: WorkerParameters) : DriveWorker(context, params) {
    override suspend fun run(api: DriveApi) {
        Drive.change { it.copy(syncing = true) }
        val email = runCatching { api.email() }.getOrNull()
        api.sync(Store::exchange)
        Drive.change { it.copy(email = email ?: it.email, synced = System.currentTimeMillis(), message = null) }
    }

    override fun stopped(message: String) = Drive.change { it.copy(message = message) }
    override fun ended() = Drive.change { it.copy(syncing = false) }
}

object Sync {
    private const val WORK = "sync"
    private const val STALE = 5 * 60 * 1000L
    private lateinit var app: Context

    fun attach(context: Context) { app = context.applicationContext }

    fun now() = schedule(0)

    /** Sau khi đổi gì đó: đợi 10 giây để gộp nhiều thay đổi liên tiếp vào một lần. */
    fun soon() = schedule(10)

    /** Mở app: lấy thay đổi từ máy khác nếu đã lâu chưa đồng bộ. */
    fun ifStale() {
        if (System.currentTimeMillis() - Drive.state.value.synced > STALE) now()
    }

    fun stop() { WorkManager.getInstance(app).cancelUniqueWork(WORK) }

    private fun schedule(seconds: Long) {
        if (!Drive.state.value.connected) return
        val work = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .setInitialDelay(seconds, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(app).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, work)
    }
}

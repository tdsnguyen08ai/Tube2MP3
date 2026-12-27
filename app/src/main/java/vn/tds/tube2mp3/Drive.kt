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
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class DriveState(
    val connected: Boolean = false,
    val auto: Boolean = false,
    val uploaded: Set<String> = emptySet(),
    val queue: Set<String> = emptySet(),
    val uploading: String? = null,
    val message: String? = null
)

/** Kết nối Drive và hàng chờ tải lên. Quyền drive.file: app chỉ thấy file do chính nó tạo. */
object Drive {
    private const val WORK = "drive-upload"
    private lateinit var app: Context
    private val prefs get() = app.getSharedPreferences("drive", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(DriveState())
    val state = _state.asStateFlow()

    fun attach(context: Context) {
        app = context.applicationContext
        _state.value = DriveState(
            connected = prefs.getBoolean("connected", false),
            auto = prefs.getBoolean("auto", false),
            uploaded = prefs.getStringSet("uploaded", emptySet()).orEmpty().toSet(),
            queue = prefs.getStringSet("queue", emptySet()).orEmpty().toSet()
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

    fun connected() = change { it.copy(connected = true, auto = true, message = null) }

    fun disconnect() {
        WorkManager.getInstance(app).cancelUniqueWork(WORK)
        change { it.copy(connected = false, auto = false, queue = emptySet(), uploading = null, message = null) }
    }

    fun failed(e: Throwable) {
        val code = (e as? ApiException)?.statusCode
        change {
            it.copy(
                message = when (code) {
                    16, 12501 -> "Bạn chưa cho phép kết nối."
                    7 -> "Không có mạng. Hãy thử lại."
                    else -> "Chưa kết nối được Google Drive (mã ${code ?: e.javaClass.simpleName}). " +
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

/** Tải lần lượt các file trong hàng chờ; mất mạng thì Android tự chạy lại sau. */
class UploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private class Rejected(val status: Int, val body: String) : IOException("HTTP $status")

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val auth = Drive.authorize(applicationContext)
            val token = auth.accessToken
            if (auth.hasResolution() || token == null) {
                Drive.change { it.copy(connected = false, message = "Google yêu cầu kết nối lại Drive.") }
                return@withContext Result.failure()
            }
            val folder = folder(token)
            while (!isStopped) {
                val key = Drive.state.value.queue.firstOrNull() ?: break
                val track = Library.list(applicationContext).find { it.key == key }
                if (track != null) {
                    Drive.change { it.copy(uploading = key) }
                    upload(token, folder, track)
                    Drive.change { it.copy(uploaded = it.uploaded + key) }
                }
                Drive.change { it.copy(queue = it.queue - key) }
            }
            Result.success()
        } catch (e: Rejected) {
            val body = e.body.lowercase()
            when {
                "storagequota" in body -> stop("Google Drive đã đầy.")
                "accessnotconfigured" in body || "has not been used" in body ->
                    stop("Chưa bật Google Drive API cho app.")
                runAttemptCount < 4 -> Result.retry()
                else -> stop("Google Drive từ chối (mã ${e.status}). Hãy thử kết nối lại.")
            }
        } catch (e: IOException) {
            Result.retry()
        } catch (e: ApiException) {
            if (runAttemptCount < 4) Result.retry() else { Drive.failed(e); Result.failure() }
        } finally {
            Drive.change { it.copy(uploading = null) }
        }
    }

    private fun stop(message: String): Result {
        Drive.change { it.copy(queue = emptySet(), message = message) }
        return Result.failure()
    }

    private fun folder(token: String): String {
        val query = "name='Tube2MP3' and mimeType='$FOLDER_TYPE' and trashed=false"
        val found = open("$API/files?fields=files(id)&q=" + URLEncoder.encode(query, "UTF-8"), token)
        val files = JSONObject(read(found)).optJSONArray("files")
        if (files != null && files.length() > 0) return files.getJSONObject(0).getString("id")
        val create = open("$API/files?fields=id", token, "POST")
        send(create, JSONObject().put("name", "Tube2MP3").put("mimeType", FOLDER_TYPE))
        return JSONObject(read(create)).getString("id")
    }

    private fun upload(token: String, folder: String, track: Track) {
        val resolver = applicationContext.contentResolver
        val size = resolver.openAssetFileDescriptor(track.uri, "r")?.use { it.length } ?: return
        val start = open("$UPLOAD/files?uploadType=resumable&fields=id", token, "POST")
        start.setRequestProperty("X-Upload-Content-Type", "audio/mpeg")
        start.setRequestProperty("X-Upload-Content-Length", size.toString())
        send(
            start,
            JSONObject().put("name", "${track.name}.mp3")
                .put("parents", org.json.JSONArray().put(folder))
        )
        read(start)
        val session = start.getHeaderField("Location") ?: throw IOException("no upload session")
        val put = open(session, token, "PUT")
        put.doOutput = true
        put.setFixedLengthStreamingMode(size)
        put.setRequestProperty("Content-Type", "audio/mpeg")
        val input = resolver.openInputStream(track.uri) ?: throw IOException("open failed")
        input.use { source -> put.outputStream.use { source.copyTo(it) } }
        read(put)
    }

    private fun open(url: String, token: String, method: String = "GET") =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 60_000
            setRequestProperty("Authorization", "Bearer $token")
        }

    private fun send(connection: HttpURLConnection, body: JSONObject) {
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        connection.outputStream.use { it.write(body.toString().toByteArray()) }
    }

    private fun read(connection: HttpURLConnection): String {
        val status = connection.responseCode
        if (status in 200..299) return connection.inputStream.bufferedReader().use { it.readText() }
        throw Rejected(status, connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty())
    }

    private companion object {
        const val API = "https://www.googleapis.com/drive/v3"
        const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"
        const val FOLDER_TYPE = "application/vnd.google-apps.folder"
    }
}

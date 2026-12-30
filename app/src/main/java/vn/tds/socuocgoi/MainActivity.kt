package vn.tds.socuocgoi

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/** Các việc cần tới Activity, để giao diện gọi. */
interface Actions {
    fun pickFolder()
    fun pickContact(recId: String)
    fun record(test: Boolean)
    fun login()
    fun askBiometric()
    val hasBiometric: Boolean
    val hasMicrophone: Boolean
}

class MainActivity : FragmentActivity(), Actions {
    private val model: AppModel by viewModels()
    private var contactFor: String? = null
    private var testNext = false

    private val folderPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data ?: return@registerForActivityResult
        val uri = data.data ?: return@registerForActivityResult
        val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        runCatching { contentResolver.takePersistableUriPermission(uri, flags) }
            .onSuccess { model.chooseFolder(uri) }
            .onFailure { model.say("Android không cho giữ quyền đọc thư mục này. Hãy chọn thư mục khác.") }
    }

    private val contactPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val id = contactFor
        val uri = result.data?.data
        contactFor = null
        if (id != null && uri != null) runCatching {
            // Chỉ đọc được đúng một liên hệ vừa chọn nên không cần quyền danh bạ.
            contentResolver.query(uri, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val name = c.getString(0).orEmpty()
                    val number = c.getString(1).orEmpty()
                    model.edit(id) { it.copy(name = name, number = number) }
                }
            }
        }
    }

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        // Từ chối thông báo vẫn ghi được, từ chối micro thì không.
        if (hasMicrophone) RecordService.start(this, testNext)
        else model.say("Chưa có quyền micro nên không ghi được. Bạn có thể cấp trong Cài đặt của máy.")
    }

    private val consent = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        runCatching { Drive.parse(this, result.data) }.onSuccess { Drive.connected() }.onFailure { Drive.failed(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        contactFor = savedInstanceState?.getString("contact")
        // Không cho chụp màn hình và không hiện nội dung ở danh sách app gần đây.
        if (!BuildConfig.SMOKE) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        setContent { AppTheme { Root(model, this) } }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("contact", contactFor)
    }

    override fun onStart() {
        super.onStart()
        model.returned()
    }

    override fun onStop() {
        if (!isChangingConfigurations) model.left()
        super.onStop()
    }

    override fun pickFolder() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
        )
        intent.putExtra("android.provider.extra.INITIAL_URI", Store.folder.value ?: Folder.guess())
        runCatching { folderPicker.launch(intent) }.onFailure { model.say("Máy không có trình chọn thư mục.") }
    }

    override fun pickContact(recId: String) {
        contactFor = recId
        runCatching { contactPicker.launch(Intent(Intent.ACTION_PICK, Phone.CONTENT_URI)) }
            .onFailure { model.say("Máy không có app Danh bạ.") }
    }

    override val hasMicrophone get() = granted(Manifest.permission.RECORD_AUDIO)
    private fun granted(name: String) = ContextCompat.checkSelfPermission(this, name) == PackageManager.PERMISSION_GRANTED

    override fun record(test: Boolean) {
        testNext = test
        val wanted = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filterNot(::granted)
        if (wanted.isEmpty()) RecordService.start(this, test) else permissions.launch(wanted.toTypedArray())
    }

    override fun login() {
        lifecycleScope.launch {
            try {
                val auth = Drive.authorize(this@MainActivity)
                val pending = auth.pendingIntent
                if (auth.hasResolution() && pending != null) {
                    consent.launch(IntentSenderRequest.Builder(pending.intentSender).build())
                } else Drive.connected()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Drive.failed(e)
            }
        }
    }

    override val hasBiometric
        get() = BiometricManager.from(this).canAuthenticate(BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

    override fun askBiometric() {
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Mở Sổ cuộc gọi")
            .setNegativeButtonText("Dùng mã PIN")
            .setAllowedAuthenticators(BIOMETRIC_WEAK)
            .build()
        BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = model.unlockedByBiometric()
        }).authenticate(info)
    }
}

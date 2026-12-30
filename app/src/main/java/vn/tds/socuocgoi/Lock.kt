package vn.tds.socuocgoi

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Mã PIN chỉ lưu dạng băm. Sai nhiều lần thì phải đợi lâu dần. */
class Lock(context: Context) {
    private val prefs = context.getSharedPreferences("lock", Context.MODE_PRIVATE)

    val hasPin get() = prefs.contains("hash")
    var biometric: Boolean
        get() = prefs.getBoolean("biometric", true)
        set(value) = prefs.edit().putBoolean("biometric", value).apply()

    fun set(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit().putString("salt", encode(salt)).putString("hash", encode(hash(pin, salt)))
            .putInt("fails", 0).putLong("until", 0).apply()
    }

    /** Số giây còn phải đợi trước khi được thử lại. */
    fun waitSeconds(now: Long = System.currentTimeMillis()): Int {
        val left = prefs.getLong("until", 0) - now
        // Chỉnh lùi đồng hồ không làm thời gian chờ dài vô lý.
        return if (left <= 0) 0 else (left / 1000 + 1).coerceAtMost(MAX_WAIT.toLong()).toInt()
    }

    fun check(pin: String): Boolean {
        if (waitSeconds() > 0) return false
        val salt = Base64.decode(prefs.getString("salt", ""), Base64.NO_WRAP)
        val good = Base64.decode(prefs.getString("hash", ""), Base64.NO_WRAP)
        if (MessageDigest.isEqual(hash(pin, salt), good)) {
            prefs.edit().putInt("fails", 0).putLong("until", 0).apply()
            return true
        }
        val fails = prefs.getInt("fails", 0) + 1
        val wait = penalty(fails)
        prefs.edit().putInt("fails", fails)
            .putLong("until", if (wait == 0) 0 else System.currentTimeMillis() + wait * 1000L).commit()
        return false
    }

    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)

    companion object {
        const val MAX_WAIT = 3600

        /** 5 lần đầu không phải đợi, sau đó 30 giây, 1 phút, 2 phút... tối đa 1 giờ. */
        fun penalty(fails: Int): Int =
            if (fails < 5) 0 else (30L shl (fails - 5).coerceAtMost(10)).coerceAtMost(MAX_WAIT.toLong()).toInt()

        private fun hash(pin: String, salt: ByteArray): ByteArray =
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)).encoded
    }
}

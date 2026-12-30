package vn.tds.socuocgoi

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.attach(this)
        Drive.attach(this)
        Store.onChange = Backup::soon
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Đang ghi âm", NotificationManager.IMPORTANCE_LOW)
        )
        Upkeep.schedule(this)
    }

    companion object { const val CHANNEL = "recording" }
}

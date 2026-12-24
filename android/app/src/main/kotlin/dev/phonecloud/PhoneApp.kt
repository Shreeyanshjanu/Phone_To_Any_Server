package dev.phonecloud

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class PhoneApp : Application() {

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel(this)
    }

    companion object {
        const val CHANNEL_WORKERS = "workers"

        fun ensureNotificationChannel(context: android.content.Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(NotificationManager::class.java) ?: return
                val existing = manager.getNotificationChannel(CHANNEL_WORKERS)
                if (existing == null) {
                    val channel = NotificationChannel(
                        CHANNEL_WORKERS,
                        "Active servers",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Controls for running Python scripts, FastAPI apps, and static sites."
                        setShowBadge(false)
                    }
                    manager.createNotificationChannel(channel)
                }
            }
        }
    }
}

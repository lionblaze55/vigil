/*
 * The application object: owns the stores everything else reads (cameras and settings) and
 * creates the notification channels.
 */
package io.github.lionblaze55.vigil

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import io.github.lionblaze55.vigil.data.CameraStore
import io.github.lionblaze55.vigil.data.SettingsStore

class VigilApp : Application() {
    lateinit var settings: SettingsStore
        private set
    lateinit var cameras: CameraStore
        private set
    lateinit var views: io.github.lionblaze55.vigil.data.ViewStore
        private set

    override fun onCreate() {
        super.onCreate()
        settings = SettingsStore(this)
        cameras = CameraStore(this)
        views = io.github.lionblaze55.vigil.data.ViewStore(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_LIVE, "Live listening", NotificationManager.IMPORTANCE_LOW)
            .apply { description = "Shown while a camera plays in the background" })
        nm.createNotificationChannel(NotificationChannel(CHANNEL_RECORDER, "Motion recording", NotificationManager.IMPORTANCE_LOW)
            .apply { description = "Shown while Vigil records motion from your cameras" })
    }

    companion object {
        const val CHANNEL_LIVE = "live"
        const val CHANNEL_RECORDER = "recorder"
    }
}

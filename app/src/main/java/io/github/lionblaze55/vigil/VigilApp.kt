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
import io.github.lionblaze55.vigil.data.ViewStore
import io.github.lionblaze55.vigil.log.AppLog
import io.github.lionblaze55.vigil.log.logLastExit
import io.github.lionblaze55.vigil.update.AppUpdater
import java.io.File

/** The app itself: made once, before any screen or service. Holds the stores they all share. */
class VigilApp : Application() {
    lateinit var settings: SettingsStore
        private set
    lateinit var cameras: CameraStore
        private set
    lateinit var views: ViewStore
        private set

    override fun onCreate() {
        super.onCreate()
        // First, so everything after it can log.
        AppLog.start(File(filesDir, "log"))
        AppLog.i("App", "started, version ${AppUpdater.installedVersion(this)}")
        logLastExit(this)
        settings = SettingsStore(this)
        cameras = CameraStore(this)
        views = ViewStore(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_LIVE, "Live listening", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "Shown while a camera plays in the background" }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_RECORDER, "Motion recording", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "Shown while Vigil records motion from your cameras" }
        )
    }

    companion object {
        const val CHANNEL_LIVE = "live"
        const val CHANNEL_RECORDER = "recorder"
    }
}

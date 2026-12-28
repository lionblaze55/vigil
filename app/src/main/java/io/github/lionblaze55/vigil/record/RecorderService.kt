/*
 * The background recorder. A foreground service (with its "Watching for motion" notification)
 * that runs a CameraRecorder for every camera whose Record switch is on, screen on or off.
 *
 * It follows the camera list: flip Record on a camera and its recorder starts; flip it off (or
 * tap Stop in the notification) and it stops. With no cameras left to record, the service ends.
 *
 * While running it holds a partial wake lock (CPU stays awake) and a Wi-Fi lock (Wi-Fi doesn't
 * doze), because a recorder that sleeps misses motion. Android may still restrict it if battery
 * optimisation is on for Vigil; Settings has a shortcut to turn that off.
 */
package io.github.lionblaze55.vigil.record

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.lionblaze55.vigil.MainActivity
import io.github.lionblaze55.vigil.R
import io.github.lionblaze55.vigil.VigilApp
import io.github.lionblaze55.vigil.data.CameraConfig
import io.github.lionblaze55.vigil.log.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The recording service. [sync] starts it; it stops itself when no camera is set to record. */
class RecorderService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Running recorders: camera id to the settings they started with and their job. */
    private val jobs = mutableMapOf<String, Pair<CameraConfig, Job>>()
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    private val app get() = application as VigilApp

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startInForeground(notification(emptyList(), emptyMap()))
        AppLog.i("Recorder", "service started")
        ClipLibrary.cleanParts(this)
        wake = (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Vigil:recorder").apply {
                setReferenceCounted(false)
                acquire()
            }
        @Suppress("DEPRECATION") // WIFI_MODE_FULL_HIGH_PERF is deprecated on 34+, where LOW_LATENCY is used.
        val mode = if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY else WifiManager.WIFI_MODE_FULL_HIGH_PERF
        wifi = (applicationContext.getSystemService(WIFI_SERVICE) as WifiManager)
            .createWifiLock(mode, "Vigil:recorder").apply {
                setReferenceCounted(false)
                acquire()
            }

        // Start and stop recorders as cameras are switched on and off. A change to the recording
        // settings restarts them all, so new pre-roll, quality etc. apply straight away.
        scope.launch {
            var lastRec: List<Any>? = null
            val wantedCameras = app.cameras.cameras.map { list -> list.filter { it.recording && it.isComplete } }
            combine(wantedCameras, app.settings.rec.changes()) { cams, rec -> cams to rec }
                .distinctUntilChanged()
                .collect { (wanted, rec) ->
                    if (rec != lastRec) {
                        jobs.values.forEach { it.second.cancel() }
                        jobs.clear()
                        lastRec = rec
                    }
                    val ids = wanted.map { it.id }.toSet()
                    (jobs.keys - ids).forEach { jobs.remove(it)?.second?.cancel() }
                    for (cam in wanted) {
                        // Unchanged cameras keep running; a changed one (new address, password) restarts.
                        if (jobs[cam.id]?.first == cam.recorderKey()) continue
                        jobs[cam.id]?.second?.cancel()
                        jobs[cam.id] =
                            cam.recorderKey() to scope.launch { CameraRecorder(this@RecorderService, cam, app.settings.rec).run() }
                    }
                    if (wanted.isEmpty()) stopSelf()
                }
        }
        // Keep the notification text in step with what the recorders are doing.
        scope.launch {
            combine(app.cameras.cameras, RecorderState.all) { cams, st -> cams.filter { it.recording } to st }
                .collect { (cams, st) ->
                    ContextCompat.getSystemService(this@RecorderService, NotificationManager::class.java)
                        ?.notify(NOTIFICATION_ID, notification(cams.map { it.id to it.name }, st))
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_ALL) {
            app.cameras.cameras.value.filter { it.recording }.forEach { c -> app.cameras.update(c.id) { it.copy(recording = false) } }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        AppLog.i("Recorder", "service stopped")
        scope.cancel()
        wake?.release()
        wifi?.release()
        super.onDestroy()
    }

    private fun startInForeground(n: Notification) {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, n, type)
    }

    /** "Watching 2 cameras for motion" / "Recording: Nursery", with a Stop button. */
    private fun notification(cams: List<Pair<String, String>>, st: Map<String, RecStatus>): Notification {
        val writing = cams.filter { st[it.first]?.writing == true }.map { it.second }
        val failing = cams.filter { st[it.first]?.state == RecStatus.State.ERROR }.map { it.second }
        val title = when {
            writing.isNotEmpty() -> "Recording: " + writing.joinToString()
            cams.size == 1 -> "Watching ${cams[0].second} for motion"
            else -> "Watching ${cams.size} cameras for motion"
        }
        val text = if (failing.isNotEmpty()) {
            "Can't reach ${failing.joinToString()}. Retrying."
        } else {
            "Clips loop to your set length. Tap to open Vigil."
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, RecorderService::class.java).setAction(ACTION_STOP_ALL),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, VigilApp.CHANNEL_RECORDER)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(open)
            .addAction(0, "Stop recording", stop)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        private const val NOTIFICATION_ID = 42
        private const val ACTION_STOP_ALL = "io.github.lionblaze55.vigil.STOP_RECORDING"

        /** Starts the service if any camera has recording on. Safe to call any time. */
        fun sync(ctx: Context) {
            val app = ctx.applicationContext as VigilApp
            if (app.cameras.cameras.value.any { it.recording && it.isComplete }) {
                ContextCompat.startForegroundService(ctx, Intent(ctx, RecorderService::class.java))
            }
        }
    }
}

/** Resumes recording after a restart or an app update, if "Resume after restart" is on. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        AppLog.i("Recorder", "phone restarted or Vigil updated (${intent.action})")
        val app = ctx.applicationContext as VigilApp
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && !app.settings.rec.resumeAfterReboot.value) {
            app.cameras.cameras.value.filter { it.recording }.forEach { c -> app.cameras.update(c.id) { it.copy(recording = false) } }
            return
        }
        RecorderService.sync(ctx)
    }
}

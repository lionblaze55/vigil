/*
 * Records motion from one camera for as long as its coroutine runs. RecorderService runs one of
 * these per camera that has recording switched on.
 *
 * The recording itself is in RecordingSession.kt: one connection to the camera, from login to
 * the moment it breaks. This file keeps starting new sessions. If one fails (camera rebooting, Wi-Fi
 * gone) it waits 2, 4, 8... up to 60 seconds and tries again.
 */
package io.github.lionblaze55.vigil.record

import android.content.Context
import io.github.lionblaze55.vigil.data.CameraConfig
import io.github.lionblaze55.vigil.data.RecordSettings
import io.github.lionblaze55.vigil.log.AppLog
import io.github.lionblaze55.vigil.net.AuthException
import java.net.ConnectException
import java.net.SocketTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Keeps [cam] recording. Changed [settings] apply when RecorderService starts a new recorder. */
class CameraRecorder(private val ctx: Context, private val cam: CameraConfig, private val settings: RecordSettings) {
    private var status = RecStatus()

    /** Runs until cancelled. */
    suspend fun run() {
        var failures = 0
        try {
            while (true) {
                report { it.copy(state = RecStatus.State.CONNECTING, writing = false) }
                try {
                    RecordingSession(ctx, cam, settings, ::report).run()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.w("Recorder", "${cam.name}: session failed", e)
                    // It worked until now, so this is a new problem: start again with short waits.
                    if (status.state == RecStatus.State.WATCHING) failures = 0
                    report { RecStatus(RecStatus.State.ERROR, message = explain(e)) }
                }
                delay(retryDelayMs(failures++))
            }
        } finally {
            RecorderState.set(cam.id, null)
        }
    }

    /** Changes the status and shows it. The session calls this from several threads. */
    @Synchronized
    private fun report(change: (RecStatus) -> RecStatus) {
        status = change(status)
        RecorderState.set(cam.id, status)
    }

    /** What went wrong, for the camera's card. */
    private fun explain(e: Exception): String = when (e) {
        is AuthException -> "Wrong username or password"
        is SocketTimeoutException, is ConnectException -> "Can't reach the camera"
        else -> e.message ?: "Connection lost"
    }

    companion object {
        /** How long to wait after [failures] failed sessions in a row: 2, 4, 8... up to 60 seconds. */
        fun retryDelayMs(failures: Int): Long = (2_000L shl failures.coerceIn(0, 5)).coerceAtMost(60_000L)
    }
}

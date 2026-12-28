/*
 * Runs camera commands (pan/tilt, presets, night vision...) off the main thread, one at a time
 * and in order. Order matters: a "stop" must never overtake the "start" it belongs to, or the
 * camera keeps turning.
 *
 * Errors become a short message for the screen to show instead of a crash.
 */
package io.github.lionblaze55.vigil.ui

import io.github.lionblaze55.vigil.camera.CameraDriver
import io.github.lionblaze55.vigil.camera.NightMode
import io.github.lionblaze55.vigil.camera.PtzDir
import io.github.lionblaze55.vigil.live.playTestBeeps
import io.github.lionblaze55.vigil.log.AppLog
import io.github.lionblaze55.vigil.net.AuthException
import java.net.ConnectException
import java.net.SocketTimeoutException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Sends the live screen's commands to [driver]. Problems end up in [error]. */
@OptIn(ExperimentalCoroutinesApi::class)
class CameraControls(val driver: CameraDriver, private val scope: CoroutineScope) {
    /** One worker thread's worth of IO: commands run strictly in the order they were sent. */
    private val serial = Dispatchers.IO.limitedParallelism(1)
    private var moving: PtzDir? = null

    /** The latest error, for a snackbar. The screen clears it after showing. */
    val error = MutableStateFlow<String?>(null)
    val night = MutableStateFlow<NightMode?>(null)
    val privacy = MutableStateFlow<Boolean?>(null)

    /** The speaker test's progress or result, null before the first test. */
    val speakerTest = MutableStateFlow<String?>(null)

    /** Starts moving in [dir], or stops if null. Called by the joystick on every change. */
    fun ptz(dir: PtzDir?, speed: Int) = run {
        moving?.let { driver.stop(it) }
        moving = dir
        if (dir != null) driver.move(dir, speed)
    }

    /** Moves the zoom lens: true zooms in, false out, null stops. */
    fun zoom(tele: Boolean?) = run {
        // null = stop; stop both ways since we don't track which one is running.
        if (tele == null) {
            driver.zoomStop(true)
            driver.zoomStop(false)
        } else {
            driver.zoom(tele)
        }
    }

    /** Turns the camera to saved position [n]. */
    fun gotoPreset(n: Int) = run { driver.gotoPreset(n) }

    /** Saves where the camera points as position [n], then runs [done]. */
    fun savePreset(n: Int, done: () -> Unit) = run {
        driver.savePreset(n)
        withMain(done)
    }

    /** Reads night vision and privacy mode so the camera sheet shows the real values. */
    fun loadCameraSettings() = run {
        if (driver.caps.nightVision) night.value = driver.nightMode()
        if (driver.caps.privacyMode) privacy.value = driver.privacy()
    }

    /** Changes night vision on the camera, and [night] once it agreed. */
    fun setNight(m: NightMode) = run {
        driver.setNightMode(m)
        night.value = m
    }

    /** Switches privacy mode, and [privacy] once the camera agreed. */
    fun setPrivacy(on: Boolean) = run {
        driver.setPrivacy(on)
        privacy.value = on
    }

    /** Plays three beeps through the camera and reports how they were sent. */
    fun testSpeaker() {
        if (speakerTest.value == TESTING) return
        speakerTest.value = TESTING
        scope.launch(Dispatchers.IO) {
            speakerTest.value = try {
                "Sent three beeps (${playTestBeeps(driver)}). Heard nothing? Try another way under Talk through."
            } catch (e: Exception) {
                AppLog.w(TAG, "speaker test failed", e)
                "Couldn't play: ${e.message ?: "the camera didn't answer"}"
            }
        }
    }

    /** Runs [block] in the background, after the commands before it, and shows what went wrong. */
    private fun run(block: suspend () -> Unit) {
        scope.launch(serial) {
            try {
                block()
            } catch (e: Exception) {
                AppLog.w(TAG, "command failed", e)
                error.value = when (e) {
                    is AuthException -> "The camera refused the login"
                    is SocketTimeoutException, is ConnectException -> "Can't reach the camera"
                    else -> e.message ?: "The camera didn't respond"
                }
            }
        }
    }

    private suspend fun withMain(block: () -> Unit) = withContext(Dispatchers.Main) { block() }

    private companion object {
        const val TAG = "Camera"
        const val TESTING = "Playing three beeps…"
    }
}

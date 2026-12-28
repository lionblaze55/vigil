/*
 * The Test connection button when adding or editing a camera: logs in, asks what the camera can do,
 * and checks what its stream carries.
 */
package io.github.lionblaze55.vigil.ui

import io.github.lionblaze55.vigil.camera.ProbeResult
import io.github.lionblaze55.vigil.camera.driverFor
import io.github.lionblaze55.vigil.data.CameraConfig
import io.github.lionblaze55.vigil.log.AppLog
import io.github.lionblaze55.vigil.net.AuthException
import io.github.lionblaze55.vigil.record.RtspClient
import java.net.ConnectException
import java.net.SocketTimeoutException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the Test button found. */
sealed interface TestResult {
    data object Running : TestResult
    data class Ok(val probe: ProbeResult, val video: String) : TestResult
    data class Failed(val message: String) : TestResult
}

/** Tries [cam] as it's filled in, saved or not. Never throws: a problem is a [TestResult.Failed]. */
suspend fun testConnection(cam: CameraConfig): TestResult = withContext(Dispatchers.IO) {
    try {
        val probe = driverFor(cam).probe()
        // Then the stream itself: what video and sound it carries.
        val tracks = RtspClient(cam.rtspUrl(cam.liveQuality)).use {
            it.connect()
            it.describe()
        }
        val video = tracks.filter { it.media == "video" }.joinToString { it.codec.replace("H26", "H.26") }
        val audio = tracks.filter { it.media == "audio" }.joinToString { it.codec.replace("MPEG4-GENERIC", "AAC") }
        AppLog.i("Camera", "${cam.name}: test found ${probe.model.ifBlank { "unknown model" }}, video $video, sound $audio")
        TestResult.Ok(probe.copy(audioCodec = probe.audioCodec.ifEmpty { audio }), video.ifEmpty { "no video" })
    } catch (e: Exception) {
        AppLog.w("Camera", "${cam.name}: test failed", e)
        TestResult.Failed(
            when (e) {
                is AuthException -> "The camera didn't accept the username or password."
                is SocketTimeoutException ->
                    "No answer from ${cam.controlHost}. Check the address and that your phone is on the same network."
                is ConnectException -> "Couldn't connect to ${cam.controlHost}. Check the address and ports."
                else -> e.message ?: "Couldn't connect"
            }
        )
    }
}

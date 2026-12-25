/*
 * Records motion from one camera, for as long as its coroutine runs. RecorderService runs one of
 * these per camera that has recording switched on.
 *
 * One session:
 *   1. Connect over RTSP (RtspClient) and set up the video track, plus audio if wanted.
 *   2. Start the motion source: the camera's event feed, on-phone detection, or "always".
 *   3. Read packets forever: RTP -> frames (Depacketizers) -> MotionGate -> MP4 clips (ClipWriter).
 *
 * If anything fails (camera rebooting, Wi-Fi gone) the session ends, the current clip is closed
 * properly, and a new session starts after 2, 4, 8... up to 60 seconds.
 */
package io.github.lionblaze55.vigil.record

import android.content.Context
import io.github.lionblaze55.vigil.camera.driverFor
import io.github.lionblaze55.vigil.data.CameraConfig
import io.github.lionblaze55.vigil.data.MotionSource
import io.github.lionblaze55.vigil.data.RecordSettings
import io.github.lionblaze55.vigil.log.AppLog
import io.github.lionblaze55.vigil.net.AuthException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible

/** What a camera's recorder is doing, shown on its card and the live screen. */
data class RecStatus(
    val state: State = State.CONNECTING,
    /** Motion right now (from whichever source). */
    val motion: Boolean = false,
    /** A clip is being written. */
    val writing: Boolean = false,
    /** Why it isn't working, while state is ERROR. */
    val message: String? = null
) {
    enum class State { CONNECTING, WATCHING, ERROR }
}

/** Recorder status per camera id. Empty when nothing is recording. */
object RecorderState {
    private val _all = MutableStateFlow<Map<String, RecStatus>>(emptyMap())
    val all: StateFlow<Map<String, RecStatus>> = _all
    internal fun set(id: String, s: RecStatus?) = _all.update { if (s == null) it - id else it + (id to s) }
}

class CameraRecorder(private val ctx: Context, private val cam: CameraConfig, private val settings: RecordSettings) {
    private var status = RecStatus()
        set(v) {
            field = v
            RecorderState.set(cam.id, v)
        }

    /** Runs until cancelled. */
    suspend fun run() {
        var backoff = 2_000L
        try {
            while (true) {
                status = status.copy(state = RecStatus.State.CONNECTING, writing = false)
                val ok = try {
                    session()
                    true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.w(TAG, "${cam.name}: session failed", e)
                    status = RecStatus(
                        RecStatus.State.ERROR,
                        message = when (e) {
                            is AuthException -> "Wrong username or password"
                            is SocketTimeoutException, is ConnectException -> "Can't reach the camera"
                            is UnsupportedOperationException -> e.message
                            else -> e.message ?: "Connection lost"
                        }
                    )
                    false
                }
                if (ok) backoff = 2_000L
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(60_000L)
            }
        } finally {
            RecorderState.set(cam.id, null)
        }
    }

    private suspend fun session() = coroutineScope {
        val client = RtspClient(cam.rtspUrl(settings.quality.value))
        // Closing the socket is the only way to interrupt a blocking read, so a helper coroutine
        // does it the moment this session is cancelled.
        launch {
            try {
                awaitCancellation()
            } finally {
                client.close()
            }
        }

        val t0 = System.nanoTime()
        val nowUs = { (System.nanoTime() - t0) / 1000 }
        val wallStart = System.currentTimeMillis()

        runInterruptible(Dispatchers.IO) { client.connect() }
        val tracks = runInterruptible(Dispatchers.IO) { client.describe() }
        val vTrack = tracks.firstOrNull { it.media == "video" && (it.codec == "H264" || it.codec == "H265") }
            ?: throw UnsupportedOperationException(
                if (tracks.any { it.media == "video" }) "Only H.264 and H.265 video can be recorded" else "The stream has no video"
            )
        val aTrack = if (!settings.audio.value) {
            null
        } else {
            tracks.firstOrNull {
                it.media == "audio" &&
                    it.direction != "sendonly" &&
                    (it.codec == "MPEG4-GENERIC" || it.codec == "PCMA" || it.codec == "PCMU")
            }
        }
        runInterruptible(Dispatchers.IO) {
            client.setup(vTrack, 0)
            aTrack?.let { client.setup(it, 2) }
            client.play()
        }

        // Each track's clock starts when its first packet arrives, so audio and video line up.
        val video = VideoDepacketizer(vTrack.codec == "H265", vTrack.fmtp, RtpClock(vTrack.clockRate, nowUs))
        val aClock = aTrack?.let { RtpClock(it.clockRate, nowUs) }
        val aac = if (aTrack?.codec == "MPEG4-GENERIC") AacDepacketizer(aTrack.fmtp, aClock!!) else null
        val g711 = if (aTrack?.codec == "PCMA" || aTrack?.codec == "PCMU") G711ToAac(aTrack.codec == "PCMU") else null
        val audioParams: AudioParams? = aac?.let { AudioParams(it.sampleRate, it.channels, it.config) } ?: g711?.params

        // Motion: the camera's own events when it has them (and the setting allows), else the phone.
        val driver = driverFor(cam)
        val useCamera = when (settings.motionSource.value) {
            MotionSource.CAMERA, MotionSource.AUTO -> driver.caps.motionEvents
            else -> false
        }
        val usePhone = settings.motionSource.value != MotionSource.ALWAYS && !useCamera
        var soft: SoftMotion? = null
        var params: VideoParams? = null

        val gate = MotionGate(
            preRollUs = settings.preRollSec.value * 1_000_000L,
            postRollUs = settings.postRollSec.value * 1_000_000L,
            maxClipUs = settings.maxClipMin.value * 60_000_000L
        ) {
            val p = params ?: return@MotionGate null
            val startMs = System.currentTimeMillis() - settings.preRollSec.value * 1000L
            runCatching {
                ClipWriter(ClipLibrary.newPart(ctx, cam.id, startMs), p, audioParams) { file ->
                    status = status.copy(writing = false)
                    AppLog.i(TAG, "${cam.name}: ${if (file != null) "saved ${file.name}" else "dropped an empty clip"}")
                    if (file != null) ClipLibrary.enforce(ctx, settings)
                }.also { status = status.copy(writing = true) }
            }.onFailure { AppLog.w(TAG, "${cam.name}: can't open a clip", it) }.getOrNull()
        }
        if (settings.motionSource.value == MotionSource.ALWAYS) gate.setMotion(true)

        if (useCamera) {
            launch {
                driver.motionEvents().collect { on ->
                    synchronized(gate) { gate.setMotion(on) }
                    status = status.copy(motion = on)
                }
            }
        }
        // Keep-alive at half the session timeout (Dahua: 60 s, so every 30 s).
        launch(Dispatchers.IO) {
            while (isActive) {
                delay((client.sessionTimeoutSec * 500L).coerceIn(5_000L, 30_000L))
                runCatching { client.keepAlive() }
            }
        }

        val source = if (useCamera) {
            "camera alerts"
        } else if (usePhone) {
            "this phone"
        } else {
            "always on"
        }
        AppLog.i(TAG, "${cam.name}: recording ${vTrack.codec} + ${aTrack?.codec ?: "no sound"}, motion from $source")
        status = RecStatus(RecStatus.State.WATCHING)
        try {
            runInterruptible(Dispatchers.IO) {
                while (true) {
                    val (ch, pkt) = client.readPacket()
                    if (ch == 0) {
                        for (s in video.push(pkt)) {
                            // New camera settings (resolution, codec) mid-stream: start a fresh clip.
                            val p = video.params
                            if (p != null && !p.sameAs(params)) {
                                synchronized(gate) { gate.reset() }
                                params = p
                                soft?.close()
                                soft = null
                            }
                            if (usePhone && s.key && params != null) {
                                if (soft == null) {
                                    soft = runCatching { SoftMotion(params!!, settings.sensitivity.value) }
                                        .onFailure { AppLog.w(TAG, "on-phone motion detection unavailable", it) }.getOrNull()
                                }
                                soft?.feed(s)?.let { moved ->
                                    synchronized(gate) { gate.setMotion(moved) }
                                    if (moved != status.motion) status = status.copy(motion = moved)
                                }
                            }
                            synchronized(gate) { gate.onSample(s) }
                        }
                    } else if (ch == 2) {
                        val samples = when {
                            aac != null -> aac.push(pkt)
                            g711 != null && aClock != null -> g711.push(pkt, aClock.toUs(pkt.timestamp))
                            else -> emptyList()
                        }
                        synchronized(gate) { samples.forEach(gate::onSample) }
                    }
                }
            }
        } catch (e: IOException) {
            throw IOException("Connection lost", e)
        } finally {
            synchronized(gate) { gate.reset() }
            soft?.close()
            g711?.close()
            AppLog.i(TAG, "${cam.name}: session ended after ${(System.currentTimeMillis() - wallStart) / 1000} s")
        }
    }

    private companion object {
        const val TAG = "Recorder"
    }
}

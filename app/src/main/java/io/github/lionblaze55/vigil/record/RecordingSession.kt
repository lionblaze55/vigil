/*
 * One recording session: one connection to one camera, from login until it breaks.
 *
 *   camera --RTSP--> RtspClient --packets--> VideoDepacketizer / SoundTrack --frames--> MotionGate
 *                                                                                         |
 *            camera alerts, or SoftMotion looking at the picture --motion on/off--------->|
 *                                                                                         v
 *                                                                       ClipWriter --> .mp4 file
 *
 * run() reads in that order, and each step has a function below it. Three things happen side by
 * side: reading packets, following the camera's alerts, and sending keep-alives. The gate is the
 * one part they share, so it's only used inside withGate.
 */
package io.github.lionblaze55.vigil.record

import android.content.Context
import io.github.lionblaze55.vigil.camera.driverFor
import io.github.lionblaze55.vigil.data.CameraConfig
import io.github.lionblaze55.vigil.data.MotionSource
import io.github.lionblaze55.vigil.data.RecordSettings
import io.github.lionblaze55.vigil.log.AppLog
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible

/** Records [cam] once. [report] changes the status shown on the screens. */
class RecordingSession(
    private val ctx: Context,
    private val cam: CameraConfig,
    private val settings: RecordSettings,
    private val report: ((RecStatus) -> RecStatus) -> Unit
) {
    private val client = RtspClient(cam.rtspUrl(settings.quality.value))
    private val driver = driverFor(cam)
    private val motionFrom = motionSource(settings.motionSource.value, driver.caps.motionEvents)
    private val startedMs = System.currentTimeMillis()

    /** Both tracks' clocks count from here, so sound and picture line up. */
    private val t0 = System.nanoTime()

    /** Microseconds since this session started. */
    private fun sinceStartUs() = (System.nanoTime() - t0) / 1000

    // Filled in by connect(). Sound stays null if the camera has none, or it's off in Settings.
    private lateinit var video: VideoDepacketizer
    private var sound: SoundTrack? = null
    private var videoChannel = 0
    private var soundChannel = 2

    /** The picture's size and codec, known from the first key frame on. */
    private var picture: VideoParams? = null

    /** Motion detection on this phone, while it's in use. */
    private var phoneMotion: SoftMotion? = null

    private val gate = MotionGate(
        preRollUs = settings.preRollSec.value * 1_000_000L,
        postRollUs = settings.postRollSec.value * 1_000_000L,
        maxClipUs = settings.maxClipMin.value * 60_000_000L,
        open = ::openClip
    )

    /** Uses the gate while no other thread can. Several threads feed it. */
    private fun <T> withGate(block: MotionGate.() -> T): T = synchronized(gate) { gate.block() }

    /** Records until the connection breaks (throws IOException) or the coroutine is cancelled. */
    suspend fun run() = coroutineScope {
        closeWhenCancelled()
        runInterruptible(Dispatchers.IO) { connect() }
        AppLog.i(TAG, "${cam.name}: recording, motion from $motionFrom")

        if (motionFrom == MotionSource.ALWAYS) withGate { setMotion(true) }
        if (motionFrom == MotionSource.CAMERA) launch { followCameraAlerts() }
        launch(Dispatchers.IO) { keepAlive() }
        report { RecStatus(RecStatus.State.WATCHING) }
        try {
            runInterruptible(Dispatchers.IO) { while (true) readPacket() }
        } catch (e: IOException) {
            throw IOException("Connection lost", e)
        } finally {
            withGate { reset() } // finishes the clip being written
            phoneMotion?.close()
            sound?.close()
            AppLog.i(TAG, "${cam.name}: session ended after ${(System.currentTimeMillis() - startedMs) / 1000} s")
        }
    }

    /**
     * Closing the socket is the only way to interrupt a read that's waiting for data, so this
     * does it the moment the session is cancelled.
     */
    private fun CoroutineScope.closeWhenCancelled() = launch {
        try {
            awaitCancellation()
        } finally {
            client.close()
        }
    }

    /** Logs in, picks the tracks to record and starts the stream. */
    private fun connect() {
        client.connect()
        val tracks = client.describe()
        val picture = tracks.firstOrNull { it.media == "video" && it.codec in setOf("H264", "H265") }
            ?: throw UnsupportedOperationException(
                if (tracks.any { it.media == "video" }) "Only H.264 and H.265 video can be recorded" else "The stream has no video"
            )
        val mic = if (settings.audio.value) SoundTrack.choose(tracks) else null
        videoChannel = client.setup(picture, videoChannel)
        if (mic != null) soundChannel = client.setup(mic, soundChannel)
        client.play()
        video = VideoDepacketizer(picture.codec == "H265", picture.fmtp, RtpClock(picture.clockRate, ::sinceStartUs))
        sound = mic?.let { SoundTrack(it, RtpClock(it.clockRate, ::sinceStartUs)) }
        AppLog.i(TAG, "${cam.name}: connected, ${picture.codec} + ${mic?.codec ?: "no sound"}")
    }

    /** Waits for one packet and passes on the frames it completes. */
    private fun readPacket() {
        val (channel, packet) = client.readPacket()
        when (channel) {
            videoChannel -> video.push(packet).forEach(::onVideoFrame)
            soundChannel -> sound?.push(packet)?.let { frames -> withGate { frames.forEach(::onSample) } }
        }
    }

    /** A whole picture arrived. */
    private fun onVideoFrame(frame: Sample) {
        // New settings on the camera (resolution, codec) in mid-stream: start a fresh clip.
        val now = video.params
        if (now != null && !now.sameAs(picture)) {
            withGate { reset() }
            picture = now
            phoneMotion?.close()
            phoneMotion = null
        }
        if (motionFrom == MotionSource.PHONE && frame.key) lookForMotion(frame)
        withGate { onSample(frame) }
    }

    /** Compares a key frame with the one before it. Key frames come every second or two. */
    private fun lookForMotion(frame: Sample) {
        val size = picture ?: return
        val detector = phoneMotion
            ?: runCatching { SoftMotion(size, settings.sensitivity.value) }
                .onFailure { AppLog.w(TAG, "${cam.name}: on-phone motion detection unavailable", it) }
                .getOrNull()?.also { phoneMotion = it }
            ?: return
        val moved = detector.feed(frame) ?: return
        withGate { setMotion(moved) }
        report { it.copy(motion = moved) }
    }

    /** Passes on the camera's own motion alerts, as they come in. */
    private suspend fun followCameraAlerts() = driver.motionEvents().collect { moving ->
        withGate { setMotion(moving) }
        report { it.copy(motion = moving) }
    }

    /** Cameras drop a session they hear nothing from. Half its timeout leaves room for a lost one. */
    private suspend fun CoroutineScope.keepAlive() {
        while (isActive) {
            delay((client.sessionTimeoutSec * 500L).coerceIn(5_000L, 30_000L))
            // If this fails the connection is gone, and readPacket is about to notice.
            runCatching { client.keepAlive() }
        }
    }

    /** The gate calls this when a clip should start. Null means "not now", and it asks again. */
    private fun openClip(): ClipSink? {
        val size = picture ?: return null
        val clipStartMs = System.currentTimeMillis() - settings.preRollSec.value * 1000L
        return runCatching {
            ClipWriter(ClipLibrary.newPart(ctx, cam.id, clipStartMs), size, sound?.params, onDone = ::onClipDone)
        }.onSuccess { report { it.copy(writing = true) } }
            .onFailure { AppLog.w(TAG, "${cam.name}: can't open a clip", it) }
            .getOrNull()
    }

    /** A clip was finished, or thrown away because nothing was in it ([file] is null). */
    private fun onClipDone(file: File?) {
        report { it.copy(writing = false) }
        AppLog.i(TAG, "${cam.name}: ${if (file != null) "saved ${file.name}" else "dropped an empty clip"}")
        if (file != null) ClipLibrary.enforce(ctx, settings)
    }

    companion object {
        private const val TAG = "Recorder"

        /**
         * Where motion comes from in practice, given the [setting]: the camera, the phone or
         * always. The camera's own alerts need a camera that has them; otherwise the phone looks.
         */
        fun motionSource(setting: MotionSource, cameraHasAlerts: Boolean): MotionSource = when (setting) {
            MotionSource.ALWAYS, MotionSource.PHONE -> setting
            MotionSource.CAMERA, MotionSource.AUTO -> if (cameraHasAlerts) MotionSource.CAMERA else MotionSource.PHONE
        }
    }
}

/*
 * The camera controls, behind one interface so the screens don't care which brand of camera
 * they're talking to. Each driver says what it can do in [Caps]; the UI only shows the buttons
 * for things the camera supports.
 *
 *   AmcrestDriver  Amcrest/Dahua HTTP API (the IP4M-1041B and friends) - the full feature set.
 *   OnvifDriver    ONVIF pan/tilt/zoom and snapshots, for other brands.
 *   PlainDriver    Plain RTSP: no controls at all.
 */
package io.github.lionblaze55.vigil.camera

import io.github.lionblaze55.vigil.data.CameraConfig
import io.github.lionblaze55.vigil.data.CameraKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** What a camera can do. Anything false hides its button. */
data class Caps(
    val panTilt: Boolean = false,
    /** The camera has a zoom lens it can move (the in-app pinch zoom always works regardless). */
    val opticalZoom: Boolean = false,
    val presets: Boolean = false,
    val talk: Boolean = false,
    /** The camera can tell us when it sees motion (used by the recorder). */
    val motionEvents: Boolean = false,
    val nightVision: Boolean = false,
    val privacyMode: Boolean = false,
    val snapshot: Boolean = false
)

/** The eight pan/tilt directions. [dahua] is the Amcrest/Dahua PTZ code; [x], [y] the ONVIF velocity. */
enum class PtzDir(val dahua: String, val x: Float, val y: Float) {
    UP("Up", 0f, 1f),
    DOWN("Down", 0f, -1f),
    LEFT("Left", -1f, 0f),
    RIGHT("Right", 1f, 0f),
    UP_LEFT("LeftUp", -1f, 1f),
    UP_RIGHT("RightUp", 1f, 1f),
    DOWN_LEFT("LeftDown", -1f, -1f),
    DOWN_RIGHT("RightDown", 1f, -1f);

    val diagonal: Boolean get() = x != 0f && y != 0f
}

/** Night vision (infrared) setting. */
enum class NightMode(val label: String) { AUTO("Auto"), ON("Always on"), OFF("Off") }

/** What a connection test found out about the camera. */
data class ProbeResult(
    val model: String = "",
    val firmware: String = "",
    /** Audio codec of the main stream, like "AAC" or "G.711A". Empty if unknown. */
    val audioCodec: String = "",
    /** False if the camera's audio is switched off in its settings (no sound, nothing to record). */
    val audioEnabled: Boolean = true,
    val caps: Caps = Caps()
)

/** A one-way voice link to the camera's speaker. Write mono 16-bit PCM at [rate], then close. */
interface TalkSink {
    /** Samples per second the camera wants. */
    val rate: Int

    /** How the audio travels, for the speaker test's result, like "RTSP, PCMA 8000 Hz". */
    val via: String

    /** Encodes and sends [len] samples. Throws IOException if the camera hung up or refused. */
    fun write(pcm: ShortArray, len: Int)

    /** Hangs up. The camera can be talked to again afterwards. */
    fun close()
}

/**
 * Controls for one camera. Every call does network I/O: call from a background thread or
 * Dispatchers.IO. Failures throw IOException; the UI shows them as a short message.
 */
interface CameraDriver {
    /** What this camera can do. Starts with a sensible guess and is refined by [probe]. */
    val caps: Caps

    /** Logs in and finds out model, firmware and capabilities. Throws if it can't connect. */
    fun probe(): ProbeResult

    /** Starts moving in [dir] at [speed] (1-8) until [stop]. */
    fun move(dir: PtzDir, speed: Int) {}

    /** Stops a [move]. [dir] is the direction it was moving in, which some cameras want to hear. */
    fun stop(dir: PtzDir) {}

    /** Starts the zoom lens moving: [tele] true zooms in. Stop with [zoomStop]. */
    fun zoom(tele: Boolean) {}

    /** Stops the lens after [zoom]. */
    fun zoomStop(tele: Boolean) {}

    /** Moves to saved position [n] (1-based). */
    fun gotoPreset(n: Int) {}

    /** Saves the current position as preset [n]. */
    fun savePreset(n: Int) {}

    /** A JPEG of what the camera sees right now, or null if it can't. */
    fun snapshot(): ByteArray? = null

    /**
     * The camera's motion alerts: emits true when motion starts and false when it ends. Runs until
     * cancelled and reconnects on its own after network trouble.
     */
    fun motionEvents(): Flow<Boolean> = emptyFlow()

    /** Opens the camera's speaker for two-way talk. */
    fun openTalk(): TalkSink = throw UnsupportedOperationException("This camera doesn't support talk")

    /** The current night vision setting, or null if the camera doesn't say. */
    fun nightMode(): NightMode? = null

    /** Changes the night vision setting on the camera. */
    fun setNightMode(mode: NightMode) {}

    /** Whether privacy mode (lens covered or picture blanked) is on, or null if the camera doesn't say. */
    fun privacy(): Boolean? = null

    /** Switches privacy mode. While it's on, the camera sends no picture. */
    fun setPrivacy(on: Boolean) {}

    /** Switches the camera's audio on for both streams (some ship with it off). */
    fun enableAudio() {}
}

/** The driver for [cam]'s kind. */
fun driverFor(cam: CameraConfig): CameraDriver = when (cam.kind) {
    CameraKind.AMCREST -> AmcrestDriver(cam)
    CameraKind.ONVIF -> OnvifDriver(cam)
    CameraKind.RTSP -> PlainDriver
}

/** For plain RTSP cameras: no controls. */
object PlainDriver : CameraDriver {
    override val caps = Caps()
    override fun probe() = ProbeResult()
}

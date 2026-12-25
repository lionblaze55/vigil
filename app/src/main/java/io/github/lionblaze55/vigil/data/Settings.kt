/*
 * Every setting on the Settings screen, each declared once: its key, its default and what it does.
 *
 * To add one: add a line here, then a row in ui/SettingsScreen.kt. Loading and saving are automatic.
 * Never change the text key of an existing setting (see Setting.kt).
 */
package io.github.lionblaze55.vigil.data

import android.content.Context
import android.content.SharedPreferences

/** What happens to a live stream when you leave the app or turn the screen off. */
enum class BackgroundMode(val label: String) {
    STOP("Stop"),
    LISTEN("Keep listening (audio only)"),
    PIP("Keep watching in a small window"),
}

/** How the default camera opens when Vigil starts. */
enum class StartMode(val label: String) { WATCH("Watching"), LISTEN("Listening") }

/** Settings for watching, listening, talking and the app itself. */
class AppSettings(prefs: SharedPreferences) : SettingsGroup(prefs) {
    /** Id of the camera to open when the app starts, or "" to start on the camera list. */
    val startCamera = text("startCamera", "")

    /** Whether that camera opens with the picture or sound only. */
    val startMode = choice("startMode", StartMode.entries, StartMode.WATCH)

    /** What happens to the stream when you leave the app while watching. */
    val background = choice("background", BackgroundMode.entries, BackgroundMode.LISTEN)

    /** Hold the Talk button to speak (walkie-talkie). Off: tap once to start, again to stop. */
    val holdToTalk = boolean("holdToTalk", false)

    /** Silence the camera's sound while you talk, so you don't hear yourself echo back. */
    val muteWhileTalking = boolean("muteWhileTalking", true)

    /** Boost for your voice through the camera speaker, 1.0 = unchanged. */
    val talkGain = float("talkGain", 1.5f)

    /** Pan/tilt speed, 1 (slow) to 8 (fast). */
    val ptzSpeed = int("ptzSpeed", 4)

    /** Keep the screen on while watching. */
    val keepScreenOn = boolean("keepScreenOn", true)

    /** RTSP over TCP. Reliable on any Wi-Fi; UDP can be lower latency but drops on weak links. */
    val rtspTcp = boolean("rtspTcp", true)

    /** Live-view buffer in milliseconds. Lower is closer to real time, higher is smoother. */
    val liveBufferMs = int("liveBufferMs", 500)

    /** Check GitHub for a new version of Vigil when the app opens (see AppUpdater). */
    val checkUpdates = boolean("checkUpdates", true)
}

/** Where the recorder gets its "something moved" signal. */
enum class MotionSource(val label: String, val blurb: String) {
    AUTO("Automatic", "The camera's own motion alerts when it has them, otherwise detection on this phone"),
    CAMERA("Camera's motion alerts", "Uses the camera's built-in motion detection (Amcrest/Dahua)"),
    PHONE("Detect on this phone", "Vigil compares frames itself. Works with any camera"),
    ALWAYS("Record all the time", "No motion needed. The loop keeps the newest footage"),
}

/**
 * Settings for the motion recorder. Clips are kept as a loop: once a camera's clips add up to
 * [loopMinutes] (or all of them reach [storageCapMb]), the oldest are deleted to make room.
 */
class RecordSettings(prefs: SharedPreferences) : SettingsGroup(prefs) {
    /** How much motion footage to keep per camera before the oldest is overwritten. */
    val loopMinutes = int("loopMinutes", 60)

    /** Limit on disk space for all cameras' clips together, in MB. 0 = no limit. */
    val storageCapMb = int("storageCapMb", 4096)

    /** Seconds of footage from before the motion started that each clip includes. */
    val preRollSec = int("preRollSec", 5)

    /** Seconds to keep recording after motion stops. New motion in that time extends the clip. */
    val postRollSec = int("postRollSec", 15)

    /** Longest single clip in minutes; longer motion is split into several clips. */
    val maxClipMin = int("maxClipMin", 5)

    /** Which stream to record. Main = best picture, Sub = much smaller files. */
    val quality = choice("recQuality", StreamQuality.entries, StreamQuality.MAIN)

    /** Include the camera's sound in clips. */
    val audio = boolean("recAudio", true)

    /** What starts a clip. */
    val motionSource = choice("motionSource", MotionSource.entries, MotionSource.AUTO)

    /** On-phone detection sensitivity, 1 (only big movement) to 10 (the slightest change). */
    val sensitivity = int("sensitivity", 6)

    /** Start recording again after the phone restarts, for cameras that were recording. */
    val resumeAfterReboot = boolean("resumeAfterReboot", true)
}

/** All the settings, in two groups. */
class SettingsStore(prefs: SharedPreferences) {
    constructor(ctx: Context) : this(ctx.getSharedPreferences("settings", Context.MODE_PRIVATE))

    val app = AppSettings(prefs)
    val rec = RecordSettings(prefs)
}

/** The enum constant named [name], or [default] if there's none (or the name is from an old version). */
inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
    enumValues<E>().firstOrNull { it.name == name } ?: default

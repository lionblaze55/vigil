/*
 * Everything Vigil saves: the camera list, app settings and recorder settings. All of it lives in
 * plain SharedPreferences files (easy to inspect with adb), except camera passwords, which are
 * encrypted with an AES key kept in the Android Keystore (see [Secrets]).
 *
 * Each store exposes a StateFlow so the UI and the services see changes immediately.
 */
package io.github.lionblaze55.vigil.data

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

// ---------------------------------------------------------------------------------------------
// Settings

/** What happens to a live stream when you leave the app or turn the screen off. */
enum class BackgroundMode(val label: String) {
    STOP("Stop"),
    LISTEN("Keep listening (audio only)"),
    PIP("Keep watching in a small window"),
}

/** How the default camera opens when Vigil starts. */
enum class StartMode(val label: String) { WATCH("Watching"), LISTEN("Listening") }

/** App-wide settings, edited on the Settings screen. */
data class AppSettings(
    /** Camera to open when the app starts, or "" to start on the camera list. */
    val startCamera: String = "",
    /** Whether the default camera opens with the picture or sound only. */
    val startMode: StartMode = StartMode.WATCH,
    /** Leaving the app while watching: stop, or carry on with sound only. */
    val background: BackgroundMode = BackgroundMode.LISTEN,
    /** Hold the Talk button to speak (walkie-talkie). Off: tap once to start, again to stop. */
    val holdToTalk: Boolean = false,
    /** Silence the camera's sound while you talk, so you don't hear yourself echo back. */
    val muteWhileTalking: Boolean = true,
    /** Boost for your voice through the camera speaker, 1.0 = unchanged. */
    val talkGain: Float = 1.5f,
    /** Pan/tilt speed, 1 (slow) to 8 (fast). */
    val ptzSpeed: Int = 4,
    /** Keep the screen on while watching. */
    val keepScreenOn: Boolean = true,
    /** RTSP over TCP. Reliable on any Wi-Fi; UDP can be lower latency but drops on weak links. */
    val rtspTcp: Boolean = true,
    /** Live-view buffer in milliseconds. Lower is closer to real time, higher is smoother. */
    val liveBufferMs: Int = 500,
    /** Check GitHub for a new version of Vigil when the app opens (see AppUpdater). */
    val checkUpdates: Boolean = true,
)

/** Where the recorder gets its "something moved" signal. */
enum class MotionSource(val label: String, val blurb: String) {
    AUTO("Automatic", "The camera's own motion alerts when it has them, otherwise detection on this phone"),
    CAMERA("Camera's motion alerts", "Uses the camera's built-in motion detection (Amcrest/Dahua)"),
    PHONE("Detect on this phone", "Vigil compares frames itself. Works with any camera"),
    ALWAYS("Record all the time", "No motion needed. The loop keeps the newest footage"),
}

/**
 * The motion recorder's knobs. Clips are kept as a loop: once the clips for a camera add up to
 * [loopMinutes] (or the storage cap), the oldest are deleted to make room for new ones.
 */
data class RecordSettings(
    /** How much motion footage to keep per camera before the oldest is overwritten. */
    val loopMinutes: Int = 60,
    /** Hard limit on disk space for all cameras' clips together, in MB. 0 = no limit. */
    val storageCapMb: Int = 4096,
    /** Seconds of footage from before the motion started that each clip includes. */
    val preRollSec: Int = 5,
    /** Seconds to keep recording after motion stops. New motion in that time extends the clip. */
    val postRollSec: Int = 15,
    /** Longest single clip in minutes; longer motion is split into several clips. */
    val maxClipMin: Int = 5,
    /** Which stream to record. Main = best picture, Sub = much smaller files. */
    val quality: StreamQuality = StreamQuality.MAIN,
    /** Include the camera's sound in clips. */
    val audio: Boolean = true,
    val motionSource: MotionSource = MotionSource.AUTO,
    /** On-phone detection sensitivity, 1 (only big movement) to 10 (the slightest change). */
    val sensitivity: Int = 6,
    /** Start recording again after the phone restarts, for cameras that were recording. */
    val resumeAfterReboot: Boolean = true,
)

/** Loads and saves [AppSettings] and [RecordSettings]. */
class SettingsStore(ctx: Context) {
    private val prefs: SharedPreferences = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _app = MutableStateFlow(loadApp())
    private val _rec = MutableStateFlow(loadRec())
    val app: StateFlow<AppSettings> = _app.asStateFlow()
    val rec: StateFlow<RecordSettings> = _rec.asStateFlow()

    fun updateApp(block: (AppSettings) -> AppSettings) {
        val s = block(_app.value)
        prefs.edit()
            .putString("startCamera", s.startCamera).putString("startMode", s.startMode.name)
            .putString("background", s.background.name).putBoolean("holdToTalk", s.holdToTalk)
            .putBoolean("muteWhileTalking", s.muteWhileTalking).putFloat("talkGain", s.talkGain)
            .putInt("ptzSpeed", s.ptzSpeed).putBoolean("keepScreenOn", s.keepScreenOn)
            .putBoolean("rtspTcp", s.rtspTcp).putInt("liveBufferMs", s.liveBufferMs)
            .putBoolean("checkUpdates", s.checkUpdates).apply()
        _app.value = s
    }

    fun updateRec(block: (RecordSettings) -> RecordSettings) {
        val s = block(_rec.value)
        prefs.edit()
            .putInt("loopMinutes", s.loopMinutes).putInt("storageCapMb", s.storageCapMb)
            .putInt("preRollSec", s.preRollSec).putInt("postRollSec", s.postRollSec)
            .putInt("maxClipMin", s.maxClipMin).putString("recQuality", s.quality.name)
            .putBoolean("recAudio", s.audio).putString("motionSource", s.motionSource.name)
            .putInt("sensitivity", s.sensitivity).putBoolean("resumeAfterReboot", s.resumeAfterReboot).apply()
        _rec.value = s
    }

    private fun loadApp() = AppSettings().let { d ->
        AppSettings(
            startCamera = prefs.getString("startCamera", d.startCamera) ?: "",
            startMode = enumOr(prefs.getString("startMode", null), d.startMode),
            background = enumOr(prefs.getString("background", null), d.background),
            holdToTalk = prefs.getBoolean("holdToTalk", d.holdToTalk),
            muteWhileTalking = prefs.getBoolean("muteWhileTalking", d.muteWhileTalking),
            talkGain = prefs.getFloat("talkGain", d.talkGain),
            ptzSpeed = prefs.getInt("ptzSpeed", d.ptzSpeed),
            keepScreenOn = prefs.getBoolean("keepScreenOn", d.keepScreenOn),
            rtspTcp = prefs.getBoolean("rtspTcp", d.rtspTcp),
            liveBufferMs = prefs.getInt("liveBufferMs", d.liveBufferMs),
            checkUpdates = prefs.getBoolean("checkUpdates", d.checkUpdates),
        )
    }

    private fun loadRec() = RecordSettings().let { d ->
        RecordSettings(
            loopMinutes = prefs.getInt("loopMinutes", d.loopMinutes),
            storageCapMb = prefs.getInt("storageCapMb", d.storageCapMb),
            preRollSec = prefs.getInt("preRollSec", d.preRollSec),
            postRollSec = prefs.getInt("postRollSec", d.postRollSec),
            maxClipMin = prefs.getInt("maxClipMin", d.maxClipMin),
            quality = enumOr(prefs.getString("recQuality", null), d.quality),
            audio = prefs.getBoolean("recAudio", d.audio),
            motionSource = enumOr(prefs.getString("motionSource", null), d.motionSource),
            sensitivity = prefs.getInt("sensitivity", d.sensitivity),
            resumeAfterReboot = prefs.getBoolean("resumeAfterReboot", d.resumeAfterReboot),
        )
    }
}

/** The enum constant named [name], or [default] if there's none (or the name is from an old version). */
inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
    enumValues<E>().firstOrNull { it.name == name } ?: default

// ---------------------------------------------------------------------------------------------
// Live view zoom and position

/**
 * Where you left each camera's picture: the digital zoom (1 to 6) and how far it's moved, as a
 * share of the window size (so it fits again after rotating). Restored when the camera reopens.
 */
data class ViewState(val zoom: Float = 1f, val panX: Float = 0f, val panY: Float = 0f)

/** Saves [ViewState] per camera in its own small file, so moving the picture never rewrites the camera list. */
class ViewStore(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("view", Context.MODE_PRIVATE)

    fun get(id: String) = ViewState(prefs.getFloat("$id.zoom", 1f), prefs.getFloat("$id.x", 0f), prefs.getFloat("$id.y", 0f))

    fun put(id: String, v: ViewState) {
        prefs.edit().putFloat("$id.zoom", v.zoom).putFloat("$id.x", v.panX).putFloat("$id.y", v.panY).apply()
    }
}

// ---------------------------------------------------------------------------------------------
// Cameras

/** The saved cameras, in the order shown on the home screen. */
class CameraStore(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("cameras", Context.MODE_PRIVATE)
    private val secrets = Secrets(ctx)
    private val _cameras = MutableStateFlow(load())
    val cameras: StateFlow<List<CameraConfig>> = _cameras.asStateFlow()

    fun get(id: String): CameraConfig? = _cameras.value.firstOrNull { it.id == id }

    /** Adds [cam], or replaces the camera with the same id. */
    fun save(cam: CameraConfig) {
        val list = _cameras.value.toMutableList()
        val i = list.indexOfFirst { it.id == cam.id }
        if (i >= 0) list[i] = cam else list += cam
        write(list)
    }

    fun delete(id: String) {
        secrets.remove("pw.$id")
        write(_cameras.value.filterNot { it.id == id })
    }

    /** Changes one camera in place, like `update(id) { it.copy(recording = true) }`. */
    fun update(id: String, block: (CameraConfig) -> CameraConfig) { get(id)?.let { save(block(it)) } }

    private fun write(list: List<CameraConfig>) {
        val arr = JSONArray()
        for (c in list) {
            arr.put(c.toJson())
            secrets.put("pw.${c.id}", c.password)
        }
        prefs.edit().putString("list", arr.toString()).apply()
        _cameras.value = list
    }

    private fun load(): List<CameraConfig> {
        val arr = runCatching { JSONArray(prefs.getString("list", "[]")) }.getOrElse { JSONArray() }
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            CameraConfig.fromJson(o, secrets.get("pw.${o.optString("id")}").orEmpty())
        }
    }
}

/**
 * Small encrypted key-value store for passwords. Each value is encrypted with AES-GCM using a key
 * generated inside the Android Keystore, so the key itself can't be copied off the phone.
 * Stored as base64(iv + ciphertext) in the "secrets" preferences file.
 */
class Secrets(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("secrets", Context.MODE_PRIVATE)

    fun put(name: String, value: String) {
        val enc = runCatching {
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
            Base64.encodeToString(c.iv + c.doFinal(value.toByteArray()), Base64.NO_WRAP)
        }.getOrNull() ?: return
        prefs.edit().putString(name, enc).apply()
    }

    fun get(name: String): String? = runCatching {
        val raw = Base64.decode(prefs.getString(name, null) ?: return null, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, 12))
        String(c.doFinal(raw, 12, raw.size - 12))
    }.getOrNull()

    fun remove(name: String) = prefs.edit().remove(name).apply()

    /** The keystore key, created the first time it's needed. */
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build())
        return gen.generateKey()
    }

    private companion object { const val ALIAS = "vigil_secrets" }
}

/*
 * A camera as Vigil stores it, and the stream addresses built from it.
 *
 * Three kinds of camera, from most general to most complete:
 *   RTSP     Anything that streams RTSP: watch, listen and record. No camera controls.
 *   ONVIF    Most brands: you paste its RTSP address, and pan/tilt/zoom goes through ONVIF.
 *            Experimental: written from the specification, not yet tried on a real camera.
 *   AMCREST  Amcrest and Dahua cameras (like the IP4M-1041B) and other Dahua-made models. Vigil
 *            knows their HTTP API, so you get pan/tilt, presets, two-way talk, the camera's own
 *            motion events, night vision and privacy mode. Only the IP address and login are needed.
 */
package io.github.lionblaze55.vigil.data

import android.net.Uri
import java.net.URLEncoder
import java.util.UUID
import org.json.JSONObject

/** What Vigil knows how to control on a camera. See the file comment. */
enum class CameraKind(val label: String, val blurb: String) {
    RTSP("RTSP camera", "Any camera with an RTSP stream: watch, listen and record"),
    ONVIF("ONVIF camera (experimental)", "Most brands: the stream plus pan, tilt and zoom. Not yet tried on a real camera"),
    AMCREST("Amcrest / Dahua", "Every feature: pan/tilt, positions, talk, the camera's motion alerts, night vision")
}

/**
 * How the picture fills the video window when their shapes differ.
 * FIT shows the whole picture (with bars), FILL crops it to cover the window, STRETCH distorts it.
 */
enum class VideoFit(val label: String) { FIT("Fit"), FILL("Fill (crop)"), STRETCH("Stretch") }

/**
 * The shape of the video window on the live screen. FULL (the default) uses the whole screen with
 * the controls floating over the picture. AUTO follows the camera's picture shape, and the others
 * force a shape; those put the window at the top of the screen. [value] is width / height. In
 * landscape the window is always the whole screen.
 */
enum class ViewRatio(val label: String, val value: Float?) {
    FULL("Full screen", null),
    AUTO("Camera's shape", null),
    WIDE("16:9", 16f / 9f),
    CLASSIC("4:3", 4f / 3f),
    SQUARE("1:1", 1f),
    TALL("3:4", 3f / 4f)
}

/** How your voice gets to the camera's speaker (Amcrest/Dahua). See camera/TalkSinks.kt. */
enum class TalkPath(val label: String) { AUTO("Automatic"), RTSP("RTSP speaker channel"), HTTP("HTTP (older cameras)") }

/** Which of the camera's two streams to use. Main is full resolution, sub is a small, light one. */
enum class StreamQuality(val label: String) { MAIN("High (main stream)"), SUB("Light (sub stream)") }

/**
 * One camera. [password] is kept out of the plain settings file: [CameraStore] saves it
 * encrypted with a key that never leaves the phone's keystore.
 */
data class CameraConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Camera",
    val kind: CameraKind = CameraKind.RTSP,
    /** IP address or host name, like 192.168.1.50. Use the camera's wired (Ethernet) address. */
    val host: String = "",
    val httpPort: Int = 80,
    val rtspPort: Int = 554,
    val user: String = "admin",
    val password: String = "",
    /** Channel number on the camera (1 for single cameras; NVRs have more). */
    val channel: Int = 1,
    /** ONVIF/RTSP only: the full RTSP address of the main stream. */
    val mainUrl: String = "",
    /** ONVIF/RTSP only: the sub stream's address, if it has one. */
    val subUrl: String = "",
    /** Stream used for live view. */
    val liveQuality: StreamQuality = StreamQuality.MAIN,
    /** True while motion recording should run for this camera. */
    val recording: Boolean = false,
    /** The model the camera reported when last tested, like "IP4M-1041B". Shown in the list. */
    val model: String = "",
    /** How the live picture fills its window (see [VideoFit]). Fill: the camera covers the screen. */
    val fit: VideoFit = VideoFit.FILL,
    /** The live video window's shape (see [ViewRatio]). */
    val ratio: ViewRatio = ViewRatio.FULL,
    /** How talk reaches the speaker (see [TalkPath]). */
    val talkPath: TalkPath = TalkPath.AUTO
) {
    /** True if the camera has enough filled in to connect. */
    val isComplete: Boolean
        get() = when (kind) {
            CameraKind.AMCREST -> host.isNotBlank()
            else -> mainUrl.isNotBlank()
        }

    /** The RTSP address for [quality], with the login filled in. Falls back to main if there is no sub stream. */
    fun rtspUrl(quality: StreamQuality): String = when (kind) {
        CameraKind.AMCREST -> {
            // Dahua firmware: subtype=0 is the main stream, subtype=1 the sub stream.
            val sub = if (quality == StreamQuality.SUB) 1 else 0
            "rtsp://${userInfo()}@$host:$rtspPort/cam/realmonitor?channel=$channel&subtype=$sub"
        }
        else -> withLogin(if (quality == StreamQuality.SUB && subUrl.isNotBlank()) subUrl else mainUrl)
    }

    /**
     * Only what matters to the recorder: changing how the live view looks (fit, shape, live
     * quality) or the reported model doesn't restart a recording in progress.
     */
    fun recorderKey(): CameraConfig =
        copy(fit = VideoFit.FILL, ratio = ViewRatio.FULL, liveQuality = StreamQuality.MAIN, model = "", talkPath = TalkPath.AUTO)

    /** True if this camera has a separate sub stream. */
    val hasSubStream: Boolean get() = kind == CameraKind.AMCREST || subUrl.isNotBlank()

    /** The RTSP address to open the speaker track on. [onvif] asks for the ONVIF flavour of the stream. */
    fun talkUrl(onvif: Boolean): String = rtspUrl(StreamQuality.MAIN) + if (onvif) "&unicast=true&proto=Onvif" else ""

    /** Host for HTTP/ONVIF control: the Amcrest host, or the host part of the RTSP address. */
    val controlHost: String
        get() = if (kind == CameraKind.AMCREST) host else runCatching { Uri.parse(mainUrl).host }.getOrNull().orEmpty()

    /** `user:password`, percent-encoded so passwords with @ or : don't break the address. */
    private fun userInfo() = percentEncode(user) + ":" + percentEncode(password)

    private fun percentEncode(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    /** [url] with this camera's login added, unless it already has one. */
    private fun withLogin(url: String): String {
        if (url.isBlank() || user.isBlank()) return url
        val schemeEnd = url.indexOf("://")
        if (schemeEnd < 0) return url
        val rest = url.substring(schemeEnd + 3)
        if (rest.substringBefore('/').contains('@')) return url
        return url.substring(0, schemeEnd + 3) + userInfo() + "@" + rest
    }

    /** Settings as JSON, without the password. */
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("kind", kind.name).put("host", host)
        .put("httpPort", httpPort).put("rtspPort", rtspPort).put("user", user).put("channel", channel)
        .put("mainUrl", mainUrl).put("subUrl", subUrl).put("liveQuality", liveQuality.name)
        .put("recording", recording).put("model", model)
        .put("fit", fit.name).put("ratio", ratio.name).put("talkPath", talkPath.name)

    companion object {
        /** Reads what [toJson] wrote. Unknown or missing values get their defaults. */
        fun fromJson(o: JSONObject, password: String): CameraConfig = CameraConfig(
            id = o.optString("id").ifEmpty { UUID.randomUUID().toString() },
            name = o.optString("name", "Camera"),
            kind = runCatching { CameraKind.valueOf(o.optString("kind")) }.getOrDefault(CameraKind.RTSP),
            host = o.optString("host"),
            httpPort = o.optInt("httpPort", 80),
            rtspPort = o.optInt("rtspPort", 554),
            user = o.optString("user", "admin"),
            password = password,
            channel = o.optInt("channel", 1),
            mainUrl = o.optString("mainUrl"),
            subUrl = o.optString("subUrl"),
            liveQuality = runCatching { StreamQuality.valueOf(o.optString("liveQuality")) }.getOrDefault(StreamQuality.MAIN),
            recording = o.optBoolean("recording"),
            model = o.optString("model"),
            fit = enumOr(o.optString("fit"), VideoFit.FILL),
            ratio = enumOr(o.optString("ratio"), ViewRatio.FULL),
            talkPath = enumOr(o.optString("talkPath"), TalkPath.AUTO)
        )
    }
}

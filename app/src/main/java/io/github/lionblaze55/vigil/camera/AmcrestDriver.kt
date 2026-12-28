/*
 * Amcrest / Dahua HTTP API driver. This is the full-featured one, written for the Amcrest
 * IP4M-1041B (ProHD 4MP indoor pan/tilt) and working with most Amcrest, Dahua, Lorex and other
 * Dahua-made cameras, which share the same "CGI" API.
 *
 * Every endpoint used, in one place (all under http://<camera>/cgi-bin/):
 *
 *   magicBox.cgi?action=getDeviceType            model, like "type=IP4M-1041B"
 *   magicBox.cgi?action=getSoftwareVersion        firmware version
 *   ptz.cgi?action=start|stop&channel=0&code=Up&arg1=0&arg2=<speed>&arg3=0
 *                                                  pan/tilt; codes Up Down Left Right LeftUp
 *                                                  RightUp LeftDown RightDown ZoomTele ZoomWide
 *                                                  GotoPreset SetPreset (arg2 = preset number)
 *   ptz.cgi?action=getCurrentProtocolCaps&channel=0  what the motor can do (zoom or not)
 *   snapshot.cgi?channel=1                         a JPEG
 *   eventManager.cgi?action=attach&codes=[VideoMotion]&heartbeat=5
 *                                                  a never-ending text stream of events
 *   audio.cgi?action=postAudio&httptype=singlepart&channel=1
 *                                                  fallback for two-way talk: POST G.711 A-law,
 *                                                  8 kHz mono (normally it goes over RTSP, see
 *                                                  TalkSinks.kt)
 *   configManager.cgi?action=getConfig&name=X / action=setConfig&X=Y
 *                                                  VideoInOptions[0].DayNightColor (night vision),
 *                                                  LeLensMask[0].Enable (privacy mode),
 *                                                  Encode[0].MainFormat[0].AudioEnable (sound)
 *
 * The IP4M-1041B has a fixed lens, so its "zoom" is the in-app digital zoom; ZoomTele/ZoomWide
 * are only offered when the camera reports a zoom motor.
 */
package io.github.lionblaze55.vigil.camera

import io.github.lionblaze55.vigil.data.CameraConfig
import io.github.lionblaze55.vigil.data.TalkPath
import io.github.lionblaze55.vigil.log.AppLog
import io.github.lionblaze55.vigil.net.AuthException
import io.github.lionblaze55.vigil.net.CameraHttp
import java.io.IOException
import java.net.HttpURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive

/** Every control of an Amcrest or Dahua camera, over its HTTP API. Calls block: use a background thread. */
class AmcrestDriver(private val cam: CameraConfig) : CameraDriver {
    private val http = CameraHttp(cam.host, cam.httpPort, cam.user, cam.password)

    /** The IP4M-1041B's feature set. [probe] turns optical zoom on for cameras that have it. */
    @Volatile override var caps = Caps(
        panTilt = true,
        opticalZoom = false,
        presets = true,
        talk = true,
        motionEvents = true,
        nightVision = true,
        privacyMode = true,
        snapshot = true
    )
        private set

    /** PTZ uses 0-based channels, everything else 1-based. */
    private val ptzChannel get() = cam.channel - 1

    override fun probe(): ProbeResult {
        val model = kv(http.get("/cgi-bin/magicBox.cgi?action=getDeviceType"))["type"].orEmpty()
        val fw = runCatching { kv(http.get("/cgi-bin/magicBox.cgi?action=getSoftwareVersion"))["version"] }.getOrNull().orEmpty()
        // Zoom motor? Fixed-lens cameras like the IP4M-1041B either leave the key out or say false.
        val ptzCaps = runCatching {
            kv(http.get("/cgi-bin/ptz.cgi?action=getCurrentProtocolCaps&channel=$ptzChannel"))
        }.getOrDefault(emptyMap())
        val hasZoom = ptzCaps.any { (k, v) -> k.endsWith("ZoomMax", true) && (v.toDoubleOrNull() ?: 0.0) > 1.0 } ||
            ptzCaps.any { (k, v) -> k.endsWith(".Zoom", true) && v == "true" }
        val hasPan =
            ptzCaps.isEmpty() ||
                ptzCaps.any { (k, v) ->
                    (k.endsWith(".Pan", true) || k.endsWith(".Tile", true) || k.endsWith(".Tilt", true)) && v == "true"
                }
        val enc = runCatching { kv(http.get("/cgi-bin/configManager.cgi?action=getConfig&name=Encode")) }.getOrDefault(emptyMap())
        val main = "table.Encode[${cam.channel - 1}].MainFormat[0]"
        caps = caps.copy(opticalZoom = hasZoom, panTilt = hasPan, presets = hasPan)
        return ProbeResult(
            model = model,
            firmware = fw,
            audioCodec = enc["$main.Audio.Compression"].orEmpty(),
            audioEnabled = enc["$main.AudioEnable"] != "false",
            caps = caps
        )
    }

    // ---- pan / tilt / zoom ----

    override fun move(dir: PtzDir, speed: Int) {
        val s = speed.coerceIn(1, 8)
        // Diagonals take the vertical and horizontal speeds in arg1 and arg2.
        val (a1, a2) = if (dir.diagonal) s to s else 0 to s
        ptz("start", dir.dahua, a1, a2)
    }

    override fun stop(dir: PtzDir) {
        ptz("stop", dir.dahua, 0, 0)
    }

    override fun zoom(tele: Boolean) = ptz("start", if (tele) "ZoomTele" else "ZoomWide", 0, 4)
    override fun zoomStop(tele: Boolean) = ptz("stop", if (tele) "ZoomTele" else "ZoomWide", 0, 4)
    override fun gotoPreset(n: Int) = ptz("start", "GotoPreset", 0, n)
    override fun savePreset(n: Int) = ptz("start", "SetPreset", 0, n)

    /** One motor command. What arg1 and arg2 mean depends on [code]. */
    private fun ptz(action: String, code: String, a1: Int, a2: Int) {
        http.get("/cgi-bin/ptz.cgi?action=$action&channel=$ptzChannel&code=$code&arg1=$a1&arg2=$a2&arg3=0")
    }

    // ---- pictures and events ----

    override fun snapshot(): ByteArray? = http.getBytes("/cgi-bin/snapshot.cgi?channel=${cam.channel}", 10_000)

    /**
     * Listens to the camera's event stream. The camera sends blocks like
     *
     *     --myboundary
     *     Content-Type: text/plain
     *     Content-Length: 39
     *
     *     Code=VideoMotion;action=Start;index=0
     *
     * plus a "Heartbeat" every 5 s. If no heartbeat arrives for 20 s the connection is assumed
     * dead and reopened. After an error it waits a little longer each time (up to 30 s).
     */
    override fun motionEvents(): Flow<Boolean> = flow {
        var backoff = 2_000L
        while (currentCoroutineContext().isActive) {
            var conn: HttpURLConnection? = null
            try {
                // [ and ] must be sent percent-encoded; the Digest "uri" must match byte for byte.
                val path = "/cgi-bin/eventManager.cgi?action=attach&codes=%5BVideoMotion%5D&heartbeat=5"
                conn = http.openStream(path, readTimeoutMs = 20_000)
                backoff = 2_000L
                conn.inputStream.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        if (!currentCoroutineContext().isActive) break
                        parseMotionLine(line, cam.channel - 1)?.let { emit(it) }
                    }
                }
            } catch (e: IOException) {
                AppLog.w("Camera", "${cam.name}: motion alerts lost", e)
                // Lost the camera (rebooting, Wi-Fi drop). Report "no motion" so a recording can
                // finish its post-roll instead of running forever, then retry.
                emit(false)
            } finally {
                conn?.disconnect()
            }
            delay(backoff)
            backoff = (backoff * 2).coerceAtMost(30_000L)
        }
    }.flowOn(Dispatchers.IO)

    // ---- two-way talk ----

    /**
     * Opens the speaker the way [CameraConfig.talkPath] says. Automatic tries the RTSP speaker
     * track first: with the ONVIF form of the address the camera offers the most codecs, and the
     * plain form covers firmware that doesn't know it. HTTP comes last, because some firmware
     * accepts audio that way and never plays it.
     */
    override fun openTalk(): TalkSink {
        if (cam.talkPath == TalkPath.HTTP) return HttpTalkSink(http, cam.channel)
        var problem: IOException? = null
        for (onvif in listOf(true, false)) {
            try {
                return RtspTalkSink.open(cam.talkUrl(onvif))
            } catch (e: AuthException) {
                throw e
            } catch (e: IOException) {
                AppLog.w("Talk", "RTSP speaker channel (${if (onvif) "ONVIF" else "plain"} address)", e)
                problem = e
            }
        }
        if (cam.talkPath == TalkPath.RTSP) throw problem!!
        return HttpTalkSink(http, cam.channel)
    }

    // ---- settings on the camera ----

    override fun nightMode(): NightMode? {
        val v = kv(http.get("/cgi-bin/configManager.cgi?action=getConfig&name=VideoInOptions"))
            .entries.firstOrNull { it.key.endsWith("DayNightColor") }?.value
        // 0 = always colour (IR off), 1 = switch automatically, 2 = always black & white (IR on).
        return when (v) {
            "0" -> NightMode.OFF
            "2" -> NightMode.ON
            "1" -> NightMode.AUTO
            else -> null
        }
    }

    override fun setNightMode(mode: NightMode) {
        val v = when (mode) {
            NightMode.OFF -> 0
            NightMode.AUTO -> 1
            NightMode.ON -> 2
        }
        setConfig("VideoInOptions[${cam.channel - 1}].DayNightColor=$v")
    }

    override fun privacy(): Boolean? = kv(http.get("/cgi-bin/configManager.cgi?action=getConfig&name=LeLensMask"))
        .entries.firstOrNull { it.key.endsWith("Enable") }?.value?.toBooleanStrictOrNull()

    override fun setPrivacy(on: Boolean) = setConfig("LeLensMask[${cam.channel - 1}].Enable=$on")

    override fun enableAudio() {
        val c = cam.channel - 1
        setConfig("Encode[$c].MainFormat[0].AudioEnable=true&Encode[$c].ExtraFormat[0].AudioEnable=true")
    }

    /** Sends `configManager.cgi?action=setConfig&<pairs>`, with brackets percent-encoded. */
    private fun setConfig(pairs: String) {
        val body = http.get("/cgi-bin/configManager.cgi?action=setConfig&" + pairs.replace("[", "%5B").replace("]", "%5D"))
        if (!body.trim().startsWith("OK", ignoreCase = true)) throw IOException("The camera refused the setting: ${body.take(80)}")
    }

    companion object {
        /** `key=value` lines (the API's usual reply) as a map. */
        fun kv(body: String): Map<String, String> = body.lineSequence()
            .mapNotNull { line ->
                line.indexOf('=').takeIf { it > 0 }?.let { line.substring(0, it).trim() to line.substring(it + 1).trim() }
            }
            .toMap()

        /**
         * Reads one event line. Returns true for motion start, false for stop, null for anything
         * else (heartbeats, headers, other channels, other event codes).
         */
        fun parseMotionLine(line: String, channelIndex: Int): Boolean? {
            if (!line.startsWith("Code=VideoMotion")) return null
            val parts = line.split(';').associate { it.substringBefore('=') to it.substringAfter('=', "") }
            val index = parts["index"]?.toIntOrNull() ?: 0
            if (index != channelIndex) return null
            return when (parts["action"]) {
                "Start" -> true
                "Stop" -> false
                else -> null
            }
        }
    }
}

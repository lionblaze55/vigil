/*
 * ONVIF driver for cameras that aren't Amcrest/Dahua: pan/tilt/zoom and snapshots through the
 * ONVIF standard most IP cameras speak.
 *
 * Experimental: this follows the specification, but hasn't been tried on a real camera yet. The app
 * and the wiki say so too; once someone confirms it works, remove the label in data/Camera.kt.
 *
 * ONVIF is SOAP (XML over HTTP POST). Only four calls are used, so instead of a SOAP library
 * there's a small template and a couple of regexes:
 *
 *   device_service  GetCapabilities   where the Media and PTZ services live
 *   Media           GetProfiles       the first profile's token (PTZ commands need it)
 *   Media           GetSnapshotUri    a URL that returns a JPEG
 *   PTZ             ContinuousMove / Stop
 *
 * Login is a WS-Security UsernameToken with a password digest:
 *   digest = base64( sha1( nonce + created + password ) )
 * so cameras whose clock is far off may refuse it. Setting the camera's time fixes that.
 */
package io.github.lionblaze55.vigil.camera

import io.github.lionblaze55.vigil.data.CameraConfig
import io.github.lionblaze55.vigil.net.CameraHttp
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class OnvifDriver(private val cam: CameraConfig) : CameraDriver {
    @Volatile override var caps = Caps(panTilt = true, opticalZoom = true, snapshot = true)
        private set

    private val deviceUrl get() = "http://${cam.controlHost}:${cam.httpPort}/onvif/device_service"

    @Volatile private var mediaUrl: String? = null

    @Volatile private var ptzUrl: String? = null

    @Volatile private var profile: String? = null

    override fun probe(): ProbeResult {
        discover()
        val info = soap(deviceUrl, "<GetDeviceInformation xmlns=\"http://www.onvif.org/ver10/device/wsdl\"/>")
        caps = caps.copy(panTilt = ptzUrl != null, opticalZoom = ptzUrl != null)
        return ProbeResult(
            model = listOfNotNull(tag(info, "Manufacturer"), tag(info, "Model")).joinToString(" "),
            firmware = tag(info, "FirmwareVersion").orEmpty(),
            caps = caps
        )
    }

    override fun move(dir: PtzDir, speed: Int) {
        val v = speed.coerceIn(1, 8) / 8f
        continuous(dir.x * v, dir.y * v, 0f)
    }

    override fun stop(dir: PtzDir) = stopAll()
    override fun zoom(tele: Boolean) = continuous(0f, 0f, if (tele) 0.5f else -0.5f)
    override fun zoomStop(tele: Boolean) = stopAll()

    override fun snapshot(): ByteArray? {
        discover()
        val media = mediaUrl ?: return null
        val body =
            soap(
                media,
                "<GetSnapshotUri xmlns=\"http://www.onvif.org/ver10/media/wsdl\"><ProfileToken>$profile</ProfileToken></GetSnapshotUri>"
            )
        val uri = tag(body, "Uri")?.replace("&amp;", "&") ?: return null
        val u = URL(uri)
        // Snapshot URLs are usually plain HTTP with Digest or Basic login, like the Amcrest API.
        val http = CameraHttp(u.host, if (u.port > 0) u.port else 80, cam.user, cam.password)
        return http.getBytes(u.file, 10_000)
    }

    // ---- ONVIF plumbing ----

    private fun continuous(x: Float, y: Float, z: Float) {
        discover()
        val url = ptzUrl ?: throw IOException("This camera has no ONVIF pan/tilt")
        soap(
            url,
            """<ContinuousMove xmlns="http://www.onvif.org/ver20/ptz/wsdl"><ProfileToken>$profile</ProfileToken>""" +
                """<Velocity><PanTilt xmlns="http://www.onvif.org/ver10/schema" x="$x" y="$y"/>""" +
                """<Zoom xmlns="http://www.onvif.org/ver10/schema" x="$z"/></Velocity></ContinuousMove>"""
        )
    }

    private fun stopAll() {
        val url = ptzUrl ?: return
        soap(
            url,
            """<Stop xmlns="http://www.onvif.org/ver20/ptz/wsdl"><ProfileToken>$profile</ProfileToken><PanTilt>true</PanTilt><Zoom>true</Zoom></Stop>"""
        )
    }

    /** Finds the Media and PTZ service addresses and the first profile, once. */
    @Synchronized
    private fun discover() {
        if (profile != null) return
        val capsXml =
            soap(deviceUrl, "<GetCapabilities xmlns=\"http://www.onvif.org/ver10/device/wsdl\"><Category>All</Category></GetCapabilities>")
        mediaUrl = section(capsXml, "Media")?.let { tag(it, "XAddr") }
        ptzUrl = section(capsXml, "PTZ")?.let { tag(it, "XAddr") }
        val media = mediaUrl ?: throw IOException("This camera doesn't offer ONVIF media")
        val profiles = soap(media, "<GetProfiles xmlns=\"http://www.onvif.org/ver10/media/wsdl\"/>")
        profile = Regex("""Profiles[^>]*token="([^"]+)"""").find(profiles)?.groupValues?.get(1)
            ?: throw IOException("This camera has no ONVIF profiles")
    }

    /** POSTs a SOAP envelope with [body] to [url] and returns the reply. */
    private fun soap(url: String, body: String): String {
        val env = """<?xml version="1.0" encoding="UTF-8"?><s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope">""" +
            "<s:Header>${security()}</s:Header><s:Body>$body</s:Body></s:Envelope>"
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 6_000
            conn.readTimeout = 8_000
            conn.setRequestProperty("Content-Type", "application/soap+xml; charset=utf-8")
            conn.outputStream.use { it.write(env.toByteArray()) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText().orEmpty()
            if (code !in 200..299) {
                val reason = tag(text, "Text") ?: "HTTP $code"
                throw IOException(
                    if (reason.contains("auth", true) ||
                        code == 401
                    ) {
                        "The camera didn't accept the login (check its clock too)"
                    } else {
                        reason
                    }
                )
            }
            return text
        } finally {
            conn.disconnect()
        }
    }

    /** The WS-Security header with a fresh nonce and timestamp. */
    private fun security(): String {
        if (cam.user.isBlank()) return ""
        val nonce = ByteArray(16).also { random.nextBytes(it) }
        val created = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())
        val digest = MessageDigest.getInstance("SHA-1").digest(nonce + created.toByteArray() + cam.password.toByteArray())
        val b64 = Base64.getEncoder()
        return """<Security s:mustUnderstand="1" xmlns="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd">""" +
            "<UsernameToken><Username>${xmlEscape(cam.user)}</Username>" +
            """<Password Type="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-username-token-profile-1.0#PasswordDigest">${b64.encodeToString(
                digest
            )}</Password>""" +
            """<Nonce EncodingType="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-soap-message-security-1.0#Base64Binary">${b64.encodeToString(
                nonce
            )}</Nonce>""" +
            """<Created xmlns="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd">$created</Created>""" +
            "</UsernameToken></Security>"
    }

    companion object {
        private val random = SecureRandom()

        /** Text of the first `<prefix:name>` element, whatever its namespace prefix. */
        fun tag(xml: String, name: String): String? =
            Regex("""<(?:\w+:)?$name(?:\s[^>]*)?>([^<]*)</(?:\w+:)?$name>""").find(xml)?.groupValues?.get(1)?.trim()

        /** The inside of the first `<prefix:name>...</prefix:name>` block. */
        fun section(xml: String, name: String): String? =
            Regex("""<(?:\w+:)?$name(?:\s[^>]*)?>(.*?)</(?:\w+:)?$name>""", RegexOption.DOT_MATCHES_ALL).find(xml)?.groupValues?.get(1)

        private fun xmlEscape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    }
}

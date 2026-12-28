/*
 * A small RTSP client for the recorder. ExoPlayer plays streams but can't save them, so the
 * recorder opens its own connection and takes the camera's compressed video and audio straight
 * off the wire. Nothing is re-encoded: clips are bit-for-bit what the camera sent, which is why
 * recording costs very little battery.
 *
 * The conversation with the camera (RFC 2326), all over one TCP connection:
 *
 *   DESCRIBE rtsp://cam/...      -> SDP: which tracks exist (H.264/H.265 video, AAC/G.711 audio)
 *   SETUP <track> interleaved=0-1 -> video packets will arrive tagged with channel 0
 *   SETUP <track> interleaved=2-3 -> audio on channel 2
 *   PLAY                          -> packets start flowing
 *   GET_PARAMETER every ~25 s     -> keep-alive, or the camera drops us after 60 s
 *
 * Packets come back as `$ <channel> <2-byte length> <RTP packet>`, mixed with the occasional
 * text reply to our keep-alives.
 */
package io.github.lionblaze55.vigil.record

import io.github.lionblaze55.vigil.net.AuthException
import io.github.lionblaze55.vigil.net.DigestChallenge
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.util.Base64

/** One way a track can be encoded. */
data class SdpFormat(
    val payloadType: Int,
    /** Codec name from a=rtpmap, upper case: H264, H265, MPEG4-GENERIC, PCMA, PCMU, L16... */
    val codec: String,
    val clockRate: Int,
    val channels: Int,
    /** a=fmtp parameters, keys lower case. */
    val fmtp: Map<String, String>
)

/** One track from the SDP. The codec properties are those of its first (preferred) format. */
data class SdpTrack(
    /** "video" or "audio". */
    val media: String,
    val formats: List<SdpFormat>,
    /** a=control: the track's URL, absolute or relative to the base. */
    val control: String,
    /** "recvonly" from the camera to us (the default), "sendonly" for the camera's speaker. */
    val direction: String
) {
    val payloadType get() = formats[0].payloadType
    val codec get() = formats[0].codec
    val clockRate get() = formats[0].clockRate
    val channels get() = formats[0].channels
    val fmtp get() = formats[0].fmtp
}

/** Parses the bits of an SDP description that recording and talk need. */
object Sdp {
    /** The tracks in [sdp]. Lines it doesn't know are skipped. */
    fun parse(sdp: String): List<SdpTrack> {
        // One block of lines per "m=" line; what comes before the first describes the session.
        val blocks = mutableListOf<MutableList<String>>()
        for (line in sdp.lineSequence().map { it.trim() }) {
            if (line.startsWith("m=")) blocks += mutableListOf(line) else blocks.lastOrNull()?.add(line)
        }
        return blocks.mapNotNull(::track)
    }

    /** One "m=" block as a track, or null if it has no usable format. */
    private fun track(lines: List<String>): SdpTrack? {
        val m = lines[0].substring(2).split(' ')
        fun attr(name: String) = lines.filter { it.startsWith("a=$name:") }.map { it.substringAfter(':') }
        val rtpmap = attr("rtpmap").associate { it.substringBefore(' ') to it.substringAfter(' ').trim() }
        val fmtp = attr("fmtp").associate { it.substringBefore(' ') to it.substringAfter(' ') }
        val formats = m.drop(3).mapNotNull { id ->
            val pt = id.toIntOrNull() ?: return@mapNotNull null
            // a=rtpmap:96 H264/90000   or   a=rtpmap:97 MPEG4-GENERIC/16000/1
            // Payload types 0 and 8 are fixed by the RTP standard and may come without one.
            val map = (
                rtpmap[id] ?: when (pt) {
                    0 -> "PCMU/8000"
                    8 -> "PCMA/8000"
                    else -> ""
                }
                ).split('/')
            SdpFormat(
                pt,
                map[0].uppercase(),
                map.getOrNull(1)?.toIntOrNull() ?: 90000,
                map.getOrNull(2)?.toIntOrNull() ?: 1,
                fmtp[id].orEmpty().split(';').map { it.trim() }.filter { '=' in it }
                    .associate { it.substringBefore('=').lowercase() to it.substringAfter('=') }
            )
        }
        if (formats.isEmpty()) return null
        val direction = listOf("sendonly", "sendrecv", "inactive").firstOrNull { "a=$it" in lines } ?: "recvonly"
        return SdpTrack(m[0], formats, attr("control").firstOrNull().orEmpty(), direction)
    }
}

/** An RTP packet's payload with the header fields the depacketizers need. */
class RtpPacket(val payload: ByteArray, val offset: Int, val length: Int, val timestamp: Long, val marker: Boolean, val seq: Int)

/**
 * A connection to one RTSP stream. Call [describe], [setup] for each wanted track, [play], then
 * [readPacket] in a loop. [close] from another thread unblocks a read in progress.
 */
class RtspClient(
    url: String,
    private val timeoutMs: Int = 10_000,
    /** Ask for the camera's speaker track too (ONVIF "backchannel"), for two-way talk. */
    private val backchannel: Boolean = false
) : Closeable {
    private val uri = URI(url)
    private val user = uri.rawUserInfo?.substringBefore(':')?.let { URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") }
    private val pass = uri.rawUserInfo?.substringAfter(':', "")?.let { URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") }

    private val port = if (uri.port > 0) uri.port else 554

    /** The URL without the login, which is what goes in requests. */
    private val cleanUrl =
        "rtsp://${uri.host}:$port${uri.rawPath ?: "/"}" + uri.rawQuery?.let { "?$it" }.orEmpty()
    private val socket = Socket()
    private lateinit var input: DataInputStream
    private lateinit var output: OutputStream
    private var cseq = 0
    private var session: String? = null
    private var challenge: DigestChallenge? = null
    private var basic = false
    private var baseUrl = cleanUrl

    /** Seconds the camera keeps the session without a keep-alive (from the Session header). */
    var sessionTimeoutSec = 60
        private set

    /** Opens the connection. Throws if the camera can't be reached. */
    fun connect() {
        socket.connect(InetSocketAddress(uri.host, port), timeoutMs)
        socket.soTimeout = timeoutMs
        socket.tcpNoDelay = true
        input = DataInputStream(BufferedInputStream(socket.getInputStream(), 256 * 1024))
        output = socket.getOutputStream()
    }

    /** Asks for the stream description and returns its tracks. */
    fun describe(): List<SdpTrack> {
        val r = request("DESCRIBE", cleanUrl, mapOf("Accept" to "application/sdp"))
        r.headers["content-base"]?.let { baseUrl = it }
        return Sdp.parse(r.body)
    }

    /**
     * Sets up [track] on interleaved channel [channel] (RTP) and [channel]+1 (RTCP). Returns the
     * channel to use, since the camera may pick another one.
     */
    fun setup(track: SdpTrack, channel: Int): Int {
        val url = when {
            track.control.startsWith("rtsp://") -> track.control
            track.control.isEmpty() || track.control == "*" -> baseUrl
            else -> baseUrl.trimEnd('/') + "/" + track.control
        }
        val extra = mutableMapOf("Transport" to "RTP/AVP/TCP;unicast;interleaved=$channel-${channel + 1}")
        session?.let { extra["Session"] = it }
        val r = request("SETUP", url, extra)
        r.headers["session"]?.let { s ->
            session = s.substringBefore(';').trim()
            Regex("timeout=(\\d+)").find(s)?.groupValues?.get(1)?.toIntOrNull()?.let { sessionTimeoutSec = it }
        }
        return Regex("interleaved=(\\d+)").find(r.headers["transport"].orEmpty())?.groupValues?.get(1)?.toIntOrNull() ?: channel
    }

    /** Starts the stream. No data for [readTimeoutMs] then counts as a dead stream (0 = wait forever). */
    fun play(readTimeoutMs: Int = 15_000) {
        request("PLAY", baseUrl, mapOf("Session" to (session ?: ""), "Range" to "npt=0.000-"))
        socket.soTimeout = readTimeoutMs
    }

    /** Sends one RTP packet to the camera on interleaved [channel] (talk). */
    @Synchronized
    fun sendRtp(channel: Int, payloadType: Int, seq: Int, timestamp: Long, ssrc: Int, payload: ByteArray) {
        val size = 12 + payload.size
        val b = ByteBuffer.allocate(4 + size) // big-endian by default, as RTP wants
        b.put('$'.code.toByte()).put(channel.toByte()).putShort(size.toShort())
        b.put(0x80.toByte()).put((0x80 or payloadType).toByte()) // version 2; marker set, payload type
        b.putShort(seq.toShort()).putInt(timestamp.toInt()).putInt(ssrc).put(payload)
        output.write(b.array())
        output.flush()
    }

    /** Sends a keep-alive. Its reply is skipped by [readPacket]. */
    @Synchronized
    fun keepAlive() {
        send("GET_PARAMETER", baseUrl, mapOf("Session" to (session ?: "")))
    }

    /**
     * Blocks until the next RTP packet and returns its channel and contents. RTCP packets
     * (odd channels) and text replies are skipped.
     */
    fun readPacket(): Pair<Int, RtpPacket> {
        while (true) {
            val b = input.readUnsignedByte()
            if (b == '$'.code) {
                val ch = input.readUnsignedByte()
                val len = input.readUnsignedShort()
                val buf = ByteArray(len)
                input.readFully(buf)
                if (ch % 2 == 1 || len < 12) continue
                parseRtp(buf)?.let { return ch to it }
            } else if (b == 'R'.code) {
                // An "RTSP/1.0 200 OK" reply to a keep-alive: read its headers and body, ignore it.
                val head = readHeaderBlock("R")
                val len = Regex("(?im)^content-length:\\s*(\\d+)").find(head)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                if (len > 0) input.skipBytes(len)
            }
            // Any other byte is padding between messages; skip it.
        }
    }

    override fun close() {
        runCatching { if (session != null && socket.isConnected) send("TEARDOWN", baseUrl, mapOf("Session" to session!!)) }
        runCatching { socket.close() }
    }

    // ---- requests ----

    private class Response(val status: Int, val headers: Map<String, String>, val body: String)

    /** Sends a request and reads the reply, logging in on a 401. */
    private fun request(method: String, url: String, headers: Map<String, String>): Response {
        repeat(2) {
            send(method, url, headers)
            val r = readResponse()
            if (r.status == 401 && user != null) {
                val www = r.headers["www-authenticate"]
                val c = DigestChallenge.parse(www)
                if (c != null && challenge == null) {
                    challenge = c
                    return@repeat
                }
                if (c == null && www?.startsWith("Basic", true) == true && !basic) {
                    basic = true
                    return@repeat
                }
                throw AuthException("The camera didn't accept the username or password")
            }
            if (r.status !in 200..299) throw IOException("$method failed: RTSP ${r.status}")
            return r
        }
        throw AuthException("The camera didn't accept the username or password")
    }

    /** Writes one request. Every request has a number (CSeq) and, once we know how, the login. */
    @Synchronized
    private fun send(method: String, url: String, headers: Map<String, String>) {
        val sb = StringBuilder("$method $url RTSP/1.0\r\nCSeq: ${++cseq}\r\nUser-Agent: Vigil\r\n")
        for ((k, v) in headers) sb.append(k).append(": ").append(v).append("\r\n")
        if (backchannel) sb.append("Require: www.onvif.org/ver20/backchannel\r\n")
        if (user != null) {
            val login = when {
                basic -> "Basic " + Base64.getEncoder().encodeToString("$user:$pass".toByteArray())
                else -> challenge?.authorization(user, pass.orEmpty(), method, url)
            }
            if (login != null) sb.append("Authorization: $login\r\n")
        }
        sb.append("\r\n")
        output.write(sb.toString().toByteArray())
        output.flush()
    }

    private fun readResponse(): Response {
        // Skip any interleaved data that arrives before the reply (possible after PLAY).
        var first: Int
        while (true) {
            first = input.readUnsignedByte()
            if (first == '$'.code) {
                input.readUnsignedByte()
                input.skipBytes(input.readUnsignedShort())
                continue
            }
            if (first == 'R'.code) break
        }
        val head = readHeaderBlock("R")
        val lines = head.split("\r\n")
        val status = lines.first().split(' ').getOrNull(1)?.toIntOrNull() ?: 0
        val headers = lines.drop(1).filter { ':' in it }
            .associate { it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim() }
        val len = headers["content-length"]?.toIntOrNull() ?: 0
        val body = if (len > 0) ByteArray(len).also { input.readFully(it) }.toString(Charsets.UTF_8) else ""
        return Response(status, headers, body)
    }

    /** Reads text up to the blank line that ends a header block. [prefix] is what was already read. */
    private fun readHeaderBlock(prefix: String): String {
        val sb = StringBuilder(prefix)
        while (!sb.endsWith("\r\n\r\n")) {
            sb.append(input.readUnsignedByte().toChar())
            if (sb.length > 16_384) throw IOException("Bad RTSP reply")
        }
        return sb.toString().trimEnd()
    }

    companion object {
        /** Reads an RTP header (RFC 3550) and returns the payload, or null if it isn't RTP v2. */
        fun parseRtp(buf: ByteArray): RtpPacket? {
            val b0 = buf[0].toInt() and 0xFF
            if (b0 shr 6 != 2) return null
            val padding = b0 and 0x20 != 0
            val ext = b0 and 0x10 != 0
            val cc = b0 and 0x0F
            val marker = buf[1].toInt() and 0x80 != 0
            val seq = ((buf[2].toInt() and 0xFF) shl 8) or (buf[3].toInt() and 0xFF)
            val ts = ((buf[4].toLong() and 0xFF) shl 24) or ((buf[5].toLong() and 0xFF) shl 16) or
                ((buf[6].toLong() and 0xFF) shl 8) or (buf[7].toLong() and 0xFF)
            var off = 12 + cc * 4
            if (ext) {
                if (off + 4 > buf.size) return null
                val words = ((buf[off + 2].toInt() and 0xFF) shl 8) or (buf[off + 3].toInt() and 0xFF)
                off += 4 + words * 4
            }
            var end = buf.size
            if (padding) end -= buf[buf.size - 1].toInt() and 0xFF
            if (off >= end) return null
            return RtpPacket(buf, off, end - off, ts, marker, seq)
        }
    }
}

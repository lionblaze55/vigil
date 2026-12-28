/*
 * The two ways to reach the speaker of an Amcrest/Dahua camera. Both take ordinary 16-bit PCM and
 * encode it themselves.
 *
 *   RtspTalkSink  The ONVIF "backchannel": an extra audio track in the RTSP session that runs from
 *                 us to the camera. DESCRIBE with "Require: www.onvif.org/ver20/backchannel" makes
 *                 the camera list it (marked a=sendonly) with the codecs its speaker takes. We SETUP
 *                 only that track, PLAY, and send RTP packets. This is what works on most firmware.
 *   HttpTalkSink  POST audio.cgi?action=postAudio with G.711 A-law. Older, and some firmware reads
 *                 the audio, reports no error and never plays it, so it's only the fallback.
 *
 * Neither path tells us whether the speaker really made a sound. That's what the speaker test in
 * the Camera sheet is for.
 */
package io.github.lionblaze55.vigil.camera

import io.github.lionblaze55.vigil.live.G711
import io.github.lionblaze55.vigil.net.CameraHttp
import io.github.lionblaze55.vigil.record.RtspClient
import io.github.lionblaze55.vigil.record.SdpFormat
import io.github.lionblaze55.vigil.record.SdpTrack
import java.io.IOException
import java.io.OutputStream
import java.net.Socket
import kotlin.concurrent.thread
import kotlin.random.Random

/** Thrown when a camera lists no speaker track, or none with a codec we can send. */
class NoBackchannelException(message: String) : IOException(message)

/** Talk over the RTSP speaker track. Made by [open], which finds the track and a codec we can send. */
class RtspTalkSink private constructor(private val client: RtspClient, private val channel: Int, private val format: SdpFormat) :
    TalkSink {
    override val rate get() = format.clockRate
    override val via get() = "RTSP, ${format.codec} ${format.clockRate} Hz"

    private var seq = Random.nextInt(0x10000)
    private var timestamp = Random.nextInt().toLong() and 0xFFFFFFFFL
    private val ssrc = Random.nextInt()

    @Volatile private var closed = false

    @Volatile private var lost: Throwable? = null

    init {
        // Whatever the camera sends has to be read, or its side of the connection fills up. This
        // is also how we notice that it hung up.
        thread(name = "vigil-talk-read", isDaemon = true) {
            try {
                while (true) client.readPacket()
            } catch (t: Throwable) {
                lost = t
            }
        }
        thread(name = "vigil-talk-alive", isDaemon = true) {
            val every = (client.sessionTimeoutSec * 500L).coerceIn(5_000L, 25_000L)
            var next = System.currentTimeMillis() + every
            while (!closed && lost == null) {
                Thread.sleep(250)
                if (System.currentTimeMillis() < next) continue
                runCatching { client.keepAlive() }
                next = System.currentTimeMillis() + every
            }
        }
    }

    override fun write(pcm: ShortArray, len: Int) {
        lost?.let { throw IOException("the camera ended the talk session", it) }
        client.sendRtp(channel, format.payloadType, seq, timestamp, ssrc, encode(format.codec, pcm, len))
        seq = (seq + 1) and 0xFFFF
        timestamp = (timestamp + len) and 0xFFFFFFFFL
    }

    override fun close() {
        closed = true
        client.close()
    }

    companion object {
        /** Codecs we can send, best first. G.711 is what cameras' speakers handle most reliably. */
        private val CODECS = listOf("PCMA", "PCMU", "L16")

        /** Opens the speaker track of the stream at [url]. Throws [NoBackchannelException] if it has none. */
        fun open(url: String): RtspTalkSink {
            val client = RtspClient(url, backchannel = true)
            try {
                client.connect()
                val tracks = client.describe()
                val (track, format) = choose(tracks) ?: throw NoBackchannelException(
                    tracks.filter { it.media == "audio" && it.direction == "sendonly" }.flatMap { it.formats }
                        .joinToString { "${it.codec} ${it.clockRate}" }
                        .let { if (it.isEmpty()) "the camera offers no speaker track" else "the speaker only takes $it" }
                )
                val channel = client.setup(track, 0)
                client.play(readTimeoutMs = 0) // the camera may stay silent for as long as we talk
                return RtspTalkSink(client, channel, format)
            } catch (t: Throwable) {
                client.close()
                throw t
            }
        }

        /** The speaker track and the best mono format on it, or null. 8 kHz wins over higher rates. */
        fun choose(tracks: List<SdpTrack>): Pair<SdpTrack, SdpFormat>? = tracks.filter { it.media == "audio" && it.direction == "sendonly" }
            .flatMap { t -> t.formats.map { t to it } }
            .filter { (_, f) -> f.codec in CODECS && f.channels == 1 && f.clockRate in 8000..48000 }
            .minWithOrNull(compareBy({ it.second.clockRate }, { CODECS.indexOf(it.second.codec) }))

        /** [len] samples as RTP payload bytes. L16 is big-endian on the wire. */
        fun encode(codec: String, pcm: ShortArray, len: Int): ByteArray = when (codec) {
            "PCMA" -> ByteArray(len) { G711.linearToAlaw(pcm[it]) }
            "PCMU" -> ByteArray(len) { G711.linearToUlaw(pcm[it]) }
            else -> ByteArray(len * 2) { i -> (pcm[i / 2].toInt() shr (if (i % 2 == 0) 8 else 0)).toByte() }
        }
    }
}

/** Talk over the older HTTP upload. Constructing it connects. */
class HttpTalkSink(http: CameraHttp, channel: Int) : TalkSink {
    override val rate = 8000
    override val via = "HTTP, PCMA 8000 Hz"

    private val socket: Socket = http.openUpload("/cgi-bin/audio.cgi?action=postAudio&httptype=singlepart&channel=$channel", "Audio/G.711A")
    private val out: OutputStream = socket.getOutputStream()

    @Volatile private var refused: String? = null

    init {
        // The camera normally answers only at the end. An answer while we're still sending means it
        // turned us down, so watch for one instead of talking into the void.
        thread(name = "vigil-talk-read", isDaemon = true) {
            val line = runCatching { socket.getInputStream().bufferedReader().readLine() }.getOrNull()
            val status = line?.split(' ')?.getOrNull(1)?.toIntOrNull()
            if (status != null && status >= 400) refused = "the camera refused the audio (HTTP $status)"
        }
    }

    override fun write(pcm: ShortArray, len: Int) {
        refused?.let { throw IOException(it) }
        out.write(RtspTalkSink.encode("PCMA", pcm, len))
        out.flush()
    }

    /** The announced length is never reached; closing the socket ends the talk session. */
    override fun close() {
        runCatching { socket.close() }
    }
}

/*
 * Tests for two-way talk, against fake cameras that behave like the real ones as far as their
 * documentation goes: an RTSP server with an ONVIF speaker track, and the postAudio HTTP call.
 * Both insist on a Digest login, collect the audio they're sent, decode it and check that it's the
 * speaker test's beeps. Whether a real speaker makes a sound can only be checked on a camera.
 */
package io.github.lionblaze55.vigil

import io.github.lionblaze55.vigil.camera.AmcrestDriver
import io.github.lionblaze55.vigil.camera.RtspTalkSink
import io.github.lionblaze55.vigil.data.CameraConfig
import io.github.lionblaze55.vigil.data.CameraKind
import io.github.lionblaze55.vigil.data.TalkPath
import io.github.lionblaze55.vigil.live.G711
import io.github.lionblaze55.vigil.live.playTestBeeps
import io.github.lionblaze55.vigil.live.testBeeps
import io.github.lionblaze55.vigil.net.DigestChallenge
import io.github.lionblaze55.vigil.record.Sdp
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.OutputStream
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

private const val NONCE = "5a0c8e"
private const val ASK_LOGIN = "WWW-Authenticate: Digest realm=\"Login to fake\", nonce=\"$NONCE\""

/** True if the request's Digest response is right for admin / p@ss:w0rd. */
private fun loggedIn(lines: List<String>): Boolean {
    val (method, uri) = lines[0].split(' ')
    val want = DigestChallenge("Login to fake", NONCE, null, null, "MD5").authorization("admin", "p@ss:w0rd", method, uri)
        .substringAfter("response=\"").substringBefore('"')
    return lines.any { it.startsWith("Authorization") && it.contains("response=\"$want\"") }
}

private fun DataInputStream.head(first: String = ""): List<String> {
    val sb = StringBuilder(first)
    while (!sb.endsWith("\r\n\r\n")) sb.append(readUnsignedByte().toChar())
    return sb.trim().lines().map { it.trim() }
}

/** The speaker side of a camera. [speaker] is the SDP of its speaker track, or "" for none. */
private class FakeRtspCamera(private val speaker: String) {
    private val server = ServerSocket(0)
    val port get() = server.localPort
    val setups = mutableListOf<String>()
    val audio = ByteArrayOutputStream()
    val seqs = mutableListOf<Int>()
    val timestamps = mutableListOf<Long>()
    var payloadType = -1
    val hungUp = CountDownLatch(1)

    init {
        thread(isDaemon = true) {
            while (true) {
                val s = server.accept()
                try {
                    serve(DataInputStream(s.getInputStream()), s.getOutputStream())
                } catch (_: IOException) {}
                s.close()
                if (audio.size() > 0) hungUp.countDown()
            }
        }
    }

    private fun serve(input: DataInputStream, out: OutputStream) {
        while (true) {
            val b = input.readUnsignedByte()
            if (b == '$'.code) {
                val channel = input.readUnsignedByte()
                val p = ByteArray(input.readUnsignedShort()).also { input.readFully(it) }
                // This camera moves the track to channel 6, and ignores audio sent anywhere else.
                if (channel != 6) continue
                payloadType = p[1].toInt() and 0x7F
                seqs += ((p[2].toInt() and 0xFF) shl 8) or (p[3].toInt() and 0xFF)
                timestamps += (4..7).fold(0L) { a, i -> (a shl 8) or (p[i].toLong() and 0xFF) }
                audio.write(p, 12, p.size - 12)
                continue
            }
            val lines = input.head(b.toChar().toString())
            val cseq = lines.first { it.startsWith("CSeq") }
            if (!loggedIn(lines)) {
                out.write(
                    "RTSP/1.0 401 Unauthorized\r\n$cseq\r\n$ASK_LOGIN\r\n\r\n".toByteArray()
                )
                continue
            }
            val asked = "Require: www.onvif.org/ver20/backchannel" in lines
            val (method, url) = lines[0].split(' ')
            val extra = when (method) {
                "DESCRIBE" -> {
                    val sdp =
                        "v=0\r\ns=Media Server\r\na=control:*\r\n" +
                            "m=video 0 RTP/AVP 96\r\na=control:trackID=0\r\na=rtpmap:96 H264/90000\r\na=recvonly\r\n" +
                            "m=audio 0 RTP/AVP 97\r\na=control:trackID=1\r\na=rtpmap:97 MPEG4-GENERIC/16000\r\na=recvonly\r\n" +
                            if (asked) speaker else ""
                    out.write("RTSP/1.0 200 OK\r\n$cseq\r\nContent-Base: $url/\r\nContent-Length: ${sdp.length}\r\n\r\n$sdp".toByteArray())
                    continue
                }
                "SETUP" -> {
                    setups += url
                    "Session: 77;timeout=60\r\nTransport: RTP/AVP/TCP;unicast;interleaved=6-7\r\n"
                }
                else -> "Session: 77\r\n"
            }
            out.write("RTSP/1.0 200 OK\r\n$cseq\r\n$extra\r\n".toByteArray())
            if (method == "TEARDOWN") throw EOFException()
        }
    }
}

class TalkTest {
    private val dahuaSpeaker = "m=audio 0 RTP/AVP 97 0 8\r\na=control:trackID=5\r\n" +
        "a=rtpmap:97 L16/16000\r\na=rtpmap:0 PCMU/8000\r\na=rtpmap:8 PCMA/8000\r\na=sendonly\r\n"

    private fun driver(rtsp: Int, http: Int = 1, path: TalkPath = TalkPath.AUTO) = AmcrestDriver(
        CameraConfig(
            kind = CameraKind.AMCREST,
            host = "127.0.0.1",
            rtspPort = rtsp,
            httpPort = http,
            user = "admin",
            password = "p@ss:w0rd",
            talkPath = path
        )
    )

    /** [got] matches the beeps to within the codec's rounding. */
    private fun assertBeeps(got: ShortArray, rate: Int) {
        val want = testBeeps(rate)
        assertEquals(want.size, got.size)
        for (i in want.indices) assertTrue("sample $i: ${want[i]} -> ${got[i]}", kotlin.math.abs(want[i] - got[i]) <= 1100)
    }

    /** The whole path: login, the speaker track among the others, the channel the camera chose, RTP. */
    @Test(timeout = 20_000)
    fun beepsOverRtsp() {
        val cam = FakeRtspCamera(dahuaSpeaker)
        assertEquals("RTSP, PCMA 8000 Hz", playTestBeeps(driver(cam.port)))
        assertTrue(cam.hungUp.await(5, TimeUnit.SECONDS))
        assertEquals(1, cam.setups.size)
        assertTrue(cam.setups[0], cam.setups[0].endsWith("proto=Onvif/trackID=5"))
        assertEquals(8, cam.payloadType)
        for (i in 1 until cam.seqs.size) {
            assertEquals((cam.seqs[i - 1] + 1) and 0xFFFF, cam.seqs[i])
            assertEquals((cam.timestamps[i - 1] + 320) and 0xFFFFFFFFL, cam.timestamps[i])
        }
        assertBeeps(cam.audio.toByteArray().map { G711.alawToLinear(it) }.toShortArray(), 8000)
    }

    /** A camera whose speaker only takes 16 kHz raw audio gets that. */
    @Test(timeout = 20_000)
    fun beepsOverRtspL16() {
        val cam = FakeRtspCamera("m=audio 0 RTP/AVP 97\r\na=control:trackID=5\r\na=rtpmap:97 L16/16000\r\na=sendonly\r\n")
        assertEquals("RTSP, L16 16000 Hz", playTestBeeps(driver(cam.port)))
        assertTrue(cam.hungUp.await(5, TimeUnit.SECONDS))
        val b = cam.audio.toByteArray()
        assertBeeps(ShortArray(b.size / 2) { ((b[it * 2].toInt() shl 8) or (b[it * 2 + 1].toInt() and 0xFF)).toShort() }, 16000)
    }

    /** No speaker track: automatic falls back to HTTP, and "RTSP only" says why it can't. */
    @Test(timeout = 20_000)
    fun fallsBackToHttp() {
        val cam = FakeRtspCamera("")
        val body = ByteArrayOutputStream()
        val done = CountDownLatch(1)
        val http = ServerSocket(0)
        thread(isDaemon = true) {
            while (true) {
                http.accept().use { s ->
                    val input = DataInputStream(s.getInputStream())
                    val lines = input.head()
                    if (!loggedIn(lines)) {
                        s.getOutputStream().write(
                            "HTTP/1.1 401 Unauthorized\r\n$ASK_LOGIN\r\nContent-Length: 0\r\n\r\n".toByteArray()
                        )
                    } else {
                        assertTrue("Content-Type: Audio/G.711A" in lines && "Content-Length: 9999999" in lines)
                        try {
                            while (true) body.write(input.readUnsignedByte())
                        } catch (_: IOException) {}
                        done.countDown()
                    }
                }
            }
        }
        assertEquals("HTTP, PCMA 8000 Hz", playTestBeeps(driver(cam.port, http.localPort)))
        assertTrue(done.await(5, TimeUnit.SECONDS))
        assertBeeps(body.toByteArray().map { G711.alawToLinear(it) }.toShortArray(), 8000)
        try {
            playTestBeeps(driver(cam.port, http.localPort, TalkPath.RTSP))
            fail("should have failed")
        } catch (
            e: IOException
        ) {
            assertEquals("the camera offers no speaker track", e.message)
        }
    }

    /** A camera that refuses the upload is reported, not talked at in silence. */
    @Test(timeout = 20_000)
    fun httpRefusalIsReported() {
        val http = ServerSocket(0)
        thread(isDaemon = true) {
            while (true) {
                http.accept().use { s ->
                    DataInputStream(s.getInputStream()).head()
                    s.getOutputStream().write("HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\n\r\n".toByteArray())
                    Thread.sleep(500)
                }
            }
        }
        try {
            playTestBeeps(driver(1, http.localPort, TalkPath.HTTP))
            fail("should have failed")
        } catch (
            e: IOException
        ) {
            assertTrue(e.message, e.message!!.contains("HTTP 400"))
        }
    }

    /** With several formats per track, each keeps its own details, and the first one leads. */
    @Test fun sdpFormats() {
        val t = Sdp.parse(dahuaSpeaker).single()
        assertEquals("sendonly", t.direction)
        assertEquals(listOf("L16/16000", "PCMU/8000", "PCMA/8000"), t.formats.map { "${it.codec}/${it.clockRate}" })
        assertEquals("L16", t.codec)
        assertEquals("PCMA", RtspTalkSink.choose(listOf(t))!!.second.codec)
    }

    /**
     * Both encoders are as accurate as ffmpeg's over the full range. ffmpeg rounds to the nearest
     * value and we use the standard's cut-off points, which differ slightly where the step size
     * changes, so a quarter of the largest step is allowed.
     */
    @Test fun encodersMatchFfmpeg() {
        fun res(n: String) = javaClass.classLoader!!.getResourceAsStream("talk/$n")!!.readBytes()
        val alaw = res("ramp.alaw")
        val ulaw = res("ramp.ulaw")
        for (i in 0 until 65536 / 8) {
            val s = (i * 8 - 32768).toShort()
            fun off(decoded: Short) = kotlin.math.abs(decoded - s)
            assertTrue("a-law $s", off(G711.alawToLinear(G711.linearToAlaw(s))) <= off(G711.alawToLinear(alaw[i])) + 256)
            assertTrue("u-law $s", off(G711.ulawToLinear(G711.linearToUlaw(s))) <= off(G711.ulawToLinear(ulaw[i])) + 256)
        }
    }
}

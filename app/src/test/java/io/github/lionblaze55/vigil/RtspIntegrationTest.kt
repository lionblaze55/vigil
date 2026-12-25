/*
 * End-to-end test of the recorder's network side: a fake camera (a tiny RTSP server in this
 * test) asks for a Digest login and then plays back real RTP packets that ffmpeg produced
 * (src/test/resources/rtp/: 5 s of 1280x720 15 fps video, H.264 + AAC and H.265 + G.711 A-law).
 * RtspClient and the depacketizers must log in and rebuild every frame.
 *
 * The rebuilt video is also written to build/rtsp-test/ so it can be checked with ffprobe.
 */
package io.github.lionblaze55.vigil

import io.github.lionblaze55.vigil.net.DigestChallenge
import io.github.lionblaze55.vigil.record.AacDepacketizer
import io.github.lionblaze55.vigil.record.RtpClock
import io.github.lionblaze55.vigil.record.RtspClient
import io.github.lionblaze55.vigil.record.Sample
import io.github.lionblaze55.vigil.record.VideoDepacketizer
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.net.ServerSocket
import java.net.SocketException
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RtspIntegrationTest {
    private fun res(name: String) = javaClass.classLoader!!.getResourceAsStream("rtp/$name")!!.readBytes()

    /** Splits a capture file (2-byte length + packet, repeated) into packets. */
    private fun packets(name: String): List<ByteArray> {
        val d = DataInputStream(res(name).inputStream())
        return buildList {
            while (d.available() > 0) {
                val n = d.readUnsignedShort()
                add(ByteArray(n).also { d.readFully(it) })
            }
        }
    }

    /**
     * A one-client RTSP server that wants Digest login (user admin, password "p@ss:w0rd").
     * Returns its port.
     */
    private fun fakeCamera(name: String): Int {
        val server = ServerSocket(0)
        val sdp = String(
            res("$name.sdp")
        ).replace(Regex("m=video .*\n"), "$0a=control:trackID=0\n").replace(Regex("m=audio .*\n"), "$0a=control:trackID=1\n")
        val video = packets("$name.video")
        val audio = packets("$name.audio")
        thread(isDaemon = true) {
            server.accept().use { s ->
                val input = s.getInputStream().bufferedReader()
                val out = s.getOutputStream()
                val nonce = "5a0c8e"
                while (true) {
                    val lines = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                    if (lines.isEmpty()) return@thread
                    val (method, url) = lines[0].split(' ')
                    val cseq = lines.first { it.startsWith("CSeq") }.substringAfter(": ")
                    val auth = lines.firstOrNull { it.startsWith("Authorization") }
                    // Check the Digest response the way a camera would.
                    val expected = DigestChallenge(
                        "Login to fake",
                        nonce,
                        null,
                        null,
                        "MD5"
                    ).authorization("admin", "p@ss:w0rd", method, url).substringAfter("response=\"").substringBefore('"')
                    if (auth == null || !auth.contains("response=\"$expected\"")) {
                        out.write(
                            (
                                "RTSP/1.0 401 Unauthorized\r\nCSeq: $cseq\r\n" +
                                    "WWW-Authenticate: Digest realm=\"Login to fake\", nonce=\"$nonce\"\r\n\r\n"
                                ).toByteArray()
                        )
                        continue
                    }
                    when (method) {
                        "DESCRIBE" -> out.write(
                            (
                                "RTSP/1.0 200 OK\r\nCSeq: $cseq\r\nContent-Base: $url/\r\n" +
                                    "Content-Length: ${sdp.length}\r\n\r\n$sdp"
                                ).toByteArray()
                        )
                        "SETUP" -> out.write("RTSP/1.0 200 OK\r\nCSeq: $cseq\r\nSession: 1234;timeout=60\r\n\r\n".toByteArray())
                        "PLAY" -> {
                            out.write("RTSP/1.0 200 OK\r\nCSeq: $cseq\r\nSession: 1234\r\n\r\n".toByteArray())
                            // Interleave the two tracks roughly as a camera would, then hang up.
                            var a = 0
                            video.forEachIndexed { i, p ->
                                out.write(byteArrayOf('$'.code.toByte(), 0, (p.size shr 8).toByte(), p.size.toByte()))
                                out.write(p)
                                while (a < audio.size && a * video.size < (i + 1) * audio.size) {
                                    val q = audio[a++]
                                    out.write(byteArrayOf('$'.code.toByte(), 2, (q.size shr 8).toByte(), q.size.toByte()))
                                    out.write(q)
                                }
                            }
                            out.flush()
                            return@thread
                        }
                        else -> out.write("RTSP/1.0 200 OK\r\nCSeq: $cseq\r\n\r\n".toByteArray())
                    }
                }
            }
        }
        return server.localPort
    }

    private class Result(val video: List<Sample>, val audioPackets: Int, val audioFrames: List<Sample>, val size: Pair<Int, Int>?)

    private fun record(name: String): Result {
        val port = fakeCamera(name)
        val client = RtspClient("rtsp://admin:p%40ss%3Aw0rd@127.0.0.1:$port/cam/realmonitor?channel=1&subtype=0")
        client.connect()
        val tracks = client.describe()
        val v = tracks.first { it.media == "video" }
        val au = tracks.first { it.media == "audio" }
        client.setup(v, 0)
        client.setup(au, 2)
        client.play()
        val dep = VideoDepacketizer(v.codec == "H265", v.fmtp, RtpClock(v.clockRate))
        val aac = if (au.codec == "MPEG4-GENERIC") AacDepacketizer(au.fmtp, RtpClock(au.clockRate)) else null
        val frames = mutableListOf<Sample>()
        val audio = mutableListOf<Sample>()
        var audioPackets = 0
        try {
            while (true) {
                val (ch, p) = client.readPacket()
                if (ch == 0) {
                    frames += dep.push(p)
                } else {
                    audioPackets++
                    aac?.let { audio += it.push(p) }
                }
            }
        } catch (_: EOFException) {} catch (_: SocketException) {}
        client.close()
        val dir = File("build/rtsp-test").apply { mkdirs() }
        File(dir, "$name.${if (v.codec == "H265") "h265" else "h264"}").outputStream().use { o ->
            dep.params?.csd()?.forEach { o.write(it) }
            frames.forEach { o.write(it.data) }
        }
        return Result(frames, audioPackets, audio, dep.params?.size)
    }

    @Test fun h264WithAac() {
        val r = record("h264")
        assertTrue("got ${r.video.size} frames", r.video.size in 70..76) // 5 s at 15 fps (the very last frame may be cut)
        assertTrue(r.video.first().key)
        assertEquals(3, r.video.count { it.key }) // key frame every 30 frames
        assertEquals(1280 to 720, r.size)
        // This test stream has B-frames (cameras don't), so compare in display order.
        val pts = r.video.map { it.ptsUs }.sorted()
        assertTrue("frame step", (1 until pts.size).all { pts[it] - pts[it - 1] in 66_000L..67_000L })
        assertTrue("got ${r.audioFrames.size} AAC frames", r.audioFrames.size in 70..80) // 5 s / 64 ms
    }

    @Test fun h265WithG711() {
        val r = record("h265")
        assertTrue("got ${r.video.size} frames", r.video.size in 70..76)
        assertTrue(r.video.first().key)
        assertEquals(1280 to 720, r.size) // parameter sets arrived in-band (no sprop in this SDP)
        assertTrue(r.audioPackets > 100)
    }
}

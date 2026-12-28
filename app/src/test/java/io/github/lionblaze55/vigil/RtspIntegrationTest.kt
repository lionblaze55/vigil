/*
 * End-to-end test of the recorder's network side: RtspClient and the depacketizers must log in to
 * a fake camera (ReplayCamera.kt) and rebuild every frame of the video and sound it plays back.
 *
 * The rebuilt video is also written to build/rtsp-test/ so it can be checked with ffprobe.
 */
package io.github.lionblaze55.vigil

import io.github.lionblaze55.vigil.record.AacDepacketizer
import io.github.lionblaze55.vigil.record.RtpClock
import io.github.lionblaze55.vigil.record.RtspClient
import io.github.lionblaze55.vigil.record.Sample
import io.github.lionblaze55.vigil.record.VideoDepacketizer
import java.io.EOFException
import java.io.File
import java.net.SocketException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RtspIntegrationTest {
    private class Result(val video: List<Sample>, val audioPackets: Int, val audioFrames: List<Sample>, val size: Pair<Int, Int>?)

    private fun record(name: String): Result {
        val client = RtspClient(ReplayCamera(name).url)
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

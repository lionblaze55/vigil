/*
 * Tests for the recorder's logic: SPS sizes, RTP reassembly, AAC packets, the motion gate's
 * pre-roll/post-roll/splitting, the loop budget and the motion grid.
 */
package io.github.lionblaze55.vigil

import io.github.lionblaze55.vigil.data.MotionSource
import io.github.lionblaze55.vigil.record.AacDepacketizer
import io.github.lionblaze55.vigil.record.CameraRecorder
import io.github.lionblaze55.vigil.record.Clip
import io.github.lionblaze55.vigil.record.ClipLibrary
import io.github.lionblaze55.vigil.record.ClipSink
import io.github.lionblaze55.vigil.record.MotionGate
import io.github.lionblaze55.vigil.record.MotionGrid
import io.github.lionblaze55.vigil.record.RecordingSession
import io.github.lionblaze55.vigil.record.RtpClock
import io.github.lionblaze55.vigil.record.RtpPacket
import io.github.lionblaze55.vigil.record.Sample
import io.github.lionblaze55.vigil.record.SpsParser
import io.github.lionblaze55.vigil.record.VideoDepacketizer
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingTest {
    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    /** SPS made by x264 and x265 at known sizes (one 4MP like the IP4M-1041B). */
    @Test fun spsSizes() {
        assertEquals(2688 to 1520, SpsParser.h264(hex("67f40032919b28054017f6022000000300200000030041e30632c0")))
        assertEquals(
            1280 to 720,
            SpsParser.h265(hex("4201010408000003009e0800000300005d9000501005a2cb2b349265780b702020004000000300400000030042"))
        )
    }

    @Test fun unescape() {
        assertArrayEquals(byteArrayOf(0, 0, 1, 0, 0, 3), SpsParser.unescape(byteArrayOf(9, 0, 0, 3, 1, 0, 0, 3, 3), 1))
    }

    private fun rtp(payload: ByteArray, ts: Long, seq: Int, marker: Boolean) = RtpPacket(payload, 0, payload.size, ts, marker, seq)

    /** An IDR slice split over three FU-A packets comes out whole, with a start code, as a key frame. */
    @Test fun h264FuA() {
        val d = VideoDepacketizer(false, emptyMap(), RtpClock(90000))
        val nal = byteArrayOf(0x65) + ByteArray(30) { it.toByte() } // IDR, nal_ref_idc 3
        val body = nal.copyOfRange(1, nal.size)
        val parts = listOf(body.copyOfRange(0, 10), body.copyOfRange(10, 20), body.copyOfRange(20, 30))
        val out = mutableListOf<Sample>()
        parts.forEachIndexed { i, p ->
            val fuHeader = (if (i == 0) 0x80 else 0) or (if (i == 2) 0x40 else 0) or 5
            out += d.push(rtp(byteArrayOf(0x7C, fuHeader.toByte()) + p, 9000, 100 + i, i == 2))
        }
        assertEquals(1, out.size)
        assertTrue(out[0].key && out[0].video)
        assertArrayEquals(byteArrayOf(0, 0, 0, 1) + nal, out[0].data)
    }

    /** SPS and PPS in a STAP-A become the codec parameters and stay out of the frame. */
    @Test fun h264StapParams() {
        val d = VideoDepacketizer(false, emptyMap(), RtpClock(90000))
        val sps = hex("67f40032919b28054017f6022000000300200000030041e30632c0")
        val pps = hex("68ebe3cb22c0")
        val stap = byteArrayOf(24, 0, sps.size.toByte()) + sps + byteArrayOf(0, pps.size.toByte()) + pps
        assertTrue(d.push(rtp(stap, 0, 1, false)).isEmpty())
        val p = d.params!!
        assertEquals(2688 to 1520, p.size)
        assertEquals("video/avc", p.mime)
        val f = d.push(rtp(byteArrayOf(0x41, 1, 2, 3), 0, 2, true)).single()
        assertFalse(f.key)
        assertArrayEquals(byteArrayOf(0, 0, 0, 1, 0x41, 1, 2, 3), f.data)
    }

    /** Two AAC frames in one RFC 3640 packet, the second 1024 samples later. */
    @Test fun aacPacket() {
        val clock = RtpClock(16000)
        val d = AacDepacketizer(mapOf("sizelength" to "13", "indexlength" to "3", "indexdeltalength" to "3", "config" to "1408"), clock)
        assertEquals(16000, d.sampleRate)
        assertEquals(1, d.channels)
        // AU-headers-length = 32 bits; headers: size 3 (index 0), size 2 (delta 0).
        val pkt = byteArrayOf(0, 32, (3 shr 5).toByte(), ((3 shl 3) and 0xF8).toByte(), 0, (2 shl 3).toByte(), 1, 2, 3, 4, 5)
        val out = d.push(rtp(pkt, 1000, 1, true))
        assertEquals(2, out.size)
        assertArrayEquals(byteArrayOf(1, 2, 3), out[0].data)
        assertArrayEquals(byteArrayOf(4, 5), out[1].data)
        assertEquals(64_000L, out[1].ptsUs - out[0].ptsUs) // 1024 samples at 16 kHz
    }

    @Test fun clockWraps() {
        val c = RtpClock(90000)
        assertEquals(0L, c.toUs(0xFFFF_FF00L))
        assertEquals((0x100 + 0x100) * 1_000_000L / 90000, c.toUs(0x100L))
    }

    // ---- motion gate ----

    private class FakeClip : ClipSink {
        val samples = mutableListOf<Sample>()
        var finished = false
        override fun write(s: Sample) {
            samples += s
        }
        override val durationUs get() = samples.filter { it.video }.let { if (it.isEmpty()) 0 else it.last().ptsUs - it.first().ptsUs }
        override fun finish() {
            finished = true
        }
    }

    /** 10 fps video with a key frame every 2 s, from [fromS] to [toS] seconds. */
    private fun frames(fromS: Double, toS: Double) = (Math.round(fromS * 10) until Math.round(toS * 10))
        .map { tenth -> Sample(true, ByteArray(1), tenth * 100_000L, tenth % 20 == 0L) }

    @Test fun gatePreAndPostRoll() {
        val clips = mutableListOf<FakeClip>()
        val gate = MotionGate(preRollUs = 3_000_000, postRollUs = 5_000_000, maxClipUs = 600_000_000) { FakeClip().also { clips += it } }
        frames(0.0, 10.0).forEach(gate::onSample)
        assertTrue(clips.isEmpty())
        gate.setMotion(true) // motion at t = 10 s
        frames(10.0, 12.0).forEach(gate::onSample)
        gate.setMotion(false) // stops at ~11.9 s
        frames(12.0, 30.0).forEach(gate::onSample)
        assertEquals(1, clips.size)
        val c = clips[0]
        assertTrue(c.finished)
        // Starts on a key frame at least 3 s before the motion: the one at 6 s.
        assertEquals(6_000_000L, c.samples.first().ptsUs)
        assertTrue(c.samples.first().key)
        // Ends about 5 s after motion stopped.
        val end = c.samples.last().ptsUs
        assertTrue("ended at $end", end in 16_800_000L..17_100_000L)
    }

    @Test fun gateSplitsLongMotion() {
        val clips = mutableListOf<FakeClip>()
        val gate = MotionGate(0, 1_000_000, maxClipUs = 10_000_000) { FakeClip().also { clips += it } }
        gate.setMotion(true)
        frames(0.0, 35.0).forEach(gate::onSample)
        assertEquals(4, clips.size)
        clips.forEach { assertTrue(it.samples.first().key) }
        assertTrue(clips.dropLast(1).all { it.finished && it.durationUs in 9_800_000L..10_000_000L })
    }

    @Test fun gateExtendsOnNewMotion() {
        val clips = mutableListOf<FakeClip>()
        val gate = MotionGate(0, 5_000_000, 600_000_000) { FakeClip().also { clips += it } }
        gate.setMotion(true)
        frames(0.0, 2.0).forEach(gate::onSample)
        gate.setMotion(false)
        frames(2.0, 5.0).forEach(gate::onSample)
        gate.setMotion(true)
        frames(5.0, 6.0).forEach(gate::onSample) // back within post-roll
        gate.setMotion(false)
        frames(6.0, 20.0).forEach(gate::onSample)
        assertEquals(1, clips.size)
    }

    // ---- loop budget ----

    private fun clip(cam: String, minute: Int, sec: Int) = Clip(File("$cam-$minute.mp4"), cam, minute * 60_000L, sec, false)

    @Test fun loopKeepsNewest() {
        val clips = (0 until 10).map { clip("a", it, 600) } // ten 10-minute clips = 100 min
        val doomed = ClipLibrary.overBudget(clips, loopSec = 60 * 60, capBytes = 0)
        assertEquals((0 until 4).map { clips[it] }.toSet(), doomed.toSet()) // newest 6 x 10 min = 60 min stay
    }

    @Test fun storageCapAcrossCameras() {
        val clips = (0 until 5).map { clip("a", it, 30) } + (0 until 5).map { clip("b", it, 30) }
        val doomed = ClipLibrary.overBudget(clips, loopSec = 3600, capBytes = 600) { 100 }
        // 10 clips x 100 bytes, cap 600: the 4 oldest go.
        assertEquals(4, doomed.size)
        assertTrue(doomed.all { it.startMs <= 60_000L })
    }

    @Test fun clipNames() {
        val c = ClipLibrary.parse(File("/x/cam1/2026-12-18_22-04-05_93s.mp4"), "cam1")!!
        assertEquals(93, c.durationSec)
        assertFalse(c.kept)
        assertTrue(ClipLibrary.parse(File("/x/cam1/kept/2026-12-18_22-04-05_93s.mp4"), "cam1")!!.kept)
        assertEquals(null, ClipLibrary.parse(File("/x/cam1/2026-12-18_22-04-05.part"), "cam1"))
    }

    // ---- motion grid ----

    @Test fun motionGrid() {
        val base = IntArray(MotionGrid.W * MotionGrid.H) { 100 }
        val moved = base.copyOf().also { for (i in 0 until 40) it[i] = 200 } // ~7% of cells
        val light = IntArray(base.size) { 160 } // everything brighter
        assertTrue(MotionGrid.moved(base, moved, 6))
        assertFalse(MotionGrid.moved(base, base, 10))
        assertFalse("a lighting change isn't motion", MotionGrid.moved(base, light, 10))
        val small = base.copyOf().also { for (i in 0 until 4) it[i] = 200 } // under 1%
        assertFalse(MotionGrid.moved(base, small, 1))
    }

    @Test fun recorderWaitsLongerAfterEachFailure() {
        assertEquals(listOf(2_000L, 4_000L, 8_000L, 16_000L, 32_000L, 60_000L, 60_000L), (0..6).map { CameraRecorder.retryDelayMs(it) })
        assertEquals(60_000L, CameraRecorder.retryDelayMs(1_000_000))
    }

    @Test fun motionComesFromTheCameraOnlyIfItCan() {
        fun from(setting: MotionSource, alerts: Boolean) = RecordingSession.motionSource(setting, alerts)
        assertEquals(MotionSource.CAMERA, from(MotionSource.AUTO, alerts = true))
        assertEquals(MotionSource.PHONE, from(MotionSource.AUTO, alerts = false))
        assertEquals(MotionSource.PHONE, from(MotionSource.CAMERA, alerts = false))
        assertEquals(MotionSource.PHONE, from(MotionSource.PHONE, alerts = true))
        assertEquals(MotionSource.ALWAYS, from(MotionSource.ALWAYS, alerts = true))
    }
}

/*
 * Runs the real LiveService with a real ExoPlayer against a fake camera, and lets the camera fail
 * the ways it does overnight: it goes quiet, it disappears for a while, its clock starts over. Each
 * time the sound must come back by itself, and Vigil must keep its foreground status and its locks while it
 * waits. Without those, Android puts the phone to sleep and nothing is left to reconnect.
 *
 * Needs Robolectric, so like the screenshots it only runs with -Pscreens:
 *
 *     ./gradlew testDebugUnitTest -Pscreens --tests '*LiveServiceTest*'
 */
package io.github.lionblaze55.vigil

import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import androidx.media3.session.MediaSession
import io.github.lionblaze55.vigil.live.LiveService
import io.github.lionblaze55.vigil.live.LiveState
import io.github.lionblaze55.vigil.live.LiveStatus
import java.io.BufferedReader
import java.net.ServerSocket
import java.net.Socket
import java.time.Duration
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import org.robolectric.shadows.ShadowPowerManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LiveServiceTest {
    private val camera = FakeCamera()
    private val controller = Robolectric.buildService(LiveService::class.java)
    private val service get() = controller.get()
    private val player get() = LiveState.player.value!!

    @Before fun listen() {
        // What Vigil logs is the best explanation of a failure here.
        ShadowLog.stream = System.out
        controller.create()
        val someone = MediaSession.ControllerInfo.createTestOnlyControllerInfo("test", 0, 0, 0, 0, true, Bundle.EMPTY)
        service.addSession(service.onGetSession(someone)!!)
        runFor(500)
        player.setMediaItem(LiveService.cameraItem("cam", "Nursery", "rtsp://127.0.0.1:${camera.port}/live"))
        player.prepare()
        player.play()
        assertTrue("never went live, ${state()}", runUntil(15_000) { LiveState.status.value == LiveStatus.LIVE })
    }

    @After fun close() {
        controller.destroy()
        camera.close()
    }

    @Test fun comesBackAfterTheCameraGoesQuiet() {
        camera.sending = false
        assertTrue("didn't notice, ${state()}", runUntil(20_000) { LiveState.status.value != LiveStatus.LIVE })
        runFor(500)
        assertStillHoldingOn()
        camera.sending = true
        assertTrue("didn't come back, ${state()}", runUntil(30_000) { camera.sessions == 2 && LiveState.status.value == LiveStatus.LIVE })
        runFor(500)
        assertStillHoldingOn()
    }

    @Test fun comesBackAfterTheCameraWasAwayForAWhile() {
        camera.unplug()
        assertTrue("didn't notice, ${state()}", runUntil(20_000) { LiveState.status.value != LiveStatus.LIVE })
        // Long enough for a few failed tries.
        repeat(5) {
            runFor(2_000)
            assertStillHoldingOn()
        }
        camera.plugIn()
        assertTrue("didn't come back, ${state()}", runUntil(40_000) { LiveState.status.value == LiveStatus.LIVE })
    }

    /**
     * The time in RTP packets is a 32-bit number that starts at a random point. At 16 kHz it wraps
     * around to 0 within three days, and ExoPlayer then treats the new sound as long past.
     */
    @Test fun soundSurvivesTheCamerasClockStartingOver() {
        assertTrue(runUntil(20_000) { camera.clockStartedOver })
        val since = SystemClock.elapsedRealtime()
        runFor(8_000)
        val soon = "sound is ${LiveState.lastSoundAt - since} ms past the wrap, ${state()}"
        assertTrue(soon, runUntil(40_000) { LiveState.lastSoundAt > since + 45_000 })
        println("LiveServiceTest: $soon; at the end ${state()}")
    }

    @Test fun letsGoWhenYouStop() {
        player.stop()
        player.clearMediaItems()
        runFor(1_000)
        assertEquals(LiveStatus.IDLE, LiveState.status.value)
        assertFalse("wake lock", ShadowPowerManager.getLatestWakeLock()?.isHeld == true)
        assertTrue("foreground", shadowOf(service).isForegroundStopped)
    }

    @Test fun staysPausedWhenYouPause() {
        player.pause()
        camera.unplug()
        runFor(15_000)
        assertTrue(LiveState.status.value != LiveStatus.RECONNECTING)
        assertFalse("wake lock", ShadowPowerManager.getLatestWakeLock()?.isHeld == true)
    }

    private fun assertStillHoldingOn() {
        assertTrue("lost its wake lock, ${state()}", ShadowPowerManager.getLatestWakeLock()?.isHeld == true)
        assertFalse("lost its foreground status, ${state()}", shadowOf(service).isForegroundStopped)
        assertTrue("has no notification, ${state()}", shadowOf(service).lastForegroundNotification != null)
    }

    private fun state() = "${LiveState.status.value}, player state ${player.playbackState}, error ${player.playerError}, " +
        "camera sessions ${camera.sessions}"

    /** Lets the app run for [ms]. Robolectric's clock only moves when told to, so move both along. */
    private fun runFor(ms: Long) = runUntil(ms) { false }

    private fun runUntil(ms: Long, done: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) {
            if (done()) return true
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
        }
        return done()
    }
}

/** A small RTSP camera with sound only (plain 16-bit samples), sent in real time over TCP. */
private class FakeCamera {
    @Volatile var sending = true

    /** How many times someone started playing. */
    @Volatile var sessions = 0
        private set
    private var server = ServerSocket(0)
    val port = server.localPort
    private val open = mutableListOf<Socket>()

    init {
        accept()
    }

    /** Hangs up and refuses new connections, like a camera that lost power. */
    fun unplug() {
        server.close()
        synchronized(open) {
            open.forEach { it.close() }
            open.clear()
        }
    }

    fun plugIn() {
        server = ServerSocket(port)
        accept()
    }

    fun close() = unplug()

    private fun accept() {
        val s = server
        thread(isDaemon = true) {
            runCatching {
                while (true) {
                    val client = s.accept()
                    synchronized(open) { open += client }
                    thread(isDaemon = true) { runCatching { serve(client) } }
                }
            }
        }
    }

    private fun serve(s: Socket) {
        val input = s.getInputStream().bufferedReader()
        val sdp = "v=0\r\no=- 0 0 IN IP4 127.0.0.1\r\ns=Fake\r\nt=0 0\r\na=control:*\r\na=range:npt=now-\r\n" +
            "m=audio 0 RTP/AVP 97\r\na=control:trackID=1\r\na=rtpmap:97 L16/16000\r\n"
        while (true) {
            val lines = input.request() ?: return
            val (method, url) = lines[0].split(' ')
            val head = "RTSP/1.0 200 OK\r\n" + lines.first { it.startsWith("CSeq", true) } + "\r\n"
            val reply = when (method) {
                "OPTIONS" -> "Public: OPTIONS, DESCRIBE, SETUP, PLAY, TEARDOWN\r\n\r\n"
                "DESCRIBE" -> "Content-Base: $url/\r\nContent-Type: application/sdp\r\nContent-Length: ${sdp.length}\r\n\r\n$sdp"
                "SETUP" -> "Session: 7;timeout=60\r\nTransport: RTP/AVP/TCP;unicast;interleaved=0-1\r\n\r\n"
                else -> "Session: 7\r\n\r\n"
            }
            s.getOutputStream().apply {
                write((head + reply).toByteArray())
                flush()
            }
            if (method == "PLAY") {
                sessions++
                thread(isDaemon = true) { runCatching { stream(s) } }
            }
        }
    }

    private fun BufferedReader.request(): List<String>? =
        generateSequence { readLine() }.takeWhile { it.isNotEmpty() }.toList().ifEmpty { null }

    /** Ten seconds before the 32-bit clock wraps. Only the first session starts there. */
    private val nearTheEnd = 0x1_0000_0000 - 10 * 16_000

    /** True once a session's clock has wrapped around to 0. */
    @Volatile var clockStartedOver = false
        private set

    /** 40 ms of sound per packet. One connection that went quiet stays quiet: only a new one helps. */
    private fun stream(s: Socket) {
        val samples = 640
        val first = if (sessions == 1) nearTheEnd else 1_000
        var n = 0
        while (sending) {
            val payload = samples * 2
            val rtp = 12 + payload
            val time = first + n * samples
            if (time > 0xFFFFFFFF) clockStartedOver = true
            val packet = ByteArray(4 + rtp)
            packet[0] = '$'.code.toByte()
            packet[2] = (rtp shr 8).toByte()
            packet[3] = rtp.toByte()
            packet[4] = 0x80.toByte()
            packet[5] = 97
            packet[6] = (n shr 8).toByte()
            packet[7] = n.toByte()
            for (i in 0..3) packet[8 + i] = (time shr (24 - 8 * i)).toByte()
            packet[15] = 1
            for (i in 16 until packet.size) packet[i] = (i * 7).toByte()
            s.getOutputStream().write(packet)
            n++
            Thread.sleep(40)
        }
    }
}

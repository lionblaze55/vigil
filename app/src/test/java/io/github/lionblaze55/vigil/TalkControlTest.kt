/*
 * Tests for pressing and releasing Talk: the camera is muted and unmuted at the right times, and
 * an old session's error can't hang up a newer one.
 */
package io.github.lionblaze55.vigil

import io.github.lionblaze55.vigil.camera.CameraDriver
import io.github.lionblaze55.vigil.camera.Caps
import io.github.lionblaze55.vigil.camera.ProbeResult
import io.github.lionblaze55.vigil.camera.TalkSink
import io.github.lionblaze55.vigil.ui.CameraSound
import io.github.lionblaze55.vigil.ui.TalkControl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class TalkControlTest {
    private class FakeSound(override var muted: Boolean = false) : CameraSound {
        override fun mute(on: Boolean) {
            muted = on
        }
    }

    /** A camera that answers once [answer] opens, and then refuses. */
    private class RefusingCamera(val answer: CountDownLatch) : CameraDriver {
        override val caps = Caps()

        override fun probe() = ProbeResult()

        override fun openTalk(): TalkSink {
            answer.await(5, TimeUnit.SECONDS)
            throw IOException("busy")
        }
    }

    private val sound = FakeSound()
    private val main = LinkedBlockingQueue<() -> Unit>()
    private val talk = TalkControl(sound) { main.add(it) }
    private val answer = CountDownLatch(1)

    private fun start(muteCamera: Boolean = true, onError: (String) -> Unit = {}) =
        talk.start(RefusingCamera(answer), 1f, muteCamera, onError)

    /** All sessions share one speaker, so one left waiting here would hold up the next test. */
    @After fun hangUp() {
        talk.stop()
        answer.countDown()
    }

    @Test fun mutesTheCameraWhileTalking() {
        start()
        assertTrue(talk.talking)
        assertTrue(sound.muted)
        talk.stop()
        assertFalse(talk.talking)
        assertFalse(sound.muted)
    }

    @Test fun leavesYourOwnMuteAlone() {
        sound.muted = true
        start()
        talk.stop()
        assertTrue(sound.muted)
    }

    @Test fun mutingCanBeTurnedOff() {
        start(muteCamera = false)
        assertFalse(sound.muted)
    }

    @Test fun aRefusalHangsUpAndSaysWhy() {
        var message = ""
        start { message = it }
        answer.countDown()
        main.poll(5, TimeUnit.SECONDS)!!.invoke()
        assertEquals("Talk failed: busy", message)
        assertFalse(talk.talking)
        assertFalse(sound.muted)
    }

    @Test fun anOldErrorDoesNotStopANewSession() {
        start()
        answer.countDown()
        val lateError = main.poll(5, TimeUnit.SECONDS)!!
        talk.stop()
        start()
        lateError()
        assertTrue(talk.talking)
        talk.stop()
    }
}

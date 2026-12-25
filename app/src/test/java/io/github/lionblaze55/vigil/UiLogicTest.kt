/*
 * Tests for small UI calculations: the video fit modes, joystick directions and the updater's
 * version comparison and release notes.
 */
package io.github.lionblaze55.vigil

import androidx.compose.ui.geometry.Offset
import io.github.lionblaze55.vigil.camera.PtzDir
import io.github.lionblaze55.vigil.data.VideoFit
import io.github.lionblaze55.vigil.ui.directionOf
import io.github.lionblaze55.vigil.ui.fitSize
import io.github.lionblaze55.vigil.update.AppUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UiLogicTest {
    @Test fun fitModes() {
        // A 16:9 picture in a 4:3 window (400 x 300).
        assertEquals(400f to 225f, fitSize(400f, 300f, 16f / 9f, VideoFit.FIT))
        val (w, h) = fitSize(400f, 300f, 16f / 9f, VideoFit.FILL)
        assertEquals(300f, h)
        assertEquals(533.3f, w, 0.1f)
        assertEquals(400f to 300f, fitSize(400f, 300f, 16f / 9f, VideoFit.STRETCH))
        // A 16:9 picture on a 20:9 landscape phone: bars left and right.
        assertEquals(1080f * 16 / 9 to 1080f, fitSize(2400f, 1080f, 16f / 9f, VideoFit.FIT))
    }

    @Test fun joystick() {
        assertEquals(PtzDir.UP, directionOf(Offset(0f, -10f))) // screen y grows downwards
        assertEquals(PtzDir.RIGHT, directionOf(Offset(10f, 1f)))
        assertEquals(PtzDir.DOWN_LEFT, directionOf(Offset(-10f, 10f)))
        assertEquals(PtzDir.UP_RIGHT, directionOf(Offset(8f, -9f)))
    }

    @Test fun updaterVersions() {
        assertTrue(AppUpdater.isNewer("v0.2.0", "0.1.0"))
        assertTrue(AppUpdater.isNewer("0.10.0", "0.9.9"))
        assertFalse(AppUpdater.isNewer("0.1.0", "0.1.0"))
    }

    @Test fun updaterNotes() {
        val body = "- Live view redesign. Bigger talk button and a dock\n  for the main controls.\n" +
            "- **Faster** reconnects.\n\n**Install:** download `Vigil.apk`"
        assertEquals(
            "• Live view redesign. Bigger talk button and a dock for the main controls.\n• Faster reconnects.",
            AppUpdater.cleanNotes(body)
        )
    }
}

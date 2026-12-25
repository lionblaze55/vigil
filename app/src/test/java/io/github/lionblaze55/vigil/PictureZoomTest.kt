/* Tests for digital zoom: its limits, what is saved, and keeping the picture inside its window. */
package io.github.lionblaze55.vigil

import androidx.compose.ui.geometry.Offset
import io.github.lionblaze55.vigil.data.VideoFit
import io.github.lionblaze55.vigil.data.ViewState
import io.github.lionblaze55.vigil.ui.PictureBox
import io.github.lionblaze55.vigil.ui.PictureZoom
import org.junit.Assert.assertEquals
import org.junit.Test

class PictureZoomTest {
    @Test fun zoomStaysBetweenOneAndSix() {
        val view = PictureZoom()
        repeat(20) { view.zoomBy(1.5f) }
        assertEquals(6f, view.zoom)
        repeat(20) { view.zoomBy(1 / 1.5f) }
        assertEquals(1f, view.zoom)
    }

    @Test fun zoomingAllTheWayOutRecentres() {
        val view = PictureZoom(ViewState(zoom = 1.2f, panX = 0.1f, panY = 0.1f))
        view.zoomBy(0.5f)
        assertEquals(Offset.Zero, view.pan)
    }

    @Test fun savedViewComesBackTheSame() {
        val saved = ViewState(zoom = 2.5f, panX = 0.3f, panY = -0.2f)
        assertEquals(saved, PictureZoom(saved).toSaved())
    }

    @Test fun panningStopsAtThePictureEdge() {
        val box = PictureBox(400f, 225f, 16f / 9f, VideoFit.FIT)
        // Not zoomed: the picture just fits, so there is nowhere to go.
        assertEquals(Offset.Zero, box.clamp(1f, Offset(500f, 500f)))
        // At 2x it's 800 wide in a 400 window: at most 200 either way, half the window's width.
        assertEquals(0.5f, box.clamp(2f, Offset(500f, 0f)).x)
        assertEquals(-0.5f, box.clamp(2f, Offset(-500f, 0f)).x)
        assertEquals(Offset(100f, 0f), box.toPixels(box.clamp(2f, Offset(100f, 0f))))
    }
}

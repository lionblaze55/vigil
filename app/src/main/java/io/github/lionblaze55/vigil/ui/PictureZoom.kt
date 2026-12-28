/*
 * Digital zoom: how far the picture is zoomed and moved, and the arithmetic for fitting it into its
 * window. It works on every camera, since the phone does it, not the lens.
 *
 * The position is kept as a share of the window (0.1 = a tenth of its width), not in pixels, so it
 * still makes sense after rotating the phone.
 */
package io.github.lionblaze55.vigil.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import io.github.lionblaze55.vigil.data.VideoFit
import io.github.lionblaze55.vigil.data.ViewState
import io.github.lionblaze55.vigil.data.ViewStore
import kotlinx.coroutines.delay

/** The most you can zoom in. */
const val MAX_ZOOM = 6f

/** The current zoom (1 = the whole picture) and position. */
class PictureZoom(saved: ViewState = ViewState()) {
    var zoom by mutableFloatStateOf(saved.zoom.coerceIn(1f, MAX_ZOOM))
        private set
    var pan by mutableStateOf(Offset(saved.panX, saved.panY))
        private set

    /** True once zoomed in enough to notice. */
    val zoomed: Boolean get() = zoom > 1.01f

    /** Multiplies the zoom. All the way out also re-centres the picture. */
    fun zoomBy(factor: Float) {
        zoom = (zoom * factor).coerceIn(1f, MAX_ZOOM)
        if (zoom == 1f) pan = Offset.Zero
    }

    /** Zooms and moves at once, while two fingers are on the picture. */
    fun set(zoom: Float, pan: Offset) {
        this.zoom = zoom.coerceIn(1f, MAX_ZOOM)
        this.pan = pan
    }

    /** What [ViewStore] keeps. */
    fun toSaved() = ViewState(zoom, pan.x, pan.y)
}

/** Camera [id]'s zoom and position, brought back from last time and saved as it changes. */
@Composable
fun rememberPictureZoom(id: String, store: ViewStore): PictureZoom {
    val view = remember(id) { PictureZoom(store.get(id)) }
    // Saved half a second after you stop moving, not on every frame of a pinch.
    LaunchedEffect(id, view.zoom, view.pan) {
        delay(500)
        store.put(id, view.toSaved())
    }
    return view
}

/** A picture of shape [aspect] (width / height) in a [boxW] x [boxH] window, in pixels. */
class PictureBox(private val boxW: Float, private val boxH: Float, aspect: Float, fit: VideoFit) {
    /** The picture's size before zooming. */
    val size: Pair<Float, Float> = fitSize(boxW, boxH, aspect, fit)

    /** [pan] in pixels of this window. */
    fun toPixels(pan: Offset) = Offset(pan.x * boxW, pan.y * boxH)

    /**
     * The nearest position to [pixels] that keeps the picture's edge out of view, as a share of
     * the window.
     */
    fun clamp(zoom: Float, pixels: Offset): Offset {
        val maxX = maxOf(0f, (size.first * zoom - boxW) / 2)
        val maxY = maxOf(0f, (size.second * zoom - boxH) / 2)
        return Offset(pixels.x.coerceIn(-maxX, maxX) / boxW, pixels.y.coerceIn(-maxY, maxY) / boxH)
    }
}

/**
 * Size of a picture with shape [aspect] (width / height) in a [boxW] x [boxH] window.
 * FIT fits inside (bars on two sides), FILL covers it (cropped), STRETCH matches it exactly.
 */
fun fitSize(boxW: Float, boxH: Float, aspect: Float, fit: VideoFit): Pair<Float, Float> {
    if (boxW <= 0f || boxH <= 0f || aspect <= 0f) return boxW to boxH
    val wider = boxW / boxH > aspect
    return when (fit) {
        VideoFit.STRETCH -> boxW to boxH
        VideoFit.FIT -> if (wider) boxH * aspect to boxH else boxW to boxW / aspect
        VideoFit.FILL -> if (wider) boxW to boxW / aspect else boxH * aspect to boxH
    }
}

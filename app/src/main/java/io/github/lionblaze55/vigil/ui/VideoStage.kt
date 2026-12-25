/*
 * The moving picture itself, with its touch gestures.
 */
package io.github.lionblaze55.vigil.ui

import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import io.github.lionblaze55.vigil.data.CameraConfig

/**
 * The video inside its window, sized by the camera's fit setting, with pinch to zoom, drag to pan
 * when zoomed or cropped, and double-tap to zoom in or out.
 */
@Composable
fun VideoStage(
    player: LivePlayer,
    cam: CameraConfig,
    view: PictureZoom,
    onTouch: () -> Unit,
    onTap: () -> Unit,
    onTexture: (TextureView) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        // The picture's real shape comes from the stream; a forced shape only changes the window.
        val box = PictureBox(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(), player.aspect, cam.fit)
        // Gestures outlive recompositions, so they read the latest values through these.
        val boxNow by rememberUpdatedState(box)
        val touchNow by rememberUpdatedState(onTouch)
        val tapNow by rememberUpdatedState(onTap)
        Box(
            Modifier.fillMaxSize()
                .pointerInput(view) {
                    detectTransformGestures { _, drag, factor, _ ->
                        val zoom = (view.zoom * factor).coerceIn(1f, MAX_ZOOM)
                        view.set(zoom, boxNow.clamp(zoom, boxNow.toPixels(view.pan) + drag))
                        touchNow()
                    }
                }
                .pointerInput(view) {
                    detectTapGestures(
                        onTap = { tapNow() },
                        onDoubleTap = {
                            view.set(if (view.zoomed) 1f else 2.5f, Offset.Zero)
                            touchNow()
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            val (width, height) = with(LocalDensity.current) { box.size.first.toDp() to box.size.second.toDp() }
            val picture = Modifier.requiredSize(width, height).graphicsLayer {
                scaleX = view.zoom
                scaleY = view.zoom
                // Clamped here too, so a saved position still fits after a fit or shape change.
                val offset = box.toPixels(box.clamp(view.zoom, box.toPixels(view.pan)))
                translationX = offset.x
                translationY = offset.y
            }
            val still = previewFrame(cam.id)
            if (still != null) {
                Image(still, null, picture, contentScale = ContentScale.FillBounds)
            } else {
                VideoSurface(player, onTexture, picture)
            }
        }
    }
}

/** A TextureView the player draws into. TextureView (not SurfaceView) so it can be scaled for zoom. */
@Composable
private fun VideoSurface(player: LivePlayer, onTexture: (TextureView) -> Unit, modifier: Modifier) {
    AndroidView(
        factory = { ctx ->
            TextureView(ctx).also {
                player.attach(it)
                onTexture(it)
            }
        },
        modifier = modifier,
        onRelease = { player.detach(it) },
    )
}

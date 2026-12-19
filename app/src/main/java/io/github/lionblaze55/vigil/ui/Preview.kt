/*
 * Hooks for the screenshot tests (src/screens/). When [LocalPreviewFrames] has a picture for a
 * camera id (or for "*", any camera), the live view and camera cards draw it instead of
 * connecting, so screens can be rendered without a network. In the app it is always empty.
 */
package io.github.lionblaze55.vigil.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap

/** Still camera pictures by camera id, shown in place of live video (tests and website screenshots only). */
val LocalPreviewFrames = staticCompositionLocalOf<Map<String, ImageBitmap>> { emptyMap() }

/** The stand-in picture for camera [id], if a test provided one. */
@Composable
fun previewFrame(id: String): ImageBitmap? = LocalPreviewFrames.current.let { it[id] ?: it["*"] }

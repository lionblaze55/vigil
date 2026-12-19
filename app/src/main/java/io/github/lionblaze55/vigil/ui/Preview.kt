/*
 * Hooks for the screenshot tests (src/screens/). When [LocalPreviewFrame] holds a picture, the
 * live view and camera cards draw it instead of connecting to a camera, so screens can be
 * rendered without a network. In the app it is always null.
 */
package io.github.lionblaze55.vigil.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap

/** A still camera picture to show in place of live video (tests and website screenshots only). */
val LocalPreviewFrame = staticCompositionLocalOf<ImageBitmap?> { null }

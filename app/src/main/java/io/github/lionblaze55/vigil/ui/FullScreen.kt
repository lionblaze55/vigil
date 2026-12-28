/*
 * Full screen for the live view: turning the phone's picture sideways and hiding the system bars.
 */
package io.github.lionblaze55.vigil.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** Switches between portrait and full screen (landscape). [on] is how the phone is now. */
class FullScreen(val on: Boolean, private val activity: Activity?) {
    /** Turns full screen on or off by turning the picture. */
    fun set(on: Boolean) {
        activity?.requestedOrientation =
            if (on) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }
}

/** Full screen for the calling screen. Back leaves it first, and closing the screen undoes it. */
@Composable
fun rememberFullScreen(inPip: Boolean): FullScreen {
    val ctx = LocalContext.current
    val view = LocalView.current
    val activity = remember(ctx) { ctx.findActivity() }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val fullScreen = remember(activity, landscape) { FullScreen(landscape, activity) }

    // Hide the status and navigation bars (swipe from the edge to peek at them).
    DisposableEffect(landscape, inPip) {
        val bars = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        if (landscape || inPip) {
            bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            bars?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { bars?.show(WindowInsetsCompat.Type.systemBars()) }
    }
    // Hand rotation back to the phone when leaving the live screen.
    DisposableEffect(Unit) {
        onDispose { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }
    BackHandler(enabled = landscape) { fullScreen.set(false) }
    return fullScreen
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

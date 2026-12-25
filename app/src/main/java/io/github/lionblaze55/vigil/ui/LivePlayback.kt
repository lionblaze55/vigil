/*
 * Keeps the stream in step with the live screen: starts it, handles leaving and coming back, and
 * makes sure a picture really shows. The decisions are in live/PlaybackRules.kt; this file only
 * notices when something changed and carries them out.
 */
package io.github.lionblaze55.vigil.ui

import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.lionblaze55.vigil.data.BackgroundMode
import io.github.lionblaze55.vigil.data.CameraConfig
import io.github.lionblaze55.vigil.live.LeaveAction
import io.github.lionblaze55.vigil.live.LiveState
import io.github.lionblaze55.vigil.live.LiveStatus
import io.github.lionblaze55.vigil.live.PlaybackRules
import io.github.lionblaze55.vigil.live.ReturnAction
import io.github.lionblaze55.vigil.log.AppLog
import kotlinx.coroutines.delay

/** Plays [cam] while the live screen is open, and follows [mode] when you leave the app. */
@Composable
fun PlayWhileOpen(cam: CameraConfig, player: LivePlayer, pip: PipState, mode: BackgroundMode, keepScreenOn: Boolean) {
    LaunchedEffect(cam.id) {
        if (player.cameraId != cam.id || !player.playing) player.play(cam, listen = false)
    }

    // The observer below outlives recompositions, so it reads the latest camera through this.
    val camNow by rememberUpdatedState(cam)
    var switchedToSound by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, mode) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                val action = PlaybackRules.onLeave(pip.active, player.listenOnly, mode)
                AppLog.i("Live", "left the app: $action (setting $mode)")
                when (action) {
                    LeaveAction.NOTHING -> {}
                    LeaveAction.STOP -> player.stop()
                    LeaveAction.LISTEN -> {
                        player.listen(true)
                        switchedToSound = true
                    }
                }
            } else if (event == Lifecycle.Event.ON_START) {
                val action = PlaybackRules.onReturn(switchedToSound, player.playing)
                AppLog.i("Live", "app in front: $action")
                when (action) {
                    ReturnAction.NOTHING -> {}
                    ReturnAction.PLAY -> player.play(camNow, listen = false)
                    ReturnAction.SHOW_PICTURE -> {
                        player.listen(false)
                        switchedToSound = false
                    }
                }
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    // Leaving the screen: listening carries on (with a bar on the camera list); watching stops.
    DisposableEffect(Unit) {
        onDispose {
            pip.allowed = false
            if (!player.listenOnly) player.stop()
        }
    }

    val view = LocalView.current
    DisposableEffect(keepScreenOn, player.listenOnly) {
        view.keepScreenOn = keepScreenOn && !player.listenOnly
        onDispose { view.keepScreenOn = false }
    }
}

/**
 * Makes sure the video really shows in [texture].
 *
 * The surface can get lost along the way: opening straight into a camera at start-up, or coming
 * back from another app. So it's handed to the player again each time the stream connects and each
 * time the app returns. If there's still no picture after a few seconds, the stream is restarted,
 * which does the same as backing out and opening the camera again.
 */
@Composable
fun KeepPictureShowing(player: LivePlayer, texture: TextureView?, status: LiveStatus, inPip: Boolean, enabled: Boolean) {
    val textureNow by rememberUpdatedState(texture)
    LaunchedEffect(status, texture) {
        if (status == LiveStatus.LIVE) texture?.let(player::attach)
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) textureNow?.let(player::attach)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val hasPicture by LiveState.hasPicture.collectAsState()
    LaunchedEffect(status, player.listenOnly, hasPicture, inPip) {
        if (enabled && PlaybackRules.missingPicture(status, player.listenOnly, hasPicture)) {
            delay(PlaybackRules.STUCK_AFTER_MS)
            AppLog.w("Live", "no picture after ${PlaybackRules.STUCK_AFTER_MS / 1000} s, restarting the stream")
            textureNow?.let(player::attach)
            player.reload()
        }
    }
}

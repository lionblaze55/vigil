/*
 * Two-way talk, as the live screen sees it: start, stop, and whether the camera's own sound has to
 * be muted meanwhile. The work itself (mic, encoding, sending) is in live/Talk.kt.
 */
package io.github.lionblaze55.vigil.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import io.github.lionblaze55.vigil.camera.CameraDriver
import io.github.lionblaze55.vigil.live.TalkSession
import kotlinx.coroutines.launch

/** The camera's sound, which talk may need to mute. [LivePlayer] in the app, a fake in tests. */
interface CameraSound {
    val muted: Boolean

    /** Silences the camera, or lets it be heard again. */
    fun mute(on: Boolean)
}

/**
 * Starts and stops talk sessions. [onMain] runs a block on the main thread: a session reports its
 * errors from its own thread.
 */
class TalkControl(private val sound: CameraSound, private val onMain: (() -> Unit) -> Unit) {
    /** The session in progress, null when you aren't talking. */
    var session by mutableStateOf<TalkSession?>(null)
        private set
    private var unmuteAfter = false

    val talking: Boolean get() = session != null

    /** Starts talking. Does nothing if you already are. [onError] gets a sentence to show. */
    fun start(driver: CameraDriver, gain: Float, muteCamera: Boolean, onError: (String) -> Unit) {
        if (talking) return
        if (muteCamera && !sound.muted) {
            sound.mute(true)
            unmuteAfter = true
        }
        lateinit var started: TalkSession
        started = TalkSession(driver, gain) { e ->
            onError("Talk failed: ${e.message ?: "the camera didn't answer"}")
            // You may have let go and pressed again since. Only stop the session that failed.
            onMain { if (session === started) stop() }
        }
        session = started
        started.start()
    }

    /** Stops talking and gives the camera its sound back. */
    fun stop() {
        val s = session ?: return
        s.stop()
        session = null
        // Only undo our own mute: if you'd muted the camera yourself, it stays muted.
        if (unmuteAfter) {
            sound.mute(false)
            unmuteAfter = false
        }
    }
}

/** A [TalkControl] that hangs up, and gives the camera its sound back, when the screen closes. */
@Composable
fun rememberTalkControl(sound: CameraSound): TalkControl {
    val scope = rememberCoroutineScope()
    val talk = remember(sound) { TalkControl(sound) { block -> scope.launch { block() } } }
    DisposableEffect(talk) { onDispose { talk.stop() } }
    return talk
}

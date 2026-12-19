/*
 * The one activity. It hosts the Compose screens and a tiny back stack (no navigation library:
 * a list of [Screen]s, Back pops one), and handles picture-in-picture.
 */
package io.github.lionblaze55.vigil

import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import io.github.lionblaze55.vigil.record.RecorderService
import io.github.lionblaze55.vigil.ui.CameraEditScreen
import io.github.lionblaze55.vigil.ui.ClipsScreen
import io.github.lionblaze55.vigil.ui.HomeScreen
import io.github.lionblaze55.vigil.ui.LiveScreen
import io.github.lionblaze55.vigil.ui.PipState
import io.github.lionblaze55.vigil.ui.SettingsScreen
import io.github.lionblaze55.vigil.ui.UpdatePrompt
import io.github.lionblaze55.vigil.ui.VigilTheme
import io.github.lionblaze55.vigil.ui.rememberLivePlayer

/** The app's screens. */
sealed interface Screen {
    data object Home : Screen
    data class Live(val cameraId: String) : Screen
    /** Add (null id) or edit a camera. */
    data class Edit(val cameraId: String?) : Screen
    data object Clips : Screen
    data object Settings : Screen
}

class MainActivity : ComponentActivity() {
    private val pip = PipState()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        val app = application as VigilApp
        // The default camera opens straight away on a fresh start (not when Android recreates the
        // activity, and not if the camera was removed).
        val settingsAtStart = app.settings.app.value
        val start = app.settings.app.value.let { st ->
            app.cameras.cameras.value.firstOrNull { it.id == st.startCamera && it.isComplete }?.takeIf { savedInstanceState == null }
        }
        // If Android stopped the recorder (low memory, update), opening the app brings it back.
        RecorderService.sync(this)

        setContent {
            VigilTheme {
                val listenAtStart = start != null && settingsAtStart.startMode == io.github.lionblaze55.vigil.data.StartMode.LISTEN
                // Watching opens the live screen; listening starts the sound and stays on the camera
                // list, where the Listening bar shows it.
                val stack = remember { mutableStateListOf<Screen>(Screen.Home).apply { if (start != null && !listenAtStart) add(Screen.Live(start.id)) } }
                val player = rememberLivePlayer()
                // Listening as the start mode: begin in sound only for the default camera.
                androidx.compose.runtime.LaunchedEffect(Unit) {
                    if (listenAtStart) player.play(start!!, listen = true)
                }
                val cams by app.cameras.cameras.collectAsState()
                val settings by app.settings.app.collectAsState()
                fun go(s: Screen) { stack += s }
                fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) else finish() }
                BackHandler(stack.size > 1) { back() }

                when (val s = stack.last()) {
                    Screen.Home -> HomeScreen(player,
                        onOpen = { go(Screen.Live(it.id)) },
                        onEdit = { go(Screen.Edit(it?.id)) },
                        onClips = { go(Screen.Clips) },
                        onSettings = { go(Screen.Settings) })
                    is Screen.Live -> cams.firstOrNull { it.id == s.cameraId }?.let { cam ->
                        LiveScreen(cam, player, pip, onBack = ::back, onEdit = { go(Screen.Edit(cam.id)) })
                    } ?: androidx.compose.runtime.LaunchedEffect(s) { back() } // camera was removed
                    is Screen.Edit -> CameraEditScreen(cams.firstOrNull { it.id == s.cameraId }, onDone = ::back)
                    Screen.Clips -> ClipsScreen(onBack = ::back)
                    Screen.Settings -> SettingsScreen(onBack = ::back)
                }
                UpdatePrompt(settings) { app.settings.updateApp { it.copy(checkUpdates = false) } }
            }
        }
    }

    /** Pressing Home while watching opens picture-in-picture, if Settings asks for it. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (pip.allowed) {
            val a = pip.aspect.coerceIn(0.42f, 2.39f) // Android's allowed PiP range
            runCatching {
                enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational((a * 1000).toInt(), 1000)).build())
            }
        }
    }

    override fun onPictureInPictureModeChanged(inPip: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(inPip, newConfig)
        pip.active = inPip
    }
}

/*
 * Renders Vigil's screens with Robolectric and saves them as PNGs in app/build/screens/. They're
 * for looking at (and for the website), not pixel comparison. Run with:
 *
 *     ./gradlew testDebugUnitTest -Pscreens --tests '*ScreenshotTest*'
 *
 * Camera pictures are stand-in stills (src/screens/resources/), shown through LocalPreviewFrame.
 */
package io.github.lionblaze55.vigil

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import io.github.lionblaze55.vigil.data.CameraConfig
import io.github.lionblaze55.vigil.data.CameraKind
import io.github.lionblaze55.vigil.live.LiveState
import io.github.lionblaze55.vigil.live.LiveStatus
import io.github.lionblaze55.vigil.record.RecStatus
import io.github.lionblaze55.vigil.record.RecorderState
import io.github.lionblaze55.vigil.ui.CameraEditScreen
import io.github.lionblaze55.vigil.ui.ClipsScreen
import io.github.lionblaze55.vigil.ui.HomeScreen
import io.github.lionblaze55.vigil.ui.LivePlayer
import io.github.lionblaze55.vigil.ui.LiveScreen
import io.github.lionblaze55.vigil.ui.LocalPreviewFrames
import io.github.lionblaze55.vigil.ui.PipState
import io.github.lionblaze55.vigil.ui.SettingsScreen
import io.github.lionblaze55.vigil.ui.VigilTheme
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = ApplicationProvider.getApplicationContext<VigilApp>()
    private val nursery =
        CameraConfig(
            id = "nursery",
            name = "Nursery",
            kind = CameraKind.AMCREST,
            host = "192.168.1.50",
            model = "IP4M-1041B",
            recording = true
        )
    private val living =
        CameraConfig(id = "living", name = "Living room", kind = CameraKind.AMCREST, host = "192.168.1.51", model = "IP4M-1041B")

    private fun frame(name: String) = BitmapFactory.decodeStream(javaClass.classLoader!!.getResourceAsStream(name)).asImageBitmap()

    private fun shoot(name: String, override: CameraConfig? = null, content: @Composable () -> Unit) {
        app.cameras.save(nursery)
        app.cameras.save(living)
        override?.let { app.cameras.save(it) }
        val frames = mapOf(nursery.id to frame("frame_night.png"), living.id to frame("frame_day.png"))
        rule.setContent { VigilTheme { CompositionLocalProvider(LocalPreviewFrames provides frames) { content() } } }
        rule.waitForIdle()
        // Draw the window straight into a bitmap (the same way Aquilo's screenshot tests do).
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val dir = File("build/screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun player(listen: Boolean) = LivePlayer(app).apply { preview(nursery.id, nursery.name, listen) }

    @Test fun home() {
        RecorderState.set(nursery.id, RecStatus(RecStatus.State.WATCHING, motion = true, writing = true))
        shoot("home") { HomeScreen(LivePlayer(app), {}, {}, {}, {}) }
    }

    @Test fun live() {
        LiveState.status.value = LiveStatus.LIVE
        RecorderState.set(nursery.id, RecStatus(RecStatus.State.WATCHING))
        shoot("live") { LiveScreen(nursery, player(false), PipState(), {}, {}) }
    }

    @Test fun liveMove() {
        LiveState.status.value = LiveStatus.LIVE
        shoot("live-move") { LiveScreen(nursery, player(false), PipState(), {}, {}, moveOpen = true) }
    }

    @Test fun liveCameraShape() {
        LiveState.status.value = LiveStatus.LIVE
        val cam = nursery.copy(ratio = io.github.lionblaze55.vigil.data.ViewRatio.AUTO, fit = io.github.lionblaze55.vigil.data.VideoFit.FIT)
        shoot("live-camera-shape", cam) { LiveScreen(cam, player(false), PipState(), {}, {}, moveOpen = true) }
    }

    @Test fun liveMotion() {
        LiveState.status.value = LiveStatus.LIVE
        RecorderState.set(nursery.id, RecStatus(RecStatus.State.WATCHING, motion = true, writing = true))
        shoot("live-recording") { LiveScreen(nursery, player(false), PipState(), {}, {}) }
    }

    @Test fun listen() {
        LiveState.status.value = LiveStatus.LIVE
        LiveState.setLevel(0.45f)
        shoot("listen") { LiveScreen(nursery, player(true), PipState(), {}, {}) }
    }

    @Config(qualifiers = "w860dp-h400dp-land-xhdpi")
    @Test
    fun landscape() {
        LiveState.status.value = LiveStatus.LIVE
        shoot("live-landscape") {
            LiveScreen(living, LivePlayer(app).apply { preview(living.id, living.name, false) }, PipState(), {}, {}, moveOpen = true)
        }
    }

    @Test fun settings() = shoot("settings") { SettingsScreen {} }

    @Test fun addCamera() = shoot("add-camera") { CameraEditScreen(null) {} }

    @Test fun clips() = shoot("clips") { ClipsScreen {} }
}

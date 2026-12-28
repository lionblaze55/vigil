/*
 * Runs a whole recording session against a fake camera: connect, find the tracks, open a clip,
 * write it, and finish it properly when the camera hangs up.
 *
 * Needs Robolectric (for Android's MP4 writer), so it only runs with -Pscreens:
 *
 *     ./gradlew testDebugUnitTest -Pscreens --tests '*CameraRecorderTest*'
 */
package io.github.lionblaze55.vigil

import androidx.test.core.app.ApplicationProvider
import io.github.lionblaze55.vigil.data.CameraConfig
import io.github.lionblaze55.vigil.data.MotionSource
import io.github.lionblaze55.vigil.data.SettingsStore
import io.github.lionblaze55.vigil.record.CameraRecorder
import io.github.lionblaze55.vigil.record.Clip
import io.github.lionblaze55.vigil.record.ClipLibrary
import io.github.lionblaze55.vigil.record.RecStatus
import io.github.lionblaze55.vigil.record.RecorderState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CameraRecorderTest {
    private val app = ApplicationProvider.getApplicationContext<VigilApp>()
    private val settings = SettingsStore(app).rec
    private val scope = CoroutineScope(Dispatchers.Default)
    private val seen = mutableListOf<RecStatus>()

    @After fun stop() = scope.cancel()

    private fun record(url: String): List<Clip> {
        val cam = CameraConfig(id = "cam", mainUrl = url, user = "")
        scope.launch { RecorderState.all.collect { all -> all["cam"]?.let { synchronized(seen) { seen += it } } } }
        scope.launch { CameraRecorder(app, cam, settings).run() }
        val end = System.currentTimeMillis() + 15_000
        while (ClipLibrary.list(app, "cam").isEmpty() && System.currentTimeMillis() < end) Thread.sleep(20)
        Thread.sleep(200)
        return ClipLibrary.list(app, "cam")
    }

    private fun states() = synchronized(seen) { seen.toList() }

    @Test fun recordsAClipAndFinishesItWhenTheCameraHangsUp() {
        settings.motionSource.set(MotionSource.ALWAYS)
        val clips = record(ReplayCamera("h264").url)
        assertEquals("${states()}", 1, clips.size)
        assertEquals(5, clips[0].durationSec)
        assertTrue("only ${clips[0].sizeBytes} bytes", clips[0].sizeBytes > 50_000)
        assertTrue("${states()}", states().any { it.state == RecStatus.State.WATCHING && it.writing })
        assertEquals("Connection lost", states().last().message)
    }

    @Test fun aWrongPasswordIsReported() {
        record(ReplayCamera("h264").url.replace("p%40ss", "wrong")).let { assertTrue(it.isEmpty()) }
        assertEquals("Wrong username or password", states().last { it.message != null }.message)
    }
}

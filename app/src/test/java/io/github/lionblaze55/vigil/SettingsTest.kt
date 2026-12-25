/*
 * Tests that what people saved survives an update of Vigil. The first two hold exactly what version
 * 0.1.5 wrote to the phone: if one fails, the change you made would reset someone's settings or
 * lose their cameras. Fix the code, not the test.
 */
package io.github.lionblaze55.vigil

import io.github.lionblaze55.vigil.data.BackgroundMode
import io.github.lionblaze55.vigil.data.CameraConfig
import io.github.lionblaze55.vigil.data.CameraKind
import io.github.lionblaze55.vigil.data.CameraStore
import io.github.lionblaze55.vigil.data.MotionSource
import io.github.lionblaze55.vigil.data.SecretStore
import io.github.lionblaze55.vigil.data.SettingsStore
import io.github.lionblaze55.vigil.data.StartMode
import io.github.lionblaze55.vigil.data.StreamQuality
import io.github.lionblaze55.vigil.data.TalkPath
import io.github.lionblaze55.vigil.data.VideoFit
import io.github.lionblaze55.vigil.data.ViewRatio
import io.github.lionblaze55.vigil.data.ViewState
import io.github.lionblaze55.vigil.data.ViewStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsTest {
    @Test fun settingsSavedByOlderVersionsStillLoad() {
        val saved = mapOf(
            "startCamera" to "cam-1", "startMode" to "LISTEN", "background" to "PIP", "holdToTalk" to true,
            "muteWhileTalking" to false, "talkGain" to 2.5f, "ptzSpeed" to 7, "keepScreenOn" to false,
            "rtspTcp" to false, "liveBufferMs" to 900, "checkUpdates" to false,
            "loopMinutes" to 120, "storageCapMb" to 1024, "preRollSec" to 8, "postRollSec" to 30, "maxClipMin" to 10,
            "recQuality" to "SUB", "recAudio" to false, "motionSource" to "PHONE", "sensitivity" to 9,
            "resumeAfterReboot" to false,
        )
        val store = SettingsStore(FakePrefs(*saved.toList().toTypedArray()))
        val loaded = (store.app.settings + store.rec.settings).associate { it.key to it.value }
        for ((key, value) in saved) {
            val now = loaded[key].let { if (it is Enum<*>) it.name else it }
            assertEquals("setting $key", value, now)
        }
        // And under the right names in the code.
        assertEquals(StartMode.LISTEN, store.app.startMode.value)
        assertEquals(BackgroundMode.PIP, store.app.background.value)
        assertEquals(StreamQuality.SUB, store.rec.quality.value)
        assertEquals(MotionSource.PHONE, store.rec.motionSource.value)
    }

    @Test fun camerasSavedByOlderVersionsStillLoad() {
        val list = """[{"id":"cam-1","name":"Nursery","kind":"AMCREST","host":"192.168.1.50","httpPort":80,""" +
            """"rtspPort":554,"user":"admin","channel":1,"mainUrl":"","subUrl":"","liveQuality":"SUB","recording":true,""" +
            """"model":"IP4M-1041B","fit":"FIT","ratio":"WIDE","talkPath":"RTSP"}]"""
        val store = CameraStore(FakePrefs("list" to list), FakeSecrets("pw.cam-1" to "hunter2"))
        val expected = CameraConfig(
            id = "cam-1", name = "Nursery", kind = CameraKind.AMCREST, host = "192.168.1.50", password = "hunter2",
            liveQuality = StreamQuality.SUB, recording = true, model = "IP4M-1041B", fit = VideoFit.FIT,
            ratio = ViewRatio.WIDE, talkPath = TalkPath.RTSP,
        )
        assertEquals(listOf(expected), store.cameras.value)
    }

    @Test fun changedSettingsAreThereNextTime() {
        val prefs = FakePrefs()
        SettingsStore(prefs).apply {
            app.background.set(BackgroundMode.STOP)
            app.talkGain.set(3f)
            rec.loopMinutes.set(30)
        }
        val next = SettingsStore(prefs)
        assertEquals(BackgroundMode.STOP, next.app.background.value)
        assertEquals(3f, next.app.talkGain.value)
        assertEquals(30, next.rec.loopMinutes.value)
    }

    @Test fun anUnknownChoiceFallsBackToTheDefault() {
        // Someone goes back to an older version that doesn't know the option they picked.
        assertEquals(BackgroundMode.LISTEN, SettingsStore(FakePrefs("background" to "HOLOGRAM")).app.background.value)
    }

    @Test fun noTwoSettingsShareAKey() {
        val store = SettingsStore(FakePrefs())
        val keys = (store.app.settings + store.rec.settings).map { it.key }
        assertEquals(keys.distinct(), keys)
    }

    @Test fun theRecorderHearsAboutEveryRecordingSetting() = runBlocking {
        val rec = SettingsStore(FakePrefs()).rec
        val before = rec.changes().first()
        rec.preRollSec.set(12)
        assertTrue(before != rec.changes().first())
    }

    @Test fun zoomAndPositionComeBack() {
        val prefs = FakePrefs()
        ViewStore(prefs).put("cam-1", ViewState(2.5f, 0.1f, -0.2f))
        assertEquals(ViewState(2.5f, 0.1f, -0.2f), ViewStore(prefs).get("cam-1"))
        assertEquals(ViewState(), ViewStore(prefs).get("another"))
    }

    @Test fun camerasAreThereNextTimeWithoutTheirPasswordInTheList() {
        val prefs = FakePrefs()
        val secrets = FakeSecrets()
        val cam = CameraConfig(id = "a", name = "Porch", mainUrl = "rtsp://10.0.0.9/1", password = "hunter2")
        CameraStore(prefs, secrets).save(cam)
        assertEquals(listOf(cam), CameraStore(prefs, secrets).cameras.value)
        assertTrue("hunter2" !in prefs.values["list"].toString())
    }

    @Test fun aPasswordThatCannotBeReadIsNotOverwritten() {
        val prefs = FakePrefs()
        val secrets = FakeSecrets()
        CameraStore(prefs, secrets).save(CameraConfig(id = "a", mainUrl = "rtsp://10.0.0.9/1", password = "hunter2"))
        // Android's keystore fails once, and the camera list is saved again during that run.
        secrets.broken = true
        CameraStore(prefs, secrets).update("a") { it.copy(recording = true) }
        secrets.broken = false
        assertEquals("hunter2", CameraStore(prefs, secrets).get("a")?.password)
    }

    @Test fun removingACameraRemovesItsPassword() {
        val secrets = FakeSecrets()
        val store = CameraStore(FakePrefs(), secrets)
        store.save(CameraConfig(id = "a", password = "hunter2"))
        store.delete("a")
        assertTrue(store.cameras.value.isEmpty())
        assertNull(secrets.get("pw.a"))
    }

    private class FakeSecrets(vararg saved: Pair<String, String>) : SecretStore {
        private val values = mutableMapOf(*saved)
        var broken = false

        override fun put(name: String, value: String) {
            values[name] = value
        }

        override fun get(name: String) = if (broken) null else values[name]

        override fun remove(name: String) {
            values.remove(name)
        }
    }
}

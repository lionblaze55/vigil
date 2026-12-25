/* Tests for the log people share in bug reports: no logins in it, and it doesn't grow forever. */
package io.github.lionblaze55.vigil

import io.github.lionblaze55.vigil.data.CameraConfig
import io.github.lionblaze55.vigil.data.SettingsStore
import io.github.lionblaze55.vigil.log.LogFile
import io.github.lionblaze55.vigil.log.redact
import io.github.lionblaze55.vigil.log.reportHeader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LogTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun loginsAreTakenOut() {
        assertEquals("open rtsp://***@10.0.0.9:554/cam?channel=1", redact("open rtsp://admin:hunter2@10.0.0.9:554/cam?channel=1"))
        assertEquals("rtsp://***@10.0.0.9/", redact("rtsp://admin:hun@ter2@10.0.0.9/"))
        assertEquals("/login?user=***&password=***&x=1", redact("/login?user=admin&password=hunter2&x=1"))
        assertEquals("Authorization: ***", redact("Authorization: Digest username=\"admin\", response=\"abc\""))
    }

    @Test fun theCamerasOwnAddressIsLoggedWithoutItsPassword() {
        val cam = CameraConfig(user = "admin", password = "p@ss: word/1", mainUrl = "rtsp://10.0.0.9/live")
        val logged = redact("playing ${cam.rtspUrl(cam.liveQuality)}")
        assertEquals("playing rtsp://***@10.0.0.9/live", logged)
    }

    @Test fun ordinaryTextIsLeftAlone() {
        val text = "Nursery: stream failed (ERROR_CODE_IO), retry 2 at 10.0.0.9:554"
        assertEquals(text, redact(text))
    }

    @Test fun oldLinesMakeRoomForNewOnes() {
        val log = LogFile(folder.root, maxBytes = 1_000)
        for (i in 1..500) log.append("line $i")
        val kept = log.read()
        assertTrue(kept.length < 2_200)
        assertTrue(kept.endsWith("line 499\nline 500\n"))
        assertFalse(kept.contains("line 1\n"))
    }

    @Test fun theReportDescribesTheSetupButNotTheLogin() {
        val settings = SettingsStore(FakePrefs("rtspTcp" to false))
        val cam = CameraConfig(name = "Nursery", host = "192.168.1.50", user = "someone", password = "hunter2", model = "IP4M-1041B")
        val text = reportHeader("1.2.3", "Test phone", listOf(cam), settings.app.settings)
        assertTrue(text.startsWith("Vigil 1.2.3 on Test phone"))
        assertTrue("IP4M-1041B" in text)
        assertTrue("rtspTcp = false" in text)
        for (secret in listOf("hunter2", "someone", "192.168.1.50")) assertFalse(secret, secret in text)
    }
}

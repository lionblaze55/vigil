/*
 * Tests for the pieces that talk to cameras: Digest login, G.711, the Amcrest event and
 * key=value parsers, SDP, and the ONVIF XML helpers. No network involved.
 */
package io.github.lionblaze55.vigil

import io.github.lionblaze55.vigil.camera.AmcrestDriver
import io.github.lionblaze55.vigil.camera.OnvifDriver
import io.github.lionblaze55.vigil.live.G711
import io.github.lionblaze55.vigil.net.DigestChallenge
import io.github.lionblaze55.vigil.record.Sdp
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTest {
    /** The worked example from RFC 2617 section 3.5 must produce its published response. */
    @Test fun digestMatchesRfc() {
        val c = DigestChallenge.parse(
            """Digest realm="testrealm@host.com", qop="auth,auth-int", nonce="dcd98b7102dd2f0e8b11d0f600bfb0c093", opaque="5ccc069c403ebaf9f0171e9517f40e41""""
        )!!
        val h = c.authorization("Mufasa", "Circle Of Life", "GET", "/dir/index.html", cnonce = "0a4f113b")
        assertTrue(h, h.contains("""response="6629fae49393a05397450978507c4ef1""""))
        assertTrue(h.contains("nc=00000001") && h.contains("qop=auth,"))
    }

    @Test fun digestWithoutQop() {
        val c = DigestChallenge.parse("""Digest realm="Login to 4K0123", nonce="abc"""")!!
        val h = c.authorization("admin", "pw", "DESCRIBE", "rtsp://10.0.0.5:554/cam/realmonitor?channel=1&subtype=0")
        assertTrue(!h.contains("qop") && h.contains("realm=\"Login to 4K0123\""))
        assertNull(DigestChallenge.parse("Basic realm=\"x\""))
    }

    /** A-law round trip stays within the codec's quantisation error. */
    @Test fun alawRoundTrip() {
        for (v in listOf(0, 1, -1, 100, -100, 1000, -1000, 8000, -8000, 32000, -32768, 32767)) {
            val back = G711.alawToLinear(G711.linearToAlaw(v.toShort())).toInt()
            assertTrue("$v -> $back", abs(back - v) <= maxOf(16, abs(v) / 16))
        }
        assertEquals(0xD5.toByte(), G711.linearToAlaw(0)) // A-law silence
    }

    @Test fun ulawDecode() {
        assertEquals(0, G711.ulawToLinear(0xFF.toByte()).toInt())
        assertEquals(-32124, G711.ulawToLinear(0x00).toInt())
    }

    @Test fun motionEvents() {
        assertEquals(true, AmcrestDriver.parseMotionLine("Code=VideoMotion;action=Start;index=0", 0))
        assertEquals(false, AmcrestDriver.parseMotionLine("Code=VideoMotion;action=Stop;index=0", 0))
        assertNull(AmcrestDriver.parseMotionLine("Code=VideoMotion;action=Start;index=1", 0))
        assertNull(AmcrestDriver.parseMotionLine("Heartbeat", 0))
        assertNull(AmcrestDriver.parseMotionLine("Code=AudioMutation;action=Start;index=0", 0))
    }

    @Test fun keyValues() {
        val m = AmcrestDriver.kv("table.VideoInOptions[0].DayNightColor=1\r\ntable.LeLensMask[0].Enable=false\r\n")
        assertEquals("1", m["table.VideoInOptions[0].DayNightColor"])
        assertEquals("false", m["table.LeLensMask[0].Enable"])
    }

    /** A real Amcrest IP4M-1041B description: H.265 video and AAC audio. */
    @Test fun sdp() {
        val sdp = """v=0
o=- 2251938210 2251938210 IN IP4 0.0.0.0
s=Media Server
c=IN IP4 0.0.0.0
t=0 0
a=control:*
m=video 0 RTP/AVP 98
a=control:trackID=0
a=framerate:20.000000
a=rtpmap:98 H265/90000
a=fmtp:98 profile-id=1;sprop-sps=QgEBAWAAAAMAsAAAAwAAAwB4oAKggC8c1lZJJLvwFA==;sprop-pps=RAHA8vA8kA==;sprop-vps=QAEMAf//AWAAAAMAsAAAAwAAAwB4FwJA
m=audio 0 RTP/AVP 97
a=control:trackID=1
a=rtpmap:97 MPEG4-GENERIC/16000
a=fmtp:97 streamtype=5;profile-level-id=1;mode=AAC-hbr;sizelength=13;indexlength=3;indexdeltalength=3;config=1408
"""
        val t = Sdp.parse(sdp)
        assertEquals(2, t.size)
        assertEquals("H265", t[0].codec)
        assertEquals("trackID=0", t[0].control)
        assertEquals("MPEG4-GENERIC", t[1].codec)
        assertEquals(16000, t[1].clockRate)
        assertEquals("1408", t[1].fmtp["config"])
    }

    @Test fun onvifXml() {
        val xml = "<tds:Capabilities><tt:Media><tt:XAddr>http://10.0.0.9/onvif/media</tt:XAddr></tt:Media>" +
            "<tt:PTZ><tt:XAddr>http://10.0.0.9/onvif/ptz</tt:XAddr></tt:PTZ></tds:Capabilities>"
        assertEquals("http://10.0.0.9/onvif/ptz", OnvifDriver.section(xml, "PTZ")?.let { OnvifDriver.tag(it, "XAddr") })
        assertEquals("http://10.0.0.9/onvif/media", OnvifDriver.section(xml, "Media")?.let { OnvifDriver.tag(it, "XAddr") })
    }
}

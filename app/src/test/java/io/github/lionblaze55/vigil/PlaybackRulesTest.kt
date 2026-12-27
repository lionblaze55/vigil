/*
 * Tests for the live-view rules. Several of these are here because the app once got them wrong and
 * showed a black picture, so please don't delete a case without knowing what it guards.
 */
package io.github.lionblaze55.vigil

import io.github.lionblaze55.vigil.data.BackgroundMode
import io.github.lionblaze55.vigil.live.LeaveAction
import io.github.lionblaze55.vigil.live.LiveStatus
import io.github.lionblaze55.vigil.live.PlaybackRules
import io.github.lionblaze55.vigil.live.PlayerPhase
import io.github.lionblaze55.vigil.live.ReturnAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRulesTest {
    @Test fun reconnectWaitsLongerEachTimeUpToFifteenSeconds() {
        val waits = (0..6).map { PlaybackRules.reconnectDelayMs(it) }
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 15_000L, 15_000L, 15_000L), waits)
        // Left running for days, the count gets big. It must not overflow into a tiny or negative wait.
        assertEquals(15_000L, PlaybackRules.reconnectDelayMs(1_000_000))
    }

    @Test fun statusFollowsThePlayer() {
        assertEquals(LiveStatus.CONNECTING, PlaybackRules.statusFor(PlayerPhase.BUFFERING, reconnecting = false))
        assertEquals(LiveStatus.LIVE, PlaybackRules.statusFor(PlayerPhase.PLAYING, reconnecting = false))
        assertEquals(LiveStatus.IDLE, PlaybackRules.statusFor(PlayerPhase.STOPPED, reconnecting = false))
    }

    @Test fun statusSaysReconnectingUntilItWorksAgain() {
        assertEquals(LiveStatus.RECONNECTING, PlaybackRules.statusFor(PlayerPhase.STOPPED, reconnecting = true))
        assertEquals(LiveStatus.RECONNECTING, PlaybackRules.statusFor(PlayerPhase.BUFFERING, reconnecting = true))
        assertEquals(LiveStatus.LIVE, PlaybackRules.statusFor(PlayerPhase.PLAYING, reconnecting = true))
    }

    @Test fun aStreamThatStoppedOrHangsIsStartedOver() {
        // Listening stopped overnight in 0.1.6: a stream that had "ended" was never started again.
        assertEquals(1_000L, PlaybackRules.restartAfterMs(PlayerPhase.STOPPED, attempt = 0))
        assertEquals(15_000L, PlaybackRules.restartAfterMs(PlayerPhase.STOPPED, attempt = 50))
        assertEquals(20_000L, PlaybackRules.restartAfterMs(PlayerPhase.BUFFERING, attempt = 0))
        assertEquals(null, PlaybackRules.restartAfterMs(PlayerPhase.PLAYING, attempt = 0))
    }

    @Test fun silenceCountsOnlyAfterThereWasSound() {
        assertTrue(PlaybackRules.wentSilent(heardSound = true, sinceMs = 16_000))
        assertFalse(PlaybackRules.wentSilent(heardSound = true, sinceMs = 5_000))
        // A camera without a microphone.
        assertFalse(PlaybackRules.wentSilent(heardSound = false, sinceMs = 3_600_000))
    }

    @Test fun leavingTheAppFollowsTheSetting() {
        fun leave(mode: BackgroundMode, inPip: Boolean = false, listening: Boolean = false) = PlaybackRules.onLeave(inPip, listening, mode)
        assertEquals(LeaveAction.STOP, leave(BackgroundMode.STOP))
        assertEquals(LeaveAction.LISTEN, leave(BackgroundMode.LISTEN))
        // Closing the small window ends up here with PiP already over, and stops the stream.
        assertEquals(LeaveAction.STOP, leave(BackgroundMode.PIP))
        assertEquals(LeaveAction.NOTHING, leave(BackgroundMode.PIP, inPip = true))
        // You chose Listen yourself: it carries on, whatever the setting says.
        BackgroundMode.entries.forEach { assertEquals(LeaveAction.NOTHING, leave(it, listening = true)) }
    }

    @Test fun comingBackShowsThePictureAgain() {
        // Black picture, version 0.1.2: sound carried on in the background, picture never returned.
        assertEquals(ReturnAction.SHOW_PICTURE, PlaybackRules.onReturn(switchedToSound = true, playing = true))
        assertEquals(ReturnAction.PLAY, PlaybackRules.onReturn(switchedToSound = false, playing = false))
        assertEquals(ReturnAction.NOTHING, PlaybackRules.onReturn(switchedToSound = false, playing = true))
    }

    @Test fun everyLeaveHasAReturnThatBringsThePictureBack() {
        for (mode in BackgroundMode.entries) {
            val left = PlaybackRules.onLeave(inPip = false, listenOnly = false, mode = mode)
            val back = PlaybackRules.onReturn(left == LeaveAction.LISTEN, playing = left != LeaveAction.STOP)
            assertTrue("$mode leaves the picture off", back != ReturnAction.NOTHING)
        }
    }

    @Test fun missingPictureIsNoticedOnlyWhenThereShouldBeOne() {
        // Black picture, version 0.1.1: LIVE with sound, but the video never drew a frame.
        assertTrue(PlaybackRules.missingPicture(LiveStatus.LIVE, listenOnly = false, hasPicture = false))
        assertFalse(PlaybackRules.missingPicture(LiveStatus.LIVE, listenOnly = false, hasPicture = true))
        assertFalse(PlaybackRules.missingPicture(LiveStatus.LIVE, listenOnly = true, hasPicture = false))
        assertFalse(PlaybackRules.missingPicture(LiveStatus.CONNECTING, listenOnly = false, hasPicture = false))
    }
}

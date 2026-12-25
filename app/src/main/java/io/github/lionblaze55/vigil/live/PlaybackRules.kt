/*
 * The decisions behind live playback, kept as plain functions with no Android or player objects,
 * so each one can be read on its own and unit-tested (see PlaybackRulesTest).
 *
 * Most "black picture" bugs so far came from one of these being wrong. When fixing one, change the
 * rule here and add the case to the test.
 */
package io.github.lionblaze55.vigil.live

import io.github.lionblaze55.vigil.data.BackgroundMode

/** Where the live stream is at, for the status pill on the live screen. */
enum class LiveStatus { IDLE, CONNECTING, LIVE, RECONNECTING }

/** What the player reports, without depending on ExoPlayer's constants. */
enum class PlayerPhase { STOPPED, BUFFERING, PLAYING }

/** What to do with the stream when the app goes to the background. */
enum class LeaveAction { NOTHING, LISTEN, STOP }

/** What to do with the stream when the app comes back to the front. */
enum class ReturnAction { NOTHING, SHOW_PICTURE, PLAY }

object PlaybackRules {
    /** How long a stream may be LIVE without drawing a frame before it counts as stuck. */
    const val STUCK_AFTER_MS = 5_000L

    /** Wait before reconnect number [attempt] (0 for the first): 1, 2, 4, 8, then 15 seconds. */
    fun reconnectDelayMs(attempt: Int): Long = (1_000L shl attempt.coerceIn(0, 4)).coerceAtMost(15_000L)

    /** The status to show once the player is in [phase]. [failed] is true while it holds an error. */
    fun statusAfter(phase: PlayerPhase, failed: Boolean, now: LiveStatus): LiveStatus = when (phase) {
        PlayerPhase.PLAYING -> LiveStatus.LIVE
        // A retry buffers too. Keep saying "reconnecting" until it works.
        PlayerPhase.BUFFERING -> if (now == LiveStatus.RECONNECTING) now else LiveStatus.CONNECTING
        // A failed player stops as well, but the error handler is about to retry.
        PlayerPhase.STOPPED -> if (failed) now else LiveStatus.IDLE
    }

    /** You left the app (Home, another app, screen off). */
    fun onLeave(inPip: Boolean, listenOnly: Boolean, mode: BackgroundMode): LeaveAction = when {
        inPip || listenOnly -> LeaveAction.NOTHING
        mode == BackgroundMode.LISTEN -> LeaveAction.LISTEN
        else -> LeaveAction.STOP
    }

    /** You came back. [switchedToSound] is true if [onLeave] had turned the picture off. */
    fun onReturn(switchedToSound: Boolean, playing: Boolean): ReturnAction = when {
        switchedToSound -> ReturnAction.SHOW_PICTURE
        !playing -> ReturnAction.PLAY
        else -> ReturnAction.NOTHING
    }

    /**
     * True while the stream says LIVE and should show video, but hasn't drawn a frame. If that
     * lasts [STUCK_AFTER_MS], the picture is stuck and the stream gets restarted.
     */
    fun missingPicture(status: LiveStatus, listenOnly: Boolean, hasPicture: Boolean): Boolean =
        status == LiveStatus.LIVE && !listenOnly && !hasPicture
}

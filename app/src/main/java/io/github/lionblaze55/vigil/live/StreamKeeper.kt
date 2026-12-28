/*
 * Keeps a stream going for hours, for listening overnight with the screen off.
 *
 * It watches the player and restarts the stream whenever it's gone although you still want it:
 *   - it failed (camera off, Wi-Fi gone),
 *   - it "ended". A live stream never ends, but ExoPlayer says so, without any error, when nothing
 *     arrives for 8 seconds or the camera hangs up,
 *   - it's been connecting for too long,
 *   - it says it's playing, but no sound has come out for a while.
 *
 * Meanwhile it keeps the phone's processor and Wi-Fi awake. ExoPlayer has an option for that
 * (setWakeMode), but it lets go the moment a stream fails, and then the phone falls asleep before
 * the next try. So Vigil holds its own locks, from play until you pause or stop.
 *
 * The timings are in PlaybackRules.kt. LiveServiceTest runs all of this against a fake camera.
 */
package io.github.lionblaze55.vigil.live

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import io.github.lionblaze55.vigil.log.AppLog

/** Looks after [player]. [onChange] runs after each change, once [reconnecting] is up to date. */
class StreamKeeper(ctx: Context, private val player: ExoPlayer, private val onChange: () -> Unit) : Player.Listener {
    /** True from the moment the stream is lost until it plays again, or you pause or stop. */
    var reconnecting = false
        private set

    private val main = Handler(Looper.getMainLooper())
    private var attempt = 0

    /** What [next] was planned for, so the same situation doesn't start its wait over. */
    private var plannedFor: Any? = null
    private val next = Runnable { restart() }

    /** When the stream last started and when it last started making sound. See [checkSound]. */
    private var startedAt = 0L
    private var playingSince = 0L
    private var loggedAt = 0L
    private val soundCheck = Runnable { checkSound() }

    private val cpu = ctx.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Vigil:live").apply { setReferenceCounted(false) }

    @Suppress("DEPRECATION") // The newer mode only works with the screen on, which is no use at night.
    private val wifi = ctx.applicationContext.getSystemService(WifiManager::class.java)
        .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "Vigil:live").apply { setReferenceCounted(false) }

    init {
        player.addListener(this)
    }

    /** Lets go of everything. Call before releasing the player. */
    fun release() {
        player.removeListener(this)
        main.removeCallbacksAndMessages(null)
        holdLocks(false)
    }

    override fun onEvents(player: Player, events: Player.Events) = update()

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        playingSince = SystemClock.elapsedRealtime()
    }

    override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
        startedAt = SystemClock.elapsedRealtime()
        loggedAt = startedAt
    }

    /** Looks at the player after every change and works out what to do about it. */
    private fun update() {
        val phase = phaseOf(player)
        val lost = player.playbackState == Player.STATE_ENDED || player.playerError != null
        // Stopped without being lost means you, or the notification, stopped it.
        val wanted = player.playWhenReady && player.mediaItemCount > 0 && (lost || phase != PlayerPhase.STOPPED)

        if (lost && wanted && !reconnecting) AppLog.w(TAG, "stream lost (${player.playerError?.errorCodeName ?: "it just stopped"})")
        if (phase == PlayerPhase.PLAYING) attempt = 0
        reconnecting = wanted && phase != PlayerPhase.PLAYING && (lost || reconnecting)
        holdLocks(wanted)
        plan(phase, lost, wanted)
        onChange()
    }

    /** Plans the next restart, if one is due, and the sound check while playing. */
    private fun plan(phase: PlayerPhase, lost: Boolean, wanted: Boolean) {
        val now = Triple(phase, lost, wanted)
        if (now == plannedFor) return
        plannedFor = now
        main.removeCallbacks(next)
        main.removeCallbacks(soundCheck)
        if (!wanted) return
        val wait = PlaybackRules.restartAfterMs(phase, attempt)
        if (wait != null) main.postDelayed(next, wait) else main.postDelayed(soundCheck, PlaybackRules.SOUND_CHECK_MS)
    }

    /** Starts the stream over from nothing. */
    private fun restart() {
        attempt++
        AppLog.i(TAG, "restarting the stream, try $attempt")
        plannedFor = null
        startedAt = SystemClock.elapsedRealtime()
        LiveState.hasPicture.value = false
        player.stop()
        // Back to "now". Otherwise the player looks for the point where the old stream broke off.
        player.seekToDefaultPosition()
        player.prepare()
    }

    /** Restarts a stream that claims to play but has gone silent. A quiet room still sends sound. */
    private fun checkSound() {
        val now = SystemClock.elapsedRealtime()
        val heard = LiveState.lastSoundAt
        // isPlaying is false during a phone call, when Android has paused us for a moment.
        if (player.isPlaying && PlaybackRules.wentSilent(heard > startedAt, now - maxOf(heard, playingSince))) {
            AppLog.w(TAG, "playing, but no sound for ${(now - heard) / 1000} s")
            restart()
        } else {
            // One line an hour, so the log shows how far into the night it got.
            if (now - loggedAt > HOUR_MS) {
                AppLog.i(TAG, "still playing")
                loggedAt = now
            }
            main.postDelayed(soundCheck, PlaybackRules.SOUND_CHECK_MS)
        }
    }

    /** Keeps the processor and Wi-Fi awake, or lets them sleep again. */
    private fun holdLocks(on: Boolean) {
        if (on == cpu.isHeld) return
        if (on) {
            cpu.acquire()
            wifi.acquire()
        } else {
            cpu.release()
            wifi.release()
        }
    }

    companion object {
        private const val TAG = "Live"
        private const val HOUR_MS = 3_600_000L

        fun phaseOf(player: Player): PlayerPhase = when (player.playbackState) {
            Player.STATE_READY -> PlayerPhase.PLAYING
            Player.STATE_BUFFERING -> PlayerPhase.BUFFERING
            else -> PlayerPhase.STOPPED
        }
    }
}

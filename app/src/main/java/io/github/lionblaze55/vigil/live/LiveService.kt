/*
 * Plays a camera's live stream. It runs as a Media3 MediaSessionService, which is what lets the
 * sound keep going when you switch apps or turn the screen off: Android sees a media session and
 * shows the usual media notification (with play/pause) instead of killing the stream.
 *
 * The screens talk to it through a MediaController (see ui/LivePlayer.kt):
 *   - play a camera:   setMediaItem(cameraItem(...)); prepare(); play()
 *   - listen only:     disable the video track, so no video is decoded or drawn (easy on the
 *                      battery with the screen off)
 *   - mute for talk:   volume = 0
 *
 * If the connection drops (camera reboots, Wi-Fi blips) it reconnects by itself, for as long as
 * you're still watching or listening. StreamKeeper.kt does that; this file's part is to stay a
 * foreground service meanwhile (see onUpdateNotification), or Android would cut off its network.
 */
package io.github.lionblaze55.vigil.live

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.lionblaze55.vigil.MainActivity
import io.github.lionblaze55.vigil.R
import io.github.lionblaze55.vigil.VigilApp
import io.github.lionblaze55.vigil.log.AppLog
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Live state shared between the service and the screens (same process, so a plain object works). */
object LiveState {
    val status = MutableStateFlow(LiveStatus.IDLE)

    /** The last connection error, shown under the status while reconnecting. */
    val error = MutableStateFlow<String?>(null)

    /** Sound level from the camera, 0..1, smoothed. Drives the listening meter. */
    private val _level = MutableStateFlow(0f)
    val level: StateFlow<Float> = _level

    /** Called by the sound tap in this file, for every bit of sound played. */
    internal fun setLevel(v: Float) {
        _level.value = v
    }

    /**
     * The service's ExoPlayer, while the service exists. The live screen hands its video surface
     * to this player directly (same app, same thread) instead of through the MediaController,
     * whose cross-process surface hand-off could be missed at start-up and leave a black picture.
     */
    val player = MutableStateFlow<ExoPlayer?>(null)

    /**
     * True once a video frame has actually been drawn since the stream (re)started. The live
     * screen uses it as a safety net: LIVE with sound but no picture for a few seconds means the
     * video got stuck, and the stream is restarted.
     */
    val hasPicture = MutableStateFlow(false)

    /** When the camera's sound last reached the speaker (SystemClock.elapsedRealtime), 0 if never. */
    @Volatile var lastSoundAt = 0L
        internal set
}

/** The playback service. Android starts it when the app connects to it or plays something. */
@OptIn(UnstableApi::class)
class LiveService : MediaSessionService() {
    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var keeper: StreamKeeper

    override fun onCreate() {
        super.onCreate()
        val buffer = (application as VigilApp).settings.app.liveBufferMs.value.coerceIn(200, 4000)
        // Small buffers keep the picture close to real time. ExoPlayer's defaults (several
        // seconds) are tuned for movies, not cameras.
        val load = DefaultLoadControl.Builder()
            .setBufferDurationsMs(buffer * 2 + 500, buffer * 2 + 3000, buffer, buffer * 2)
            .build()
        player = ExoPlayer.Builder(this, LevelRenderers(this))
            .setLoadControl(load)
            .setMediaSourceFactory(CameraSourceFactory(this))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
            .setHandleAudioBecomingNoisy(false)
            .build()
        player.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() {
                AppLog.i(TAG, "first video frame drawn")
                LiveState.hasPicture.value = true
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_IDLE) LiveState.hasPicture.value = false
                if (state == Player.STATE_READY) LiveState.error.value = null
                if (state == Player.STATE_ENDED) LiveState.error.value = "The camera stopped sending. Reconnecting…"
            }

            override fun onPlayerError(error: PlaybackException) {
                AppLog.w(TAG, "stream failed (${error.errorCodeName})", error)
                LiveState.error.value = friendlyError(error)
            }

            override fun onPlayWhenReadyChanged(play: Boolean, reason: Int) {
                // Another app taking over the speaker pauses Vigil too, which is good to know later.
                val taken = reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS
                AppLog.i(TAG, (if (play) "play" else "pause") + (if (taken) " (another app took over the sound)" else ""))
            }
        })
        keeper = StreamKeeper(this, player) {
            setStatus(PlaybackRules.statusFor(StreamKeeper.phaseOf(player), keeper.reconnecting))
        }

        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        LiveState.player.value = player
        session = MediaSession.Builder(this, player)
            .setSessionActivity(open)
            .setCallback(object : MediaSession.Callback {
                // Media items arrive from the controller without their URI (Media3 strips it for
                // safety). We put the RTSP address in requestMetadata.mediaUri and restore it here.
                override fun onAddMediaItems(
                    s: MediaSession,
                    c: MediaSession.ControllerInfo,
                    items: MutableList<MediaItem>
                ): ListenableFuture<MutableList<MediaItem>> =
                    Futures.immediateFuture(items.map { it.buildUpon().setUri(it.requestMetadata.mediaUri).build() }.toMutableList())
            })
            .build()
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(VigilApp.CHANNEL_LIVE).setChannelName(R.string.app_name).build()
                .apply { setSmallIcon(R.drawable.ic_notification) }
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /**
     * Media3 calls this to update the notification. While the stream is lost it would take the
     * notification away, and the foreground status with it. In the night's deep sleep Android then
     * blocks the app's network, and doesn't let it become a foreground service again. So for as long
     * as we're reconnecting, show our own notification in the same place instead.
     */
    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        if (!keeper.reconnecting) return super.onUpdateNotification(session, startInForegroundRequired)
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, LiveService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, VigilApp.CHANNEL_LIVE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(player.mediaMetadata.title)
            .setContentText("Lost the camera. Reconnecting…")
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(session.sessionActivity)
            .addAction(0, "Stop", stop)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
        runCatching { ServiceCompat.startForeground(this, DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID, notification, type) }
            .onFailure { AppLog.w(TAG, "Android won't let Vigil stay in the foreground", it) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            AppLog.i(TAG, "stopped from the notification")
            player.stop()
            player.clearMediaItems()
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onDestroy() {
        AppLog.i(TAG, "service stopped")
        keeper.release()
        LiveState.player.value = null
        session?.run {
            player.release()
            release()
        }
        session = null
        LiveState.status.value = LiveStatus.IDLE
        LiveState.setLevel(0f)
        super.onDestroy()
    }

    private fun setStatus(status: LiveStatus) {
        if (status != LiveState.status.value) AppLog.i(TAG, status.name.lowercase())
        LiveState.status.value = status
    }

    /** Turns ExoPlayer's error codes into something a person can act on. */
    private fun friendlyError(e: PlaybackException): String = when (e.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "Can't reach the camera. Is it on the same network?"
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "The camera refused the login"
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED -> "This phone can't decode the camera's video. Try the light stream."
        else -> e.message ?: "Stream error"
    }

    companion object {
        private const val TAG = "Live"
        private const val ACTION_STOP = "io.github.lionblaze55.vigil.STOP_LISTENING"

        /** A media item for camera [id], titled [name] in the media notification. */
        fun cameraItem(id: String, name: String, url: String): MediaItem = MediaItem.Builder()
            .setMediaId(id)
            .setUri(url)
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(Uri.parse(url)).build())
            .setMediaMetadata(MediaMetadata.Builder().setTitle(name).setArtist("Vigil · live").setIsPlayable(true).build())
            .setLiveConfiguration(MediaItem.LiveConfiguration.Builder().setTargetOffsetMs(500).build())
            .build()
    }
}

/**
 * Builds RTSP sources with the current settings (TCP or UDP), read each time a camera is opened
 * so a change in Settings applies to the next stream without restarting anything.
 */
@OptIn(UnstableApi::class)
private class CameraSourceFactory(private val ctx: Context) : MediaSource.Factory {
    private fun rtsp(): RtspMediaSource.Factory {
        val tcp = (ctx.applicationContext as VigilApp).settings.app.rtspTcp.value
        return RtspMediaSource.Factory().setForceUseRtpTcp(tcp).setTimeoutMs(8_000)
    }
    override fun setDrmSessionManagerProvider(p: DrmSessionManagerProvider) = this
    override fun setLoadErrorHandlingPolicy(p: LoadErrorHandlingPolicy) = this
    override fun getSupportedTypes(): IntArray = intArrayOf(C.CONTENT_TYPE_RTSP)
    override fun createMediaSource(item: MediaItem): MediaSource = rtsp().createMediaSource(item)
}

/**
 * ExoPlayer's normal renderers plus a tap on the decoded audio that measures loudness for the
 * listening meter. The tap only reads the samples; what you hear is untouched.
 */
@OptIn(UnstableApi::class)
private class LevelRenderers(ctx: Context) : DefaultRenderersFactory(ctx) {
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
        DefaultAudioSink.Builder(context)
            .setAudioProcessors(arrayOf<AudioProcessor>(TeeAudioProcessor(LevelMeter)))
            .build()
}

/** Computes the RMS level of each audio buffer and smooths it (fast attack, slow release). */
@OptIn(UnstableApi::class)
private object LevelMeter : TeeAudioProcessor.AudioBufferSink {
    private var smooth = 0f
    private var pcm16 = true

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        pcm16 = encoding == C.ENCODING_PCM_16BIT
        smooth = 0f
    }

    override fun handleBuffer(buffer: ByteBuffer) {
        LiveState.lastSoundAt = SystemClock.elapsedRealtime()
        if (!pcm16 || buffer.remaining() < 2) return
        val b = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        var sum = 0.0
        var n = 0
        while (b.remaining() >= 2) {
            val s = b.short / 32768.0
            sum += s * s
            n++
        }
        // Map RMS to 0..1 on a gentle curve, so quiet rooms still move the meter a little.
        val rms = sqrt(sum / n).toFloat()
        val v = (sqrt(rms) * 1.6f).coerceIn(0f, 1f)
        smooth = if (v > smooth) v else smooth * 0.9f + v * 0.1f
        LiveState.setLevel(smooth)
    }
}

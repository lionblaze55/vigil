/*
 * The screens' handle on the live stream. It wraps a Media3 MediaController connected to
 * LiveService, and mirrors the bits the UI cares about (which camera, playing or not, listen-only,
 * video size) into Compose state.
 *
 * One instance lives for the whole activity, so you can go back to the camera list while
 * listening and the sound keeps playing (the list then shows a "Listening" bar).
 */
package io.github.lionblaze55.vigil.ui

import android.content.ComponentName
import android.content.Context
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import io.github.lionblaze55.vigil.data.CameraConfig
import io.github.lionblaze55.vigil.live.LiveService
import io.github.lionblaze55.vigil.live.LiveState
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class LivePlayer(private val ctx: Context) {
    private var controller: MediaController? = null
    /** A request made before the controller finished connecting; run once it's ready. */
    private var pending: (() -> Unit)? = null

    /** Id of the camera playing (or paused), null if none. */
    var cameraId by mutableStateOf<String?>(null); private set
    var cameraName by mutableStateOf(""); private set
    var playing by mutableStateOf(false); private set
    /** Sound only: video is switched off. */
    var listenOnly by mutableStateOf(false); private set
    /** Width / height of the picture, 16:9 until the stream says otherwise. */
    var aspect by mutableFloatStateOf(16f / 9f); private set
    var muted by mutableStateOf(false); private set

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = sync()
        override fun onVideoSizeChanged(size: VideoSize) {
            if (size.width > 0 && size.height > 0) aspect = size.width * size.pixelWidthHeightRatio / size.height
        }
    }

    /** Screenshot tests only: pretend [id] is playing, watching or listening. */
    @androidx.annotation.VisibleForTesting
    fun preview(id: String, name: String, listen: Boolean) {
        cameraId = id; cameraName = name; playing = true; listenOnly = listen
    }

    fun connect() {
        // Whenever the service's player appears (first start, or after the service restarted),
        // give it the current view.
        scope.launch { LiveState.player.collect { p -> view?.let { p?.setVideoTextureView(it) } } }
        val token = SessionToken(ctx, ComponentName(ctx, LiveService::class.java))
        val future = MediaController.Builder(ctx, token).buildAsync()
        future.addListener({
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(listener)
            sync()
            pending?.invoke(); pending = null
        }, ContextCompat.getMainExecutor(ctx))
    }

    fun release() {
        scope.cancel()
        controller?.removeListener(listener)
        controller?.release()
        controller = null
    }

    /** Starts [cam] (if it isn't already playing), in watch or listen mode. */
    fun play(cam: CameraConfig, listen: Boolean = false) = whenReady { c ->
        if (cameraId != cam.id || c.playbackState == Player.STATE_IDLE || c.currentMediaItem?.requestMetadata?.mediaUri.toString() != cam.rtspUrl(cam.liveQuality)) {
            c.setMediaItem(LiveService.cameraItem(cam.id, cam.name, cam.rtspUrl(cam.liveQuality)))
            c.prepare()
        }
        listen(listen)
        c.play()
    }

    /** Stops playback completely (and with it the background notification). */
    fun stop() = whenReady { c -> c.stop(); c.clearMediaItems(); c.volume = 1f }

    /** Switches between picture + sound and sound only. */
    fun listen(on: Boolean) = whenReady { c ->
        c.trackSelectionParameters = c.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, on).build()
    }

    /** Mutes or unmutes the camera's sound (used while you talk). */
    fun mute(on: Boolean) = whenReady { c -> c.volume = if (on) 0f else 1f }

    // ---- the picture ----
    // The video surface goes straight to the service's ExoPlayer (LiveState.player), not through
    // the MediaController: the controller's cross-process surface hand-off could be lost when the
    // app opened straight into a camera, leaving a black picture with the status still LIVE.

    /** The view the picture should be drawn into, kept so a new or restarted player gets it too. */
    private var view: TextureView? = null
    private val scope = MainScope()

    /** Draws the video into [view]. Calling it again with the same view re-binds it. */
    fun attach(view: TextureView) {
        this.view = view
        LiveState.player.value?.setVideoTextureView(view)
    }

    /** Stops drawing into [view], but only if it's still the one in use. */
    fun detach(view: TextureView) {
        LiveState.player.value?.clearVideoTextureView(view)
        if (this.view === view) this.view = null
    }

    private fun whenReady(block: (MediaController) -> Unit) {
        val c = controller
        if (c != null) block(c) else { val prev = pending; pending = { prev?.invoke(); controller?.let(block) } }
    }

    private fun sync() {
        val c = controller ?: return
        cameraId = c.currentMediaItem?.mediaId
        cameraName = c.mediaMetadata.title?.toString().orEmpty()
        playing = c.playWhenReady && c.playbackState != Player.STATE_IDLE || c.playWhenReady && c.playerError != null
        listenOnly = C.TRACK_TYPE_VIDEO in c.trackSelectionParameters.disabledTrackTypes
        muted = c.volume == 0f
    }
}

/** A [LivePlayer] connected for as long as the calling composable is on screen. */
@Composable
fun rememberLivePlayer(): LivePlayer {
    val ctx = LocalContext.current.applicationContext
    val p = remember { LivePlayer(ctx) }
    DisposableEffect(p) { p.connect(); onDispose { p.release() } }
    return p
}

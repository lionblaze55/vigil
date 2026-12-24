/*
 * The live screen, Vigil's main view. Laid out so the picture gets the most room and the controls
 * you reach for most sit under your thumb.
 *
 * Portrait:
 *   ┌───────────────────────────────┐
 *   │ ←  Nursery        MOTION LIVE │  the picture, edge to edge
 *   │                               │  pinch or double-tap to zoom, drag to look around
 *   │ 2.0×             🔈  ▭  ⛶     │  mute · fit & shape · full screen
 *   └───────────────────────────────┘
 *   ╭───────────────────────────────╮
 *   │ Snap  Listen  (TALK)  Rec  ⚙  │  the dock: Talk is the big button in the middle
 *   ╰───────────────────────────────╯
 *   ╭ Pan & tilt ───────────────────╮
 *   │  ( joystick )     −  +  zoom  │
 *   │                   1 2 3 4     │  positions: tap to go, hold to save
 *   ╰───────────────────────────────╯
 *
 * Full screen (landscape): the picture fills the screen. Controls float over it and fade away
 * after a few seconds; tap the picture to bring them back. Back leaves full screen.
 *
 * Fit and shape (per camera, from the ▭ button or Camera settings):
 *   Shape  the video window's proportions: Auto follows the camera, or force 16:9, 4:3, 1:1...
 *   Fit    how the picture fills that window: Fit (whole picture, bars), Fill (crop), Stretch.
 *
 * Leaving the app follows Settings › When you leave the app: stop, keep listening, or keep
 * watching in a small picture-in-picture window.
 */
package io.github.lionblaze55.vigil.ui

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.github.lionblaze55.vigil.VigilApp
import io.github.lionblaze55.vigil.camera.NightMode
import io.github.lionblaze55.vigil.camera.driverFor
import io.github.lionblaze55.vigil.data.BackgroundMode
import io.github.lionblaze55.vigil.data.CameraConfig
import io.github.lionblaze55.vigil.data.StreamQuality
import io.github.lionblaze55.vigil.data.TalkPath
import io.github.lionblaze55.vigil.data.VideoFit
import io.github.lionblaze55.vigil.data.ViewRatio
import io.github.lionblaze55.vigil.live.LiveState
import io.github.lionblaze55.vigil.live.LiveStatus
import io.github.lionblaze55.vigil.live.TalkSession
import io.github.lionblaze55.vigil.record.RecStatus
import io.github.lionblaze55.vigil.record.RecorderService
import io.github.lionblaze55.vigil.record.RecorderState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.sin

/** Picture-in-picture state, shared with MainActivity (which owns entering PiP). */
class PipState {
    /** Leaving the app should open PiP (watching, and the setting says so). */
    var allowed by mutableStateOf(false)
    /** The activity is in PiP right now: draw the video only. */
    var active by mutableStateOf(false)
    var aspect by mutableFloatStateOf(16f / 9f)
}

@Composable
fun LiveScreen(camIn: CameraConfig, player: LivePlayer, pip: PipState, onBack: () -> Unit, onEdit: () -> Unit, moveOpen: Boolean = false) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as VigilApp
    val settings by app.settings.app.collectAsState()
    // Always the saved version, so fit/shape/record changes show up immediately.
    val cam = app.cameras.cameras.collectAsState().value.firstOrNull { it.id == camIn.id } ?: camIn
    val scope = rememberCoroutineScope()
    val controls = remember(cam.id, cam.host, cam.user, cam.password, cam.mainUrl, cam.talkPath) { CameraControls(driverFor(cam), scope) }
    val caps = controls.driver.caps
    val status by LiveState.status.collectAsState()
    val liveError by LiveState.error.collectAsState()
    val recStatus = RecorderState.all.collectAsState().value[cam.id]
    val error by controls.error.collectAsState()
    var texture by remember { mutableStateOf<TextureView?>(null) }
    var sheet by remember { mutableStateOf(false) }

    // ---- start playing, and decide what happens when the app goes to the background ----
    LaunchedEffect(cam.id) {
        if (player.cameraId != cam.id || !player.playing) player.play(cam, listen = false)
    }
    // Probe each new driver once, so caps (like optical zoom) match this exact model. Changing
    // Talk through makes a new driver too, with the camera sheet still open: refill its values.
    LaunchedEffect(controls) {
        withContext(Dispatchers.IO) { runCatching { controls.driver.probe() } }
        if (sheet) controls.loadCameraSettings()
    }
    pip.allowed = !player.listenOnly && settings.background == BackgroundMode.PIP
    pip.aspect = cam.ratio.value ?: player.aspect

    var autoListen by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, settings.background) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_STOP -> if (!pip.active && !player.listenOnly) when (settings.background) {
                    BackgroundMode.LISTEN -> { player.listen(true); autoListen = true }
                    else -> player.stop()
                }
                Lifecycle.Event.ON_START -> {
                    if (autoListen) { player.listen(false); autoListen = false }
                    else if (!player.playing) player.play(cam, listen = false)
                }
                else -> {}
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    // Leaving the screen: listening carries on (with a bar on the camera list); watching stops.
    DisposableEffect(Unit) { onDispose { pip.allowed = false; if (!player.listenOnly) player.stop() } }
    // Keep the screen on while watching.
    val view = LocalView.current
    DisposableEffect(settings.keepScreenOn, player.listenOnly) {
        view.keepScreenOn = settings.keepScreenOn && !player.listenOnly
        onDispose { view.keepScreenOn = false }
    }

    // ---- talk ----
    var talk by remember { mutableStateOf<TalkSession?>(null) }
    val silence = remember { MutableStateFlow(0f) }
    val talkLevel by (talk?.level ?: silence).collectAsState()
    val notReady = remember { MutableStateFlow(false) }
    val talkReady by (talk?.ready ?: notReady).collectAsState()
    var unmuteAfterTalk by remember { mutableStateOf(false) }
    fun stopTalk() {
        if (talk == null) return
        talk?.stop(); talk = null
        // Only undo our own mute: if you'd muted the camera yourself, it stays muted.
        if (unmuteAfterTalk) { player.mute(false); unmuteAfterTalk = false }
    }
    fun startTalk() {
        if (talk != null) return
        if (settings.muteWhileTalking && !player.muted) { player.mute(true); unmuteAfterTalk = true }
        var session: TalkSession? = null
        session = TalkSession(controls.driver, settings.talkGain) { e ->
            controls.error.value = "Talk failed: ${e.message ?: "the camera didn't answer"}"
            scope.launch { if (talk === session) stopTalk() }
        }
        talk = session
        session.start()
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startTalk() else controls.error.value = "Talk needs the microphone permission"
    }
    fun talkPressed() {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startTalk()
        else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }
    DisposableEffect(Unit) { onDispose { stopTalk() } } // also gives the camera's sound back

    // ---- record ----
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun toggleRecord() {
        if (Build.VERSION.SDK_INT >= 33 && !cam.recording) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        app.cameras.update(cam.id) { it.copy(recording = !it.recording) }
        RecorderService.sync(ctx)
    }
    fun snapshot() { texture?.let { saveSnapshot(ctx, it, cam.name) } }

    // ---- digital zoom (pinch); works on every camera ----
    // Zoom and position come back where you left them (saved per camera, see ViewStore).
    // pan is a share of the window size, not pixels, so it survives rotating the phone.
    val saved = remember(cam.id) { app.views.get(cam.id) }
    var zoom by remember(cam.id) { mutableFloatStateOf(saved.zoom.coerceIn(1f, 6f)) }
    var pan by remember(cam.id) { mutableStateOf(Offset(saved.panX, saved.panY)) }
    fun zoomBy(f: Float) { zoom = (zoom * f).coerceIn(1f, 6f); if (zoom == 1f) pan = Offset.Zero }
    // Saved half a second after you stop moving, not on every frame of a pinch.
    LaunchedEffect(cam.id, zoom, pan) {
        delay(500)
        app.views.put(cam.id, io.github.lionblaze55.vigil.data.ViewState(zoom, pan.x, pan.y))
    }
    fun saveCam(block: (CameraConfig) -> CameraConfig) = app.cameras.update(cam.id, block)

    // Re-bind the picture whenever the stream (re)connects or the app comes back to the front.
    // If the surface got lost along the way (opening straight into a camera at start-up, coming
    // back from another app), this brings the picture back without leaving and reopening.
    LaunchedEffect(status, texture) { if (status == LiveStatus.LIVE) texture?.let(player::attach) }
    // Safety net: LIVE and meant to show video, but no frame drawn for 5 s means the picture is
    // stuck. Restart the stream (the same thing backing out and reopening the camera did).
    val hasPicture by LiveState.hasPicture.collectAsState()
    val isPreview = previewFrame(cam.id) != null // screenshot tests draw a still, never a frame
    LaunchedEffect(status, player.listenOnly, hasPicture, pip.active) {
        if (status == LiveStatus.LIVE && !player.listenOnly && !hasPicture && !isPreview) {
            delay(5_000)
            texture?.let(player::attach)
            player.reload()
        }
    }
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) texture?.let(player::attach) }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(error) { error?.let { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show(); controls.error.value = null } }

    // ---- full screen ----
    val activity = remember(ctx) { ctx.findActivity() }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    fun setFullscreen(on: Boolean) {
        activity?.requestedOrientation = if (on) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }
    // Hide the status and navigation bars in full screen (swipe from the edge to peek at them).
    DisposableEffect(landscape, pip.active) {
        val w = activity?.window
        val ic = w?.let { WindowCompat.getInsetsController(it, view) }
        if (landscape || pip.active) {
            ic?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ic?.hide(WindowInsetsCompat.Type.systemBars())
        } else ic?.show(WindowInsetsCompat.Type.systemBars())
        onDispose { ic?.show(WindowInsetsCompat.Type.systemBars()) }
    }
    // Hand rotation back to the phone when leaving the live screen.
    DisposableEffect(Unit) { onDispose { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED } }
    BackHandler(enabled = landscape) { setFullscreen(false) }

    // Tap the picture to hide or show the controls. In landscape they also fade after 4 s.
    var overlay by remember { mutableStateOf(true) }
    var touched by remember { mutableIntStateOf(0) }
    LaunchedEffect(landscape, overlay, touched, talk != null) {
        if (landscape && overlay && talk == null) { delay(4_000); overlay = false }
    }
    LaunchedEffect(landscape) { overlay = true }

    // Pan/tilt panel: hidden until you tap Move, so the picture stays clear the rest of the time.
    var ptzOpen by remember { mutableStateOf(moveOpen) }

    // Picture-in-picture: just the picture.
    if (pip.active) {
        VideoStage(player, cam, 1f, Offset.Zero, { _, _ -> }, {}, onTexture = { texture = it }, Modifier.fillMaxSize())
        return
    }

    // ---- one layout for both orientations: the picture fills the screen, controls float on it ----
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // The video window. Full screen by default; a fixed shape puts the window at the top.
        val shape = cam.ratio.value ?: if (cam.ratio == ViewRatio.AUTO) player.aspect else null
        val window = if (landscape || shape == null) Modifier.fillMaxSize()
            else Modifier.fillMaxWidth().statusBarsPadding().padding(top = 104.dp).aspectRatio(shape.coerceIn(0.5f, 2.6f)) // below the top bar
        Box(window) {
            if (player.listenOnly) ListeningView(cam.name)
            else VideoStage(player, cam, zoom, pan, { z, p -> zoom = z; pan = p; touched++ },
                onTap = { overlay = !overlay; touched++ }, onTexture = { texture = it }, Modifier.fillMaxSize())
        }
        if (player.listenOnly) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { overlay = !overlay } })

        if (status == LiveStatus.RECONNECTING || status == LiveStatus.CONNECTING || (status == LiveStatus.IDLE && liveError != null)) {
            StatusNote(if (status == LiveStatus.CONNECTING) "Connecting to ${cam.name}…" else liveError ?: "Reconnecting…", Modifier.align(Alignment.Center))
        }
        if (zoom > 1.01f && !player.listenOnly) {
            Pill("%.1f×  ·  double-tap to reset".format(zoom), Accent, dot = false,
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 72.dp))
        }

        AnimatedVisibility(overlay, Modifier.fillMaxSize(), enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize()) {
                // Top: back, name and status; mute, fit, camera settings and rotate on the right.
                TopBar(cam, status, recStatus, landscape, Modifier.align(Alignment.TopCenter),
                    onBack = { if (landscape) setFullscreen(false) else onBack() }) {
                    GlassButton(if (player.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        if (player.muted) "Unmute" else "Mute", active = player.muted) { player.mute(!player.muted); touched++ }
                    if (!player.listenOnly) Box {
                        var menu by remember { mutableStateOf(false) }
                        GlassButton(Icons.Default.AspectRatio, "Fit and shape") { menu = true; touched++ }
                        FitMenu(menu, cam.fit, cam.ratio, landscape, { menu = false },
                            onFit = { f -> saveCam { it.copy(fit = f) } }, onRatio = { r -> saveCam { it.copy(ratio = r) } })
                    }
                    GlassButton(Icons.Default.Tune, "Camera settings") { controls.loadCameraSettings(); sheet = true }
                    GlassButton(if (landscape) Icons.Default.FullscreenExit else Icons.Default.ScreenRotation,
                        if (landscape) "Back to portrait" else "Landscape") { setFullscreen(!landscape) }
                }

                // The move panel: above the strip in portrait, at the right edge (under your right
                // thumb) in landscape so it doesn't cover the middle of the picture.
                val move = @Composable {
                    MovePanel(caps.panTilt, caps.opticalZoom, caps.presets, compact = landscape,
                        onPtz = { controls.ptz(it, settings.ptzSpeed); touched++ },
                        onOptical = { controls.zoom(it); touched++ }, onDigital = { zoomBy(it); touched++ },
                        onPreset = { controls.gotoPreset(it); touched++ },
                        onSavePreset = { n -> controls.savePreset(n) { Toast.makeText(ctx, "Saved as position $n", Toast.LENGTH_SHORT).show() } })
                }
                if (landscape) AnimatedVisibility(ptzOpen, Modifier.align(Alignment.CenterEnd).navigationBarsPadding().padding(end = 16.dp, top = 40.dp),
                    enter = fadeIn(), exit = fadeOut()) { move() }

                // Bottom: the control strip (and the move panel above it in portrait).
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))))
                        .navigationBarsPadding().padding(start = 12.dp, end = 12.dp, top = 28.dp, bottom = 12.dp),
                    horizontalAlignment = if (landscape) Alignment.Start else Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (!landscape) AnimatedVisibility(ptzOpen, enter = fadeIn(), exit = fadeOut()) { move() }
                    ControlStrip(Modifier.then(if (landscape) Modifier.width(400.dp) else Modifier.fillMaxWidth())) {
                        StripButton(Icons.Default.CameraAlt, "Snapshot", enabled = !player.listenOnly) { snapshot(); touched++ }
                        StripButton(Icons.Default.Headphones, if (player.listenOnly) "Listening" else "Listen", active = player.listenOnly) {
                            player.listen(!player.listenOnly); touched++
                        }
                        TalkButton(talk != null, talkReady, talkLevel, settings.holdToTalk, caps.talk, ::talkPressed, ::stopTalk)
                        StripButton(Icons.Default.FiberManualRecord, if (cam.recording) "Recording" else "Record", active = cam.recording, tint = Danger) {
                            toggleRecord(); touched++
                        }
                        StripButton(if (caps.panTilt) Icons.Default.OpenWith else Icons.Default.ZoomIn, if (caps.panTilt) "Move" else "Zoom", active = ptzOpen) {
                            ptzOpen = !ptzOpen; touched++
                        }
                    }
                }
            }
        }
    }

    if (sheet) CameraSheet(cam, controls, { sheet = false }, { sheet = false; onEdit() }, ::saveCam, player)
}

/**
 * The video inside its window, sized by the camera's fit setting, with pinch to zoom, drag to pan
 * when zoomed or cropped, and double-tap to zoom in or out.
 */
@Composable
private fun VideoStage(
    player: LivePlayer, cam: CameraConfig, zoom: Float, pan: Offset,
    onZoom: (Float, Offset) -> Unit, onTap: () -> Unit, onTexture: (TextureView) -> Unit, modifier: Modifier,
) {
    val zoomNow by rememberUpdatedState(zoom)
    val panNow by rememberUpdatedState(pan)
    val tapNow by rememberUpdatedState(onTap)
    BoxWithConstraints(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val boxW = constraints.maxWidth.toFloat(); val boxH = constraints.maxHeight.toFloat()
        // The picture's real shape comes from the stream; a forced shape only changes the window.
        val (w, h) = fitSize(boxW, boxH, player.aspect, cam.fit)
        // Limit panning so the picture's edge never comes into view.
        // Pan is kept as a share of the window size; these convert and keep the picture's edge
        // from coming into view.
        fun clampPan(z: Float, px: Offset): Offset {
            val maxX = maxOf(0f, (w * z - boxW) / 2); val maxY = maxOf(0f, (h * z - boxH) / 2)
            return Offset(px.x.coerceIn(-maxX, maxX) / boxW, px.y.coerceIn(-maxY, maxY) / boxH)
        }
        fun toPx(p: Offset) = Offset(p.x * boxW, p.y * boxH)
        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, by, z, _ ->
                        val nz = (zoomNow * z).coerceIn(1f, 6f)
                        onZoom(nz, clampPan(nz, toPx(panNow) + by))
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { tapNow() },
                        onDoubleTap = { onZoom(if (zoomNow > 1.01f) 1f else 2.5f, Offset.Zero) },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            with(density) {
                val m = Modifier.requiredSize(w.toDp(), h.toDp()).graphicsLayer {
                    // Re-clamped here too, so a saved position still fits after a fit or shape change.
                    val px = toPx(pan).let { o -> val c = clampPan(zoom, o); Offset(c.x * boxW, c.y * boxH) }
                    scaleX = zoom; scaleY = zoom; translationX = px.x; translationY = px.y
                }
                val still = previewFrame(cam.id)
                if (still != null) androidx.compose.foundation.Image(still, null, m, contentScale = androidx.compose.ui.layout.ContentScale.FillBounds)
                else VideoSurface(player, onTexture, m)
            }
        }
    }
}

/**
 * Size of a picture with shape [aspect] (width / height) in a [boxW] x [boxH] window.
 * FIT fits inside (bars on two sides), FILL covers it (cropped), STRETCH matches it exactly.
 */
fun fitSize(boxW: Float, boxH: Float, aspect: Float, fit: VideoFit): Pair<Float, Float> {
    if (boxW <= 0f || boxH <= 0f || aspect <= 0f) return boxW to boxH
    val wider = boxW / boxH > aspect
    return when (fit) {
        VideoFit.STRETCH -> boxW to boxH
        VideoFit.FIT -> if (wider) boxH * aspect to boxH else boxW to boxW / aspect
        VideoFit.FILL -> if (wider) boxW to boxW / aspect else boxH * aspect to boxH
    }
}

/** A TextureView the player draws into. TextureView (not SurfaceView) so it can be scaled for zoom. */
@Composable
private fun VideoSurface(player: LivePlayer, onTexture: (TextureView) -> Unit, modifier: Modifier) {
    AndroidView(
        factory = { c -> TextureView(c).also { player.attach(it); onTexture(it) } },
        modifier = modifier,
        onRelease = { player.detach(it) },
    )
}

/** Back button, camera name and status pills along the top of the picture. */

/**
 * The top bar over the picture: back, the camera's name with its status pills underneath, and
 * the [actions] (round see-through buttons) on the right.
 */
@Composable
private fun TopBar(cam: CameraConfig, status: LiveStatus, rec: RecStatus?, landscape: Boolean, modifier: Modifier, onBack: () -> Unit, actions: @Composable () -> Unit) {
    Column(
        modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent)))
            .statusBarsPadding().padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, if (landscape) "Back to portrait" else "Back", tint = Color.White) }
            Text(cam.name, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, modifier = Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
        }
        // Status on its own line, so it never gets squeezed by the buttons.
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(start = 12.dp, top = 6.dp)) {
            when (status) {
                LiveStatus.LIVE -> Pill("LIVE", Accent)
                LiveStatus.RECONNECTING -> Pill("RETRYING", Danger)
                LiveStatus.CONNECTING -> Pill("CONNECTING", Talk)
                LiveStatus.IDLE -> {}
            }
            if (cam.recording) when {
                rec?.state == RecStatus.State.ERROR -> Pill("REC OFFLINE", Danger)
                rec?.writing == true -> Pill("REC", Danger)
                else -> Pill("ARMED", TextDim)
            }
            if (rec?.motion == true) Pill("MOTION", Talk)
        }
    }
}

/** The see-through rounded bar along the bottom that holds the main buttons. */
@Composable
private fun ControlStrip(modifier: Modifier, content: @Composable () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(30.dp)).background(Glass).border(1.dp, GlassLine, RoundedCornerShape(30.dp))
            .padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/** A button in the control strip: icon with a small label under it. */
@Composable
private fun StripButton(icon: ImageVector, label: String, active: Boolean = false, tint: Color = Accent, enabled: Boolean = true, onClick: () -> Unit) {
    Column(
        Modifier.width(62.dp).clip(RoundedCornerShape(16.dp)).clickable(enabled = enabled, onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(if (active) tint else Color.Transparent), contentAlignment = Alignment.Center) {
            Icon(icon, label, tint = when { !enabled -> Color.White.copy(alpha = 0.3f); active -> OnAccent; else -> Color.White }, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(3.dp))
        Text(label, color = if (enabled) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.3f), fontSize = 11.sp, maxLines = 1)
    }
}

/**
 * Pan/tilt, zoom and saved positions in one see-through panel, opened from Move. Cameras without
 * a motor just get the zoom buttons.
 */
@Composable
private fun MovePanel(
    panTilt: Boolean, optical: Boolean, presets: Boolean, compact: Boolean,
    onPtz: (io.github.lionblaze55.vigil.camera.PtzDir?) -> Unit, onOptical: (Boolean?) -> Unit, onDigital: (Float) -> Unit,
    onPreset: (Int) -> Unit, onSavePreset: (Int) -> Unit,
) {
    Row(
        Modifier.clip(RoundedCornerShape(26.dp)).background(Glass).border(1.dp, GlassLine, RoundedCornerShape(26.dp)).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (presets) Presets(onPreset, onSavePreset)
        if (panTilt) PtzPad(onMove = onPtz, size = if (compact) 132.dp else 156.dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            ZoomButtons(optical, onOptical, onDigital)
            Spacer(Modifier.height(4.dp))
            Text(if (optical) "Lens" else "Zoom", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
        }
    }
}

@Composable
private fun GlassButton(icon: ImageVector, label: String, size: Dp = 38.dp, active: Boolean = false, tint: Color = Accent, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape).background(if (active) tint else Glass)
            .border(1.dp, if (active) tint else GlassLine, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = when { !enabled -> Color.White.copy(alpha = 0.35f); active -> OnAccent; else -> Color.White },
            modifier = Modifier.size(size * 0.5f))
    }
}

/** The fit and shape menu behind the ▭ button. Shape is hidden in full screen, where the screen is the window. */
@Composable
private fun FitMenu(open: Boolean, fit: VideoFit, ratio: ViewRatio, full: Boolean, onDismiss: () -> Unit, onFit: (VideoFit) -> Unit, onRatio: (ViewRatio) -> Unit) {
    DropdownMenu(open, onDismiss, Modifier.background(Surface2)) {
        Text("FIT", color = TextDim, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        VideoFit.entries.forEach { f -> CheckItem(f.label, f == fit) { onFit(f) } }
        if (!full) {
            Text("SHAPE", color = TextDim, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            ViewRatio.entries.forEach { r -> CheckItem(r.label, r == ratio) { onRatio(r) } }
        }
    }
}

@Composable
private fun CheckItem(label: String, on: Boolean, onClick: () -> Unit) = DropdownMenuItem(
    text = { Text(label, color = if (on) Accent else TextMain) },
    trailingIcon = { if (on) Icon(Icons.Default.Check, null, tint = Accent) },
    onClick = onClick,
)

/** A small dark note in the middle of the picture: connecting, reconnecting, errors. */
@Composable
private fun StatusNote(text: String, modifier: Modifier) {
    Text(text, color = Color.White, textAlign = TextAlign.Center, fontSize = 13.sp,
        modifier = modifier.padding(24.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = 14.dp, vertical = 8.dp))
}

/** The line under the dock while recording is on: what the recorder is doing. */

/**
 * The Talk button, raised in the middle of the control strip. Tap to start and again to stop,
 * or (with "Hold to talk") hold it down like a walkie-talkie. A ring follows your voice level.
 * Until [ready] the camera is still being connected, so wait for the label before speaking.
 */
@Composable
private fun TalkButton(on: Boolean, ready: Boolean, level: Float, hold: Boolean, supported: Boolean, start: () -> Unit, stop: () -> Unit, size: Dp = 60.dp) {
    val ring by animateFloatAsState(if (on) 1f + level * 0.5f else 1f, tween(90), label = "voice")
    // The hold gesture outlives recompositions, so it reads the latest callbacks through these.
    val onStart by rememberUpdatedState(start)
    val onStop by rememberUpdatedState(stop)
    Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.Center) {
            if (on) Box(Modifier.size(size).scale(ring).clip(CircleShape).background(Talk.copy(alpha = 0.3f)))
            Box(
                Modifier.size(size).clip(CircleShape).background(if (on) Talk else Color.White.copy(alpha = if (supported) 0.16f else 0.06f))
                    .border(1.dp, if (on) Talk else Color.White.copy(alpha = 0.25f), CircleShape)
                    .then(
                        if (!supported) Modifier
                        else if (hold) Modifier.pointerInput(Unit) { awaitEachGesture {
                            // Until the finger lifts, even if it slides off the button.
                            awaitFirstDown()
                            onStart()
                            try { do { val e = awaitPointerEvent(); e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed }) } finally { onStop() }
                        } }
                        else Modifier.clickable { if (on) stop() else start() },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Mic, "Talk", tint = when { !supported -> Color.White.copy(alpha = 0.3f); on -> Color.Black; else -> Color.White },
                    modifier = Modifier.size(size * 0.45f))
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(when { !supported -> "No talk"; on && !ready -> "Connecting…"; on -> if (hold) "Talking…" else "Tap to stop"; hold -> "Hold to talk"; else -> "Talk" },
            color = if (on) Talk else Color.White.copy(alpha = 0.85f), fontSize = 11.sp, maxLines = 1)
    }
}

/**
 * Zoom + and −, stacked. With a zoom lens they drive the lens while held; otherwise each tap
 * zooms the picture digitally (the IP4M-1041B has a fixed lens).
 */
@Composable
private fun ZoomButtons(optical: Boolean, onOptical: (Boolean?) -> Unit, onDigital: (Float) -> Unit) {
    Column(Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.1f)).border(1.dp, GlassLine, CircleShape)) {
        for ((icon, tele) in listOf(Icons.Default.Add to true, Icons.Default.Remove to false)) {
            Box(
                Modifier.size(48.dp).then(
                    if (optical) Modifier.pointerInput(Unit) { awaitEachGesture { awaitFirstDown(); onOptical(tele); waitForUpOrCancellation(); onOptical(null) } }
                    else Modifier.clickable { onDigital(if (tele) 1.5f else 1 / 1.5f) },
                ),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, if (tele) "Zoom in" else "Zoom out", tint = Color.White) }
        }
    }
}

/** Saved positions 1 to 4, stacked. Tap to go there, long-press to save the current view. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Presets(go: (Int) -> Unit, save: (Int) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (n in 1..4) {
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.1f)).border(1.dp, GlassLine, CircleShape)
                    .combinedClickable(onClick = { go(n) }, onLongClick = { save(n) }),
                contentAlignment = Alignment.Center,
            ) { Text("$n", color = Color.White, fontWeight = FontWeight.Medium, fontSize = 14.sp) }
        }
        Text("hold\nto save", color = Color.White.copy(alpha = 0.6f), fontSize = 9.sp, textAlign = TextAlign.Center, lineHeight = 10.sp)
    }
}

/** See-through fill and edge for everything floating over the picture. */
private val Glass = Color(0xB3101419)
private val GlassLine = Color.White.copy(alpha = 0.14f)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Shown instead of the picture in Listen mode: soft rings that breathe with the room's sound,
 * so you can see at a glance that it's still listening.
 */
@Composable
fun ListeningView(name: String, modifier: Modifier = Modifier, level: Float? = null) {
    val live by LiveState.level.collectAsState()
    val lvl = level ?: live
    val t = rememberInfiniteTransition(label = "breathe")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(3200), RepeatMode.Restart), label = "phase")
    BoxWithConstraints(modifier.fillMaxSize().background(Color(0xFF070A0E)), contentAlignment = Alignment.Center) {
        // Rings take the top part of the space, the words sit under them.
        val ringBox = minOf(maxHeight * 0.62f, maxWidth * 0.6f)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(ringBox), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val r = size.minDimension / 2
                    for (i in 0 until 3) {
                        val p = (phase + i / 3f) % 1f
                        drawCircle(Accent.copy(alpha = (1 - p) * 0.28f), r * (0.36f + p * 0.64f), center, style = Stroke(2.dp.toPx()))
                    }
                    drawCircle(Accent.copy(alpha = 0.14f + lvl * 0.3f), r * 0.34f * (1f + lvl * 0.45f + 0.03f * sin(phase * 6.283f)), center)
                }
                Icon(Icons.Default.Headphones, null, tint = Accent, modifier = Modifier.size(ringBox * 0.2f))
            }
            Text("Listening to $name", color = TextMain, style = MaterialTheme.typography.titleMedium)
            Text("Keeps playing with the screen off", color = TextDim, fontSize = 13.sp)
        }
    }
}

/** Stream quality, fit and shape, night vision and privacy, in a sheet from the bottom. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CameraSheet(
    cam: CameraConfig, controls: CameraControls, onDismiss: () -> Unit, onEdit: () -> Unit,
    save: ((CameraConfig) -> CameraConfig) -> Unit, player: LivePlayer,
) {
    val caps = controls.driver.caps
    val night by controls.night.collectAsState()
    val privacy by controls.privacy.collectAsState()
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Surface1) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text(cam.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 18.dp))
            if (cam.model.isNotBlank()) Text(cam.model, color = TextDim, modifier = Modifier.padding(horizontal = 18.dp))
            Spacer(Modifier.height(8.dp))
            if (cam.hasSubStream) ChoiceRow("Live picture", null, cam.liveQuality, StreamQuality.entries, { it.label }) { q ->
                save { it.copy(liveQuality = q) }
                player.play(cam.copy(liveQuality = q), listen = player.listenOnly)
            }
            ChoiceRow("Fit", null, cam.fit, VideoFit.entries, { it.label }) { f -> save { it.copy(fit = f) } }
            ChoiceRow("Shape", null, cam.ratio, ViewRatio.entries, { it.label }) { r -> save { it.copy(ratio = r) } }
            if (caps.nightVision) ChoiceRow("Night vision", night?.label ?: "…", night ?: NightMode.AUTO, NightMode.entries, { it.label }, controls::setNight)
            if (caps.privacyMode) SwitchRow("Privacy mode", "Turns the lens away and stops the picture", privacy == true) { controls.setPrivacy(it) }
            if (caps.talk) {
                val test by controls.speakerTest.collectAsState()
                Row2("Test the camera's speaker", test ?: "Plays three beeps through the camera", onClick = controls::testSpeaker)
                ChoiceRow("Talk through", null, cam.talkPath, TalkPath.entries, { it.label }) { p -> save { it.copy(talkPath = p) } }
            }
            Row2("Edit camera", "Address, login, name", onClick = onEdit)
        }
    }
}

/** Saves what's on screen to Pictures/Vigil. */
private fun saveSnapshot(ctx: Context, view: TextureView, name: String) {
    val bmp = view.bitmap ?: return
    val file = "Vigil_${name.replace(Regex("[^A-Za-z0-9]+"), "_")}_${System.currentTimeMillis()}.jpg"
    val ok = runCatching {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, file)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Vigil")
            }
            val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
            ctx.contentResolver.openOutputStream(uri)!!.use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        } else {
            val dir = ctx.getExternalFilesDir(Environment.DIRECTORY_PICTURES)!!
            java.io.File(dir, file).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        }
    }.isSuccess
    Toast.makeText(ctx, if (ok) "Snapshot saved to Pictures/Vigil" else "Couldn't save the snapshot", Toast.LENGTH_SHORT).show()
}

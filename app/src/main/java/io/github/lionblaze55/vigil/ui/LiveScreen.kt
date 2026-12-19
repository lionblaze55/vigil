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
fun LiveScreen(camIn: CameraConfig, player: LivePlayer, pip: PipState, onBack: () -> Unit, onEdit: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as VigilApp
    val settings by app.settings.app.collectAsState()
    // Always the saved version, so fit/shape/record changes show up immediately.
    val cam = app.cameras.cameras.collectAsState().value.firstOrNull { it.id == camIn.id } ?: camIn
    val scope = rememberCoroutineScope()
    val controls = remember(cam.id, cam.host, cam.user, cam.password, cam.mainUrl) { CameraControls(driverFor(cam), scope) }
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
        // Probe once so caps (like optical zoom) match this exact model.
        withContext(Dispatchers.IO) { runCatching { controls.driver.probe() } }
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
    fun stopTalk() {
        talk?.stop(); talk = null
        if (settings.muteWhileTalking) player.mute(false)
    }
    fun startTalk() {
        if (talk != null) return
        if (settings.muteWhileTalking) player.mute(true)
        talk = TalkSession(controls.driver, settings.talkGain) { e ->
            controls.error.value = "Talk failed: ${e.message ?: "the camera didn't answer"}"
            scope.launch { stopTalk() }
        }.also { it.start() }
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startTalk() else controls.error.value = "Talk needs the microphone permission"
    }
    fun talkPressed() {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startTalk()
        else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }
    DisposableEffect(Unit) { onDispose { talk?.stop() } }

    // ---- record ----
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun toggleRecord() {
        if (Build.VERSION.SDK_INT >= 33 && !cam.recording) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        app.cameras.update(cam.id) { it.copy(recording = !it.recording) }
        RecorderService.sync(ctx)
    }
    fun snapshot() { texture?.let { saveSnapshot(ctx, it, cam.name) } }

    // ---- digital zoom (pinch); works on every camera ----
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    fun zoomBy(f: Float) { zoom = (zoom * f).coerceIn(1f, 6f); if (zoom == 1f) pan = Offset.Zero }
    fun saveCam(block: (CameraConfig) -> CameraConfig) = app.cameras.update(cam.id, block)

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

    // Controls over the picture fade out in full screen; any touch brings them back for 4 s.
    var overlay by remember { mutableStateOf(true) }
    var touched by remember { mutableIntStateOf(0) }
    LaunchedEffect(landscape, overlay, touched, talk != null) {
        if (landscape && overlay && talk == null) { delay(4_000); overlay = false }
    }
    LaunchedEffect(landscape) { overlay = true }

    // Picture-in-picture: just the picture.
    if (pip.active) {
        VideoStage(player, cam, 1f, Offset.Zero, { _, _ -> }, {}, onTexture = { texture = it }, Modifier.fillMaxSize())
        return
    }

    // The picture, with everything drawn on top of it. Used by both layouts.
    @Composable
    fun Stage(modifier: Modifier, full: Boolean) {
        Box(modifier.background(Color.Black)) {
            if (player.listenOnly) ListeningView(cam.name)
            else VideoStage(player, cam, zoom, pan, { z, p -> zoom = z; pan = p; touched++ },
                onTap = { if (full) { overlay = !overlay; touched++ } }, onTexture = { texture = it }, Modifier.fillMaxSize())

            if (status == LiveStatus.RECONNECTING || status == LiveStatus.CONNECTING || (status == LiveStatus.IDLE && liveError != null)) {
                StatusNote(
                    if (status == LiveStatus.CONNECTING) "Connecting to ${cam.name}…" else liveError ?: "Reconnecting…",
                    Modifier.align(Alignment.Center),
                )
            }
            AnimatedVisibility(overlay || !full, Modifier.matchParentSize(), enter = fadeIn(), exit = fadeOut()) {
                Box(Modifier.fillMaxSize()) {
                    TopOverlay(cam, status, recStatus, full, onBack = { if (full) setFullscreen(false) else onBack() })
                    Row(
                        Modifier.align(if (full) Alignment.TopEnd else Alignment.BottomEnd)
                            .then(if (full) Modifier.padding(top = 52.dp) else Modifier).padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        GlassButton(if (player.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            if (player.muted) "Unmute" else "Mute", active = player.muted) { player.mute(!player.muted); touched++ }
                        if (!player.listenOnly) Box {
                            var menu by remember { mutableStateOf(false) }
                            GlassButton(Icons.Default.AspectRatio, "Fit and shape") { menu = true; touched++ }
                            FitMenu(menu, cam.fit, cam.ratio, full, { menu = false },
                                onFit = { f -> saveCam { it.copy(fit = f) } }, onRatio = { r -> saveCam { it.copy(ratio = r) } })
                        }
                        GlassButton(if (full) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                            if (full) "Exit full screen" else "Full screen") { setFullscreen(!full) }
                    }
                    if (zoom > 1.01f && !player.listenOnly) {
                        Pill("%.1f×  ·  double-tap to reset".format(zoom), Accent, dot = false,
                            modifier = Modifier.align(if (full) Alignment.TopCenter else Alignment.BottomStart)
                                .padding(top = if (full) 60.dp else 0.dp).padding(12.dp))
                    }
                }
            }
        }
    }

    if (landscape) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Stage(Modifier.fillMaxSize(), full = true)
            AnimatedVisibility(overlay, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
                Row(
                    Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))))
                        .padding(horizontal = 28.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    // Left: the dock. Right: pan/tilt and zoom, so both thumbs have a job.
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        GlassButton(Icons.Default.CameraAlt, "Snapshot", size = 48.dp, enabled = !player.listenOnly) { snapshot(); touched++ }
                        GlassButton(Icons.Default.Headphones, "Listen only", size = 48.dp, active = player.listenOnly) { player.listen(!player.listenOnly); touched++ }
                        TalkButton(talk != null, talkLevel, settings.holdToTalk, caps.talk, ::talkPressed, ::stopTalk, size = 64.dp, showLabel = false)
                        GlassButton(Icons.Default.FiberManualRecord, if (cam.recording) "Stop recording" else "Record", size = 48.dp,
                            active = cam.recording, tint = Danger) { toggleRecord(); touched++ }
                    }
                    Spacer(Modifier.weight(1f))
                    if (caps.panTilt) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            ZoomButtons(caps.opticalZoom, onOptical = controls::zoom, onDigital = ::zoomBy, vertical = true)
                            PtzPad(onMove = { controls.ptz(it, settings.ptzSpeed); touched++ }, size = 132.dp, modifier = Modifier.alpha(0.92f))
                        }
                    } else ZoomButtons(caps.opticalZoom, onOptical = controls::zoom, onDigital = ::zoomBy, vertical = true)
                }
            }
        }
        if (sheet) CameraSheet(cam, controls, { sheet = false }, { sheet = false; onEdit() }, ::saveCam, player)
        return
    }

    // ---- portrait ----
    Column(Modifier.fillMaxSize().background(Bg)) {
        val maxStage = LocalConfiguration.current.screenHeightDp.dp * 0.58f
        val aspect = (cam.ratio.value ?: player.aspect).coerceIn(0.5f, 2.6f)
        BoxWithConstraints(Modifier.fillMaxWidth().background(Color.Black).statusBarsPadding()) {
            // As wide as the screen, unless that would make a tall shape take over the page.
            val h = minOf(maxWidth / aspect, maxStage)
            Stage(Modifier.fillMaxWidth().height(h), full = false)
        }
        // Middle: pan, tilt and zoom, centred in whatever room the picture leaves.
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Card {
                Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (caps.panTilt) "Pan & tilt" else "Zoom", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text(if (caps.panTilt) "Drag the pad" else "Pinch the picture too", color = TextDim, fontSize = 12.sp)
                }
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = if (caps.panTilt) Arrangement.SpaceEvenly else Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (caps.panTilt) PtzPad(onMove = { controls.ptz(it, settings.ptzSpeed) }, size = 164.dp)
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            ZoomButtons(caps.opticalZoom, onOptical = controls::zoom, onDigital = ::zoomBy)
                            Spacer(Modifier.height(4.dp))
                            Text(if (caps.opticalZoom) "Lens zoom · hold" else "Zoom", color = TextDim, fontSize = 11.sp)
                        }
                        if (caps.presets) Presets(controls::gotoPreset) { n -> controls.savePreset(n) { Toast.makeText(ctx, "Saved as position $n", Toast.LENGTH_SHORT).show() } }
                    }
                }
            }
        }
        // Bottom: the dock, under your thumb. Talk is raised in the middle.
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(Surface1)
                .navigationBarsPadding().padding(top = 14.dp, bottom = 12.dp),
        ) {
            if (cam.recording) RecordLine(recStatus)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
                RoundButton(Icons.Default.CameraAlt, "Snapshot", ::snapshot, size = 50.dp, enabled = !player.listenOnly)
                RoundButton(Icons.Default.Headphones, if (player.listenOnly) "Listening" else "Listen", { player.listen(!player.listenOnly) },
                    size = 50.dp, active = player.listenOnly)
                TalkButton(talk != null, talkLevel, settings.holdToTalk, caps.talk, ::talkPressed, ::stopTalk)
                RoundButton(Icons.Default.FiberManualRecord, if (cam.recording) "Recording" else "Record", ::toggleRecord,
                    size = 50.dp, active = cam.recording, tint = Danger)
                RoundButton(Icons.Default.Tune, "Camera", { controls.loadCameraSettings(); sheet = true }, size = 50.dp)
            }
        }
    }

    if (sheet) CameraSheet(cam, controls, { sheet = false }, { sheet = false; onEdit() }, ::saveCam, player)
}

/**
 * The video inside its window, sized by the camera's fit setting, with pinch to zoom, drag to pan
 * when zoomed, and double-tap to zoom in or out.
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
        fun clampPan(z: Float, p: Offset): Offset {
            val maxX = maxOf(0f, (w * z - boxW) / 2); val maxY = maxOf(0f, (h * z - boxH) / 2)
            return Offset(p.x.coerceIn(-maxX, maxX), p.y.coerceIn(-maxY, maxY))
        }
        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, by, z, _ ->
                        val nz = (zoomNow * z).coerceIn(1f, 6f)
                        onZoom(nz, clampPan(nz, panNow + by))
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
                    scaleX = zoom; scaleY = zoom; translationX = pan.x; translationY = pan.y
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
        onRelease = { player.attach(null) },
    )
}

/** Back button, camera name and status pills along the top of the picture. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.TopOverlay(cam: CameraConfig, status: LiveStatus, rec: RecStatus?, full: Boolean, onBack: () -> Unit) {
    Row(
        Modifier.align(Alignment.TopStart).fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent)))
            .padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, if (full) "Exit full screen" else "Back", tint = Color.White) }
        Column(Modifier.weight(1f)) {
            Text(cam.name, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            if (cam.model.isNotBlank()) Text(cam.model, color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, maxLines = 1)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (rec?.motion == true) Pill("MOTION", Talk)
            if (cam.recording) Pill(if (rec?.writing == true) "REC" else "ARMED", if (rec?.writing == true) Danger else TextDim)
            when (status) {
                LiveStatus.LIVE -> Pill("LIVE", Accent)
                LiveStatus.RECONNECTING -> Pill("RETRYING", Danger)
                else -> {}
            }
        }
    }
}

/** A round, see-through button for use on top of the picture. */
@Composable
private fun GlassButton(icon: ImageVector, label: String, size: Dp = 38.dp, active: Boolean = false, tint: Color = Accent, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape).background(if (active) tint else Color.Black.copy(alpha = 0.45f))
            .border(1.dp, Color.White.copy(alpha = if (active) 0f else 0.15f), CircleShape)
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
@Composable
private fun RecordLine(rec: RecStatus?) {
    val (text, color) = when {
        rec == null || rec.state == RecStatus.State.CONNECTING -> "Recorder connecting…" to TextDim
        rec.state == RecStatus.State.ERROR -> (rec.message ?: "Recorder can't reach the camera") to Danger
        rec.writing -> "Recording a motion clip" to Danger
        else -> "Waiting for motion. Clips loop to your set length." to TextDim
    }
    Text(text, color = color, fontSize = 13.sp, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * The big Talk button. Tap to start and again to stop, or (with "Hold to talk") hold it down
 * like a walkie-talkie. A ring around it follows your voice level.
 */
@Composable
private fun TalkButton(
    on: Boolean, level: Float, hold: Boolean, supported: Boolean,
    start: () -> Unit, stop: () -> Unit, size: Dp = 76.dp, showLabel: Boolean = true,
) {
    val ring by animateFloatAsState(if (on) 1f + level * 0.5f else 1f, tween(90), label = "voice")
    // The hold gesture outlives recompositions, so it reads the latest callbacks through these.
    val onStart by androidx.compose.runtime.rememberUpdatedState(start)
    val onStop by androidx.compose.runtime.rememberUpdatedState(stop)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.Center) {
            if (on) Box(Modifier.size(size).scale(ring).clip(CircleShape).background(Talk.copy(alpha = 0.25f)))
            Box(
                Modifier.size(size).clip(CircleShape).background(if (on) Talk else Surface2).border(1.dp, if (on) Talk else Line, CircleShape)
                    .then(
                        if (!supported) Modifier
                        else if (hold) Modifier.pointerInput(Unit) {
                            awaitEachGesture { awaitFirstDown(); onStart(); waitForUpOrCancellation(); onStop() }
                        } else Modifier.clickable { if (on) stop() else start() },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Mic, "Talk", tint = when { !supported -> TextDim.copy(alpha = 0.4f); on -> Color.Black; else -> TextMain },
                    modifier = Modifier.size(size * 0.42f))
            }
        }
        if (showLabel) {
            Spacer(Modifier.height(6.dp))
            Text(when { !supported -> "No talk"; on -> if (hold) "Talking…" else "Tap to stop"; hold -> "Hold to talk"; else -> "Talk" },
                color = if (on) Talk else TextDim, fontSize = 12.sp)
        }
    }
}

/**
 * Zoom + and −. With a zoom lens they drive the lens while held; otherwise each tap zooms the
 * picture in or out digitally (the IP4M-1041B has a fixed lens).
 */
@Composable
private fun ZoomButtons(optical: Boolean, onOptical: (Boolean?) -> Unit, onDigital: (Float) -> Unit, vertical: Boolean = false) {
    val shape = CircleShape
    val buttons = @Composable {
        // In a vertical stack + goes on top.
        for ((icon, tele) in if (vertical) listOf(Icons.Default.Add to true, Icons.Default.Remove to false) else listOf(Icons.Default.Remove to false, Icons.Default.Add to true)) {
            Box(
                Modifier.size(if (vertical) 48.dp else 54.dp, if (vertical) 48.dp else 44.dp).then(
                    if (optical) Modifier.pointerInput(Unit) { awaitEachGesture { awaitFirstDown(); onOptical(tele); waitForUpOrCancellation(); onOptical(null) } }
                    else Modifier.clickable { onDigital(if (tele) 1.5f else 1 / 1.5f) },
                ),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, if (tele) "Zoom in" else "Zoom out", tint = if (vertical) Color.White else TextMain) }
        }
    }
    val m = Modifier.clip(shape).background(if (vertical) Color.Black.copy(alpha = 0.45f) else Surface2)
        .border(1.dp, if (vertical) Color.White.copy(alpha = 0.15f) else Line, shape)
    if (vertical) Column(m) { buttons() } else Row(m) { buttons() }
}

/** Saved positions 1 to 4. Tap to go there, long-press to save the current view. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Presets(go: (Int) -> Unit, save: (Int) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (n in 1..4) {
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(Surface2).border(1.dp, Line, CircleShape)
                        .combinedClickable(onClick = { go(n) }, onLongClick = { save(n) }),
                    contentAlignment = Alignment.Center,
                ) { Text("$n", color = TextMain, fontWeight = FontWeight.Medium) }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text("Positions · hold to save", color = TextDim, fontSize = 11.sp)
    }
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

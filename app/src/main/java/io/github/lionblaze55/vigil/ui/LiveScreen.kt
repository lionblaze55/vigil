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
import android.os.Build
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.lionblaze55.vigil.VigilApp
import io.github.lionblaze55.vigil.camera.driverFor
import io.github.lionblaze55.vigil.data.AppSettings
import io.github.lionblaze55.vigil.data.BackgroundMode
import io.github.lionblaze55.vigil.data.CameraConfig
import io.github.lionblaze55.vigil.data.ViewRatio
import io.github.lionblaze55.vigil.live.LiveState
import io.github.lionblaze55.vigil.live.LiveStatus
import io.github.lionblaze55.vigil.log.AppLog
import io.github.lionblaze55.vigil.record.RecorderService
import io.github.lionblaze55.vigil.record.RecorderState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Picture-in-picture state, shared with MainActivity (which owns entering PiP). */
class PipState {
    /** Leaving the app should open PiP (watching, and the setting says so). */
    var allowed by mutableStateOf(false)

    /** The activity is in PiP right now: draw the video only. */
    var active by mutableStateOf(false)
    var aspect by mutableFloatStateOf(16f / 9f)
}

/**
 * The live screen for [camIn]. This function puts the parts together and draws them. The parts:
 *   PlayWhileOpen, KeepPictureShowing   the stream and its picture (LivePlayback.kt)
 *   TalkControl                         two-way talk
 *   PictureZoom                         digital zoom
 *   FullScreen                          landscape and the system bars
 *   CameraControls                      everything sent to the camera (move, night vision...)
 */
@Composable
fun LiveScreen(
    camIn: CameraConfig,
    player: LivePlayer,
    pip: PipState,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    moveOpen: Boolean = false,
) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as VigilApp
    val settings = app.settings.app
    val background by settings.background.asState()
    val keepScreenOn by settings.keepScreenOn.asState()
    // Always the saved version, so fit, shape and record changes show up immediately.
    val cam = app.cameras.cameras.collectAsState().value.firstOrNull { it.id == camIn.id } ?: camIn
    val status by LiveState.status.collectAsState()
    var texture by remember { mutableStateOf<TextureView?>(null) }

    pip.allowed = !player.listenOnly && background == BackgroundMode.PIP
    pip.aspect = cam.ratio.value ?: player.aspect
    PlayWhileOpen(cam, player, pip, background, keepScreenOn)
    // Screenshot tests show a still picture, so there's never a video frame to wait for.
    KeepPictureShowing(player, texture, status, pip.active, enabled = previewFrame(cam.id) == null)

    var sheet by remember { mutableStateOf(false) }
    val controls = rememberCameraControls(cam, settingsShown = sheet)
    val talk = rememberTalkControl(player)
    val zoom = rememberPictureZoom(cam.id, app.views)
    val fullScreen = rememberFullScreen(pip.active)
    val overlay = rememberOverlay(fades = fullScreen.on && !talk.talking, landscape = fullScreen.on)

    if (pip.active) {
        VideoStage(player, cam, remember { PictureZoom() }, {}, {}, onTexture = { texture = it }, Modifier.fillMaxSize())
        return
    }

    // These two live here, not in LiveOverlay, because the overlay forgets everything each time it
    // hides. The microphone question can still be open at that moment.
    var movePanel by remember { mutableStateOf(moveOpen) }
    val startTalk = rememberMicPermission(
        allowed = {
            talk.start(controls.driver, settings.talkGain.value, settings.muteWhileTalking.value) { controls.error.value = it }
        },
        denied = { controls.error.value = "Talk needs the microphone permission" },
    )
    val parts = LiveParts(cam, player, controls, talk, zoom, fullScreen, overlay, settings) { change ->
        app.cameras.update(cam.id, change)
    }

    // One layout for both orientations: the picture fills the screen, the controls float on it.
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(videoWindow(cam.ratio, player.aspect, fullScreen.on)) {
            if (player.listenOnly) {
                ListeningView(cam.name)
            } else {
                VideoStage(player, cam, zoom, overlay::touched, overlay::toggle, onTexture = { texture = it }, Modifier.fillMaxSize())
            }
        }
        if (player.listenOnly) {
            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { overlay.toggle() } })
        }
        ConnectionNote(status, cam.name, Modifier.align(Alignment.Center))
        if (zoom.zoomed && !player.listenOnly) {
            Pill(
                "%.1f×  ·  double-tap to reset".format(zoom.zoom),
                Accent,
                dot = false,
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 72.dp),
            )
        }

        AnimatedVisibility(overlay.shown, Modifier.fillMaxSize(), enter = fadeIn(), exit = fadeOut()) {
            LiveOverlay(
                parts,
                status,
                movePanel,
                onMovePanel = { movePanel = !movePanel },
                onTalk = startTalk,
                onBack = onBack,
                onSettings = {
                    controls.loadCameraSettings()
                    sheet = true
                },
                onSnapshot = { texture?.let { saveSnapshot(ctx, it, cam.name) } },
            )
        }
    }

    if (sheet) {
        CameraSheet(
            cam,
            controls,
            onDismiss = { sheet = false },
            onEdit = {
                sheet = false
                onEdit()
            },
            save = parts.saveCam,
            player = player,
        )
    }
}

/** The parts of the live screen, bundled so they can be handed to the functions below in one go. */
private class LiveParts(
    val cam: CameraConfig,
    val player: LivePlayer,
    val controls: CameraControls,
    val talk: TalkControl,
    val zoom: PictureZoom,
    val fullScreen: FullScreen,
    val overlay: Overlay,
    val settings: AppSettings,
    /** Changes something about the camera and saves it, like `saveCam { it.copy(fit = fit) }`. */
    val saveCam: ((CameraConfig) -> CameraConfig) -> Unit,
)

/** Everything that floats over the picture: the top bar, the control strip and the move panel. */
@Composable
private fun LiveOverlay(
    parts: LiveParts,
    status: LiveStatus,
    movePanel: Boolean,
    onMovePanel: () -> Unit,
    onTalk: () -> Unit,
    onBack: () -> Unit,
    onSettings: () -> Unit,
    onSnapshot: () -> Unit,
) {
    val cam = parts.cam
    val player = parts.player
    val caps = parts.controls.driver.caps
    val landscape = parts.fullScreen.on
    val touched = parts.overlay::touched
    val recorder = RecorderState.all.collectAsState().value[cam.id]

    Box(Modifier.fillMaxSize()) {
        TopBar(
            cam,
            status,
            recorder,
            landscape,
            Modifier.align(Alignment.TopCenter),
            onBack = { if (landscape) parts.fullScreen.set(false) else onBack() },
        ) {
            GlassButton(
                if (player.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                if (player.muted) "Unmute" else "Mute",
                active = player.muted,
            ) {
                player.mute(!player.muted)
                touched()
            }
            if (!player.listenOnly) FitButton(parts)
            GlassButton(Icons.Default.Tune, "Camera settings", onClick = onSettings)
            GlassButton(
                if (landscape) Icons.Default.FullscreenExit else Icons.Default.ScreenRotation,
                if (landscape) "Back to portrait" else "Landscape",
            ) { parts.fullScreen.set(!landscape) }
        }

        val move = @Composable { LiveMovePanel(parts) }
        // In landscape the panel sits at the right edge, under your right thumb, so it doesn't
        // cover the middle of the picture. In portrait it's above the control strip.
        if (landscape) {
            AnimatedVisibility(
                movePanel,
                Modifier.align(Alignment.CenterEnd).navigationBarsPadding().padding(end = 16.dp, top = 40.dp),
                enter = fadeIn(),
                exit = fadeOut(),
            ) { move() }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))))
                .navigationBarsPadding().padding(start = 12.dp, end = 12.dp, top = 28.dp, bottom = 12.dp),
            horizontalAlignment = if (landscape) Alignment.Start else Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!landscape) AnimatedVisibility(movePanel, enter = fadeIn(), exit = fadeOut()) { move() }
            ControlStrip(if (landscape) Modifier.width(400.dp) else Modifier.fillMaxWidth()) {
                StripButton(Icons.Default.CameraAlt, "Snapshot", enabled = !player.listenOnly) {
                    onSnapshot()
                    touched()
                }
                StripButton(
                    Icons.Default.Headphones,
                    if (player.listenOnly) "Listening" else "Listen",
                    active = player.listenOnly,
                ) {
                    player.listen(!player.listenOnly)
                    touched()
                }
                LiveTalkButton(parts, onTalk)
                RecordButton(parts)
                StripButton(
                    if (caps.panTilt) Icons.Default.OpenWith else Icons.Default.ZoomIn,
                    if (caps.panTilt) "Move" else "Zoom",
                    active = movePanel,
                ) {
                    onMovePanel()
                    touched()
                }
            }
        }
    }
}

/** The move panel, connected to the camera's motor, its lens and the digital zoom. */
@Composable
private fun LiveMovePanel(parts: LiveParts) {
    val ctx = LocalContext.current
    val controls = parts.controls
    val caps = controls.driver.caps
    val touched = parts.overlay::touched
    MovePanel(
        caps.panTilt,
        caps.opticalZoom,
        caps.presets,
        compact = parts.fullScreen.on,
        onPtz = {
            controls.ptz(it, parts.settings.ptzSpeed.value)
            touched()
        },
        onOptical = {
            controls.zoom(it)
            touched()
        },
        onDigital = {
            parts.zoom.zoomBy(it)
            touched()
        },
        onPreset = {
            controls.gotoPreset(it)
            touched()
        },
        onSavePreset = { n ->
            controls.savePreset(n) { Toast.makeText(ctx, "Saved as position $n", Toast.LENGTH_SHORT).show() }
        },
    )
}

/** The Talk button, with your voice level and whether the camera is ready for it. */
@Composable
private fun LiveTalkButton(parts: LiveParts, start: () -> Unit) {
    val talk = parts.talk
    val silence = remember { MutableStateFlow(0f) }
    val notReady = remember { MutableStateFlow(false) }
    val level by (talk.session?.level ?: silence).collectAsState()
    val ready by (talk.session?.ready ?: notReady).collectAsState()
    val supported = parts.controls.driver.caps.talk
    val hold by parts.settings.holdToTalk.asState()
    TalkButton(talk.talking, ready, level, hold, supported, start, talk::stop)
}

/** Switches motion recording on or off for this camera. */
@Composable
private fun RecordButton(parts: LiveParts) {
    val ctx = LocalContext.current
    val cam = parts.cam
    // Recording works without this permission; you just wouldn't see its notification.
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    StripButton(
        Icons.Default.FiberManualRecord,
        if (cam.recording) "Recording" else "Record",
        active = cam.recording,
        tint = Danger,
    ) {
        if (Build.VERSION.SDK_INT >= 33 && !cam.recording) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        parts.saveCam { it.copy(recording = !it.recording) }
        RecorderService.sync(ctx)
        parts.overlay.touched()
    }
}

/** The fit and shape button with its menu. */
@Composable
private fun FitButton(parts: LiveParts) {
    Box {
        var menu by remember { mutableStateOf(false) }
        GlassButton(Icons.Default.AspectRatio, "Fit and shape") {
            menu = true
            parts.overlay.touched()
        }
        FitMenu(
            menu,
            parts.cam.fit,
            parts.cam.ratio,
            full = parts.fullScreen.on,
            onDismiss = { menu = false },
            onFit = { fit -> parts.saveCam { it.copy(fit = fit) } },
            onRatio = { ratio -> parts.saveCam { it.copy(ratio = ratio) } },
        )
    }
}

/** "Connecting to Nursery…", or what went wrong while it keeps trying. */
@Composable
private fun ConnectionNote(status: LiveStatus, name: String, modifier: Modifier) {
    val error by LiveState.error.collectAsState()
    when {
        status == LiveStatus.CONNECTING -> StatusNote("Connecting to $name…", modifier)
        status == LiveStatus.RECONNECTING -> StatusNote(error ?: "Reconnecting…", modifier)
        status == LiveStatus.IDLE && error != null -> StatusNote(error.orEmpty(), modifier)
    }
}

/** The video window: the whole screen, or a fixed shape below the top bar (portrait only). */
private fun videoWindow(ratio: ViewRatio, cameraAspect: Float, landscape: Boolean): Modifier {
    val shape = if (ratio == ViewRatio.AUTO) cameraAspect else ratio.value
    if (landscape || shape == null) return Modifier.fillMaxSize()
    return Modifier.fillMaxWidth().statusBarsPadding().padding(top = 104.dp).aspectRatio(shape.coerceIn(0.5f, 2.6f))
}

/** Whether the controls are showing. Tapping the picture hides them or brings them back. */
private class Overlay {
    var shown by mutableStateOf(true)
    var touches by mutableIntStateOf(0)
        private set

    /** A control was used: restart the fade timer. */
    fun touched() {
        touches++
    }

    fun toggle() {
        shown = !shown
        touches++
    }
}

/** An [Overlay] that hides itself after 4 seconds without a touch while [fades] is true. */
@Composable
private fun rememberOverlay(fades: Boolean, landscape: Boolean): Overlay {
    val overlay = remember { Overlay() }
    LaunchedEffect(fades, overlay.shown, overlay.touches) {
        if (fades && overlay.shown) {
            delay(4_000)
            overlay.shown = false
        }
    }
    LaunchedEffect(landscape) { overlay.shown = true }
    return overlay
}

/** The controls for [cam]'s driver, with their errors shown as short messages. */
@Composable
private fun rememberCameraControls(cam: CameraConfig, settingsShown: Boolean): CameraControls {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val controls = remember(cam.id, cam.host, cam.user, cam.password, cam.mainUrl, cam.talkPath) {
        CameraControls(driverFor(cam), scope)
    }
    // Probe each new driver once, so what's offered (like optical zoom) matches this exact model.
    // Changing Talk through makes a new driver with the camera sheet still open: refill its values.
    LaunchedEffect(controls) {
        withContext(Dispatchers.IO) {
            runCatching { controls.driver.probe() }
                .onSuccess { AppLog.i("Camera", "${cam.name}: ${it.model.ifBlank { "unknown model" }}, ${it.caps}") }
                .onFailure { AppLog.w("Camera", "${cam.name}: probe failed", it) }
        }
        if (settingsShown) controls.loadCameraSettings()
    }
    val error by controls.error.collectAsState()
    LaunchedEffect(error) {
        val message = error ?: return@LaunchedEffect
        Toast.makeText(ctx, message, Toast.LENGTH_SHORT).show()
        controls.error.value = null
    }
    return controls
}

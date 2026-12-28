/*
 * The controls that float over the picture on the live screen: top bar, control strip, Talk button,
 * move panel and the fit menu. They only draw and report taps; LiveScreen decides what happens.
 */
package io.github.lionblaze55.vigil.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lionblaze55.vigil.camera.PtzDir
import io.github.lionblaze55.vigil.data.CameraConfig
import io.github.lionblaze55.vigil.data.VideoFit
import io.github.lionblaze55.vigil.data.ViewRatio
import io.github.lionblaze55.vigil.live.LiveStatus
import io.github.lionblaze55.vigil.record.RecStatus

/**
 * The top bar over the picture: back, the camera's name with its status pills underneath, and
 * the [actions] (round see-through buttons) on the right.
 */
@Composable
fun TopBar(
    cam: CameraConfig,
    status: LiveStatus,
    rec: RecStatus?,
    landscape: Boolean,
    modifier: Modifier,
    onBack: () -> Unit,
    actions: @Composable () -> Unit
) {
    Column(
        modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent)))
            .statusBarsPadding().padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 22.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, if (landscape) "Back to portrait" else "Back", tint = Color.White)
            }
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
            if (cam.recording) {
                when {
                    rec?.state == RecStatus.State.ERROR -> Pill("REC OFFLINE", Danger)
                    rec?.writing == true -> Pill("REC", Danger)
                    else -> Pill("ARMED", TextDim)
                }
            }
            if (rec?.motion == true) Pill("MOTION", Talk)
        }
    }
}

/** The see-through rounded bar along the bottom that holds the main buttons. */
@Composable
fun ControlStrip(modifier: Modifier, content: @Composable () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(30.dp)).background(Glass).border(1.dp, GlassLine, RoundedCornerShape(30.dp))
            .padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) { content() }
}

/** A button in the control strip: icon with a small label under it. */
@Composable
fun StripButton(
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    tint: Color = Accent,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Column(
        Modifier.width(62.dp).clip(RoundedCornerShape(16.dp)).clickable(enabled = enabled, onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(if (active) tint else Color.Transparent),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                label,
                tint = when {
                    !enabled -> Color.White.copy(alpha = 0.3f)
                    active -> OnAccent
                    else -> Color.White
                },
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.height(3.dp))
        Text(
            label,
            color = if (enabled) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.3f),
            fontSize = 11.sp,
            maxLines = 1
        )
    }
}

/**
 * Pan/tilt, zoom and saved positions in one see-through panel, opened from Move. Cameras without
 * a motor just get the zoom buttons.
 */
@Composable
fun MovePanel(
    panTilt: Boolean,
    optical: Boolean,
    presets: Boolean,
    compact: Boolean,
    onPtz: (PtzDir?) -> Unit,
    onOptical: (Boolean?) -> Unit,
    onDigital: (Float) -> Unit,
    onPreset: (Int) -> Unit,
    onSavePreset: (Int) -> Unit
) {
    Row(
        Modifier.clip(RoundedCornerShape(26.dp)).background(Glass).border(1.dp, GlassLine, RoundedCornerShape(26.dp)).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically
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

/** A round see-through button for on top of the picture. [active] shows it as switched on. */
@Composable
fun GlassButton(
    icon: ImageVector,
    label: String,
    size: Dp = 38.dp,
    active: Boolean = false,
    tint: Color = Accent,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        Modifier.size(size).clip(CircleShape).background(if (active) tint else Glass)
            .border(1.dp, if (active) tint else GlassLine, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            label,
            tint = when {
                !enabled -> Color.White.copy(alpha = 0.35f)
                active -> OnAccent
                else -> Color.White
            },
            modifier = Modifier.size(size * 0.5f)
        )
    }
}

/** The fit and shape menu behind the ▭ button. Shape is hidden in full screen, where the screen is the window. */
@Composable
fun FitMenu(
    open: Boolean,
    fit: VideoFit,
    ratio: ViewRatio,
    full: Boolean,
    onDismiss: () -> Unit,
    onFit: (VideoFit) -> Unit,
    onRatio: (ViewRatio) -> Unit
) {
    DropdownMenu(open, onDismiss, Modifier.background(Surface2)) {
        Text(
            "FIT",
            color = TextDim,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
        VideoFit.entries.forEach { f -> CheckItem(f.label, f == fit) { onFit(f) } }
        if (!full) {
            Text(
                "SHAPE",
                color = TextDim,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
            ViewRatio.entries.forEach { r -> CheckItem(r.label, r == ratio) { onRatio(r) } }
        }
    }
}

@Composable
private fun CheckItem(label: String, on: Boolean, onClick: () -> Unit) = DropdownMenuItem(
    text = { Text(label, color = if (on) Accent else TextMain) },
    trailingIcon = { if (on) Icon(Icons.Default.Check, null, tint = Accent) },
    onClick = onClick
)

/** A small dark note in the middle of the picture: connecting, reconnecting, errors. */
@Composable
fun StatusNote(text: String, modifier: Modifier) {
    Text(
        text,
        color = Color.White,
        textAlign = TextAlign.Center,
        fontSize = 13.sp,
        modifier = modifier.padding(24.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = 14.dp, vertical = 8.dp)
    )
}

/**
 * The Talk button, raised in the middle of the control strip. Tap to start and again to stop,
 * or (with "Hold to talk") hold it down like a walkie-talkie. A ring follows your voice level.
 * Until [ready] the camera is still being connected, so wait for the label before speaking.
 */
@Composable
fun TalkButton(
    on: Boolean,
    ready: Boolean,
    level: Float,
    hold: Boolean,
    supported: Boolean,
    start: () -> Unit,
    stop: () -> Unit,
    size: Dp = 60.dp
) {
    val ring by animateFloatAsState(if (on) 1f + level * 0.5f else 1f, tween(90), label = "voice")
    // The hold gesture outlives recompositions, so it reads the latest callbacks through these.
    val onStart by rememberUpdatedState(start)
    val onStop by rememberUpdatedState(stop)
    Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.Center) {
            if (on) Box(Modifier.size(size).scale(ring).clip(CircleShape).background(Talk.copy(alpha = 0.3f)))
            Box(
                Modifier.size(
                    size
                ).clip(CircleShape).background(if (on) Talk else Color.White.copy(alpha = if (supported) 0.16f else 0.06f))
                    .border(1.dp, if (on) Talk else Color.White.copy(alpha = 0.25f), CircleShape)
                    .then(
                        if (!supported) {
                            Modifier
                        } else if (hold) {
                            Modifier.pointerInput(Unit) {
                                awaitEachGesture {
                                    // Until the finger lifts, even if it slides off the button.
                                    awaitFirstDown()
                                    onStart()
                                    try {
                                        do {
                                            val e = awaitPointerEvent()
                                            e.changes.forEach { it.consume() }
                                        } while (e.changes.any { it.pressed })
                                    } finally {
                                        onStop()
                                    }
                                }
                            }
                        } else {
                            Modifier.clickable { if (on) stop() else start() }
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Mic,
                    "Talk",
                    tint = when {
                        !supported -> Color.White.copy(alpha = 0.3f)
                        on -> Color.Black
                        else -> Color.White
                    },
                    modifier = Modifier.size(size * 0.45f)
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            when {
                !supported -> "No talk"
                on && !ready -> "Connecting…"
                on -> if (hold) "Talking…" else "Tap to stop"
                hold -> "Hold to talk"
                else -> "Talk"
            },
            color = if (on) Talk else Color.White.copy(alpha = 0.85f),
            fontSize = 11.sp,
            maxLines = 1
        )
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
                    if (optical) {
                        Modifier.pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown()
                                onOptical(tele)
                                waitForUpOrCancellation()
                                onOptical(null)
                            }
                        }
                    } else {
                        Modifier.clickable { onDigital(if (tele) 1.5f else 1 / 1.5f) }
                    }
                ),
                contentAlignment = Alignment.Center
            ) { Icon(icon, if (tele) "Zoom in" else "Zoom out", tint = Color.White) }
        }
    }
}

/** Saved positions 1 to 4, stacked. Tap to go there, long-press to save the current view. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Presets(go: (Int) -> Unit, save: (Int) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (n in 1..4) {
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.1f)).border(1.dp, GlassLine, CircleShape)
                    .combinedClickable(onClick = { go(n) }, onLongClick = { save(n) }),
                contentAlignment = Alignment.Center
            ) { Text("$n", color = Color.White, fontWeight = FontWeight.Medium, fontSize = 14.sp) }
        }
        Text("hold\nto save", color = Color.White.copy(alpha = 0.6f), fontSize = 9.sp, textAlign = TextAlign.Center, lineHeight = 10.sp)
    }
}

/** See-through fill and edge for everything floating over the picture. */
private val Glass = Color(0xB3101419)
private val GlassLine = Color.White.copy(alpha = 0.14f)

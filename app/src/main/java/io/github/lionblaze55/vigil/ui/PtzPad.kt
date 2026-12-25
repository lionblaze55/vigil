/*
 * The pan/tilt joystick. Put a finger anywhere on the pad and drag (or just press near an edge):
 * the camera moves toward that side in one of eight directions and stops when you let go.
 * The knob follows your finger so you can feel where you're pointing.
 */
package io.github.lionblaze55.vigil.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.lionblaze55.vigil.camera.PtzDir
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** [onMove] gets the new direction whenever it changes, and null when the finger lifts. */
@Composable
fun PtzPad(onMove: (PtzDir?) -> Unit, modifier: Modifier = Modifier, size: Dp = 176.dp) {
    val scope = rememberCoroutineScope()
    val knob = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var dir by remember { mutableStateOf<PtzDir?>(null) }

    Box(
        modifier.size(size).pointerInput(Unit) {
            val r = this.size.width / 2f
            val center = Offset(r, r)
            awaitEachGesture {
                val down = awaitFirstDown()
                var pos = down.position
                while (true) {
                    val v = pos - center
                    val len = hypot(v.x, v.y)
                    // Inside the dead zone near the centre nothing moves.
                    val next = if (len < r * 0.18f) null else directionOf(v)
                    if (next != dir) {
                        dir = next
                        onMove(next)
                    }
                    val clamped = if (len > r * 0.62f) v * (r * 0.62f / len) else v
                    scope.launch { knob.snapTo(clamped) }
                    val ev = awaitPointerEvent()
                    val change = ev.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    change.consume()
                    pos = change.position
                }
                if (dir != null) {
                    dir = null
                    onMove(null)
                }
                scope.launch { knob.animateTo(Offset.Zero, spring(dampingRatio = 0.6f)) }
            }
        }
    ) {
        Canvas(Modifier.size(size)) {
            val r = this.size.width / 2f
            val c = Offset(r, r)
            drawCircle(Surface2, r)
            drawCircle(Line, r, style = Stroke(1.dp.toPx()))
            drawCircle(Line.copy(alpha = 0.5f), r * 0.62f, style = Stroke(1.dp.toPx()))
            // Four chevrons; the active direction lights up.
            for (i in 0 until 4) {
                val lit = dir?.let { d -> chevronLit(d, i) } == true
                rotate(i * 90f, c) {
                    val p = Path().apply {
                        moveTo(c.x - r * 0.1f, r * 0.2f)
                        lineTo(c.x, r * 0.11f)
                        lineTo(c.x + r * 0.1f, r * 0.2f)
                    }
                    drawPath(p, if (lit) Accent else TextDim, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                }
            }
            val k = c + knob.value
            drawCircle(if (dir != null) Accent.copy(alpha = 0.25f) else Surface1, r * 0.3f, k)
            drawCircle(if (dir != null) Accent else TextDim.copy(alpha = 0.6f), r * 0.3f, k, style = Stroke(2.dp.toPx()))
        }
    }
}

/** One of the eight directions for a vector (screen y points down, so it's flipped). */
fun directionOf(v: Offset): PtzDir {
    val sector = (((atan2(-v.y, v.x) / (PI / 4)).roundToInt()) + 8) % 8
    return when (sector) {
        0 -> PtzDir.RIGHT
        1 -> PtzDir.UP_RIGHT
        2 -> PtzDir.UP
        3 -> PtzDir.UP_LEFT
        4 -> PtzDir.LEFT
        5 -> PtzDir.DOWN_LEFT
        6 -> PtzDir.DOWN
        else -> PtzDir.DOWN_RIGHT
    }
}

/** Chevron [i] (0 = up, 1 = right, 2 = down, 3 = left) is lit when [d] points that way. */
private fun chevronLit(d: PtzDir, i: Int) = when (i) {
    0 -> d.y > 0
    1 -> d.x > 0
    2 -> d.y < 0
    else -> d.x < 0
}

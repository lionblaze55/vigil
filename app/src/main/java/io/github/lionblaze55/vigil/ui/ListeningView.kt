/*
 * What the live screen shows in Listen mode, instead of the picture.
 */
package io.github.lionblaze55.vigil.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lionblaze55.vigil.live.LiveState
import kotlin.math.sin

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
                    drawCircle(
                        Accent.copy(alpha = 0.14f + lvl * 0.3f),
                        r * 0.34f * (1f + lvl * 0.45f + 0.03f * sin(phase * 6.283f)),
                        center
                    )
                }
                Icon(Icons.Default.Headphones, null, tint = Accent, modifier = Modifier.size(ringBox * 0.2f))
            }
            Text("Listening to $name", color = TextMain, style = MaterialTheme.typography.titleMedium)
            Text("Keeps playing with the screen off", color = TextDim, fontSize = 13.sp)
        }
    }
}

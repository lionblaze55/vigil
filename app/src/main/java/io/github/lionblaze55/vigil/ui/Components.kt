/*
 * Small building blocks shared by the screens: cards, round buttons, status pills and the rows
 * the Settings screen is made of.
 */
package io.github.lionblaze55.vigil.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** A rounded card on the page background. */
@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Surface1), content = content)
}

/** A section heading above a card, like "Recording". */
@Composable
fun SectionTitle(text: String) {
    Text(
        text.uppercase(),
        color = TextDim,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.padding(start = 8.dp, top = 20.dp, bottom = 8.dp)
    )
}

/** A round icon button with an optional label under it. [active] fills it with [tint]. */
@Composable
fun RoundButton(
    icon: ImageVector,
    label: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    active: Boolean = false,
    tint: Color = Accent,
    enabled: Boolean = true
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(size).clip(CircleShape)
                .background(if (active) tint else Surface2)
                .border(1.dp, if (active) tint else Line, CircleShape)
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                label,
                tint = when {
                    !enabled -> TextDim.copy(alpha = 0.4f)
                    active -> OnAccent
                    else -> TextMain
                },
                modifier = Modifier.size(size * 0.42f)
            )
        }
        if (label != null) {
            Spacer(Modifier.height(6.dp))
            Text(label, color = if (enabled) TextDim else TextDim.copy(alpha = 0.4f), fontSize = 12.sp)
        }
    }
}

/** A small rounded label, like "LIVE" or "REC". A [dot] adds a coloured dot in front. */
@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier, dot: Boolean = true, filled: Boolean = false) {
    Row(
        modifier.clip(CircleShape).background(if (filled) color.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (dot) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = if (filled) color else Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp)
    }
}

// ---- settings rows ----

/** A row with a title, an optional explanation and something on the right. */
@Composable
fun Row2(title: String, summary: String? = null, onClick: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = TextMain, style = MaterialTheme.typography.bodyLarge)
            if (summary != null) Text(summary, color = TextDim, style = MaterialTheme.typography.bodyMedium)
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

@Composable
fun SwitchRow(title: String, summary: String?, checked: Boolean, onChange: (Boolean) -> Unit) =
    Row2(title, summary, onClick = { onChange(!checked) }) {
        Switch(
            checked,
            onChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = Accent,
                checkedThumbColor = OnAccent,
                uncheckedTrackColor = Surface2,
                uncheckedBorderColor = Line,
                uncheckedThumbColor = TextDim
            )
        )
    }

/**
 * A slider for whole numbers. [format] turns the value into the text shown on the right, like
 * "60 min". The value is saved when you let go, not on every step.
 */
@Composable
fun SliderRow(
    title: String,
    summary: String?,
    value: Int,
    range: IntRange,
    step: Int = 1,
    format: (Int) -> String,
    onChange: (Int) -> Unit
) {
    var live by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = TextMain, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(format(snap(live, range, step)), color = Accent, style = MaterialTheme.typography.labelLarge)
        }
        if (summary != null) Text(summary, color = TextDim, style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = live,
            onValueChange = { live = it },
            onValueChangeFinished = { onChange(snap(live, range, step)) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent, inactiveTrackColor = Surface2)
        )
    }
}

private fun snap(v: Float, range: IntRange, step: Int) =
    (range.first + ((v - range.first) / step).roundToInt() * step).coerceIn(range.first, range.last)

/** A row that opens a menu of [options]; the current one is shown on the right. */
@Composable
fun <T> ChoiceRow(title: String, summary: String?, current: T, options: List<T>, label: (T) -> String, onChange: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row2(title, summary ?: label(current), onClick = { open = true })
        DropdownMenu(open, { open = false }, Modifier.background(Surface2)) {
            options.forEach { o ->
                DropdownMenuItem(text = {
                    Text(
                        label(o),
                        color = if (o ==
                            current
                        ) {
                            Accent
                        } else {
                            TextMain
                        }
                    )
                }, onClick = {
                    open = false
                    onChange(o)
                })
            }
        }
    }
}

/** A thin line between rows in a card. */
@Composable
fun Divider() = Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(1.dp).background(Line.copy(alpha = 0.6f)))

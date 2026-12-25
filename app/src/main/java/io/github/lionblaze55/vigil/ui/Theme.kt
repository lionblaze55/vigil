/*
 * Vigil's look: dark only, calm and low-glare for night checks on a sleeping room.
 * Every colour the app uses is defined here, so restyling means editing this one file.
 */
package io.github.lionblaze55.vigil.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Page background. */
val Bg = Color(0xFF0B0E13)

/** Cards and sheets. */
val Surface1 = Color(0xFF141922)

/** Raised things on cards: buttons, chips, fields. */
val Surface2 = Color(0xFF1C232E)

/** Hairlines and outlines. */
val Line = Color(0xFF283141)
val TextMain = Color(0xFFE8EDF4)
val TextDim = Color(0xFF8D97A8)

/** Vigil's mint: live, active, "all good". */
val Accent = Color(0xFF7BE0C3)
val OnAccent = Color(0xFF06231B)

/** Recording and errors. */
val Danger = Color(0xFFFF6464)

/** Talking (mic open). */
val Talk = Color(0xFFFFC46B)

private val scheme = darkColorScheme(
    primary = Accent, onPrimary = OnAccent,
    secondary = Accent, onSecondary = OnAccent,
    background = Bg, onBackground = TextMain,
    surface = Surface1, onSurface = TextMain,
    surfaceVariant = Surface2, onSurfaceVariant = TextDim,
    surfaceContainer = Surface1, surfaceContainerHigh = Surface2, surfaceContainerHighest = Surface2,
    surfaceContainerLow = Surface1, surfaceContainerLowest = Bg,
    outline = Line, outlineVariant = Line,
    error = Danger
)

private val type = Typography(
    headlineMedium = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.3.sp)
)

/** Material theme plus a light default text colour, so plain Text() is readable on the dark background. */
@Composable
fun VigilTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = scheme, typography = type) {
    CompositionLocalProvider(LocalContentColor provides TextMain, content = content)
}

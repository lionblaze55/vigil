/*
 * Settings › About › Open-source licences: the libraries Vigil is built on and their licences.
 * Apache 2.0 asks for its licence text to travel with the app, so the full text is bundled in
 * res/raw/apache_2_0.txt and shown here. Add a row to LIBRARIES when adding a dependency.
 */
package io.github.lionblaze55.vigil.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.lionblaze55.vigil.R

/** One library: what it is, who makes it, its licence and where to find it. */
private class Library(val name: String, val by: String, val license: String, val url: String)

private val LIBRARIES = listOf(
    Library("Vigil", "lionblaze55", "GPL-3.0", "https://github.com/lionblaze55/vigil/blob/main/LICENSE"),
    Library("Media3 (ExoPlayer, RTSP, Session)", "The Android Open Source Project", "Apache 2.0", "https://github.com/androidx/media"),
    Library(
        "Jetpack Compose and Material 3",
        "The Android Open Source Project",
        "Apache 2.0",
        "https://developer.android.com/jetpack/compose"
    ),
    Library("Material Icons", "Google", "Apache 2.0", "https://fonts.google.com/icons"),
    Library(
        "AndroidX Core, Activity and Lifecycle",
        "The Android Open Source Project",
        "Apache 2.0",
        "https://developer.android.com/jetpack/androidx"
    ),
    Library("Kotlin and kotlinx.coroutines", "JetBrains", "Apache 2.0", "https://github.com/Kotlin/kotlinx.coroutines"),
    Library("Guava (used by Media3)", "Google", "Apache 2.0", "https://github.com/google/guava")
)

/** The licences screen, as a full-screen dialog over Settings. */
@Composable
fun LicensesDialog(onClose: () -> Unit) {
    val ctx = LocalContext.current
    var showText by remember { mutableStateOf(false) }
    val apache = remember { ctx.resources.openRawResource(R.raw.apache_2_0).bufferedReader().use { it.readText() } }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextMain) }
                Text("Open-source licences", style = MaterialTheme.typography.titleLarge)
            }
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                Text(
                    "Vigil is free software, and it's built on these open-source libraries.",
                    color = TextDim,
                    modifier = Modifier.padding(start = 4.dp, bottom = 12.dp)
                )
                Card {
                    LIBRARIES.forEachIndexed { i, lib ->
                        if (i > 0) Divider()
                        Row2(lib.name, "${lib.by} · ${lib.license}", onClick = {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(lib.url)))
                        })
                    }
                }
                SectionTitle("Apache License 2.0")
                Card {
                    if (!showText) {
                        Row2("Show the full licence text", "The terms the Apache 2.0 libraries above are used under", onClick = {
                            showText =
                                true
                        })
                    } else {
                        Text(
                            apache,
                            color = TextDim,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            modifier = Modifier.padding(16.dp).clickable { showText = false }
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

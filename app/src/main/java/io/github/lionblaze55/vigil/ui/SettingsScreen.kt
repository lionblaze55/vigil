/*
 * Settings, in four groups: Live view, Talk, Recording (every knob of the motion loop) and
 * App updates, then About. Every value is saved the moment it changes.
 */
package io.github.lionblaze55.vigil.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.text.format.DateUtils
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lionblaze55.vigil.VigilApp
import io.github.lionblaze55.vigil.data.BackgroundMode
import io.github.lionblaze55.vigil.data.MotionSource
import io.github.lionblaze55.vigil.data.StartMode
import io.github.lionblaze55.vigil.data.StreamQuality
import io.github.lionblaze55.vigil.record.ClipLibrary
import io.github.lionblaze55.vigil.update.AppUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@SuppressLint("BatteryLife") // Asking to skip battery optimisation is the point: a sleeping recorder misses motion.
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as VigilApp
    val s by app.settings.app.collectAsState()
    val r by app.settings.rec.collectAsState()
    val scope = rememberCoroutineScope()
    var release by remember { mutableStateOf<AppUpdater.Release?>(null) }
    var checking by remember { mutableStateOf(false) }
    var licenses by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) } // bumps to refresh the "last checked" line
    val used by produceState(0L, r) { value = withContext(Dispatchers.IO) { ClipLibrary.totalBytes(ctx) } }
    val pm = ctx.getSystemService(PowerManager::class.java)
    var unrestricted by remember { mutableStateOf(pm.isIgnoringBatteryOptimizations(ctx.packageName)) }

    fun open(url: String) = ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextMain) }
            Text("Settings", style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp)) {
            SectionTitle("Start-up")
            Card {
                val cams by app.cameras.cameras.collectAsState()
                val choices = listOf("") + cams.map { it.id }
                ChoiceRow("Open on start", null, s.startCamera.takeIf { id -> cams.any { it.id == id } } ?: "", choices,
                    { id -> cams.firstOrNull { it.id == id }?.name ?: "Camera list" }) { v -> app.settings.updateApp { it.copy(startCamera = v) } }
                if (s.startCamera.isNotEmpty()) {
                    Divider()
                    ChoiceRow("Open it", null, s.startMode, StartMode.entries, { it.label }) { v -> app.settings.updateApp { it.copy(startMode = v) } }
                }
            }

            SectionTitle("Live view")
            Card {
                ChoiceRow("When you leave the app", null, s.background, BackgroundMode.entries, { it.label }) { v -> app.settings.updateApp { it.copy(background = v) } }
                Divider()
                SliderRow("Delay vs smoothness", "Lower is closer to real time; raise it if the picture stutters on weak Wi-Fi",
                    s.liveBufferMs, 200..3000, 100, { "${it} ms" }) { v -> app.settings.updateApp { it.copy(liveBufferMs = v) } }
                Divider()
                SwitchRow("Stream over TCP", "Most reliable. Turn off to try UDP, which can be faster on a strong network", s.rtspTcp) { v -> app.settings.updateApp { it.copy(rtspTcp = v) } }
                Divider()
                SwitchRow("Keep the screen on", "While watching", s.keepScreenOn) { v -> app.settings.updateApp { it.copy(keepScreenOn = v) } }
                Divider()
                SliderRow("Pan/tilt speed", null, s.ptzSpeed, 1..8, 1, { "$it" }) { v -> app.settings.updateApp { it.copy(ptzSpeed = v) } }
            }

            SectionTitle("Talk")
            Card {
                SwitchRow("Hold to talk", "Like a walkie-talkie. Off: tap once to start, again to stop", s.holdToTalk) { v -> app.settings.updateApp { it.copy(holdToTalk = v) } }
                Divider()
                SwitchRow("Mute the camera while talking", "Stops your own voice echoing back", s.muteWhileTalking) { v -> app.settings.updateApp { it.copy(muteWhileTalking = v) } }
                Divider()
                SliderRow("Voice volume", "How loud you come through the camera's speaker", (s.talkGain * 10).toInt(), 5..40, 1,
                    { "%.1f×".format(it / 10f) }) { v -> app.settings.updateApp { it.copy(talkGain = v / 10f) } }
            }

            SectionTitle("Recording")
            Card {
                SliderRow("Loop length", "Motion footage kept per camera. Once full, the oldest clips are overwritten",
                    r.loopMinutes, 10..720, 10, { minutes(it) }) { v -> app.settings.updateRec { it.copy(loopMinutes = v) } }
                Divider()
                SliderRow("Storage cap", "All cameras together. Using ${Formatter.formatShortFileSize(ctx, used)} now",
                    r.storageCapMb / 256, 0..80, 1, { if (it == 0) "No cap" else Formatter.formatShortFileSize(ctx, it * 256L * 1_048_576) }) { v ->
                    app.settings.updateRec { it.copy(storageCapMb = v * 256) }
                }
                Divider()
                ChoiceRow("Motion from", r.motionSource.blurb, r.motionSource, MotionSource.entries, { it.label }) { v -> app.settings.updateRec { it.copy(motionSource = v) } }
                if (r.motionSource == MotionSource.PHONE || r.motionSource == MotionSource.AUTO) {
                    Divider()
                    SliderRow("On-phone sensitivity", "Higher catches smaller movements (and more false alarms)",
                        r.sensitivity, 1..10, 1, { "$it" }) { v -> app.settings.updateRec { it.copy(sensitivity = v) } }
                }
                Divider()
                SliderRow("Before motion", "Seconds kept from before the movement started", r.preRollSec, 0..20, 1, { "${it} s" }) { v -> app.settings.updateRec { it.copy(preRollSec = v) } }
                Divider()
                SliderRow("After motion", "Keeps recording this long after things go still", r.postRollSec, 5..120, 5, { "${it} s" }) { v -> app.settings.updateRec { it.copy(postRollSec = v) } }
                Divider()
                SliderRow("Longest clip", "Long motion is split into clips of this length", r.maxClipMin, 1..30, 1, { "$it min" }) { v -> app.settings.updateRec { it.copy(maxClipMin = v) } }
                Divider()
                ChoiceRow("Recording quality", null, r.quality, StreamQuality.entries, { it.label }) { v -> app.settings.updateRec { it.copy(quality = v) } }
                Divider()
                SwitchRow("Record sound", null, r.audio) { v -> app.settings.updateRec { it.copy(audio = v) } }
                Divider()
                SwitchRow("Resume after restart", "Start recording again when the phone reboots", r.resumeAfterReboot) { v -> app.settings.updateRec { it.copy(resumeAfterReboot = v) } }
                Divider()
                Row2(
                    "Run without battery limits",
                    if (unrestricted) "On: Android won't pause the recorder" else "Recommended. Android may otherwise pause recording with the screen off",
                    onClick = if (unrestricted) null else ({
                        ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
                        unrestricted = pm.isIgnoringBatteryOptimizations(ctx.packageName)
                    }),
                )
            }

            SectionTitle("App updates")
            Card {
                SwitchRow("Check when the app opens", "At most every 6 hours, from GitHub releases", s.checkUpdates) { v -> app.settings.updateApp { it.copy(checkUpdates = v) } }
                Divider()
                val last = remember(tick) { AppUpdater.lastChecked(ctx) }
                Row2(if (checking) "Checking…" else "Check for updates now",
                    "You have ${AppUpdater.installedVersion(ctx)}" + if (last > 0) " · last checked ${DateUtils.getRelativeTimeSpanString(last)}" else "",
                    onClick = if (checking) null else ({
                        checking = true
                        scope.launch {
                            val res = runCatching { AppUpdater.latest(ctx) }
                            checking = false; tick++
                            val rel = res.getOrNull()
                            when {
                                res.isFailure -> Toast.makeText(ctx, "Couldn't reach GitHub. Try again later.", Toast.LENGTH_LONG).show()
                                rel == null || !AppUpdater.isNewer(rel.version, AppUpdater.installedVersion(ctx)) ->
                                    Toast.makeText(ctx, "You have the latest version", Toast.LENGTH_SHORT).show()
                                else -> release = rel
                            }
                        }
                    }))
                Divider()
                if (!AppUpdater.canInstall(ctx)) {
                    Row2("Allow Vigil to install updates", "Android asks once. Needed for the one-tap update", onClick = {
                        ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")))
                    })
                    Divider()
                }
                Row2("All releases and changelog", "github.com/${AppUpdater.REPO}/releases", onClick = { open("https://github.com/${AppUpdater.REPO}/releases") })
            }

            SectionTitle("About")
            Card {
                Row2("Vigil ${AppUpdater.installedVersion(ctx)}", "Free and open source (GPL-3.0). No accounts, no cloud: everything stays on your network and phone.")
                Divider()
                Row2("Website and wiki", "lionblaze55.github.io/vigil", onClick = { open("https://lionblaze55.github.io/vigil/") })
                Divider()
                Row2("Source code", "github.com/lionblaze55/vigil", onClick = { open("https://github.com/lionblaze55/vigil") })
                Divider()
                Row2("Support development", "ko-fi.com/lionblaze55", onClick = { open("https://ko-fi.com/lionblaze55") })
                Divider()
                Row2("Open-source licences", "The libraries Vigil is built on", onClick = { licenses = true })
            }
            Text("Vigil isn't made by or affiliated with any camera maker. Brand names are only used to say which cameras it works with.",
                color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 12.dp))
            Spacer(Modifier.height(32.dp))
        }
    }

    release?.let { UpdateDialog(it, showNever = false, onDismiss = { release = null }) }
    if (licenses) LicensesDialog { licenses = false }
}

private fun minutes(m: Int) = if (m < 60) "$m min" else if (m % 60 == 0) "${m / 60} h" else "${m / 60} h ${m % 60} min"

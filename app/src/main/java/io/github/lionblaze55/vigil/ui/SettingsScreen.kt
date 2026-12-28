/*
 * The Settings screen: one card per section. Each row is tied to a setting in data/Settings.kt and
 * saves it the moment you change it (see SettingRows.kt).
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
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.lionblaze55.vigil.VigilApp
import io.github.lionblaze55.vigil.data.AppSettings
import io.github.lionblaze55.vigil.data.BackgroundMode
import io.github.lionblaze55.vigil.data.CameraStore
import io.github.lionblaze55.vigil.data.MotionSource
import io.github.lionblaze55.vigil.data.RecordSettings
import io.github.lionblaze55.vigil.data.StartMode
import io.github.lionblaze55.vigil.data.StreamQuality
import io.github.lionblaze55.vigil.log.AppLog
import io.github.lionblaze55.vigil.log.shareLog
import io.github.lionblaze55.vigil.record.ClipLibrary
import io.github.lionblaze55.vigil.update.AppUpdater
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The Settings screen. Each card has its own function below. */
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as VigilApp
    val settings = app.settings.app
    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextMain) }
            Text("Settings", style = MaterialTheme.typography.titleLarge)
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                .navigationBarsPadding().padding(horizontal = 16.dp)
        ) {
            SectionTitle("Start-up")
            StartUpCard(settings, app.cameras)
            SectionTitle("Live view")
            LiveViewCard(settings)
            SectionTitle("Talk")
            TalkCard(settings)
            SectionTitle("Recording")
            RecordingCard(app.settings.rec)
            SectionTitle("App updates")
            UpdatesCard(settings)
            SectionTitle("Help")
            HelpCard()
            SectionTitle("About")
            AboutCard()
            Text(
                "Vigil isn't made by or affiliated with any camera maker. Brand names are only used to say which cameras it works with.",
                color = TextDim,
                fontSize = 12.sp,
                modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 12.dp)
            )
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun StartUpCard(settings: AppSettings, store: CameraStore) = Card {
    val cams by store.cameras.collectAsState()
    val saved by settings.startCamera.asState()
    // The saved camera may have been removed since.
    val current = saved.takeIf { id -> cams.any { it.id == id } }.orEmpty()
    val name = { id: String -> cams.firstOrNull { it.id == id }?.name ?: "Camera list" }
    ChoiceRow("Open on start", null, current, listOf("") + cams.map { it.id }, name, settings.startCamera::set)
    if (saved.isNotEmpty()) {
        Divider()
        ChoiceRow("Open it", null, settings.startMode, StartMode.entries) { it.label }
    }
}

@Composable
private fun LiveViewCard(settings: AppSettings) = Card {
    ChoiceRow("When you leave the app", null, settings.background, BackgroundMode.entries) { it.label }
    Divider()
    SliderRow(
        "Delay vs smoothness",
        "Lower is closer to real time; raise it if the picture stutters on weak Wi-Fi",
        settings.liveBufferMs,
        200..3000,
        step = 100
    ) { "$it ms" }
    Divider()
    SwitchRow(
        "Stream over TCP",
        "Most reliable. Turn off to try UDP, which can be faster on a strong network",
        settings.rtspTcp
    )
    Divider()
    SwitchRow("Keep the screen on", "While watching", settings.keepScreenOn)
    Divider()
    SliderRow("Pan/tilt speed", null, settings.ptzSpeed, 1..8)
}

@Composable
private fun TalkCard(settings: AppSettings) = Card {
    SwitchRow("Hold to talk", "Like a walkie-talkie. Off: tap once to start, again to stop", settings.holdToTalk)
    Divider()
    SwitchRow("Mute the camera while talking", "Stops your own voice echoing back", settings.muteWhileTalking)
    Divider()
    // Sliders work in whole numbers, so this one counts in tenths.
    val gain by settings.talkGain.asState()
    SliderRow(
        "Voice volume",
        "How loud you come through the camera's speaker",
        (gain * 10).roundToInt(),
        5..40,
        format = { "%.1f×".format(it / 10f) },
        onChange = { settings.talkGain.set(it / 10f) }
    )
}

@Composable
private fun RecordingCard(settings: RecordSettings) = Card {
    val ctx = LocalContext.current
    SliderRow(
        "Loop length",
        "Motion footage kept per camera. Once full, the oldest clips are overwritten",
        settings.loopMinutes,
        10..720,
        step = 10,
        format = ::minutes
    )
    Divider()
    val cap by settings.storageCapMb.asState()
    val used by produceState(0L, cap) { value = withContext(Dispatchers.IO) { ClipLibrary.totalBytes(ctx) } }
    SliderRow(
        "Storage cap",
        "All cameras together. Using ${Formatter.formatShortFileSize(ctx, used)} now",
        cap / CAP_STEP_MB,
        0..80,
        format = { if (it == 0) "No cap" else Formatter.formatShortFileSize(ctx, it * CAP_STEP_MB * 1_048_576L) },
        onChange = { settings.storageCapMb.set(it * CAP_STEP_MB) }
    )
    Divider()
    val source by settings.motionSource.asState()
    ChoiceRow("Motion from", source.blurb, settings.motionSource, MotionSource.entries) { it.label }
    if (source == MotionSource.PHONE || source == MotionSource.AUTO) {
        Divider()
        SliderRow(
            "On-phone sensitivity",
            "Higher catches smaller movements (and more false alarms)",
            settings.sensitivity,
            1..10
        )
    }
    Divider()
    SliderRow("Before motion", "Seconds kept from before the movement started", settings.preRollSec, 0..20) { "$it s" }
    Divider()
    SliderRow(
        "After motion",
        "Keeps recording this long after things go still",
        settings.postRollSec,
        5..120,
        step = 5
    ) { "$it s" }
    Divider()
    SliderRow("Longest clip", "Long motion is split into clips of this length", settings.maxClipMin, 1..30) { "$it min" }
    Divider()
    ChoiceRow("Recording quality", null, settings.quality, StreamQuality.entries) { it.label }
    Divider()
    SwitchRow("Record sound", null, settings.audio)
    Divider()
    SwitchRow("Resume after restart", "Start recording again when the phone reboots", settings.resumeAfterReboot)
    Divider()
    BatteryRow()
}

/** Asks Android to let the recorder run with the screen off. */
@SuppressLint("BatteryLife") // Asking is the point: a sleeping recorder misses motion.
@Composable
private fun BatteryRow() {
    val ctx = LocalContext.current
    val power = ctx.getSystemService(PowerManager::class.java)
    var unrestricted by remember { mutableStateOf(power.isIgnoringBatteryOptimizations(ctx.packageName)) }
    // The question is Android's own screen, so look again when you come back from it.
    LifecycleResumeEffect(Unit) {
        unrestricted = power.isIgnoringBatteryOptimizations(ctx.packageName)
        onPauseOrDispose { }
    }
    val ask = {
        val uri = Uri.parse("package:${ctx.packageName}")
        ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, uri))
    }
    if (unrestricted) {
        Row2("Run without battery limits", "On: Android won't pause listening or recording")
    } else {
        Row2(
            "Run without battery limits",
            "Recommended. Android may otherwise stop listening or recording with the screen off",
            onClick = ask
        )
    }
}

@Composable
private fun UpdatesCard(settings: AppSettings) = Card {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var release by remember { mutableStateOf<AppUpdater.Release?>(null) }
    var checking by remember { mutableStateOf(false) }
    val last = remember(checking) { AppUpdater.lastChecked(ctx) }

    /** Asks GitHub now, whatever the last check was. */
    fun check() {
        checking = true
        scope.launch {
            val found = runCatching { AppUpdater.newer(ctx) }
            checking = false
            found.onSuccess {
                release = it
                if (it == null) Toast.makeText(ctx, "You have the latest version", Toast.LENGTH_SHORT).show()
            }.onFailure {
                AppLog.w("Updater", "check failed", it)
                Toast.makeText(ctx, "Couldn't reach GitHub. Try again later.", Toast.LENGTH_LONG).show()
            }
        }
    }

    SwitchRow("Check when the app opens", "At most every 6 hours, from GitHub releases", settings.checkUpdates)
    Divider()
    val ago = if (last > 0) " · last checked ${DateUtils.getRelativeTimeSpanString(last)}" else ""
    Row2(
        if (checking) "Checking…" else "Check for updates now",
        "You have ${AppUpdater.installedVersion(ctx)}$ago",
        onClick = if (checking) null else ::check
    )
    Divider()
    if (!AppUpdater.canInstall(ctx)) {
        Row2("Allow Vigil to install updates", "Android asks once. Needed for the one-tap update", onClick = {
            val uri = Uri.parse("package:${ctx.packageName}")
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, uri))
        })
        Divider()
    }
    LinkRow("All releases and changelog", "github.com/${AppUpdater.REPO}/releases")
    release?.let { UpdateDialog(it, showNever = false, onDismiss = { release = null }) }
}

@Composable
private fun HelpCard() = Card {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    Row2(
        "Share log",
        "What Vigil did lately, for a bug report. Logins are left out; camera names are in it. Nothing is sent until you pick where.",
        onClick = { scope.launch { shareLog(ctx) } }
    )
    Divider()
    LinkRow("Report a problem", "github.com/${AppUpdater.REPO}/issues")
}

@Composable
private fun AboutCard() = Card {
    val ctx = LocalContext.current
    var licenses by remember { mutableStateOf(false) }
    Row2(
        "Vigil ${AppUpdater.installedVersion(ctx)}",
        "Free and open source (GPL-3.0). No accounts, no cloud: everything stays on your network and phone."
    )
    Divider()
    LinkRow("Website and wiki", "lionblaze55.github.io/vigil")
    Divider()
    LinkRow("Source code", "github.com/${AppUpdater.REPO}")
    Divider()
    LinkRow("Support development", "ko-fi.com/lionblaze55")
    Divider()
    Row2("Open-source licences", "The libraries Vigil is built on", onClick = { licenses = true })
    if (licenses) LicensesDialog { licenses = false }
}

/** A row that opens a web page, with its [address] (without https://) as the summary. */
@Composable
private fun LinkRow(title: String, address: String) {
    val ctx = LocalContext.current
    Row2(title, address, onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://$address"))) })
}

/** The storage slider moves in steps of a quarter of a gigabyte. */
private const val CAP_STEP_MB = 256

/** 90 as "1 h 30 min". */
private fun minutes(m: Int): String = when {
    m < 60 -> "$m min"
    m % 60 == 0 -> "${m / 60} h"
    else -> "${m / 60} h ${m % 60} min"
}

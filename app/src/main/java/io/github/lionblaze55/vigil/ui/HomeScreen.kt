/*
 * The camera list: one card per camera with a recent snapshot, its recording state and quick
 * Listen / Record buttons. While you're listening to a camera in the background, a bar along the
 * bottom shows it with Open and Stop.
 */
package io.github.lionblaze55.vigil.ui

import android.Manifest
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lionblaze55.vigil.VigilApp
import io.github.lionblaze55.vigil.camera.driverFor
import io.github.lionblaze55.vigil.data.CameraConfig
import io.github.lionblaze55.vigil.record.RecStatus
import io.github.lionblaze55.vigil.record.RecorderService
import io.github.lionblaze55.vigil.record.RecorderState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(
    player: LivePlayer,
    onOpen: (CameraConfig) -> Unit,
    onEdit: (CameraConfig?) -> Unit,
    onClips: () -> Unit,
    onSettings: () -> Unit
) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as VigilApp
    val cams by app.cameras.cameras.collectAsState()
    val rec by RecorderState.all.collectAsState()
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    Box(Modifier.fillMaxSize().background(Bg)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 8.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Vigil", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = onClips) { Icon(Icons.Default.VideoLibrary, "Clips", tint = TextMain) }
                IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Settings", tint = TextMain) }
            }
            if (cams.isEmpty()) {
                EmptyState { onEdit(null) }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(cams, key = { it.id }) { cam ->
                        CameraCard(
                            cam,
                            rec[cam.id],
                            listening = player.playing && player.listenOnly && player.cameraId == cam.id,
                            onOpen = { onOpen(cam) },
                            onEdit = { onEdit(cam) },
                            onListen = {
                                if (player.playing && player.listenOnly && player.cameraId == cam.id) {
                                    player.stop()
                                } else {
                                    if (Build.VERSION.SDK_INT >=
                                        33
                                    ) {
                                        notif.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    player.play(cam, listen = true)
                                }
                            },
                            onRecord = {
                                if (Build.VERSION.SDK_INT >= 33) notif.launch(Manifest.permission.POST_NOTIFICATIONS)
                                app.cameras.update(cam.id) { it.copy(recording = !it.recording) }
                                RecorderService.sync(ctx)
                            }
                        )
                    }
                    item {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).border(1.dp, Line, RoundedCornerShape(20.dp))
                                .clickable { onEdit(null) }.padding(18.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Add, null, tint = Accent)
                            Spacer(Modifier.width(8.dp))
                            Text("Add camera", color = Accent, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
        // "Now listening" bar.
        if (player.playing && player.listenOnly) {
            val cam = cams.firstOrNull { it.id == player.cameraId }
            ListeningBar(player.cameraName, Modifier.align(Alignment.BottomCenter), onOpen = {
                cam?.let(onOpen)
            }, onStop = { player.stop() })
        }
    }
}

@Composable
private fun CameraCard(
    cam: CameraConfig,
    rec: RecStatus?,
    listening: Boolean,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onListen: () -> Unit,
    onRecord: () -> Unit
) {
    val thumb = rememberSnapshot(cam)
    Card {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black).clickable(onClick = onOpen)) {
            if (thumb != null) {
                Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Icon(Icons.Default.Videocam, null, tint = Line, modifier = Modifier.align(Alignment.Center).size(48.dp))
            }
            Box(
                Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.75f)))
            )
            Row(Modifier.align(Alignment.TopEnd).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (rec?.motion == true) Pill("MOTION", Talk)
                if (cam.recording) {
                    when {
                        rec?.state == RecStatus.State.ERROR -> Pill("OFFLINE", Danger)
                        rec?.writing == true -> Pill("REC", Danger)
                        else -> Pill("ARMED", TextDim)
                    }
                }
            }
            Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
                Text(cam.name, color = Color.White, style = MaterialTheme.typography.titleLarge)
                Text(
                    listOf(cam.model, cam.controlHost).filter {
                        it.isNotBlank()
                    }.joinToString(" · "),
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 13.sp
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            CardAction(Icons.Default.Headphones, if (listening) "Listening" else "Listen", listening, Accent, onListen)
            CardAction(
                Icons.Default.FiberManualRecord,
                if (cam.recording) "Recording on" else "Record motion",
                cam.recording,
                Danger,
                onRecord
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, "Edit", tint = TextDim) }
        }
        if (cam.recording && rec?.state == RecStatus.State.ERROR && rec.message != null) {
            Text(rec.message, color = Danger, fontSize = 13.sp, modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 12.dp))
        }
    }
}

@Composable
private fun CardAction(
    icon: ImageVector,
    label: String,
    on: Boolean,
    tint: Color,
    onClick: () -> Unit
) {
    Row(
        Modifier.clip(CircleShape).background(if (on) tint.copy(alpha = 0.15f) else Color.Transparent).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = if (on) tint else TextDim, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = if (on) tint else TextMain, fontSize = 14.sp)
    }
}

@Composable
private fun ListeningBar(name: String, modifier: Modifier, onOpen: () -> Unit, onStop: () -> Unit) {
    Row(
        modifier.navigationBarsPadding().padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Surface2)
            .border(
                1.dp,
                Accent.copy(alpha = 0.4f),
                RoundedCornerShape(22.dp)
            ).clickable(onClick = onOpen).padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Headphones, null, tint = Accent)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Listening", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Text(name, color = TextMain, style = MaterialTheme.typography.titleMedium)
        }
        IconButton(onClick = onStop) { Icon(Icons.Default.Close, "Stop listening", tint = TextMain) }
    }
}

@Composable
private fun EmptyState(onAdd: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(Modifier.size(96.dp).clip(CircleShape).background(Surface1), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Videocam, null, tint = Accent, modifier = Modifier.size(44.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text("No cameras yet", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(
            "Vigil works with any camera that streams RTSP: watch, listen and record over your own network. " +
                "Amcrest and Dahua cameras get the full set, including pan, tilt and talk.",
            color = TextDim,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Row(
            Modifier.clip(CircleShape).background(Accent).clickable(onClick = onAdd).padding(horizontal = 24.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Add, null, tint = OnAccent)
            Spacer(Modifier.width(8.dp))
            Text("Add camera", color = OnAccent, fontWeight = FontWeight.SemiBold)
        }
    }
}

/**
 * A fresh snapshot for the card, refreshed every minute while the list is on screen. Only for
 * cameras that can serve one; others show a placeholder.
 */
@Composable
private fun rememberSnapshot(cam: CameraConfig): ImageBitmap? {
    previewFrame(cam.id)?.let { return it }
    var img by remember(cam.id) { mutableStateOf(SnapshotCache[cam.id]) }
    LaunchedEffect(cam) {
        val driver = driverFor(cam)
        if (!driver.caps.snapshot || !cam.isComplete) return@LaunchedEffect
        while (isActive) {
            withContext(Dispatchers.IO) {
                runCatching { driver.snapshot() }.getOrNull()?.let { bytes -> decodeSmall(bytes)?.asImageBitmap() }
            }?.let {
                img = it
                SnapshotCache[cam.id] = it
            }
            delay(60_000)
        }
    }
    return img
}

/** Last snapshot per camera, so the list doesn't flash grey when you come back to it. */
private val SnapshotCache = mutableMapOf<String, ImageBitmap>()

/** Decodes a JPEG at roughly 640 px wide to keep memory low. */
private fun decodeSmall(bytes: ByteArray): Bitmap? {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
    var sample = 1
    while (o.outWidth / (sample * 2) >= 640) sample *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
}

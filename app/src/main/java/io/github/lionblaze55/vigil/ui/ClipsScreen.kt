/*
 * Recorded motion clips, newest first, grouped by day. Filter by camera at the top. Tapping a clip
 * opens it in ClipPlayer.kt.
 */
package io.github.lionblaze55.vigil.ui

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lionblaze55.vigil.VigilApp
import io.github.lionblaze55.vigil.record.Clip
import io.github.lionblaze55.vigil.record.ClipLibrary
import io.github.lionblaze55.vigil.record.RecorderState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The clip list. */
@Composable
fun ClipsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as VigilApp
    val cams by app.cameras.cameras.collectAsState()
    val loopMinutes by app.settings.rec.loopMinutes.asState()
    val recorders by RecorderState.all.collectAsState()
    var filter by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf<Clip?>(null) }
    // Re-read the folder when anything changes, including a recorder finishing a clip.
    val clips by produceState(emptyList<Clip>(), filter, refresh, recorders.values.count { it.writing }) {
        value = withContext(Dispatchers.IO) { ClipLibrary.list(ctx, filter) }
    }
    val names = cams.associate { it.id to it.name }

    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextMain) }
            Text("Clips", style = MaterialTheme.typography.titleLarge)
        }
        LoopUsage(clips, loopMinutes, camerasShown = if (filter != null) 1 else null)
        if (cams.size > 1) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip("All", filter == null) { filter = null } }
                items(cams) { c -> FilterChip(c.name, filter == c.id) { filter = c.id } }
            }
        }
        if (clips.isEmpty()) NoClips() else ClipList(clips, names, onOpen = { open = it })
    }

    open?.let { c ->
        ClipPlayer(
            c,
            names[c.cameraId] ?: "",
            onClose = {
                open = null
                refresh++
            },
            onKeep = {
                open = ClipLibrary.setKept(ctx, c, !c.kept)
                refresh++
            },
            onDelete = {
                c.file.delete()
                open = null
                refresh++
            }
        )
    }
}

/**
 * How full the loop is, like "42 of 60 min in the loop · 310 MB · 2 kept". The limit is per camera,
 * so it's multiplied by [camerasShown], or by the cameras that have clips if that's null.
 */
@Composable
private fun LoopUsage(clips: List<Clip>, loopMinutes: Int, camerasShown: Int?) {
    val used = clips.filterNot { it.kept }.sumOf { it.durationSec } / 60
    val cameras = camerasShown ?: clips.distinctBy { it.cameraId }.size.coerceAtLeast(1)
    val size = Formatter.formatShortFileSize(LocalContext.current, clips.sumOf { it.sizeBytes })
    val kept = clips.count { it.kept }
    Text(
        "$used of ${loopMinutes * cameras} min in the loop · $size" + if (kept > 0) " · $kept kept" else "",
        color = TextDim,
        fontSize = 13.sp,
        modifier = Modifier.padding(start = 20.dp, bottom = 8.dp)
    )
}

/** Shown while there's nothing recorded. */
@Composable
private fun NoClips() {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.VideoLibrary, null, tint = Line, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(12.dp))
        Text("No clips yet", style = MaterialTheme.typography.titleMedium)
        Text("Turn on Record for a camera and motion clips will appear here.", color = TextDim)
    }
}

/** The clips under a heading for each day. [names] are the cameras' names by id. */
@Composable
private fun ClipList(clips: List<Clip>, names: Map<String, String>, onOpen: (Clip) -> Unit) {
    val ctx = LocalContext.current
    val days = clips.groupBy {
        DateUtils.formatDateTime(ctx, it.startMs, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY)
    }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.navigationBarsPadding()
    ) {
        days.forEach { (day, list) ->
            item(key = "h$day") {
                Text(
                    day,
                    color = TextDim,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = 4.dp, top = 8.dp)
                )
            }
            items(list, key = { it.file.path }) { clip ->
                ClipRow(clip, names[clip.cameraId] ?: "Removed camera") { onOpen(clip) }
            }
        }
    }
}

/** One of the camera names at the top. The chosen one is filled in. */
@Composable
private fun FilterChip(label: String, on: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (on) OnAccent else TextMain,
        fontSize = 14.sp,
        modifier = Modifier.clip(CircleShape).background(if (on) Accent else Surface2).clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    )
}

/** One clip in the list: thumbnail with its length, time, camera and size. */
@Composable
private fun ClipRow(clip: Clip, camName: String, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val thumb = rememberThumb(clip)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Surface1).clickable(onClick = onClick).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(120.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(Color.Black)) {
            thumb?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            Text(
                duration(clip.durationSec),
                color = Color.White,
                fontSize = 11.sp,
                modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 4.dp)
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                SimpleDateFormat("h:mm:ss a", Locale.getDefault()).format(Date(clip.startMs)),
                color = TextMain,
                fontWeight = FontWeight.Medium
            )
            Text("$camName · ${Formatter.formatShortFileSize(ctx, clip.sizeBytes)}", color = TextDim, fontSize = 13.sp)
        }
        if (clip.kept) Icon(Icons.Default.Star, "Kept", tint = Talk, modifier = Modifier.padding(end = 8.dp).size(20.dp))
    }
}

/** A frame from a second into the clip, cached per file. */
@Composable
private fun rememberThumb(clip: Clip): ImageBitmap? {
    var img by remember(clip.file.path) { mutableStateOf(Thumbs[clip.file.name]) }
    LaunchedEffect(clip.file.path) {
        if (img != null) return@LaunchedEffect
        img = withContext(Dispatchers.IO) {
            runCatching {
                MediaMetadataRetriever().run {
                    setDataSource(clip.file.path)
                    val f: Bitmap? = if (Build.VERSION.SDK_INT >= 27) {
                        getScaledFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 320, 180)
                    } else {
                        getFrameAtTime(1_000_000)
                    }
                    release()
                    f
                }
            }.getOrNull()?.asImageBitmap()
        }?.also { Thumbs[clip.file.name] = it }
    }
    return img
}

/** The last 120 thumbnails, so scrolling back up doesn't read the files again. */
private val Thumbs = object : LinkedHashMap<String, ImageBitmap>(64, 0.75f, true) {
    override fun removeEldestEntry(e: MutableMap.MutableEntry<String, ImageBitmap>?) = size > 120
}

/** 93 as "1:33". */
private fun duration(s: Int) = if (s >= 60) "%d:%02d".format(s / 60, s % 60) else "0:%02d".format(s)

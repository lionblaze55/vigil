/*
 * Recorded motion clips, newest first, grouped by day. Filter by camera at the top.
 * Tap a clip to play it; from the player you can share it, save a copy to the gallery, keep it
 * (kept clips are never overwritten by the loop) or delete it.
 */
package io.github.lionblaze55.vigil.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.format.DateUtils
import android.text.format.Formatter
import android.widget.Toast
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import io.github.lionblaze55.vigil.VigilApp
import io.github.lionblaze55.vigil.record.Clip
import io.github.lionblaze55.vigil.record.ClipLibrary
import io.github.lionblaze55.vigil.record.RecorderState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
        // Loop usage: how full the loop is for the cameras shown.
        val loopSec = clips.filterNot { it.kept }.sumOf { it.durationSec }
        val camsShown = if (filter != null) 1 else clips.map { it.cameraId }.distinct().size.coerceAtLeast(1)
        Text(
            "${loopSec / 60} of ${loopMinutes * camsShown} min in the loop · ${Formatter.formatShortFileSize(
                ctx,
                clips.sumOf {
                    it.sizeBytes
                }
            )}" +
                (clips.count { it.kept }.takeIf { it > 0 }?.let { " · $it kept" } ?: ""),
            color = TextDim,
            fontSize = 13.sp,
            modifier = Modifier.padding(start = 20.dp, bottom = 8.dp)
        )
        if (cams.size > 1) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip("All", filter == null) { filter = null } }
                items(cams) { c -> FilterChip(c.name, filter == c.id) { filter = c.id } }
            }
        }
        if (clips.isEmpty()) {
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
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.navigationBarsPadding()
            ) {
                clips.groupBy {
                    DateUtils.formatDateTime(ctx, it.startMs, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY)
                }.forEach { (day, list) ->
                    item(key = "h$day") {
                        Text(
                            day,
                            color = TextDim,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(start = 4.dp, top = 8.dp)
                        )
                    }
                    items(list, key = { it.file.path }) { clip -> ClipRow(clip, names[clip.cameraId] ?: "Removed camera") { open = clip } }
                }
            }
        }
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

@Composable
private fun FilterChip(label: String, on: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (on) OnAccent else TextMain,
        fontSize = 14.sp,
        modifier = Modifier.clip(
            CircleShape
        ).background(if (on) Accent else Surface2).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 7.dp)
    )
}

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
                modifier = Modifier.align(
                    Alignment.BottomEnd
                ).padding(4.dp).clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 4.dp)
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

/** A full-screen player for one clip, with its actions underneath. */
@Composable
private fun ClipPlayer(clip: Clip, camName: String, onClose: () -> Unit, onKeep: () -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val exo =
        remember(clip.file.path) {
            ExoPlayer.Builder(ctx).build().apply {
                setMediaItem(MediaItem.fromUri(clip.file.toURI().toString()))
                prepare()
                play()
            }
        }
    DisposableEffect(exo) { onDispose { exo.release() } }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Close", tint = TextMain) }
                Column(Modifier.weight(1f)) {
                    Text(camName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        DateUtils.formatDateTime(ctx, clip.startMs, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME),
                        color = TextDim,
                        fontSize = 13.sp
                    )
                }
            }
            AndroidView(
                {
                    PlayerView(it).apply {
                        player = exo
                        setShowNextButton(false)
                        setShowPreviousButton(false)
                    }
                },
                Modifier.fillMaxWidth().weight(1f).background(Color.Black)
            )
            Row(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                RoundButton(Icons.Default.Share, "Share", { share(ctx, clip) })
                RoundButton(Icons.Default.Download, "To gallery", { saveToGallery(ctx, clip) })
                RoundButton(
                    if (clip.kept) Icons.Default.Star else Icons.Default.StarBorder,
                    if (clip.kept) "Kept" else "Keep",
                    onKeep,
                    active = clip.kept,
                    tint = Talk
                )
                RoundButton(Icons.Default.Delete, "Delete", onDelete)
            }
        }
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
                    val f: Bitmap? = if (Build.VERSION.SDK_INT >=
                        27
                    ) {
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

private val Thumbs = object : LinkedHashMap<String, ImageBitmap>(64, 0.75f, true) {
    override fun removeEldestEntry(e: MutableMap.MutableEntry<String, ImageBitmap>?) = size > 120
}

private fun duration(s: Int) = if (s >= 60) "%d:%02d".format(s / 60, s % 60) else "0:%02d".format(s)

private fun share(ctx: Context, clip: Clip) {
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", clip.file)
    ctx.startActivity(
        Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            "Share clip"
        )
    )
}

/** Copies the clip to Movies/Vigil, where gallery apps find it and it survives uninstalling Vigil. */
private fun saveToGallery(ctx: Context, clip: Clip) {
    val ok = runCatching {
        if (Build.VERSION.SDK_INT >= 29) {
            val v = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "Vigil_" + clip.file.name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Vigil")
            }
            val uri = ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v)!!
            ctx.contentResolver.openOutputStream(uri)!!.use { out -> clip.file.inputStream().use { it.copyTo(out) } }
        } else {
            error("Android 10 or newer is needed to save to the gallery; use Share instead")
        }
    }
    Toast.makeText(ctx, ok.fold({ "Saved to Movies/Vigil" }, { it.message ?: "Couldn't save" }), Toast.LENGTH_SHORT).show()
}

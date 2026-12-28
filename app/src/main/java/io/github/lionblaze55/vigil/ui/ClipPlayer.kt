/*
 * Plays one recorded clip full screen, with its actions underneath: share, save to the gallery, keep
 * and delete. ClipsScreen.kt opens it.
 */
package io.github.lionblaze55.vigil.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import io.github.lionblaze55.vigil.record.Clip

/** A full-screen player for one clip, with its actions underneath. */
@Composable
fun ClipPlayer(clip: Clip, camName: String, onClose: () -> Unit, onKeep: () -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val exo = remember(clip.file.path) {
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

/** Hands the clip to another app through Android's share sheet. */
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

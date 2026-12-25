/*
 * The Snapshot button.
 */
package io.github.lionblaze55.vigil.ui

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.TextureView
import android.widget.Toast
import io.github.lionblaze55.vigil.log.AppLog
import java.io.File

/** Saves what's on screen to Pictures/Vigil. */
fun saveSnapshot(ctx: Context, view: TextureView, name: String) {
    val bmp = view.bitmap ?: return
    val file = "Vigil_${name.replace(Regex("[^A-Za-z0-9]+"), "_")}_${System.currentTimeMillis()}.jpg"
    val ok = runCatching {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, file)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Vigil")
            }
            val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
            ctx.contentResolver.openOutputStream(uri)!!.use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        } else {
            val dir = ctx.getExternalFilesDir(Environment.DIRECTORY_PICTURES)!!
            File(dir, file).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        }
    }.onFailure { AppLog.w("Live", "snapshot failed", it) }.isSuccess
    Toast.makeText(ctx, if (ok) "Snapshot saved to Pictures/Vigil" else "Couldn't save the snapshot", Toast.LENGTH_SHORT).show()
}

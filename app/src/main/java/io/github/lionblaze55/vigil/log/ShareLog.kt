/*
 * Settings › Share log: puts the log in one text file, with the facts a bug report needs at the
 * top, and opens Android's share sheet. You choose where it goes; Vigil doesn't send it anywhere.
 */
package io.github.lionblaze55.vigil.log

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import io.github.lionblaze55.vigil.VigilApp
import io.github.lionblaze55.vigil.data.CameraConfig
import io.github.lionblaze55.vigil.data.CameraKind
import io.github.lionblaze55.vigil.data.Setting
import io.github.lionblaze55.vigil.update.AppUpdater
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Writes the report and opens the share sheet. */
suspend fun shareLog(ctx: Context) {
    val app = ctx.applicationContext as VigilApp
    val file = withContext(Dispatchers.IO) {
        val header = reportHeader(
            version = AppUpdater.installedVersion(ctx),
            phone = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            cameras = app.cameras.cameras.value,
            settings = app.settings.app.settings + app.settings.rec.settings
        )
        val dir = File(ctx.cacheDir, "logs").apply { mkdirs() }
        File(dir, "vigil-log.txt").apply { writeText(header + "\n" + AppLog.read()) }
    }
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_SUBJECT, "Vigil log")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, "Share log"))
}

/** The top of a shared log. Cameras are described without their address or login. */
fun reportHeader(version: String, phone: String, cameras: List<CameraConfig>, settings: List<Setting<*>>): String = buildString {
    appendLine("Vigil $version on $phone")
    appendLine()
    appendLine("Cameras:")
    if (cameras.isEmpty()) appendLine("  none")
    for (cam in cameras) {
        val kind = if (cam.kind == CameraKind.AMCREST) "Amcrest/Dahua" else cam.kind.name
        val model = cam.model.ifBlank { "model unknown" }
        appendLine("  ${cam.name}: $kind, $model, live ${cam.liveQuality}, talk ${cam.talkPath}, recording ${cam.recording}")
    }
    appendLine()
    appendLine("Settings changed from their defaults:")
    val changed = settings.filter { it.value != it.default }
    if (changed.isEmpty()) appendLine("  none")
    for (s in changed) appendLine("  ${s.key} = ${s.value}")
}

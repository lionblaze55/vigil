/*
 * Where clips live and how the loop is kept to size.
 *
 * Files: <app storage>/Movies/Vigil/<camera id>/2026-12-18_22-04-05_93s.mp4
 *        (start time, then length in seconds, so the loop budget needs no database)
 *        <camera id>/kept/...  clips you marked Keep. They're never overwritten.
 *        *.part                a clip still being written (deleted on startup if left over)
 *
 * The app storage folder is Android/data/io.github.lionblaze55.vigil/files/ on the phone. It's
 * removed if the app is uninstalled; use "To gallery" on a clip to keep a copy elsewhere.
 *
 * The loop: after each clip, the newest clips are kept until they add up to "Loop length" minutes
 * per camera; older ones are deleted. Then, if all cameras together use more than "Storage cap",
 * the oldest clips anywhere are deleted until they fit.
 */
package io.github.lionblaze55.vigil.record

import android.content.Context
import android.os.Environment
import io.github.lionblaze55.vigil.data.RecordSettings
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A finished clip on disk. */
data class Clip(val file: File, val cameraId: String, val startMs: Long, val durationSec: Int, val kept: Boolean) {
    val sizeBytes: Long get() = file.length()
}

/** Everything to do with clip files. Nothing else in the app touches the folder. */
object ClipLibrary {
    private val stamp get() = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US)
    private val nameRe = Regex("""(\d{4}-\d\d-\d\d_\d\d-\d\d-\d\d)_(\d+)s\.mp4""")

    /** The folder with all clips. It's made if needed. */
    fun root(ctx: Context): File =
        File(ctx.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: File(ctx.filesDir, "Movies"), "Vigil").apply { mkdirs() }

    /** One camera's folder. */
    fun dir(ctx: Context, cameraId: String) = File(root(ctx), cameraId).apply { mkdirs() }

    /** A new file to write a clip that starts at [startMs]. */
    fun newPart(ctx: Context, cameraId: String, startMs: Long): File = File(dir(ctx, cameraId), stamp.format(Date(startMs)) + ".part")

    /** Gives a finished [part] file its final name with the length in it. Returns the new file. */
    fun finish(part: File, durationSec: Int): File {
        val f = File(part.parentFile, part.name.removeSuffix(".part") + "_${durationSec}s.mp4")
        return if (part.renameTo(f)) f else part
    }

    /** All clips for [cameraId] (or every camera if null), newest first. */
    fun list(ctx: Context, cameraId: String? = null): List<Clip> {
        val cams = if (cameraId != null) listOf(dir(ctx, cameraId)) else root(ctx).listFiles()?.filter { it.isDirectory }.orEmpty()
        return cams.flatMap { d ->
            (d.listFiles().orEmpty().asList() + File(d, "kept").listFiles().orEmpty().asList()).mapNotNull { parse(it, d.name) }
        }.sortedByDescending { it.startMs }
    }

    /** Reads a clip's start and length from its file name. */
    fun parse(f: File, cameraId: String): Clip? {
        val m = nameRe.matchEntire(f.name) ?: return null
        val start = runCatching { stamp.parse(m.groupValues[1])!!.time }.getOrNull() ?: return null
        return Clip(f, cameraId, start, m.groupValues[2].toInt(), kept = f.parentFile?.name == "kept")
    }

    /** Marks a clip kept (moved out of the loop) or back into the loop. */
    fun setKept(ctx: Context, clip: Clip, kept: Boolean): Clip {
        val target = if (kept) File(dir(ctx, clip.cameraId), "kept").apply { mkdirs() } else dir(ctx, clip.cameraId)
        val f = File(target, clip.file.name)
        return if (clip.file.renameTo(f)) clip.copy(file = f, kept = kept) else clip
    }

    /** Deletes clips beyond the loop length and storage cap. Returns how many were deleted. */
    fun enforce(ctx: Context, settings: RecordSettings): Int {
        val all = list(ctx).filterNot { it.kept }
        val doomed = overBudget(all, settings.loopMinutes.value * 60, settings.storageCapMb.value * 1_048_576L)
        doomed.forEach { it.file.delete() }
        return doomed.size
    }

    /**
     * Which of [clips] (any order, kept clips already left out) to delete: per camera, everything
     * older than the newest [loopSec] seconds; then overall, oldest first, until the total size is
     * under [capBytes] (0 = no cap). The newest clip of each camera always survives.
     */
    fun overBudget(clips: List<Clip>, loopSec: Int, capBytes: Long, size: (Clip) -> Long = { it.sizeBytes }): List<Clip> {
        val doomed = mutableSetOf<Clip>()
        for ((_, cam) in clips.groupBy { it.cameraId }) {
            var total = 0
            cam.sortedByDescending { it.startMs }.forEachIndexed { i, c ->
                total += c.durationSec
                if (i > 0 && total > loopSec) doomed += c
            }
        }
        if (capBytes > 0) {
            val left = clips.filterNot { it in doomed }.sortedBy { it.startMs }
            var bytes = left.sumOf(size)
            val newest = clips.groupBy { it.cameraId }.mapNotNull { (_, c) -> c.maxByOrNull { it.startMs } }.toSet()
            for (c in left) {
                if (bytes <= capBytes) break
                if (c in newest) continue
                doomed += c
                bytes -= size(c)
            }
        }
        return doomed.toList()
    }

    /** Removes half-written clips left by a crash or power loss (they have no MP4 index and won't play). */
    fun cleanParts(ctx: Context) {
        root(ctx).walkTopDown().filter { it.isFile && it.name.endsWith(".part") }.forEach { it.delete() }
    }

    /** Total size of all clips, for the storage line in Settings. */
    fun totalBytes(ctx: Context): Long = root(ctx).walkTopDown().filter { it.isFile }.sumOf { it.length() }
}

/*
 * Notes in the log why Android ended Vigil last time. "It stopped during the night" can mean the
 * stream broke, or that the phone closed the whole app, and only Android knows about the second.
 */
package io.github.lionblaze55.vigil.log

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Logs why the last run of Vigil ended. Android 11 and newer remember this. */
fun logLastExit(ctx: Context) {
    if (Build.VERSION.SDK_INT < 30) return
    val exits = ctx.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 1)
    val last = exits.firstOrNull() ?: return
    val reason = when (last.reason) {
        ApplicationExitInfo.REASON_ANR -> "it stopped responding"
        ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE -> "it crashed"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Android said it used too much battery or memory"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "the phone ran low on memory"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "it was closed or updated"
        ApplicationExitInfo.REASON_USER_STOPPED -> "the phone's user was switched off"
        else -> "reason ${last.reason}"
    }
    val time = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date(last.timestamp))
    AppLog.i("App", "last closed $time: $reason ${last.description.orEmpty()}".trim())
}

/*
 * Vigil's log. Use it instead of android.util.Log, so what happened on someone's phone can be read
 * from a bug report: Settings › Share log sends it.
 *
 *   AppLog.i("Live", "playing Nursery")            something normal happened
 *   AppLog.w("Live", "stream failed", exception)   something went wrong
 *
 * Log decisions and failures, not every packet or frame. Logins are taken out (see Redact.kt), but
 * don't log a password on purpose. Nothing is ever sent anywhere by itself.
 */
package io.github.lionblaze55.vigil.log

import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** The app's log. See the top of the file for what to write in it. */
object AppLog {
    private var file: LogFile? = null

    /** Writes happen here, in order, so logging never holds up the caller. */
    private val writer = Executors.newSingleThreadExecutor { job -> Thread(job, "vigil-log").apply { isDaemon = true } }

    /** Starts writing to [dir]. Before this (and in unit tests) messages only go to logcat. */
    fun start(dir: File) {
        file = LogFile(dir)
        logCrashes()
    }

    /** Logs that something normal happened. */
    fun i(tag: String, message: String) = write("I", tag, message)

    /** Logs that something went wrong, with the [error] that caused it if there is one. */
    fun w(tag: String, message: String, error: Throwable? = null) =
        write("W", tag, if (error == null) message else "$message: ${describe(error)}")

    /** The whole log, once everything logged so far is on disk. Call from a background thread. */
    fun read(): String = writer.submit<String> { file?.read().orEmpty() }.get()

    /** Takes out logins, then writes to logcat and, once [start] ran, to the file. */
    private fun write(level: String, tag: String, message: String) {
        val text = redact(message)
        if (level == "W") Log.w("Vigil/$tag", text) else Log.i("Vigil/$tag", text)
        val target = file ?: return
        val now = Date()
        writer.execute { append(target, "${time(now)} $level $tag: $text") }
    }

    /** A full disk must not crash the app because of its log. */
    private fun append(target: LogFile, line: String) {
        runCatching { target.append(line) }
    }

    /** Writes a crash to the log, then lets Android handle it as usual. */
    private fun logCrashes() {
        val android = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            // Straight to the file: the app is about to be gone, so the writer may not get to it.
            file?.let { append(it, "${time(Date())} E Crash: on ${thread.name}\n${redact(error.stackTraceToString())}") }
            android?.uncaughtException(thread, error)
        }
    }

    /** "SocketTimeoutException (connect timed out)", with its cause if there is one. */
    private fun describe(e: Throwable): String {
        val self = e.javaClass.simpleName + e.message?.let { " ($it)" }.orEmpty()
        return e.cause?.takeIf { it !== e }?.let { "$self, caused by ${it.javaClass.simpleName} (${it.message})" } ?: self
    }

    private fun time(d: Date) = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(d)
}

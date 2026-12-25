/*
 * The log on disk: two plain text files, the current one and the one before it. When the current
 * file is full it replaces the older one, so the log never grows past twice [maxBytes].
 */
package io.github.lionblaze55.vigil.log

import java.io.File

class LogFile(private val dir: File, private val maxBytes: Long = 256 * 1024L) {
    private val current = File(dir, "vigil.log")
    private val older = File(dir, "vigil-older.log")

    @Synchronized
    fun append(line: String) {
        dir.mkdirs()
        if (current.length() > maxBytes) {
            older.delete()
            current.renameTo(older)
        }
        current.appendText(line + "\n")
    }

    /** Everything kept, oldest first. */
    @Synchronized
    fun read(): String = listOf(older, current).filter { it.exists() }.joinToString("") { it.readText() }
}

/*
 * A fake camera for tests: a tiny RTSP server that asks for a Digest login and then plays back
 * real RTP packets that ffmpeg produced (src/test/resources/rtp/: 5 s of 1280x720 video at 15
 * frames a second, "h264" with AAC sound and "h265" with G.711 A-law).
 */
package io.github.lionblaze55.vigil

import io.github.lionblaze55.vigil.net.DigestChallenge
import java.io.DataInputStream
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/** Plays the capture called [name] as fast as it can to each client, then hangs up. */
class ReplayCamera(private val name: String) {
    private val server = ServerSocket(0)

    /** Its stream address, with the login: user admin, password "p@ss:w0rd". */
    val url = "rtsp://admin:p%40ss%3Aw0rd@127.0.0.1:${server.localPort}/cam/realmonitor?channel=1&subtype=0"

    private val sdp = String(resource("$name.sdp"))
        .replace(Regex("m=video .*\n"), "$0a=control:trackID=0\n")
        .replace(Regex("m=audio .*\n"), "$0a=control:trackID=1\n")
    private val video = packets("$name.video")
    private val audio = packets("$name.audio")

    init {
        thread(isDaemon = true) {
            while (true) {
                val client = server.accept()
                thread(isDaemon = true) { runCatching { client.use(::serve) } }
            }
        }
    }

    private fun serve(s: Socket) {
        val input = s.getInputStream().bufferedReader()
        val out = s.getOutputStream()
        while (true) {
            val lines = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.toList()
            if (lines.isEmpty()) return
            val (method, url) = lines[0].split(' ')
            val cseq = lines.first { it.startsWith("CSeq") }
            if (!loggedIn(lines, method, url)) {
                val ask = "WWW-Authenticate: Digest realm=\"Login to fake\", nonce=\"$NONCE\""
                out.write("RTSP/1.0 401 Unauthorized\r\n$cseq\r\n$ask\r\n\r\n".toByteArray())
                continue
            }
            val rest = when (method) {
                "DESCRIBE" -> "Content-Base: $url/\r\nContent-Length: ${sdp.length}\r\n\r\n$sdp"
                "SETUP" -> "Session: 1234;timeout=60\r\n\r\n"
                else -> "Session: 1234\r\n\r\n"
            }
            out.write("RTSP/1.0 200 OK\r\n$cseq\r\n$rest".toByteArray())
            if (method == "PLAY") return play(s)
        }
    }

    /** Checks the Digest response the way a camera would. */
    private fun loggedIn(lines: List<String>, method: String, url: String): Boolean {
        val expected = DigestChallenge("Login to fake", NONCE, null, null, "MD5")
            .authorization("admin", "p@ss:w0rd", method, url).substringAfter("response=\"").substringBefore('"')
        return lines.any { it.startsWith("Authorization") && it.contains("response=\"$expected\"") }
    }

    /** Mixes the two tracks roughly as a camera would: video on channel 0, sound on channel 2. */
    private fun play(s: Socket) {
        val out = s.getOutputStream().buffered()
        fun send(channel: Int, p: ByteArray) {
            out.write(byteArrayOf('$'.code.toByte(), channel.toByte(), (p.size shr 8).toByte(), p.size.toByte()))
            out.write(p)
        }
        var a = 0
        video.forEachIndexed { i, p ->
            send(0, p)
            while (a < audio.size && a * video.size < (i + 1) * audio.size) send(2, audio[a++])
        }
        out.flush()
    }

    private fun resource(file: String) = javaClass.classLoader!!.getResourceAsStream("rtp/$file")!!.readBytes()

    /** Splits a capture file (2-byte length + packet, repeated) into packets. */
    private fun packets(file: String): List<ByteArray> {
        val d = DataInputStream(resource(file).inputStream())
        return buildList {
            while (d.available() > 0) add(ByteArray(d.readUnsignedShort()).also { d.readFully(it) })
        }
    }

    private companion object {
        const val NONCE = "5a0c8e"
    }
}

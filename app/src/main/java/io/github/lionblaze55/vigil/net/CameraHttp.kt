/*
 * A tiny HTTP client for talking to one camera: GET requests, long-lived streams (the motion
 * event feed) and one long upload (two-way talk). Handles Digest and Basic login.
 *
 * Every request first tries with the last Digest challenge we got, so after the first call there
 * is no extra 401 round trip. If the camera says the nonce is stale, we take the new challenge and
 * try once more.
 */
package io.github.lionblaze55.vigil.net

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

/** Thrown when the camera refuses the username or password. */
class AuthException(message: String) : IOException(message)

/**
 * HTTP access to the camera at [host] (an IP or host name) on [port], logging in as [user].
 * Safe to share between threads.
 */
class CameraHttp(
    private val host: String,
    private val port: Int,
    private val user: String,
    private val password: String,
    private val https: Boolean = false,
) {
    @Volatile private var challenge: DigestChallenge? = null
    @Volatile private var basicOnly = false

    /** The base URL, like `http://192.168.1.50:80`. */
    val base: String get() = "${if (https) "https" else "http"}://$host:$port"

    /** GETs [path] (path + query) and returns the body as text. Throws on errors. */
    fun get(path: String, timeoutMs: Int = 8_000): String = getBytes(path, timeoutMs).toString(Charsets.UTF_8)

    /** GETs [path] and returns the raw body (used for snapshots). */
    fun getBytes(path: String, timeoutMs: Int = 8_000): ByteArray {
        val conn = open("GET", path, timeoutMs, timeoutMs)
        try {
            return conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Opens [path] for a response that keeps streaming (like the event feed) and returns the
     * connection. The caller reads `inputStream` and must call `disconnect()` when done.
     */
    fun openStream(path: String, readTimeoutMs: Int): HttpURLConnection = open("GET", path, 8_000, readTimeoutMs)

    /**
     * Starts a POST to [path] whose body is written over time (two-way talk). Returns the
     * connection and its output stream; close the stream, then disconnect, to finish.
     *
     * Dahua firmware expects a Content-Length up front and ignores chunked uploads, so like the
     * official apps we announce a huge length ([declaredLength]) and simply stop sending when done.
     */
    fun openUpload(path: String, contentType: String, declaredLength: Long = 9_999_999L): Pair<HttpURLConnection, OutputStream> {
        // Make sure we have a fresh challenge first; an upload can't be retried after a 401
        // because its body has already been streamed.
        if (!basicOnly) refreshChallenge()
        val conn = (URL(base + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 8_000
            readTimeout = 0
            useCaches = false
            setFixedLengthStreamingMode(declaredLength)
            setRequestProperty("Content-Type", contentType)
            setRequestProperty("Connection", "keep-alive")
            authHeader("POST", path)?.let { setRequestProperty("Authorization", it) }
        }
        return conn to conn.outputStream
    }

    // ---- internals ----

    /** Opens a request, logging in as needed. Throws [AuthException] on a wrong password. */
    private fun open(method: String, path: String, connectMs: Int, readMs: Int): HttpURLConnection {
        repeat(3) { attempt ->
            val conn = (URL(base + path).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = connectMs
                readTimeout = readMs
                useCaches = false
                instanceFollowRedirects = false
                authHeader(method, path)?.let { setRequestProperty("Authorization", it) }
            }
            val code = conn.responseCode
            if (code in 200..299) return conn
            val wwwAuth = conn.getHeaderField("WWW-Authenticate")
            conn.errorStream?.close()
            conn.disconnect()
            if (code != 401) throw IOException("HTTP $code from $path")
            val next = DigestChallenge.parse(wwwAuth)
            when {
                next != null -> { challenge = next; basicOnly = false }
                wwwAuth?.startsWith("Basic", ignoreCase = true) == true && !basicOnly -> basicOnly = true
                else -> throw AuthException("The camera didn't accept the username or password")
            }
            // A second 401 straight after a fresh challenge means the password is wrong.
            if (attempt >= 1 && next != null && !next.isStale(wwwAuth)) throw AuthException("The camera didn't accept the username or password")
        }
        throw AuthException("The camera didn't accept the username or password")
    }

    /** Fetches a fresh Digest challenge by making a cheap request that the camera will 401. */
    private fun refreshChallenge() {
        val conn = (URL("$base/cgi-bin/magicBox.cgi?action=getDeviceType").openConnection() as HttpURLConnection)
        try {
            conn.connectTimeout = 8_000; conn.readTimeout = 8_000
            if (conn.responseCode == 401) {
                val h = conn.getHeaderField("WWW-Authenticate")
                DigestChallenge.parse(h)?.let { challenge = it } ?: run { if (h?.startsWith("Basic", true) == true) basicOnly = true }
            }
            conn.errorStream?.close()
        } catch (_: IOException) {
            // Fall through: the upload itself will report the real problem.
        } finally {
            conn.disconnect()
        }
    }

    private fun authHeader(method: String, path: String): String? = when {
        basicOnly -> "Basic " + Base64.getEncoder().encodeToString("$user:$password".toByteArray())
        else -> challenge?.authorization(user, password, method, path)
    }

    /** True if [header] says the nonce expired (so a retry with the new one is worth it). */
    private fun DigestChallenge.isStale(header: String?) = header?.contains("stale=true", ignoreCase = true) == true
}

/** Reads lines from a streaming response without buffering more than needed. */
fun InputStream.lineSequenceUtf8(): Sequence<String> = bufferedReader(Charsets.UTF_8).lineSequence()

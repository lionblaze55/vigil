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
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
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
    private val https: Boolean = false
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
     * Starts a POST to [path] whose body is written over time (talk over HTTP). Returns the
     * socket: write the body to it, and close it to finish.
     *
     * The API wants a Content-Length up front and doesn't take chunked uploads, so a huge length is
     * announced and sending simply stops when done (its own documentation does the same). A plain
     * socket is used because HttpURLConnection won't let us read an early refusal while uploading.
     */
    fun openUpload(path: String, contentType: String, declaredLength: Long = 9_999_999L): Socket {
        // An empty POST first, to get a login challenge: the real body can't be sent twice.
        val probe = post(path, contentType, 0)
        try {
            probe.soTimeout = 8_000
            val head = probe.getInputStream().bufferedReader().lineSequence().takeWhile { it.isNotEmpty() }.toList()
            if (head.firstOrNull()?.contains(" 401") == true) {
                val auth = head.firstOrNull { it.startsWith("WWW-Authenticate:", ignoreCase = true) }?.substringAfter(':')?.trim()
                DigestChallenge.parse(auth)?.let {
                    challenge = it
                    basicOnly = false
                }
                    ?: run { if (auth?.startsWith("Basic", ignoreCase = true) == true) basicOnly = true }
            }
        } finally {
            probe.close()
        }
        return post(path, contentType, declaredLength)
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
                next != null -> {
                    challenge = next
                    basicOnly = false
                }
                wwwAuth?.startsWith("Basic", ignoreCase = true) == true && !basicOnly -> basicOnly = true
                else -> throw AuthException("The camera didn't accept the username or password")
            }
            // A second 401 straight after a fresh challenge means the password is wrong.
            if (attempt >= 1 &&
                next != null &&
                !next.isStale(wwwAuth)
            ) {
                throw AuthException("The camera didn't accept the username or password")
            }
        }
        throw AuthException("The camera didn't accept the username or password")
    }

    /** Connects and sends the headers of a POST announcing [length] bytes, logged in if we can be. */
    private fun post(path: String, contentType: String, length: Long): Socket {
        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(host, port), 8_000)
            socket.tcpNoDelay = true
            val auth = authHeader("POST", path)?.let { "Authorization: $it\r\n" }.orEmpty()
            socket.getOutputStream().write(
                (
                    "POST $path HTTP/1.1\r\nHost: $host:$port\r\n$auth" +
                        "Content-Type: $contentType\r\nContent-Length: $length\r\n\r\n"
                    ).toByteArray()
            )
            return socket
        } catch (e: IOException) {
            socket.close()
            throw e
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

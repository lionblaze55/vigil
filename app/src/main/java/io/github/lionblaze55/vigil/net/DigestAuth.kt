/*
 * HTTP Digest authentication (RFC 7616 / 2617), the login scheme Amcrest and Dahua cameras use
 * for their HTTP API. Android's HttpURLConnection doesn't do Digest by itself, so this builds the
 * Authorization header from the camera's 401 challenge.
 *
 * How it works, in short:
 *   1. We send a request without credentials and the camera replies 401 with a header like
 *        WWW-Authenticate: Digest realm="Login to AMC...", qop="auth", nonce="abc", opaque="xyz"
 *   2. We hash username, realm, password, method, path and the nonce together (MD5 by default)
 *      and send the request again with that hash in an Authorization header.
 *
 * The camera's password never travels over the network, only the hash does.
 */
package io.github.lionblaze55.vigil.net

import java.security.MessageDigest
import java.security.SecureRandom

/** A parsed `WWW-Authenticate: Digest ...` challenge plus the counter for reusing its nonce. */
class DigestChallenge(
    val realm: String,
    val nonce: String,
    val qop: String?,
    val opaque: String?,
    val algorithm: String,
) {
    /** How many times this nonce has been used (the "nc" value). Cameras require it to go up. */
    private var count = 0

    /**
     * The `Authorization` header value for a request with [method] (GET, POST) to [uri]
     * (the path plus query, like `/cgi-bin/ptz.cgi?action=stop`).
     */
    @Synchronized
    fun authorization(user: String, password: String, method: String, uri: String, cnonce: String = newCnonce()): String {
        count++
        val nc = "%08x".format(count)
        val md = if (algorithm.uppercase().startsWith("SHA-256")) "SHA-256" else "MD5"
        var ha1 = hash(md, "$user:$realm:$password")
        if (algorithm.uppercase().endsWith("-SESS")) ha1 = hash(md, "$ha1:$nonce:$cnonce")
        val ha2 = hash(md, "$method:$uri")
        // Cameras offer qop="auth" (sometimes "auth,auth-int"); we always pick plain "auth".
        val useQop = qop?.split(',')?.map { it.trim() }?.firstOrNull { it == "auth" }
        val response = if (useQop != null) hash(md, "$ha1:$nonce:$nc:$cnonce:$useQop:$ha2") else hash(md, "$ha1:$nonce:$ha2")
        return buildString {
            append("Digest username=\"").append(user).append("\", realm=\"").append(realm)
            append("\", nonce=\"").append(nonce).append("\", uri=\"").append(uri)
            append("\", algorithm=").append(algorithm)
            append(", response=\"").append(response).append('"')
            if (opaque != null) append(", opaque=\"").append(opaque).append('"')
            if (useQop != null) append(", qop=").append(useQop).append(", nc=").append(nc).append(", cnonce=\"").append(cnonce).append('"')
        }
    }

    companion object {
        private val random = SecureRandom()

        /**
         * Parses a `WWW-Authenticate` header. Returns null if it isn't a Digest challenge
         * (for example a camera that only does Basic auth).
         */
        fun parse(header: String?): DigestChallenge? {
            if (header == null || !header.trimStart().startsWith("Digest", ignoreCase = true)) return null
            val params = parseParams(header.trimStart().substring(6))
            return DigestChallenge(
                realm = params["realm"] ?: return null,
                nonce = params["nonce"] ?: return null,
                qop = params["qop"],
                opaque = params["opaque"],
                algorithm = params["algorithm"] ?: "MD5",
            )
        }

        /** `a="1", b=2, c="x, y"` as a map. Commas inside quotes are kept. */
        internal fun parseParams(s: String): Map<String, String> {
            val out = mutableMapOf<String, String>()
            val re = Regex("""(\w+)\s*=\s*(?:"((?:[^"\\]|\\.)*)"|([^,\s]*))""")
            for (m in re.findAll(s)) out[m.groupValues[1].lowercase()] = m.groupValues[2].ifEmpty { m.groupValues[3] }
            return out
        }

        private fun newCnonce(): String = ByteArray(8).also { random.nextBytes(it) }.joinToString("") { "%02x".format(it) }

        private fun hash(alg: String, s: String): String =
            MessageDigest.getInstance(alg).digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}

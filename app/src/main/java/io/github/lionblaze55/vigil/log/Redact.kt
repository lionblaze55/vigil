/*
 * Takes logins out of text before it's written to the log. The log is meant to be shared in a bug
 * report, and camera addresses often carry the login: rtsp://admin:secret@192.168.1.50/...
 */
package io.github.lionblaze55.vigil.log

private val URL_LOGIN = Regex("""(\w+://)[^\s/]*@""")
private val PARAMETER = Regex("""(?i)\b(user(?:name)?|password|passwd|pwd|pass|token)=[^&\s"']+""")
private val AUTH_HEADER = Regex("""(?i)(authorization:\s*)[^\r\n]+""")

/** [text] without logins: in addresses, in `password=...` parameters and in login headers. */
fun redact(text: String): String = text
    .replace(URL_LOGIN, "$1***@")
    .replace(PARAMETER, "$1=***")
    .replace(AUTH_HEADER, "$1***")

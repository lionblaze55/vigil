/*
 * The camera's sound, on its way into a clip. MP4 files hold AAC. Some cameras send AAC and some
 * send G.711, so this unpacks the first and converts the second, and the rest of the recorder
 * doesn't have to know which it was.
 */
package io.github.lionblaze55.vigil.record

/** Turns sound packets of [track] into AAC frames, timed by [clock]. */
class SoundTrack(track: SdpTrack, private val clock: RtpClock) {
    private val aac = if (track.codec == "MPEG4-GENERIC") AacDepacketizer(track.fmtp, clock) else null
    private val g711 = if (aac == null) G711ToAac(ulaw = track.codec == "PCMU") else null

    /** What the MP4 header needs to know. */
    val params: AudioParams = aac?.let { AudioParams(it.sampleRate, it.channels, it.config) } ?: g711!!.params

    /** The AAC frames in one packet. May be empty: the converter hands them out in its own time. */
    fun push(p: RtpPacket): List<Sample> = aac?.push(p) ?: g711!!.push(p, clock.toUs(p.timestamp))

    /** Lets go of the converter. */
    fun close() {
        g711?.close()
    }

    companion object {
        /** The camera's microphone among [tracks], or null if it has none we can record. */
        fun choose(tracks: List<SdpTrack>): SdpTrack? = tracks.firstOrNull {
            // "sendonly" is the camera's speaker, not its microphone (see camera/TalkSinks.kt).
            it.media == "audio" && it.direction != "sendonly" && it.codec in setOf("MPEG4-GENERIC", "PCMA", "PCMU")
        }
    }
}

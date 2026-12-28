/*
 * Turning RTP packets back into whole video frames and audio frames.
 *
 * A camera can't send a 200 KB key frame in one network packet, so RTP splits it up; these
 * classes glue the pieces back together:
 *
 *   H.264 (RFC 6184)  single NAL units, STAP-A (several small NALs in one packet) and FU-A
 *                     (one big NAL split across packets).
 *   H.265 (RFC 7798)  the same ideas with different numbers: AP (48) and FU (49).
 *   AAC   (RFC 3640)  "mpeg4-generic": a packet holds a few AAC frames behind a table of sizes.
 *   G.711             each packet is just A-law or u-law bytes.
 *
 * Video frames come out in Annex-B form (each NAL behind a 00 00 00 01 start code), which is what
 * Android's MediaMuxer and MediaCodec take. Parameter sets (SPS/PPS/VPS) are taken out of the
 * frames and kept separately, because MP4 stores them once in the file header.
 */
package io.github.lionblaze55.vigil.record

import java.io.ByteArrayOutputStream
import java.util.Base64

/** One complete frame. [ptsUs] counts from the start of the connection. */
class Sample(val video: Boolean, val data: ByteArray, val ptsUs: Long, val key: Boolean)

/**
 * Converts 32-bit RTP timestamps to microseconds, handling the wrap at 2^32 (every 13 hours at
 * 90 kHz). [arrival] is asked once, at the first packet: it says when that packet arrived
 * relative to the connection start, which lines the audio and video tracks up with each other.
 */
class RtpClock(private val clockRate: Int, private val arrival: () -> Long = { 0L }) {
    private var startUs = 0L
    private var first = -1L
    private var last = 0L
    private var wraps = 0L

    /** The time of RTP timestamp [ts], in microseconds since the connection started. */
    fun toUs(ts: Long): Long {
        if (first < 0) {
            first = ts
            last = ts
            startUs = arrival()
        }
        // A big backwards jump means the counter wrapped past 2^32.
        if (ts < last && last - ts > 0x8000_0000L) wraps++
        last = ts
        val ticks = ts + (wraps shl 32) - first
        return startUs + ticks * 1_000_000L / clockRate
    }
}

/** The codec details a recorder needs to describe the video track in an MP4 file. */
class VideoParams(val hevc: Boolean, val vps: ByteArray?, val sps: ByteArray, val pps: ByteArray) {
    val mime get() = if (hevc) "video/hevc" else "video/avc"

    /** Picture size read from the SPS, or 1920x1080 if it can't be parsed. */
    val size: Pair<Int, Int> by lazy {
        runCatching { if (hevc) SpsParser.h265(sps) else SpsParser.h264(sps) }.getOrNull() ?: (1920 to 1080)
    }

    /** MediaFormat "csd" buffers: H.264 has SPS and PPS separately, H.265 all three in one. */
    fun csd(): List<ByteArray> = if (hevc) {
        listOf(START + (vps ?: ByteArray(0)) + START + sps + START + pps)
    } else {
        listOf(START + sps, START + pps)
    }

    /** True if [o] describes the same video, so both can go in one file. */
    fun sameAs(o: VideoParams?) = o != null && o.hevc == hevc && o.sps.contentEquals(sps) && o.pps.contentEquals(pps)

    companion object {
        val START = byteArrayOf(0, 0, 0, 1)
    }
}

/**
 * Rebuilds H.264 or H.265 frames. Feed every video packet to [push]; it returns frames as they
 * complete (on the RTP marker bit, or when the timestamp moves on). [params] holds the latest
 * parameter sets, from the SDP at first and from the stream after that.
 */
class VideoDepacketizer(private val hevc: Boolean, fmtp: Map<String, String>, private val clock: RtpClock) {
    private var vps: ByteArray? = null
    private var sps: ByteArray? = null
    private var pps: ByteArray? = null
    private val frame = ByteArrayOutputStream(256 * 1024)
    private var frameTs = -1L
    private var frameKey = false
    private val fu = ByteArrayOutputStream(256 * 1024)
    private var fuActive = false
    private var lastSeq = -1

    @Volatile var params: VideoParams? = null
        private set

    init {
        // Parameter sets announced in the SDP, so recording can start before the first key frame.
        val b64 = Base64.getDecoder()
        if (hevc) {
            fmtp["sprop-vps"]?.let { vps = runCatching { b64.decode(it) }.getOrNull() }
            fmtp["sprop-sps"]?.let { sps = runCatching { b64.decode(it) }.getOrNull() }
            fmtp["sprop-pps"]?.let { pps = runCatching { b64.decode(it) }.getOrNull() }
        } else {
            fmtp["sprop-parameter-sets"]?.split(',')?.forEach { s ->
                val nal = runCatching { b64.decode(s.trim()) }.getOrNull() ?: return@forEach
                when (nal[0].toInt() and 0x1F) {
                    7 -> sps = nal
                    8 -> pps = nal
                }
            }
        }
        updateParams()
    }

    /** Adds a packet. Returns the frames it completed: usually none or one. */
    fun push(p: RtpPacket): List<Sample> {
        val out = ArrayList<Sample>(1)
        // Packets of the next frame arrived: the previous one is done even without a marker.
        if (frameTs >= 0 && p.timestamp != frameTs) finish()?.let { out += it }
        // A lost packet in the middle of a fragmented NAL makes that NAL useless.
        if (lastSeq >= 0 && p.seq != ((lastSeq + 1) and 0xFFFF)) fuActive = false
        lastSeq = p.seq
        frameTs = p.timestamp
        if (hevc) pushH265(p) else pushH264(p)
        if (p.marker) finish()?.let { out += it }
        return out
    }

    /** Adds an H.264 packet. The names and numbers are from RFC 6184. */
    private fun pushH264(p: RtpPacket) {
        val d = p.payload
        val o = p.offset
        val n = p.length
        when (val type = d[o].toInt() and 0x1F) {
            in 1..23 -> addNal(d, o, n)
            24 -> { // STAP-A: [16-bit size][NAL] repeated
                var i = o + 1
                while (i + 2 <= o + n) {
                    val size = ((d[i].toInt() and 0xFF) shl 8) or (d[i + 1].toInt() and 0xFF)
                    i += 2
                    if (size <= 0 || i + size > o + n) break
                    addNal(d, i, size)
                    i += size
                }
            }
            28 -> { // FU-A: [FU indicator][FU header: S E R type][piece of the NAL]
                val h = d[o + 1].toInt()
                val start = h and 0x80 != 0
                val end = h and 0x40 != 0
                if (start) {
                    fu.reset()
                    fuActive = true
                    fu.write((d[o].toInt() and 0xE0) or (h and 0x1F)) // rebuild the NAL header
                }
                if (!fuActive) return
                fu.write(d, o + 2, n - 2)
                if (end) {
                    fuActive = false
                    val nal = fu.toByteArray()
                    addNal(nal, 0, nal.size)
                }
            }
            else -> if (type == 0 || type > 29) return // reserved types: ignore
        }
    }

    /** Adds an H.265 packet. The names and numbers are from RFC 7798. */
    private fun pushH265(p: RtpPacket) {
        val d = p.payload
        val o = p.offset
        val n = p.length
        if (n < 3) return
        when ((d[o].toInt() shr 1) and 0x3F) {
            48 -> { // AP: 2-byte payload header, then [16-bit size][NAL] repeated
                var i = o + 2
                while (i + 2 <= o + n) {
                    val size = ((d[i].toInt() and 0xFF) shl 8) or (d[i + 1].toInt() and 0xFF)
                    i += 2
                    if (size <= 0 || i + size > o + n) break
                    addNal(d, i, size)
                    i += size
                }
            }
            49 -> { // FU: 2-byte payload header, 1-byte FU header [S E type], then the piece
                val h = d[o + 2].toInt()
                val start = h and 0x80 != 0
                val end = h and 0x40 != 0
                if (start) {
                    fu.reset()
                    fuActive = true
                    val type = h and 0x3F
                    fu.write((d[o].toInt() and 0x81) or (type shl 1)) // rebuild the 2-byte NAL header
                    fu.write(d[o + 1].toInt())
                }
                if (!fuActive) return
                fu.write(d, o + 3, n - 3)
                if (end) {
                    fuActive = false
                    val nal = fu.toByteArray()
                    addNal(nal, 0, nal.size)
                }
            }
            50 -> {} // PACI: not used by cameras
            else -> addNal(d, o, n)
        }
    }

    /** Adds one NAL unit to the frame being built, or stores it if it's a parameter set. */
    private fun addNal(d: ByteArray, o: Int, n: Int) {
        if (n <= 0) return
        if (hevc) {
            when (val t = (d[o].toInt() shr 1) and 0x3F) {
                32 -> {
                    vps = d.copyOfRange(o, o + n)
                    updateParams()
                    return
                }
                33 -> {
                    sps = d.copyOfRange(o, o + n)
                    updateParams()
                    return
                }
                34 -> {
                    pps = d.copyOfRange(o, o + n)
                    updateParams()
                    return
                }
                35 -> return // access unit delimiter: not needed in MP4
                in 16..21 -> frameKey = true // IRAP pictures (IDR, CRA, BLA) are key frames
                else -> if (t > 40) return // reserved/unspecified
            }
        } else {
            when (d[o].toInt() and 0x1F) {
                7 -> {
                    sps = d.copyOfRange(o, o + n)
                    updateParams()
                    return
                }
                8 -> {
                    pps = d.copyOfRange(o, o + n)
                    updateParams()
                    return
                }
                9 -> return // access unit delimiter
                5 -> frameKey = true // IDR slice
            }
        }
        frame.write(VideoParams.START)
        frame.write(d, o, n)
    }

    /** Hands over the frame collected so far, or null if there's nothing in it. */
    private fun finish(): Sample? {
        if (frame.size() == 0 || frameTs < 0) {
            frameKey = false
            return null
        }
        val s = Sample(true, frame.toByteArray(), clock.toUs(frameTs), frameKey)
        frame.reset()
        frameKey = false
        return s
    }

    /** Builds [params] once all the parameter sets are there. */
    private fun updateParams() {
        val s = sps ?: return
        val p = pps ?: return
        if (hevc && vps == null) return
        val next = VideoParams(hevc, vps, s, p)
        if (!next.sameAs(params)) params = next
    }
}

/**
 * AAC frames from RFC 3640 "mpeg4-generic" packets (AAC-hbr mode, what Dahua sends):
 *
 *   [AU-headers-length: 16 bits, in bits][AU header: size (13 bits) + index (3 bits)]...[frames]
 *
 * Every frame holds 1024 samples, so the n-th frame in a packet starts 1024*n ticks later.
 */
class AacDepacketizer(fmtp: Map<String, String>, private val clock: RtpClock) {
    private val sizeBits = fmtp["sizelength"]?.toIntOrNull() ?: 13
    private val indexBits = fmtp["indexlength"]?.toIntOrNull() ?: 3
    private val deltaBits = fmtp["indexdeltalength"]?.toIntOrNull() ?: 3

    /** The AudioSpecificConfig from the SDP ("config=1408"), used as the MP4 track's csd-0. */
    val config: ByteArray =
        fmtp["config"]?.let { hex -> ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() } }
            ?: byteArrayOf(0x14, 0x08)

    /** Sample rate and channels decoded from [config]. */
    val sampleRate: Int get() = RATES.getOrElse(((config[0].toInt() and 0x07) shl 1) or ((config[1].toInt() and 0x80) shr 7)) { 16000 }
    val channels: Int get() = ((config[1].toInt() shr 3) and 0x0F).coerceAtLeast(1)

    /** The AAC frames in one packet. */
    fun push(p: RtpPacket): List<Sample> {
        val d = p.payload
        var o = p.offset
        val end = p.offset + p.length
        if (p.length < 4) return emptyList()
        val headerBits = ((d[o].toInt() and 0xFF) shl 8) or (d[o + 1].toInt() and 0xFF)
        o += 2
        val headerBytes = (headerBits + 7) / 8
        val bits = BitReader(d, o, headerBytes)
        val sizes = mutableListOf<Int>()
        var read = 0
        while (read + sizeBits <= headerBits) {
            sizes += bits.read(sizeBits)
            bits.read(if (sizes.size == 1) indexBits else deltaBits)
            read += sizeBits + if (sizes.size == 1) indexBits else deltaBits
        }
        o += headerBytes
        val out = ArrayList<Sample>(sizes.size)
        sizes.forEachIndexed { i, size ->
            if (o + size > end) return out
            out += Sample(false, d.copyOfRange(o, o + size), clock.toUs(p.timestamp + i * 1024L), true)
            o += size
        }
        return out
    }

    companion object {
        val RATES = intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)
    }
}

/** Reads big-endian bit fields. Used for AAC headers and SPS parsing. */
class BitReader(private val d: ByteArray, private val start: Int, private val len: Int) {
    private var pos = 0

    /** The next [n] bits as a number. Past the end it reads zeros. */
    fun read(n: Int): Int {
        var v = 0
        repeat(n) {
            val byte = start + (pos ushr 3)
            val bit = if (byte < start + len) (d[byte].toInt() shr (7 - (pos and 7))) and 1 else 0
            v = (v shl 1) or bit
            pos++
        }
        return v
    }

    /** Skips [n] bits. */
    fun skip(n: Int) {
        pos += n
    }

    /** Exp-Golomb unsigned value, the variable-length integers SPS fields use. */
    fun ue(): Int {
        var zeros = 0
        while (read(1) == 0 && zeros < 31) zeros++
        return (1 shl zeros) - 1 + read(zeros)
    }

    /** Exp-Golomb signed value. */
    fun se(): Int {
        val k = ue()
        return if (k and 1 == 1) (k + 1) / 2 else -(k / 2)
    }
}

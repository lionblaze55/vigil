/*
 * Writes one clip as an MP4 with Android's MediaMuxer: the camera's video frames as they are,
 * plus AAC audio. Also holds [G711ToAac], which converts G.711 camera audio (which MP4 can't
 * hold) to AAC on the fly.
 */
package io.github.lionblaze55.vigil.record

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import io.github.lionblaze55.vigil.live.G711
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The audio track's format for the MP4 header: AAC with its AudioSpecificConfig. */
class AudioParams(val sampleRate: Int, val channels: Int, val config: ByteArray)

/**
 * One MP4 file being written. Created by the recorder when [MotionGate] opens a clip; [finish]
 * closes it, names it and calls [onDone] with the finished file.
 */
class ClipWriter(private val part: File, video: VideoParams, audio: AudioParams?, private val onDone: (File?) -> Unit) : ClipSink {
    private val muxer = MediaMuxer(part.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private val videoTrack: Int
    private val audioTrack: Int
    private val info = MediaCodec.BufferInfo()
    private var firstUs = -1L
    private var lastVideoUs = 0L
    private val lastUs = LongArray(2) { -1 }
    private var written = 0

    init {
        val (w, h) = video.size
        val vf = MediaFormat.createVideoFormat(video.mime, w, h)
        video.csd().forEachIndexed { i, b -> vf.setByteBuffer("csd-$i", ByteBuffer.wrap(b)) }
        videoTrack = muxer.addTrack(vf)
        audioTrack = if (audio != null) {
            val af = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, audio.sampleRate, audio.channels)
            af.setByteBuffer("csd-0", ByteBuffer.wrap(audio.config))
            muxer.addTrack(af)
        } else {
            -1
        }
        muxer.start()
    }

    override val durationUs: Long get() = if (firstUs < 0) 0 else lastVideoUs - firstUs

    override fun write(s: Sample) {
        if (firstUs < 0) {
            if (!s.video || !s.key) return // a clip must begin with a video key frame
            firstUs = s.ptsUs
        }
        val track = if (s.video) videoTrack else audioTrack
        if (track < 0) return
        val slot = if (s.video) 0 else 1
        var t = s.ptsUs - firstUs
        if (t < 0) return // audio from just before the first key frame
        // Audio timestamps must rise; nudge duplicates forward by 1 µs. Video is left alone:
        // with B-frames (rare on cameras) display times legitimately go back and forth.
        if (!s.video && t <= lastUs[slot]) t = lastUs[slot] + 1
        lastUs[slot] = t
        if (s.video) lastVideoUs = s.ptsUs
        info.set(0, s.data.size, t, if (s.key && s.video) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
        muxer.writeSampleData(track, ByteBuffer.wrap(s.data), info)
        written++
    }

    override fun finish() {
        val ok = runCatching { muxer.stop() }.isSuccess && written > 0
        runCatching { muxer.release() }
        if (!ok) {
            part.delete()
            onDone(null)
            return
        }
        onDone(ClipLibrary.finish(part, ((durationUs + 500_000) / 1_000_000).toInt().coerceAtLeast(1)))
    }
}

/**
 * Converts G.711 audio to AAC for MP4. G.711 runs at 8 kHz; it's doubled to 16 kHz (by
 * averaging neighbouring samples) because not every phone's AAC encoder accepts 8 kHz.
 */
class G711ToAac(private val ulaw: Boolean) {
    private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
    private val info = MediaCodec.BufferInfo()
    private var prev: Short = 0

    /** AAC-LC, 16 kHz, mono: the two-byte AudioSpecificConfig 0x14 0x08. */
    val params = AudioParams(16000, 1, byteArrayOf(0x14, 0x08))

    init {
        val f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 16000, 1)
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        f.setInteger(MediaFormat.KEY_BIT_RATE, 32_000)
        f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
        codec.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
    }

    /** Encodes one G.711 packet starting at [ptsUs]. Returns any AAC frames that came out. */
    fun push(p: RtpPacket, ptsUs: Long): List<Sample> {
        val pcm = ShortArray(p.length * 2)
        for (i in 0 until p.length) {
            val b = p.payload[p.offset + i]
            val s = if (ulaw) G711.ulawToLinear(b) else G711.alawToLinear(b)
            pcm[i * 2] = ((prev + s) / 2).toShort() // the in-between sample
            pcm[i * 2 + 1] = s
            prev = s
        }
        val idx = codec.dequeueInputBuffer(5_000)
        if (idx >= 0) {
            val buf = codec.getInputBuffer(idx)!!
            buf.clear()
            buf.order(ByteOrder.nativeOrder()) // PCM goes in as native-endian 16-bit samples
            val n = minOf(pcm.size, buf.remaining() / 2)
            for (i in 0 until n) buf.putShort(pcm[i])
            codec.queueInputBuffer(idx, 0, n * 2, ptsUs, 0)
        }
        val out = mutableListOf<Sample>()
        while (true) {
            val o = codec.dequeueOutputBuffer(info, 0)
            if (o < 0) break
            if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && info.size > 0) {
                val b = codec.getOutputBuffer(o)!!
                val data = ByteArray(info.size)
                b.position(info.offset)
                b.get(data)
                out += Sample(false, data, info.presentationTimeUs, true)
            }
            codec.releaseOutputBuffer(o, false)
        }
        return out
    }

    /** Lets go of the encoder. */
    fun close() {
        runCatching { codec.stop() }
        codec.release()
    }
}

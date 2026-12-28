/*
 * Motion detection on the phone, for cameras that can't report motion themselves (or when
 * "Detect on this phone" is chosen).
 *
 * To stay light on the battery it only decodes key frames, which arrive every second or two and
 * can be decoded on their own. Each decoded picture is shrunk to a 32 x 18 grid of brightness
 * averages and compared with the previous one:
 *
 *   - a cell "changed" if its brightness moved by more than a threshold,
 *   - there's motion if enough cells changed,
 *   - but if nearly every cell changed at once, that's the light changing (night vision switching
 *     on, a lamp, a cloud), not something moving, so it's ignored.
 *
 * Sensitivity (1-10) lowers both thresholds. The pre-roll makes up for the key-frame delay, so
 * clips still begin before the movement.
 */
package io.github.lionblaze55.vigil.record

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Build
import java.nio.ByteBuffer
import kotlin.math.abs

/** The comparison itself, separate from decoding so it can be tested. */
object MotionGrid {
    const val W = 32
    const val H = 18

    /** Per-cell brightness change (0-255) that counts as "changed" at [sensitivity] 1..10. */
    fun pixelThreshold(sensitivity: Int) = 40 - 3 * sensitivity.coerceIn(1, 10)

    /** Share of cells that must change for motion at [sensitivity]: 7.3% at 1 down to 1% at 10. */
    fun areaThreshold(sensitivity: Int) = 0.08f - 0.007f * sensitivity.coerceIn(1, 10)

    /** True if [cur] differs from [prev] like something moved. */
    fun moved(prev: IntArray, cur: IntArray, sensitivity: Int): Boolean {
        val px = pixelThreshold(sensitivity)
        val changed = prev.indices.count { abs(prev[it] - cur[it]) > px }
        val share = changed.toFloat() / prev.size
        return share >= areaThreshold(sensitivity) && share < 0.85f
    }

    /** Averages a luma plane down to the grid. [get] reads the pixel at (x, y). */
    inline fun fromLuma(width: Int, height: Int, get: (Int, Int) -> Int): IntArray {
        val out = IntArray(W * H)
        val cw = width / W
        val ch = height / H
        val step = maxOf(1, minOf(cw, ch) / 4) // sample a 4x4-ish pattern per cell, not every pixel
        for (gy in 0 until H) {
            for (gx in 0 until W) {
                var sum = 0
                var n = 0
                var y = gy * ch
                while (y < (gy + 1) * ch) {
                    var x = gx * cw
                    while (x < (gx + 1) * cw) {
                        sum += get(x, y)
                        n++
                        x += step
                    }
                    y += step
                }
                out[gy * W + gx] = if (n > 0) sum / n else 0
            }
        }
        return out
    }
}

/** Decodes key frames of one stream and reports motion. Not thread-safe: use from the recorder thread. */
class SoftMotion(params: VideoParams, private val sensitivity: Int) {
    private val codec: MediaCodec = MediaCodec.createDecoderByType(params.mime)
    private val info = MediaCodec.BufferInfo()
    private var prev: IntArray? = null

    init {
        val (w, h) = params.size
        val f = MediaFormat.createVideoFormat(params.mime, w, h)
        params.csd().forEachIndexed { i, b -> f.setByteBuffer("csd-$i", ByteBuffer.wrap(b)) }
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
        if (Build.VERSION.SDK_INT >= 30) f.setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
        codec.configure(f, null, null, 0)
        codec.start()
    }

    /** Feeds a key frame. Returns true/false once a picture is compared, or null if none came out yet. */
    fun feed(key: Sample): Boolean? {
        val idx = codec.dequeueInputBuffer(10_000)
        if (idx >= 0) {
            val buf = codec.getInputBuffer(idx)!!
            buf.clear()
            if (key.data.size <= buf.remaining()) {
                buf.put(key.data)
                codec.queueInputBuffer(idx, 0, key.data.size, key.ptsUs, 0)
            } else {
                codec.queueInputBuffer(idx, 0, 0, key.ptsUs, 0)
            }
        }
        var result: Boolean? = null
        while (true) {
            val o = codec.dequeueOutputBuffer(info, 20_000)
            if (o < 0) break
            codec.getOutputImage(o)?.use { img ->
                val y = img.planes[0]
                val buf = y.buffer
                val rs = y.rowStride
                val ps = y.pixelStride
                val grid = MotionGrid.fromLuma(img.width, img.height) { x, yy -> buf.get(yy * rs + x * ps).toInt() and 0xFF }
                prev?.let { result = MotionGrid.moved(it, grid, sensitivity) }
                prev = grid
            }
            codec.releaseOutputBuffer(o, false)
        }
        return result
    }

    /** Lets go of the video decoder. */
    fun close() {
        runCatching { codec.stop() }
        codec.release()
    }
}

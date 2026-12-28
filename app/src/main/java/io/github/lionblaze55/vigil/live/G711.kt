/*
 * G.711 audio: the 8 kHz telephone codec cameras use for two-way talk (and some for their
 * microphone). Each 16-bit sample becomes one byte. A-law is the European variant Dahua uses;
 * u-law (mu-law) is the North American one.
 *
 * These are the standard ITU-T G.711 reference algorithms.
 */
package io.github.lionblaze55.vigil.live

/** Converts single samples between 16-bit sound and the two kinds of G.711. */
object G711 {
    /** One 16-bit PCM sample to A-law. */
    fun linearToAlaw(pcm: Short): Byte {
        var s = pcm.toInt()
        val sign = if (s >= 0) 0xD5 else 0x55
        if (s < 0) s = -s - 1
        s = s.coerceAtMost(32767)
        // Find the segment (exponent): the position of the highest set bit above bit 7.
        val seg = when {
            s < 256 -> 0
            s < 512 -> 1
            s < 1024 -> 2
            s < 2048 -> 3
            s < 4096 -> 4
            s < 8192 -> 5
            s < 16384 -> 6
            else -> 7
        }
        val mantissa = if (seg == 0) (s shr 4) and 0x0F else (s shr (seg + 3)) and 0x0F
        return (((seg shl 4) or mantissa) xor sign).toByte()
    }

    /** One A-law byte back to 16-bit PCM. */
    fun alawToLinear(a: Byte): Short {
        val v = (a.toInt() and 0xFF) xor 0x55
        val seg = (v and 0x70) shr 4
        var t = (v and 0x0F) shl 4
        t = when (seg) {
            0 -> t + 8
            1 -> t + 0x108
            else -> (t + 0x108) shl (seg - 1)
        }
        return (if (v and 0x80 != 0) t else -t).toShort()
    }

    /** One 16-bit PCM sample to u-law. */
    fun linearToUlaw(pcm: Short): Byte {
        var s = pcm.toInt()
        val sign = if (s < 0) 0x80 else 0
        if (s < 0) s = -s
        s = minOf(s, 32635) + 0x84 // the codec's bias, which makes the segments powers of two
        val seg = (31 - Integer.numberOfLeadingZeros(s)) - 7
        return (sign or (seg shl 4) or ((s shr (seg + 3)) and 0x0F)).inv().toByte()
    }

    /** One u-law byte to 16-bit PCM. */
    fun ulawToLinear(u: Byte): Short {
        val v = (u.toInt() and 0xFF).inv() and 0xFF
        var t = ((v and 0x0F) shl 3) + 0x84
        t = t shl ((v and 0x70) shr 4)
        return (if (v and 0x80 != 0) 0x84 - t else t - 0x84).toShort()
    }
}

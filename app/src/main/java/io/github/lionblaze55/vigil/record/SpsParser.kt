/*
 * Reads the picture size out of an H.264 or H.265 SPS (sequence parameter set). MP4 files need
 * the width and height in their header, and the camera only tells us inside the SPS.
 *
 * Only the fields before the size are walked through; everything after is ignored. Field names
 * follow the H.264 (7.3.2.1) and H.265 (7.3.2.2) specs so they can be checked against them.
 */
package io.github.lionblaze55.vigil.record

/** Finds the picture size in an SPS. */
object SpsParser {
    /** Width and height from an H.264 SPS (including its 1-byte NAL header). */
    fun h264(nal: ByteArray): Pair<Int, Int> {
        val d = unescape(nal, 1)
        val r = BitReader(d, 0, d.size)
        val profile = r.read(8)
        r.skip(16) // constraint flags + level_idc
        r.ue() // seq_parameter_set_id
        var chroma = 1
        if (profile in HIGH_PROFILES) {
            chroma = r.ue()
            if (chroma == 3) r.skip(1) // separate_colour_plane_flag
            r.ue()
            r.ue() // bit depths
            r.skip(1) // qpprime_y_zero_transform_bypass_flag
            if (r.read(1) == 1) { // seq_scaling_matrix_present_flag
                repeat(if (chroma != 3) 8 else 12) { i -> if (r.read(1) == 1) skipScalingList(r, if (i < 6) 16 else 64) }
            }
        }
        r.ue() // log2_max_frame_num_minus4
        when (r.ue()) { // pic_order_cnt_type
            0 -> r.ue()
            1 -> {
                r.skip(1)
                r.se()
                r.se()
                repeat(r.ue()) { r.se() }
            }
        }
        r.ue()
        r.skip(1) // max_num_ref_frames, gaps_in_frame_num_allowed_flag
        val wMbs = r.ue() + 1
        val hMaps = r.ue() + 1
        val frameMbsOnly = r.read(1)
        if (frameMbsOnly == 0) r.skip(1) // mb_adaptive_frame_field_flag
        r.skip(1) // direct_8x8_inference_flag
        var w = wMbs * 16
        var h = (2 - frameMbsOnly) * hMaps * 16
        if (r.read(1) == 1) { // frame_cropping_flag
            val cl = r.ue()
            val cr = r.ue()
            val ct = r.ue()
            val cb = r.ue()
            val unitX = if (chroma == 0 || chroma == 3) 1 else 2
            val unitY = (if (chroma == 1) 2 else 1) * (2 - frameMbsOnly)
            w -= (cl + cr) * unitX
            h -= (ct + cb) * unitY
        }
        return w to h
    }

    /** Width and height from an H.265 SPS (including its 2-byte NAL header). */
    fun h265(nal: ByteArray): Pair<Int, Int> {
        val d = unescape(nal, 2)
        val r = BitReader(d, 0, d.size)
        r.skip(4) // sps_video_parameter_set_id
        val maxSubLayers = r.read(3) // sps_max_sub_layers_minus1
        r.skip(1) // sps_temporal_id_nesting_flag
        // profile_tier_level(): the general profile is 88 bits, then general_level_idc (8).
        r.skip(88 + 8)
        val profilePresent = BooleanArray(maxSubLayers)
        val levelPresent = BooleanArray(maxSubLayers)
        for (i in 0 until maxSubLayers) {
            profilePresent[i] = r.read(1) == 1
            levelPresent[i] = r.read(1) == 1
        }
        if (maxSubLayers > 0) for (i in maxSubLayers until 8) r.skip(2)
        for (i in 0 until maxSubLayers) {
            if (profilePresent[i]) r.skip(88)
            if (levelPresent[i]) r.skip(8)
        }
        r.ue() // sps_seq_parameter_set_id
        val chroma = r.ue()
        if (chroma == 3) r.skip(1)
        var w = r.ue()
        var h = r.ue()
        if (r.read(1) == 1) { // conformance_window_flag
            val cl = r.ue()
            val cr = r.ue()
            val ct = r.ue()
            val cb = r.ue()
            val unitX = if (chroma == 1 || chroma == 2) 2 else 1
            val unitY = if (chroma == 1) 2 else 1
            w -= (cl + cr) * unitX
            h -= (ct + cb) * unitY
        }
        return w to h
    }

    /** Profiles whose SPS carries chroma format and bit depth fields. */
    private val HIGH_PROFILES = setOf(100, 110, 122, 244, 44, 83, 86, 118, 128, 138, 139, 134, 135)

    private fun skipScalingList(r: BitReader, size: Int) {
        var last = 8
        var next = 8
        repeat(size) {
            if (next != 0) next = (last + r.se() + 256) % 256
            last = if (next == 0) last else next
        }
    }

    /**
     * Removes the NAL header ([skip] bytes) and the "emulation prevention" bytes: encoders insert
     * 03 after 00 00 so a start code never appears by accident, and parsers must take it out.
     */
    fun unescape(nal: ByteArray, skip: Int): ByteArray {
        val out = ByteArray(nal.size)
        var n = 0
        var zeros = 0
        for (i in skip until nal.size) {
            val b = nal[i].toInt() and 0xFF
            if (zeros >= 2 && b == 3) {
                zeros = 0
                continue
            }
            zeros = if (b == 0) zeros + 1 else 0
            out[n++] = b.toByte()
        }
        return out.copyOf(n)
    }
}

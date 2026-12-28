/*
 * Decides which frames end up in a clip. This is the heart of motion recording, kept free of
 * Android classes so it can be unit-tested (see RecordingTest).
 *
 * While nothing is moving, frames go into a short pre-roll buffer, grouped by key frame:
 *
 *     [K p p p p][K p p p p][K p p]      K = key frame, p = the frames that depend on it
 *
 * Old groups are dropped once the buffer covers the pre-roll time. Clips must start on a key frame
 * (players can't show a "p" frame without its K), so a clip usually starts a little earlier than
 * the pre-roll setting, never later.
 *
 * When motion starts, a clip opens, the buffer is written into it, and live frames follow. When
 * motion stops, recording carries on for the post-roll time; new motion in that window just
 * extends the same clip. Very long motion is split into clips of at most maxClip, cut at a key
 * frame so every clip plays on its own.
 */
package io.github.lionblaze55.vigil.record

/** Where the gate writes a clip. The real one is [ClipWriter]; tests use a fake. */
interface ClipSink {
    /** Adds a frame. Frames arrive in the order the camera sent them. */
    fun write(s: Sample)

    /** Length so far, from the first to the last video frame written. */
    val durationUs: Long

    /** Finishes the clip (the real one closes the MP4 file and enforces the loop budget). */
    fun finish()
}

/** Decides what gets recorded. Feed it every frame with [onSample], and say when things move with [setMotion]. */
class MotionGate(
    private val preRollUs: Long,
    private val postRollUs: Long,
    private val maxClipUs: Long,
    /** Opens a new clip. May return null if it can't (no codec info yet, disk full); the gate tries again later. */
    private val open: () -> ClipSink?
) {
    private val gops = ArrayDeque<MutableList<Sample>>()
    private var clip: ClipSink? = null

    /** Timestamp of the current clip's first frame. */
    private var clipStartUs = 0L
    private var motion = false

    /** Stream time when motion last stopped (or was last seen). */
    private var motionEndUs = Long.MIN_VALUE / 2

    /** Latest video timestamp seen: the gate's idea of "now". */
    private var nowUs = 0L

    /** True while a clip is being written. */
    val recording: Boolean get() = clip != null

    /** Motion started ([on] = true) or stopped. */
    fun setMotion(on: Boolean) {
        if (motion && !on) motionEndUs = nowUs
        motion = on
    }

    /** True while motion is happening or we're still inside the post-roll window. */
    private val active: Boolean get() = motion || nowUs - motionEndUs <= postRollUs

    /** Takes one frame of video or sound: buffers it, records it, or ends the clip. */
    fun onSample(s: Sample) {
        if (s.video) nowUs = maxOf(nowUs, s.ptsUs)
        val c = clip
        if (c == null) {
            buffer(s)
            if (motion) startClip()
            return
        }
        // Split very long clips at a key frame, so the next one starts cleanly.
        if (s.video && s.key && s.ptsUs - clipStartUs >= maxClipUs) {
            c.finish()
            clip = null
            buffer(s)
            if (active) startClip()
            return
        }
        c.write(s)
        if (!active) {
            c.finish()
            clip = null
        }
    }

    /** Ends the current clip and forgets the buffer (stream restarted or its format changed). */
    fun reset() {
        clip?.finish()
        clip = null
        gops.clear()
    }

    /** Remembers a frame for the pre-roll, and forgets the ones that are too old. */
    private fun buffer(s: Sample) {
        if (s.video && s.key) gops.addLast(mutableListOf())
        // Anything before the first key frame can't be played, so it isn't kept.
        val last = gops.lastOrNull() ?: return
        last += s
        // Drop the oldest group while the next one alone still covers the pre-roll.
        while (gops.size > 1 && gops[1].first().ptsUs <= nowUs - preRollUs) gops.removeFirst()
    }

    /** Opens a clip and puts the remembered frames at its start. */
    private fun startClip() {
        if (gops.isEmpty()) return
        val c = open() ?: return
        clipStartUs = gops.first().first().ptsUs
        for (g in gops) for (s in g) c.write(s)
        gops.clear()
        clip = c
    }
}

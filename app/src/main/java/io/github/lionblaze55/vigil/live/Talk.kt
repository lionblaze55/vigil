/*
 * Two-way talk: records your voice and streams it to the camera's speaker.
 *
 *   phone mic --AudioRecord, mono--> gain --> TalkSink (encodes and sends, see TalkSinks.kt)
 *
 * The mic is opened with the VOICE_COMMUNICATION source, so Android applies its echo canceller
 * and noise suppressor (the same processing as a phone call). Audio goes out in 40 ms chunks:
 * small enough to feel immediate, big enough not to stutter on Wi-Fi.
 */
package io.github.lionblaze55.vigil.live

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import io.github.lionblaze55.vigil.camera.CameraDriver
import io.github.lionblaze55.vigil.log.AppLog
import java.io.IOException
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * A camera has one speaker and takes one talker at a time. Sessions queue here, so pressing Talk
 * again right after letting go waits for the last one to hang up instead of being refused.
 */
private val speaker = ReentrantLock()

/** Milliseconds of audio per send. */
private const val CHUNK_MS = 40

/**
 * One talk session. [start] opens the connection and the mic on a background thread; [stop] ends
 * both. [onError] is called (on that thread) if the camera can't be reached or the mic is blocked.
 */
class TalkSession(private val driver: CameraDriver, private val gain: Float, private val onError: (Throwable) -> Unit) {
    @Volatile private var running = false
    private val _level = MutableStateFlow(0f)
    private val _ready = MutableStateFlow(false)

    /** How loud you are, 0..1, for the ring around the Talk button. */
    val level: StateFlow<Float> = _level

    /** False while connecting, true once your voice is going out. */
    val ready: StateFlow<Boolean> = _ready

    /** Connects and starts sending your voice. Returns straight away; watch [ready]. */
    fun start() {
        if (running) return
        running = true
        thread(name = "vigil-talk") {
            try {
                speaker.withLock { if (running) talk() }
            } catch (t: Throwable) {
                if (running) {
                    AppLog.w("Talk", "stopped", t)
                    onError(t)
                }
            } finally {
                running = false
                _level.value = 0f
                _ready.value = false
            }
        }
    }

    /** Stops talking. Returns straight away; the connection closes in the background. */
    fun stop() {
        running = false
    }

    /** One conversation, from connecting to hanging up. Runs on its own thread until [stop]. */
    private fun talk() {
        AppLog.i("Talk", "connecting")
        val sink = driver.openTalk()
        AppLog.i("Talk", "connected (${sink.via})")
        try {
            val chunk = sink.rate * CHUNK_MS / 1000
            val rec = openMic(sink.rate, chunk)
            try {
                rec.startRecording()
                val pcm = ShortArray(chunk)
                var sent = 0
                while (running) {
                    val n = rec.read(pcm, 0, chunk)
                    if (n < 0) throw IOException("the phone's microphone stopped")
                    if (n == 0) continue
                    _level.value = amplify(pcm, n) / 32768f
                    sink.write(pcm, n)
                    _ready.value = true
                    // About once a second, check that Android isn't feeding us silence.
                    if (++sent % 25 == 5 && isSilenced(rec)) {
                        throw IOException(
                            "Android is blocking the microphone. Check the mic switch in quick settings, or another app using it"
                        )
                    }
                }
            } finally {
                runCatching { rec.stop() }
                rec.release()
            }
            // A moment of silence before hanging up, so the camera plays your last word.
            runCatching {
                repeat(8) {
                    sink.write(ShortArray(chunk), chunk)
                    Thread.sleep(CHUNK_MS.toLong())
                }
            }
        } finally {
            runCatching { sink.close() }
        }
    }

    @SuppressLint("MissingPermission") // The screen asks for RECORD_AUDIO before starting a session.
    private fun openMic(rate: Int, chunk: Int): AudioRecord {
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        for (source in intArrayOf(MediaRecorder.AudioSource.VOICE_COMMUNICATION, MediaRecorder.AudioSource.MIC)) {
            val rec = AudioRecord(source, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, chunk * 8))
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                rec.release()
                continue
            }
            if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(rec.audioSessionId)?.enabled = true
            if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(rec.audioSessionId)?.enabled = true
            return rec
        }
        throw IOException("the phone's microphone couldn't be opened")
    }

    /** Applies [gain] in place, clipping, and returns the loudest sample. */
    private fun amplify(pcm: ShortArray, n: Int): Int {
        var peak = 0
        for (i in 0 until n) {
            val v = (pcm[i] * gain).toInt().coerceIn(-32768, 32767)
            pcm[i] = v.toShort()
            peak = maxOf(peak, abs(v))
        }
        return peak
    }

    /** True if Android gives us silence instead of the microphone (another app has it, or it's blocked). */
    private fun isSilenced(rec: AudioRecord) = Build.VERSION.SDK_INT >= 29 && rec.activeRecordingConfiguration?.isClientSilenced == true
}

/**
 * The speaker test: plays three beeps through the camera, without using the phone's mic, so a
 * silent camera can be told apart from a silent mic. Blocks for about two seconds and returns how
 * the sound was sent, like "RTSP, PCMA 8000 Hz".
 */
fun playTestBeeps(driver: CameraDriver): String = speaker.withLock {
    val sink = driver.openTalk()
    try {
        val beeps = testBeeps(sink.rate)
        val chunk = sink.rate * CHUNK_MS / 1000
        val start = System.nanoTime()
        for (i in 0 until beeps.size / chunk) {
            sink.write(beeps.copyOfRange(i * chunk, (i + 1) * chunk), chunk)
            // Send at the speed it's played: sent all at once, it can overflow the camera's buffer.
            val due = (i + 1) * CHUNK_MS - (System.nanoTime() - start) / 1_000_000
            if (due > 0) Thread.sleep(due)
        }
        sink.via
    } finally {
        runCatching { sink.close() }
    }
}

/** Three 1 kHz beeps, 0.4 s each with 0.2 s of silence after them, then a little more silence. */
internal fun testBeeps(rate: Int): ShortArray = ShortArray(rate * 22 / 10) { i ->
    val inBeep = i < rate * 18 / 10 && i % (rate * 6 / 10) < rate * 4 / 10
    if (inBeep) (sin(2 * PI * 1000 * i / rate) * 20000).toInt().toShort() else 0
}

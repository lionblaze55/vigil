/*
 * Two-way talk: records your voice and streams it to the camera's speaker.
 *
 *   phone mic --AudioRecord 8 kHz mono--> gain --G.711 A-law--> camera (driver.openTalk())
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
import io.github.lionblaze55.vigil.camera.CameraDriver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.concurrent.thread
import kotlin.math.abs

/**
 * One talk session. [start] opens the mic and the connection on a background thread; [stop] ends
 * both. [onError] is called (on that thread) if the camera can't be reached.
 */
class TalkSession(
    private val driver: CameraDriver,
    private val gain: Float,
    private val onError: (Throwable) -> Unit,
) {
    @Volatile private var running = false
    private var worker: Thread? = null
    private val _level = MutableStateFlow(0f)

    /** How loud you are, 0..1, for the little meter on the Talk button. */
    val level: StateFlow<Float> = _level

    @SuppressLint("MissingPermission") // The screen asks for RECORD_AUDIO before starting a session.
    fun start() {
        if (running) return
        running = true
        worker = thread(name = "vigil-talk") {
            var rec: AudioRecord? = null
            var sink: io.github.lionblaze55.vigil.camera.TalkSink? = null
            try {
                val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                rec = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, maxOf(min, CHUNK * 4))
                if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(rec.audioSessionId)?.enabled = true
                if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(rec.audioSessionId)?.enabled = true
                sink = driver.openTalk()
                rec.startRecording()
                val pcm = ShortArray(CHUNK)
                val alaw = ByteArray(CHUNK)
                while (running) {
                    val n = rec.read(pcm, 0, CHUNK)
                    if (n <= 0) continue
                    var peak = 0
                    for (i in 0 until n) {
                        val v = (pcm[i] * gain).toInt().coerceIn(-32768, 32767)
                        pcm[i] = v.toShort()
                        peak = maxOf(peak, abs(v))
                    }
                    _level.value = peak / 32768f
                    G711.encodeAlaw(pcm, n, alaw)
                    sink.write(alaw, n)
                }
            } catch (t: Throwable) {
                if (running) onError(t)
            } finally {
                running = false
                _level.value = 0f
                runCatching { rec?.stop() }
                rec?.release()
                runCatching { sink?.close() }
            }
        }
    }

    /** Stops talking. Returns straight away; the connection closes in the background. */
    fun stop() {
        running = false
    }

    val isRunning: Boolean get() = running

    private companion object {
        /** G.711 runs at 8 kHz. */
        const val RATE = 8000
        /** 40 ms of audio per send. */
        const val CHUNK = 320
    }
}

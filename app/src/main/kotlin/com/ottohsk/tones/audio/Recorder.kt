package com.ottohsk.tones.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.sqrt

class Recording(val samples: FloatArray, val sampleRate: Int)

/**
 * The microphone, as raw samples at 16 kHz. Once opened (the first Record),
 * it keeps listening while the app is on screen and holds the last 0.3 s, so a
 * word started right on the tap isn't clipped. A recording stops by itself
 * after the voice goes quiet, or on [stop].
 */
class Recorder(private val scope: CoroutineScope) {
    companion object {
        const val SAMPLE_RATE = 16000
        private const val CHUNK = 1024 // 64 ms
        private const val PRE_ROLL_MS = 300
        private val KEEP = (PRE_ROLL_MS * SAMPLE_RATE / 1000 + CHUNK - 1) / CHUNK
        private const val CHUNK_MS = CHUNK * 1000.0 / SAMPLE_RATE
    }

    private val lock = Any()
    private var record: AudioRecord? = null
    private var job: Job? = null
    private val recent = ArrayDeque<FloatArray>()
    private var onChunk: ((FloatArray) -> Unit)? = null
    private var finish: (() -> Unit)? = null

    private val _recording = MutableStateFlow(false)
    val recording: StateFlow<Boolean> = _recording
    private val _level = MutableStateFlow(0f)
    val level: StateFlow<Float> = _level

    @SuppressLint("MissingPermission") // asked for before the first record()
    private fun open() {
        if (record != null) return
        val min = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        // VOICE_RECOGNITION asks for unprocessed audio: noise suppression bends the pitch.
        val rec = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, CHUNK * 2 * 8),
        )
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            throw IllegalStateException("The microphone is busy or unavailable.")
        }
        rec.startRecording()
        record = rec
        job = scope.launch(Dispatchers.IO) {
            val buf = ShortArray(CHUNK)
            while (isActive) {
                val n = rec.read(buf, 0, CHUNK)
                if (n <= 0) continue
                val chunk = FloatArray(n) { buf[it] / 32768f }
                synchronized(lock) {
                    recent.addLast(chunk)
                    while (recent.size > KEEP) recent.removeFirst()
                    onChunk?.invoke(chunk)
                }
            }
        }
    }

    /** Record one attempt. Throws if the microphone can't be opened. */
    suspend fun record(maxMs: Int = 5000, holdSilenceMs: Int = 750): Recording {
        val done = CompletableDeferred<Recording>()
        synchronized(lock) {
            open()
            val chunks = ArrayList<FloatArray>(recent) // the moment just before the tap
            // Background noise is the quietest chunk so far (pre-roll included), and
            // "spoke, then went quiet" is re-judged on every chunk, so speaking right
            // on the tap works too.
            val loudness = chunks.mapTo(ArrayList()) { rms(it) }
            var total = 0.0
            val end = {
                if (!done.isCompleted) {
                    onChunk = null
                    finish = null
                    _recording.value = false
                    _level.value = 0f
                    val out = FloatArray(chunks.sumOf { it.size })
                    var o = 0
                    for (c in chunks) { c.copyInto(out, o); o += c.size }
                    done.complete(Recording(out, SAMPLE_RATE))
                }
            }
            onChunk = { data ->
                chunks += data
                val r = rms(data)
                loudness += r
                total += CHUNK_MS
                val threshold = maxOf(0.012, loudness.min() * 4)
                val heard = loudness.any { it > threshold }
                var quiet = 0
                for (i in loudness.indices.reversed()) { if (loudness[i] > threshold) break; quiet++ }
                _level.value = minOf(1f, (r * 4).toFloat())
                if ((heard && quiet * CHUNK_MS > holdSilenceMs) || total > maxMs) end()
            }
            finish = end
            _recording.value = true
        }
        return done.await()
    }

    fun stop() {
        synchronized(lock) { finish?.invoke() }
    }

    /** Let go of the microphone (the app left the screen). */
    fun close() {
        synchronized(lock) {
            finish?.invoke()
            job?.cancel()
            job = null
            record?.runCatching { stop() }
            record?.release()
            record = null
            recent.clear()
        }
    }

    private fun rms(c: FloatArray): Double {
        var s = 0.0
        for (v in c) s += v * v
        return sqrt(s / c.size)
    }
}

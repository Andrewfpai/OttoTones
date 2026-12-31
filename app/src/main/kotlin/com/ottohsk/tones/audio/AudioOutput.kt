package com.ottohsk.tones.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Sound out. Bluetooth headsets and many phones put the output to sleep when
 * quiet and swallow the first fraction of a second of whatever plays next: for
 * a one-syllable word, the whole tone. So after a quiet spell, every sound is
 * led in by near-silence that wakes the output first.
 */
object AudioOutput {
    private const val WAKE_MS = 300L
    private const val AWAKE_FOR_MS = 4000L
    /** Silence before a recording, even when the output is awake. */
    private const val PLAYBACK_LEAD_MS = 150L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastSound = -AWAKE_FOR_MS * 10
    private var current: AudioTrack? = null

    private fun now() = SystemClock.elapsedRealtime()

    /** Note that sound plays until `durationMs` from now, so the next one needn't wait. */
    @Synchronized
    fun markPlayed(durationMs: Long) {
        lastSound = maxOf(lastSound, now() + durationMs)
    }

    /** Milliseconds of wake-up the next sound needs: 0 while the output is awake. */
    @Synchronized
    private fun wakeNeeded(): Long = if (now() - lastSound < AWAKE_FOR_MS) 0 else WAKE_MS

    /** Wake the output for a sound played elsewhere (the speech engine). Returns how long to wait. */
    fun wake(): Long {
        val ms = wakeNeeded()
        if (ms > 0) play(FloatArray((16000 * (ms + 300) / 1000).toInt()), 16000, lead = false, nearSilent = true)
        else markPlayed(0)
        return ms
    }

    /** Play a recording, led in by silence (longer if the output was asleep). */
    fun playRecording(samples: FloatArray, sampleRate: Int) = play(samples, sampleRate, lead = true)

    private fun play(samples: FloatArray, sampleRate: Int, lead: Boolean, nearSilent: Boolean = false) {
        val leadMs = if (lead) PLAYBACK_LEAD_MS + wakeNeeded() else 0
        val leadN = (sampleRate * leadMs / 1000).toInt()
        val pcm = ShortArray(leadN + samples.size)
        for (i in 0 until leadN) pcm[i] = (3 * sin(2 * PI * 440 * i / sampleRate)).roundToInt().toShort()
        for (i in samples.indices) {
            pcm[leadN + i] = if (nearSilent) (3 * sin(2 * PI * 440 * i / sampleRate)).roundToInt().toShort()
            else (samples[i].coerceIn(-1f, 1f) * 32767).roundToInt().toShort()
        }
        val durationMs = pcm.size * 1000L / sampleRate
        markPlayed(durationMs)
        scope.launch {
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(if (nearSilent) AudioAttributes.CONTENT_TYPE_SONIFICATION else AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size * 2)
                .build()
            try {
                track.write(pcm, 0, pcm.size)
                if (!nearSilent) synchronized(this@AudioOutput) {
                    current?.runCatching { stop() }
                    current = track
                }
                track.play()
                delay(durationMs + 200)
            } finally {
                synchronized(this@AudioOutput) { if (current === track) current = null }
                track.runCatching { stop() }
                track.release()
            }
        }
    }
}

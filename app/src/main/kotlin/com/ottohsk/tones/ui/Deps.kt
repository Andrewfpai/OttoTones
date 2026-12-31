package com.ottohsk.tones.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.ottohsk.tones.audio.OfflineSpeech
import com.ottohsk.tones.audio.Recorder
import com.ottohsk.tones.audio.Recording
import com.ottohsk.tones.audio.Speaker
import com.ottohsk.tones.core.AttemptResult
import com.ottohsk.tones.core.Calibration
import com.ottohsk.tones.core.ToneWord
import com.ottohsk.tones.core.analyzeAttempt
import com.ottohsk.tones.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class Deps(
    val store: Store,
    val speaker: Speaker,
    val recorder: Recorder,
    val offline: OfflineSpeech,
    /** Debug builds only: a prepared recording used instead of the microphone, for testing on an emulator. */
    private val fakeInput: (() -> Recording?)? = null,
) {
    fun speak(text: String) = speaker.speak(text, store.rate.value, store.voice.value)

    /** Record one try at `word` and score it. */
    suspend fun attempt(word: ToneWord, cal: Calibration): Pair<Recording, AttemptResult> {
        val rec = fakeInput?.invoke() ?: recorder.record(maxMs = 2500 + 900 * word.syllables.size)
        val res = withContext(Dispatchers.Default) { analyzeAttempt(rec.samples, rec.sampleRate, word.spoken, cal) }
        return rec to res
    }

    /** Debug builds: the prepared recording, if there is one. */
    fun fakeRecording(): Recording? = fakeInput?.invoke()

    /** Record one try at a sound-pair item (the mic, or the debug recording). */
    suspend fun recordFor(syllables: Int): Recording =
        fakeInput?.invoke() ?: recorder.record(maxMs = 2500 + 700 * syllables)
}

/** Runs `action` once the microphone may be used, asking first if needed. */
@Composable
fun rememberWithMic(onDenied: () -> Unit, action: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) action() else onDenied()
    }
    return remember(action) {
        {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) action()
            else launcher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}

const val MIC_DENIED = "The app needs the microphone to hear your tones. Allow it in Settings › Apps › OttoHSK Tones › Permissions."

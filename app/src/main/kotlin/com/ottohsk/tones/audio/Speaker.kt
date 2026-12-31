package com.ottohsk.tones.audio

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/** The reference voice: the phone's text-to-speech engine, in Mandarin. */
class Speaker(context: Context) {
    enum class State { LOADING, READY, NO_CHINESE, FAILED }

    private val _state = MutableStateFlow(State.LOADING)
    val state: StateFlow<State> = _state
    private val _voices = MutableStateFlow<List<Voice>>(emptyList())
    /** Installed Mandarin voices, offline ones first. */
    val voices: StateFlow<List<Voice>> = _voices

    private val main = Handler(Looper.getMainLooper())
    private var pending: Runnable? = null
    private var seq = 0

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        main.post { onInit(status) }
    }

    private fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            _state.value = State.FAILED
            return
        }
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) = AudioOutput.markPlayed(0)
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) = Unit
        })
        refresh()
    }

    /** Look again for Mandarin (after the user installs a voice). */
    fun refresh() {
        val ok = tts.isLanguageAvailable(Locale.SIMPLIFIED_CHINESE) >= TextToSpeech.LANG_AVAILABLE
        if (!ok) {
            _state.value = State.NO_CHINESE
            return
        }
        tts.language = Locale.SIMPLIFIED_CHINESE
        _voices.value = runCatching {
            tts.voices.orEmpty()
                .filter { it.locale.language == "zh" && it.locale.country in setOf("CN", "") && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features }
                .sortedWith(compareBy({ it.isNetworkConnectionRequired }, { it.name }))
        }.getOrDefault(emptyList())
        _state.value = State.READY
    }

    fun speak(text: String, rate: Float, voiceName: String?) {
        if (_state.value != State.READY) return
        pending?.let { main.removeCallbacks(it) }
        tts.stop()
        val voice = _voices.value.firstOrNull { it.name == voiceName }
        if (voice != null) tts.voice = voice else tts.language = Locale.SIMPLIFIED_CHINESE
        tts.setSpeechRate(rate)
        val id = "u${++seq}"
        val go = Runnable { tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) }
        val wait = AudioOutput.wake()
        if (wait > 0) {
            pending = go
            main.postDelayed(go, wait)
        } else {
            go.run()
        }
    }

    fun shutdown() {
        pending?.let { main.removeCallbacks(it) }
        tts.shutdown()
    }
}

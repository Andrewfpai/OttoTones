package com.ottohsk.tones.audio

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Free speech to text with the phone's own recogniser (usually Google's), in
 * Mandarin. It keeps listening sentence after sentence until [stop]: each
 * finished sentence goes to `onSentence`. Use from the main thread only.
 */
class Dictation(private val context: Context, private val onSentence: (String) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var wanted = false

    private val _listening = MutableStateFlow(false)
    val listening: StateFlow<Boolean> = _listening
    private val _partial = MutableStateFlow("")
    val partial: StateFlow<String> = _partial
    private val _level = MutableStateFlow(0f)
    val level: StateFlow<Float> = _level
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    val available: Boolean get() = SpeechRecognizer.isRecognitionAvailable(context)

    fun start() {
        _error.value = null
        wanted = true
        listen()
    }

    fun stop() {
        wanted = false
        recognizer?.stopListening()
        _listening.value = false
        _level.value = 0f
    }

    fun release() {
        wanted = false
        main.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        recognizer = null
        _listening.value = false
        _partial.value = ""
        _level.value = 0f
    }

    private fun listen() {
        if (!wanted) return
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also {
            it.setRecognitionListener(listener)
            recognizer = it
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "zh-CN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
        }
        r.startListening(intent)
        _listening.value = true
    }

    /** Start the next sentence a moment later: starting at once often finds the recogniser still busy. */
    private fun again(delayMs: Long = 250) {
        if (wanted) main.postDelayed({ listen() }, delayMs) else _listening.value = false
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) { _level.value = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() { _level.value = 0f }
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onPartialResults(partialResults: Bundle?) {
            partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { _partial.value = it }
        }

        override fun onResults(results: Bundle?) {
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
            _partial.value = ""
            if (text.isNotEmpty()) onSentence(text)
            again()
        }

        override fun onError(error: Int) {
            _partial.value = ""
            _level.value = 0f
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> again()
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> again(600)
                else -> {
                    wanted = false
                    _listening.value = false
                    _error.value = message(error)
                }
            }
        }
    }

    private fun message(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
            "The phone's recogniser needs the internet (or its offline Chinese pack). Connect, or switch to Offline."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
            "The recogniser isn't allowed to use the microphone."
        12, 13 -> // ERROR_LANGUAGE_NOT_SUPPORTED, ERROR_LANGUAGE_UNAVAILABLE (Android 12+)
            "The phone's recogniser has no Mandarin yet. Add Chinese (中文 普通话) in the Google app's voice settings, or switch to Offline."
        else -> "Speech recognition stopped (error $error). Tap Start to try again, or switch to Offline."
    }
}

package com.ottohsk.tones.audio

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File

/**
 * Offline Mandarin speech recognition (Vosk). The model ships in the app's
 * assets; the first use copies it to the app's files (a few seconds) and loads it.
 */
class OfflineSpeech(private val context: Context) {
    enum class State { IDLE, LOADING, READY, FAILED }

    private companion object {
        const val MODEL_NAME = "vosk-model-small-cn-0.22"
        const val ASSETS = "vosk-cn"
    }

    private val _state = MutableStateFlow(State.IDLE)
    val state: StateFlow<State> = _state
    private var model: Model? = null
    private val lock = Mutex()

    /** Load the model now, so the first answer isn't slow. */
    suspend fun prepare() = runCatching { model() }

    private suspend fun model(): Model = lock.withLock {
        model?.let { return it }
        _state.value = State.LOADING
        try {
            val m = withContext(Dispatchers.IO) { Model(unpack().absolutePath) }
            model = m
            _state.value = State.READY
            m
        } catch (e: Throwable) {
            _state.value = State.FAILED
            throw IllegalStateException("The speech model couldn't be loaded.", e)
        }
    }

    private fun unpack(): File {
        val dir = File(context.filesDir, MODEL_NAME)
        val ready = File(dir, ".ready")
        if (ready.exists()) return dir
        dir.deleteRecursively()
        copyAsset(ASSETS, dir)
        ready.writeText("ok")
        // An older model left by an earlier version.
        context.filesDir.listFiles()?.filter { it.isDirectory && it.name.startsWith("vosk-model") && it.name != MODEL_NAME }
            ?.forEach { it.deleteRecursively() }
        return dir
    }

    private fun copyAsset(path: String, to: File) {
        val children = context.assets.list(path).orEmpty()
        if (children.isEmpty()) {
            to.parentFile?.mkdirs()
            context.assets.open(path).use { input -> to.outputStream().use { input.copyTo(it) } }
        } else {
            to.mkdirs()
            children.forEach { copyAsset("$path/$it", File(to, it)) }
        }
    }

    /** Which of `options` (space-separated characters) the audio sounds most like; "[unk]" or "" when none. */
    suspend fun choose(samples: FloatArray, sampleRate: Int, options: List<String>): String {
        val m = model()
        val grammar = JSONArray(options + "[unk]").toString()
        return withContext(Dispatchers.Default) { Recognizer(m, sampleRate.toFloat(), grammar).use { run(it, samples) } }
    }

    /** Free recognition: whatever was said, as characters. */
    suspend fun transcribe(samples: FloatArray, sampleRate: Int): String {
        val m = model()
        return withContext(Dispatchers.Default) { Recognizer(m, sampleRate.toFloat()).use { run(it, samples) } }
            .replace(" ", "")
    }

    private fun run(r: Recognizer, samples: FloatArray): String {
        val pcm = ShortArray(samples.size) { (samples[it].coerceIn(-1f, 1f) * 32767).toInt().toShort() }
        r.acceptWaveForm(pcm, pcm.size)
        return JSONObject(r.finalResult).optString("text")
    }
}

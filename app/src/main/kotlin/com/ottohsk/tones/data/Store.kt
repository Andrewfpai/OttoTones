package com.ottohsk.tones.data

import android.content.Context
import com.ottohsk.tones.core.Attempt
import com.ottohsk.tones.core.Calibration
import com.ottohsk.tones.core.Codec
import com.ottohsk.tones.core.Contrast
import com.ottohsk.tones.core.SoundAttempt
import com.ottohsk.tones.core.SoundCodec
import com.ottohsk.tones.core.TestRun
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate

/**
 * Everything the app keeps, on the phone only: attempts and tests as one line
 * each in plain text files, settings in preferences.
 */
class Store(context: Context) {
    private val dir = context.filesDir
    private val attemptsFile = File(dir, "attempts.tsv")
    private val testsFile = File(dir, "tests.tsv")
    private val soundsFile = File(dir, "sounds.tsv")
    private val prefs = context.getSharedPreferences("tones", Context.MODE_PRIVATE)
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Any()

    private val _attempts = MutableStateFlow(read(attemptsFile, Codec::parseAttempt))
    val attempts: StateFlow<List<Attempt>> = _attempts
    private val _tests = MutableStateFlow(read(testsFile, Codec::parseTest))
    val tests: StateFlow<List<TestRun>> = _tests

    private val _sounds = MutableStateFlow(read(soundsFile, SoundCodec::decode))
    val sounds: StateFlow<List<SoundAttempt>> = _sounds

    private val _soundLevel = MutableStateFlow(prefs.getInt("soundLevel", 0))
    val soundLevel: StateFlow<Int> = _soundLevel
    private val _contrasts = MutableStateFlow(
        prefs.getString("contrasts", null)?.split(',')?.mapNotNull(Contrast::byId)?.toSet()?.takeIf { it.isNotEmpty() }
            ?: Contrast.entries.toSet(),
    )
    val contrasts: StateFlow<Set<Contrast>> = _contrasts

    private val _low = MutableStateFlow(prefs.getFloat("low", Float.NaN).toDouble())
    private val _high = MutableStateFlow(prefs.getFloat("high", Float.NaN).toDouble())
    val low: StateFlow<Double> = _low
    val high: StateFlow<Double> = _high

    private val _rate = MutableStateFlow(prefs.getFloat("rate", 0.8f))
    val rate: StateFlow<Float> = _rate
    private val _voice = MutableStateFlow(prefs.getString("voice", null))
    val voice: StateFlow<String?> = _voice

    fun calibration(): Calibration? {
        val l = _low.value
        val h = _high.value
        return if (l.isNaN() || h.isNaN()) null else Calibration(l, h)
    }

    fun today(): String = LocalDate.now().toString()

    fun setLow(st: Double) { _low.value = st; prefs.edit().putFloat("low", st.toFloat()).apply() }
    fun setHigh(st: Double) { _high.value = st; prefs.edit().putFloat("high", st.toFloat()).apply() }
    fun setRate(r: Float) { _rate.value = r; prefs.edit().putFloat("rate", r).apply() }
    fun setVoice(name: String?) { _voice.value = name; prefs.edit().putString("voice", name).apply() }

    fun setSoundLevel(l: Int) { _soundLevel.value = l; prefs.edit().putInt("soundLevel", l).apply() }
    fun setContrasts(c: Set<Contrast>) {
        if (c.isEmpty()) return
        _contrasts.value = c
        prefs.edit().putString("contrasts", c.joinToString(",") { it.id }).apply()
    }

    fun addSound(a: SoundAttempt) {
        _sounds.value = _sounds.value + a
        append(soundsFile, listOf(SoundCodec.encode(a)))
    }

    fun addAttempt(a: Attempt) = addAttempts(listOf(a))

    fun addAttempts(list: List<Attempt>) {
        if (list.isEmpty()) return
        _attempts.value = _attempts.value + list
        append(attemptsFile, list.map(Codec::attempt))
    }

    fun addTest(t: TestRun, attempts: List<Attempt>) {
        addAttempts(attempts)
        _tests.value = _tests.value + t
        append(testsFile, listOf(Codec.test(t)))
    }

    fun clearProgress() {
        _attempts.value = emptyList()
        _tests.value = emptyList()
        _sounds.value = emptyList()
        io.launch { synchronized(writeLock) { attemptsFile.delete(); testsFile.delete(); soundsFile.delete() } }
    }

    private fun append(file: File, lines: List<String>) {
        io.launch { synchronized(writeLock) { file.appendText(lines.joinToString("") { it + "\n" }) } }
    }

    private fun <T> read(file: File, parse: (String) -> T?): List<T> =
        if (!file.exists()) emptyList() else file.readLines().mapNotNull { if (it.isBlank()) null else parse(it) }
}

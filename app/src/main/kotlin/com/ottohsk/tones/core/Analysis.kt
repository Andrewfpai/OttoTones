package com.ottohsk.tones.core

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Tone analysis of a recording: pitch tracking (YIN), splitting the voice into
 * syllables, and scoring each syllable's pitch shape against its tone. Pure
 * Kotlin, no Android, so it runs in unit tests.
 *
 * Pitch is in semitones relative to 100 Hz, mapped onto the five-level Chao
 * scale using the learner's own range, so "high" and "low" mean their high and low.
 */
private const val MIN_F = 60.0
private const val MAX_F = 500.0
const val POINTS = 10

data class Calibration(
    /** Bottom of the speaking range, semitones re 100 Hz. */
    val low: Double,
    /** Top (a held 1st tone), semitones re 100 Hz. */
    val high: Double,
)

fun hzToSt(hz: Double): Double = 12 * ln(hz / 100) / ln(2.0)
fun stToHz(st: Double): Double = 100 * 2.0.pow(st / 12)

/** The smallest usable range; narrower calibrations are widened around their middle. */
const val MIN_RANGE = 5.0

private fun median(a: List<Double>): Double {
    if (a.isEmpty()) return Double.NaN
    val s = a.sorted()
    val m = s.size / 2
    return if (s.size % 2 == 1) s[m] else (s[m - 1] + s[m]) / 2
}

private fun percentile(a: List<Double>, p: Double): Double {
    if (a.isEmpty()) return Double.NaN
    val s = a.sorted()
    return s[(p * (s.size - 1)).roundToInt().coerceIn(0, s.size - 1)]
}

/* ---------- pitch tracking ---------- */

private fun yinFrame(x: FloatArray, start: Int, size: Int, fs: Double): Double {
    val maxTau = minOf(floor(fs / MIN_F).toInt(), size shr 1)
    val minTau = maxOf(2, floor(fs / MAX_F).toInt())
    val w = size - maxTau
    val c = DoubleArray(maxTau + 1)
    c[0] = 1.0
    var run = 0.0
    for (tau in 1..maxTau) {
        var s = 0.0
        for (i in start until start + w) {
            val d = (x[i] - x[i + tau]).toDouble()
            s += d * d
        }
        run += s
        c[tau] = if (run > 0) s * tau / run else 1.0
    }
    var tau = -1
    var t = minTau
    while (t <= maxTau) {
        if (c[t] < 0.2) {
            while (t < maxTau && c[t + 1] < c[t]) t++
            tau = t
            break
        }
        t++
    }
    if (tau < 0) return 0.0
    var est = tau.toDouble()
    if (tau > 1 && tau < maxTau) {
        val a = c[tau - 1]
        val b = c[tau]
        val g = c[tau + 1]
        val den = a + g - 2 * b
        if (den > 0) est = tau + (a - g) / (2 * den)
    }
    return fs / est
}

data class Frame(val f0: Double, val rms: Double)

/** Pitch and loudness every 10 ms. */
fun pitchTrack(samples: FloatArray, sampleRate: Int): List<Frame> {
    // Work at about 16 kHz: plenty for voice pitch, and much faster.
    val k = maxOf(1, sampleRate / 16000)
    val n = samples.size / k
    val x = FloatArray(n) { i ->
        var s = 0f
        for (j in 0 until k) s += samples[i * k + j]
        s / k
    }
    val fs = sampleRate.toDouble() / k
    val size = (fs * 0.05).roundToInt()
    val hop = (fs * 0.01).roundToInt()
    val frames = mutableListOf<Frame>()
    var st = 0
    while (st + size <= n) {
        var e = 0.0
        for (i in st until st + size) e += (x[i] * x[i]).toDouble()
        val rms = sqrt(e / size)
        frames += Frame(if (rms > 1e-4) yinFrame(x, st, size, fs) else 0.0, rms)
        st += hop
    }
    return frames
}

/** Semitones per frame, NaN where unvoiced; octave slips repaired, outliers dropped. */
fun cleanPitch(frames: List<Frame>): DoubleArray {
    val maxR = frames.maxOfOrNull { it.rms } ?: 0.0
    val thr = maxOf(maxR * 0.08, 0.001)
    val raw = DoubleArray(frames.size) { val f = frames[it]; if (f.f0 > 0 && f.rms >= thr) hzToSt(f.f0) else Double.NaN }
    val n = raw.size
    val out = raw.copyOf()
    for (i in 0 until n) {
        if (raw[i].isNaN()) continue
        val nb = mutableListOf<Double>()
        for (j in maxOf(0, i - 4)..minOf(n - 1, i + 4)) if (j != i && !raw[j].isNaN()) nb += raw[j]
        if (nb.isEmpty()) {
            out[i] = Double.NaN
            continue
        }
        if (nb.size < 2) continue
        val m = median(nb)
        var v = raw[i]
        if (abs(v - m) > 7) v = if (abs(v + 12 - m) < abs(v - 12 - m)) v + 12 else v - 12
        out[i] = if (abs(v - m) > 5) Double.NaN else v
    }
    val smooth = out.copyOf()
    for (i in 1 until n - 1) {
        val win = listOf(out[i - 1], out[i], out[i + 1])
        if (win.none { it.isNaN() }) smooth[i] = median(win)
    }
    return smooth
}

/* ---------- syllables ---------- */

/** Inclusive frame range. */
data class Run(val a: Int, val b: Int) {
    val length: Int get() = b - a + 1
}

private fun voicedRuns(st: DoubleArray): List<Run> {
    val runs = mutableListOf<Run>()
    var s = -1
    var last = -1
    var gap = 0
    for (i in st.indices) {
        if (!st[i].isNaN()) {
            if (s < 0) s = i
            last = i
            gap = 0
        } else if (s >= 0 && ++gap > 3) {
            runs += Run(s, last)
            s = -1
            gap = 0
        }
    }
    if (s >= 0) runs += Run(s, last)
    return runs.filter { it.length >= 5 }
}

/** Frame ranges for `n` syllables, or null when the voice can't be split that way. */
fun segment(st: DoubleArray, frames: List<Frame>, n: Int): List<Run>? {
    var runs = voicedRuns(st).toMutableList()
    if (runs.isEmpty()) return null
    if (runs.size > n) {
        // Drop short blips (breaths, clicks) first.
        val m = median(runs.map { it.length.toDouble() })
        val kept = runs.filter { it.length >= m * 0.4 }
        if (kept.size >= n) runs = kept.toMutableList()
    }
    while (runs.size > n) {
        var bi = 0
        var bg = Int.MAX_VALUE
        for (i in 0 until runs.size - 1) {
            val g = runs[i + 1].a - runs[i].b
            if (g < bg) { bg = g; bi = i }
        }
        val merged = Run(runs[bi].a, runs[bi + 1].b)
        runs.removeAt(bi + 1)
        runs[bi] = merged
    }
    while (runs.size < n) {
        // Voiced sounds run together ("péngyou"): split the longest run at its quietest point.
        var li = 0
        for (i in 1 until runs.size) if (runs[i].length > runs[li].length) li = i
        val (a, b) = runs[li]
        val len = runs[li].length
        if (len < 12) return null
        var cut = -1
        var minE = Double.MAX_VALUE
        for (i in a + floor(len * 0.25).toInt()..a + ceil(len * 0.75).toInt()) {
            val e = (frames[i - 1].rms + frames[i].rms + frames[i + 1].rms) / 3
            if (e < minE) { minE = e; cut = i }
        }
        runs.removeAt(li)
        runs.add(li, Run(cut + 1, b))
        runs.add(li, Run(a, cut - 1))
    }
    return runs
}

private fun contour(st: DoubleArray, run: Run): List<Double>? {
    val len = run.length
    // Skip the consonant's pull at the start and the trail-off at the end.
    val s = run.a + floor(len * 0.12).toInt()
    val e = run.b - floor(len * 0.08).toInt()
    val vals = (s..e).map { st[it] }.filter { !it.isNaN() }
    if (vals.size < 3) return null
    return (0 until POINTS).map { p ->
        val pos = p.toDouble() * (vals.size - 1) / (POINTS - 1)
        val i0 = floor(pos).toInt()
        val i1 = minOf(vals.size - 1, i0 + 1)
        vals[i0] + (vals[i1] - vals[i0]) * (pos - i0)
    }
}

/* ---------- tone shapes and scoring ---------- */

/** Target shapes on the Chao scale (1 low … 5 high), 10 points each. */
object Templates {
    val T1 = listOf(5.0, 5.0, 5.0, 5.0, 5.0, 5.0, 5.0, 5.0, 5.0, 5.0)
    val T2 = listOf(3.0, 2.9, 2.9, 3.1, 3.4, 3.8, 4.2, 4.6, 4.9, 5.0)
    /** Half third: just low. How a 3rd tone is said inside a phrase. */
    val T3_HALF = listOf(2.2, 1.9, 1.6, 1.4, 1.2, 1.1, 1.0, 1.0, 1.0, 1.0)
    /** Full third: dips and comes back up. Alone or at the end of a phrase. */
    val T3_FULL = listOf(2.2, 1.8, 1.4, 1.1, 1.0, 1.1, 1.6, 2.4, 3.2, 3.8)
    val T4 = listOf(5.0, 4.9, 4.6, 4.2, 3.7, 3.2, 2.6, 2.1, 1.6, 1.2)
}

/** The shape a syllable is drawn against; null for the neutral tone. */
fun templateFor(tone: Int, isFinal: Boolean): List<Double>? = when (tone) {
    1 -> Templates.T1
    2 -> Templates.T2
    3 -> if (isFinal) Templates.T3_FULL else Templates.T3_HALF
    4 -> Templates.T4
    else -> null
}

fun toLevel(st: Double, cal: Calibration): Double {
    var low = cal.low
    var high = cal.high
    if (high - low < MIN_RANGE) {
        val mid = (high + low) / 2
        low = mid - MIN_RANGE / 2
        high = mid + MIN_RANGE / 2
    }
    return (1 + 4 * (st - low) / (high - low)).coerceIn(0.3, 5.7)
}

/** RMS distance after allowing a small overall shift, so a slightly-off calibration still works. */
private fun dist(u: List<Double>, t: List<Double>): Double {
    val md = u.indices.sumOf { u[it] - t[it] } / u.size
    val shift = md.coerceIn(-0.75, 0.75)
    return sqrt(u.indices.sumOf { val d = u[it] - shift - t[it]; d * d } / u.size)
}

private fun scoreFromDist(d: Double): Int = (100 * exp(-(d / 1.5).pow(2))).roundToInt()

private val HINTS = mapOf(
    "1>2" to "It rose. Keep tone 1 flat and high from the very start.",
    "1>3" to "Too low. Tone 1 sits near the top of your voice.",
    "1>4" to "It fell. Hold tone 1 level at the top.",
    "2>1" to "Not enough rise. Start in the middle and go clearly up.",
    "2>3" to "It sagged low. Start mid and rise; don't dip to the bottom.",
    "2>4" to "It fell. Tone 2 goes up, like a surprised “huh?”",
    "3>1" to "Too high. Drop to the bottom of your voice.",
    "3>2" to "It rose. Keep tone 3 low; don't climb at the end.",
    "3>4" to "Started too high. Tone 3 starts low and stays low.",
    "4>1" to "Not enough fall. Start high and drop hard.",
    "4>2" to "It rose. Tone 4 is a sharp fall, like a firm “No!”",
    "4>3" to "Started too low. Start at the top, then drop.",
)

data class SyllableResult(
    /** The tone it should have (spoken, after sandhi). */
    val target: Int,
    /** The tone it sounded like (1–4); null for the neutral tone or when unmeasurable. */
    val heard: Int?,
    /** 0–100 match to the target shape; null when not scored. */
    val score: Int?,
    /** Pitch on the Chao scale, 10 points; null when too short to measure. */
    val levels: List<Double>?,
    val hint: String,
) {
    val scored: Boolean get() = target != 5
    val right: Boolean get() = target == 5 || heard == target
}

fun judgeSyllable(levels: List<Double>, target: Int, isFinal: Boolean): SyllableResult {
    if (target == 5) return SyllableResult(5, null, null, levels, "Neutral tone: short and light. Not scored.")
    val half = dist(levels, Templates.T3_HALF)
    val full = dist(levels, Templates.T3_FULL)
    val d = mapOf(
        1 to dist(levels, Templates.T1),
        2 to dist(levels, Templates.T2),
        3 to minOf(half, full),
        4 to dist(levels, Templates.T4),
    )
    val heard = listOf(1, 2, 3, 4).reduce { best, t -> if (d.getValue(t) < d.getValue(best)) t else best }
    val score = scoreFromDist(d.getValue(target))
    val hint = when {
        heard != target -> HINTS["$target>$heard"] ?: ""
        target == 3 && !isFinal && full + 0.2 < half -> "Right, but you did the full dip. Inside a word, tone 3 is just low."
        score < 70 -> "Right tone, loose shape. Exaggerate it a little."
        else -> ""
    }
    return SyllableResult(target, heard, score, levels, hint)
}

sealed interface AttemptResult {
    data class Ok(val syllables: List<SyllableResult>, val score: Int?, val allRight: Boolean) : AttemptResult
    data class Failed(val reason: String) : AttemptResult
}

/** Score one recording of a word whose spoken tones are `spoken`. */
fun analyzeAttempt(samples: FloatArray, sampleRate: Int, spoken: List<Int>, cal: Calibration): AttemptResult {
    val n = spoken.size
    val frames = pitchTrack(samples, sampleRate)
    val st = cleanPitch(frames)
    val runs = segment(st, frames, n) ?: return AttemptResult.Failed(
        if (n > 1) "Couldn't hear $n clear syllables. Speak a little louder and closer to the mic."
        else "Couldn't hear a clear voice. Speak a little louder and closer to the mic.",
    )
    val syllables = runs.mapIndexed { i, run ->
        val target = spoken[i]
        val c = contour(st, run)
        if (c == null) SyllableResult(target, null, if (target == 5) null else 0, null, "Too short to measure.")
        else judgeSyllable(c.map { toLevel(it, cal) }, target, i == n - 1)
    }
    val scored = syllables.filter { it.scored }
    val score = if (scored.isEmpty()) null else (scored.sumOf { it.score ?: 0 }.toDouble() / scored.size).roundToInt()
    return AttemptResult.Ok(syllables, score, scored.all { it.heard == it.target })
}

/** Calibration: a held high tone gives its median pitch, a low sweep its 15th percentile. */
fun calibrationPoint(samples: FloatArray, sampleRate: Int, high: Boolean): Double? {
    val st = cleanPitch(pitchTrack(samples, sampleRate)).filter { !it.isNaN() }
    if (st.size < 20) return null
    return if (high) median(st) else percentile(st, 0.15)
}

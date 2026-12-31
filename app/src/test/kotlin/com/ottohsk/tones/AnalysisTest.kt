package com.ottohsk.tones

import com.ottohsk.tones.core.AttemptResult
import com.ottohsk.tones.core.Calibration
import com.ottohsk.tones.core.Templates
import com.ottohsk.tones.core.analyzeAttempt
import com.ottohsk.tones.core.calibrationPoint
import com.ottohsk.tones.core.hzToSt
import com.ottohsk.tones.core.stToHz
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Fake voices with known pitch shapes; the same cases as OttoHSK's web tests. */
class AnalysisTest {
    /** The phone records at 16 kHz. */
    private val sr = 16000

    private class Rng(var s: Long) {
        fun next(): Double { s = (s * 16807) % 2147483647; return s / 2147483647.0 }
    }

    private class Contour(val hz: List<Double>, val dur: Double = 0.26)

    /** A harmonic "voice" whose pitch follows each syllable's contour, with consonant-like gaps. */
    private fun synth(contours: List<Contour>, gap: Double = 0.07, seed: Long = 1, rate: Int = sr): FloatArray {
        val r = Rng(seed)
        val out = ArrayList<Float>()
        val noise = 0.003
        fun push(n: Int, f: (Int) -> Double) { for (i in 0 until n) out += f(i).toFloat() }
        push((rate * 0.25).toInt()) { (r.next() - 0.5) * noise }
        var phase = 0.0
        contours.forEachIndexed { si, c ->
            val hz = c.hz
            val n = (rate * c.dur).roundToInt()
            push(n) { i ->
                val p = i.toDouble() / (n - 1)
                val pos = p * (hz.size - 1)
                val i0 = floor(pos).toInt()
                val i1 = min(hz.size - 1, i0 + 1)
                phase += 2 * PI * (hz[i0] + (hz[i1] - hz[i0]) * (pos - i0)) / rate
                val env = min(1.0, p / 0.08) * min(1.0, (1 - p) / 0.15)
                var v = 0.0
                for (h in 1..10) v += sin(h * phase) / h
                0.25 * env * v + (r.next() - 0.5) * noise
            }
            if (si < contours.size - 1 && gap > 0) push((rate * gap).toInt()) { (r.next() - 0.5) * noise * 4 }
        }
        push((rate * 0.3).toInt()) { (r.next() - 0.5) * noise }
        return out.toFloatArray()
    }

    private fun contourFor(tone: Int, isFinal: Boolean, cal: Calibration, shift: Double = 0.0, scale: Double = 1.0, dur: Double? = null): Contour {
        val levels = when (tone) {
            1 -> Templates.T1.map { it - 0.4 }
            2 -> Templates.T2
            3 -> if (isFinal) Templates.T3_FULL else Templates.T3_HALF
            4 -> Templates.T4
            else -> listOf(3.0, 2.9, 2.8, 2.7, 2.6)
        }
        val hz = levels.map { l -> stToHz(cal.low + ((3 + (l - 3) * scale + shift - 1) / 4) * (cal.high - cal.low)) }
        return Contour(hz, dur ?: if (tone == 5) 0.16 else 0.26)
    }

    private val speakers = listOf(
        "low voice" to Calibration(hzToSt(95.0), hzToSt(180.0)),
        "high voice" to Calibration(hzToSt(170.0), hzToSt(330.0)),
    )

    private data class Variant(val name: String, val shift: Double, val scale: Double, val gap: Double)

    private val variants = listOf(
        Variant("clean", 0.0, 1.0, 0.07),
        Variant("half a level high", 0.5, 1.0, 0.07),
        Variant("half a level low", -0.5, 1.0, 0.07),
        Variant("flatter tones", 0.0, 0.8, 0.07),
        Variant("no gap between syllables", 0.0, 1.0, 0.0),
    )

    private val pairs = (1..4).flatMap { a -> (1..5).map { b -> a to b } }.filter { it != 3 to 3 }

    @Test
    fun hearsEveryTonePairForEverySpeakerAndVariant() {
        var seed = 7L
        val misses = mutableListOf<String>()
        for ((name, cal) in speakers) for (va in variants) for ((a, b) in pairs) {
            val audio = synth(listOf(contourFor(a, false, cal, va.shift, va.scale), contourFor(b, true, cal, va.shift, va.scale)), va.gap, seed++)
            when (val res = analyzeAttempt(audio, sr, listOf(a, b), cal)) {
                is AttemptResult.Failed -> misses += "$name/${va.name} $a-$b: ${res.reason}"
                is AttemptResult.Ok -> {
                    val (s0, s1) = res.syllables
                    if (s0.heard != a || (b != 5 && s1.heard != b)) misses += "$name/${va.name} $a-$b heard ${s0.heard}-${s1.heard}"
                }
            }
        }
        assertEquals(emptyList<String>(), misses)
    }

    @Test
    fun worksOnFortyEightKilohertzToo() {
        val cal = speakers[0].second
        val res = analyzeAttempt(synth(listOf(contourFor(2, false, cal), contourFor(3, true, cal)), seed = 9, rate = 48000), 48000, listOf(2, 3), cal)
        assertTrue(res is AttemptResult.Ok && res.allRight)
    }

    @Test
    fun scoresARightSingleToneHighAndAWrongOneLow() {
        val cal = speakers[0].second
        for (t in 1..4) {
            val res = analyzeAttempt(synth(listOf(contourFor(t, true, cal)), seed = 40L + t), sr, listOf(t), cal)
            assertTrue("tone $t", res is AttemptResult.Ok && res.syllables[0].heard == t && res.syllables[0].score!! > 75)
        }
        val wrong = analyzeAttempt(synth(listOf(contourFor(2, true, cal)), seed = 50), sr, listOf(4), cal) as AttemptResult.Ok
        assertEquals(2, wrong.syllables[0].heard)
        assertTrue(wrong.syllables[0].score!! < 40)
        assertTrue(wrong.syllables[0].hint.contains("rose"))
    }

    @Test
    fun leavesTheNeutralToneUnscored() {
        val cal = speakers[1].second
        val res = analyzeAttempt(synth(listOf(contourFor(2, false, cal), contourFor(5, true, cal)), seed = 60), sr, listOf(2, 5), cal) as AttemptResult.Ok
        assertNull(res.syllables[1].score)
        assertEquals(res.syllables[0].score, res.score)
    }

    @Test
    fun rejectsSilence() {
        assertTrue(analyzeAttempt(FloatArray(sr), sr, listOf(1), speakers[0].second) is AttemptResult.Failed)
    }

    @Test
    fun findsThePitchOfAHeldHighTone() {
        val cal = speakers[0].second
        val st = calibrationPoint(synth(listOf(contourFor(1, true, cal, dur = 1.5)), seed = 3), sr, high = true)
        assertNotNull(st)
        assertTrue(abs(st!! - (cal.low + (4.6 - 1) / 4 * (cal.high - cal.low))) < 0.5)
    }
}

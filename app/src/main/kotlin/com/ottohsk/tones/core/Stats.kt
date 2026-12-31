package com.ottohsk.tones.core

import java.time.LocalDate
import kotlin.math.roundToInt

/** Progress numbers from saved attempts. Pure: the caller passes "today". */
enum class Mode { PRACTICE, TEST, HEARING }

/** One syllable as saved: the tone it should be, the tone heard (null if unmeasured), its score. */
data class SyllableRecord(val target: Int, val heard: Int?, val score: Int?) {
    val scored: Boolean get() = target != 5 && heard != null
    val right: Boolean get() = target == heard
}

data class Attempt(
    val itemId: String,
    val mode: Mode,
    /** Local date, "YYYY-MM-DD". */
    val day: String,
    val syllables: List<SyllableRecord>,
)

data class TestRun(
    val day: String,
    val words: Int,
    val wordsRight: Int,
    val syllables: Int,
    val syllablesRight: Int,
    val avgScore: Int,
    val wrongIds: List<String>,
) {
    val percent: Int get() = if (syllables == 0) 0 else (100.0 * syllablesRight / syllables).roundToInt()
}

data class Ratio(val right: Int, val total: Int) {
    val percent: Int? get() = if (total == 0) null else (100.0 * right / total).roundToInt()
}

fun SyllableResult.toRecord() = SyllableRecord(target, heard, score)

/** Right syllables among spoken attempts (practice and test), neutral tones left out. */
fun spokenAccuracy(rows: List<Attempt>): Ratio {
    var right = 0
    var total = 0
    for (r in rows) {
        if (r.mode == Mode.HEARING) continue
        for (s in r.syllables) if (s.scored) { total++; if (s.right) right++ }
    }
    return Ratio(right, total)
}

/** Right syllables in the hearing check. */
fun hearingAccuracy(rows: List<Attempt>): Ratio {
    var right = 0
    var total = 0
    for (r in rows) {
        if (r.mode != Mode.HEARING) continue
        for (s in r.syllables) { total++; if (s.right) right++ }
    }
    return Ratio(right, total)
}

data class ToneStat(val tone: Int, val total: Int, val right: Int, val heardAs: List<Int>)

/** Each tone's accuracy and what it was heard as, over the latest `limit` scored syllables. */
fun toneBreakdown(rows: List<Attempt>, limit: Int = 500): List<ToneStat> {
    val recent = mutableListOf<Pair<Int, Int>>()
    for (i in rows.indices.reversed()) {
        if (recent.size >= limit) break
        val r = rows[i]
        if (r.mode == Mode.HEARING) continue
        for (s in r.syllables) if (s.scored) recent += s.target to s.heard!!
    }
    return (1..4).map { tone ->
        val mine = recent.filter { it.first == tone }
        val heardAs = (1..4).map { h -> mine.count { it.second == h } }
        ToneStat(tone, mine.size, heardAs[tone - 1], heardAs)
    }
}

/** Whole-word accuracy per spoken two-syllable pattern ("4-2", "1-5"). */
fun pairGrid(rows: List<Attempt>, since: String): Map<String, Ratio> {
    val right = HashMap<String, Int>()
    val total = HashMap<String, Int>()
    for (r in rows) {
        if (r.mode == Mode.HEARING || r.day < since || r.syllables.size != 2) continue
        val key = "${r.syllables[0].target}-${r.syllables[1].target}"
        total[key] = (total[key] ?: 0) + 1
        if (r.syllables.all { it.target == 5 || it.right }) right[key] = (right[key] ?: 0) + 1
    }
    return total.mapValues { (k, t) -> Ratio(right[k] ?: 0, t) }
}

/** Spoken accuracy per day, oldest first, days without practice left out. */
fun dailySeries(rows: List<Attempt>, since: String): List<Pair<String, Int>> =
    rows.filter { it.mode != Mode.HEARING && it.day >= since }
        .groupBy { it.day }
        .mapValues { spokenAccuracy(it.value) }
        .filter { it.value.total > 0 }
        .toSortedMap()
        .map { (day, r) -> day to r.percent!! }

/**
 * Words to work on: any of the last three spoken tries had a wrong tone, or
 * their average score is under 65. Most recently tried first.
 */
fun weakItemIds(rows: List<Attempt>): List<String> {
    val byItem = LinkedHashMap<String, MutableList<Int>>()
    rows.forEachIndexed { i, r -> if (r.mode != Mode.HEARING) byItem.getOrPut(r.itemId) { mutableListOf() } += i }
    return byItem.mapNotNull { (id, idx) ->
        val last = idx.takeLast(3).map { rows[it] }
        val wrong = last.any { r -> r.syllables.any { it.scored && !it.right } }
        val scores = last.flatMap { r -> r.syllables.filter { it.scored }.map { it.score ?: 0 } }
        val avg = if (scores.isEmpty()) 100.0 else scores.average()
        if (wrong || avg < 65) id to idx.last() else null
    }.sortedByDescending { it.second }.map { it.first }
}

/** Days in a row with any practice, ending today (or yesterday, if not yet today). */
fun streak(days: Set<String>, today: String): Int {
    var d = LocalDate.parse(today)
    if (today !in days) d = d.minusDays(1)
    var n = 0
    while (d.toString() in days) {
        n++
        d = d.minusDays(1)
    }
    return n
}

fun daysBefore(day: String, n: Long): String = LocalDate.parse(day).minusDays(n).toString()

/** Summarise a finished test from its words' results. */
fun summariseTest(day: String, results: List<Pair<String, List<SyllableRecord>>>): TestRun {
    var syllables = 0
    var syllablesRight = 0
    var scoreSum = 0
    val wrong = mutableListOf<String>()
    for ((id, recs) in results) {
        var allRight = true
        for (s in recs) {
            if (s.target == 5) continue
            syllables++
            scoreSum += s.score ?: 0
            if (s.right) syllablesRight++ else allRight = false
        }
        if (!allRight) wrong += id
    }
    return TestRun(
        day = day,
        words = results.size,
        wordsRight = results.size - wrong.size,
        syllables = syllables,
        syllablesRight = syllablesRight,
        avgScore = if (syllables == 0) 0 else (scoreSum.toDouble() / syllables).roundToInt(),
        wrongIds = wrong,
    )
}

/** What a test percentage means, the same bands as OttoHSK. */
fun testVerdict(percent: Int): String = when {
    percent < 60 -> "Fossilised: the tones need rebuilding"
    percent < 80 -> "Improving"
    percent < 90 -> "Good"
    else -> "Solid"
}

/* ---------- saving: one line per record, tab-separated, so files stay readable ---------- */

object Codec {
    fun attempt(a: Attempt): String =
        listOf(a.day, a.mode.name.lowercase(), a.itemId, a.syllables.joinToString(";") {
            "${it.target},${it.heard ?: ""},${it.score ?: ""}"
        }).joinToString("\t")

    fun parseAttempt(line: String): Attempt? = runCatching {
        val (day, mode, id, syl) = line.split('\t')
        Attempt(id, Mode.valueOf(mode.uppercase()), day, syl.split(';').filter { it.isNotEmpty() }.map { s ->
            val p = s.split(',')
            SyllableRecord(p[0].toInt(), p[1].toIntOrNull(), p[2].toIntOrNull())
        })
    }.getOrNull()

    fun test(t: TestRun): String =
        listOf(t.day, t.words, t.wordsRight, t.syllables, t.syllablesRight, t.avgScore, t.wrongIds.joinToString(";"))
            .joinToString("\t")

    fun parseTest(line: String): TestRun? = runCatching {
        val p = line.split('\t')
        TestRun(p[0], p[1].toInt(), p[2].toInt(), p[3].toInt(), p[4].toInt(), p[5].toInt(),
            p.getOrElse(6) { "" }.split(';').filter { it.isNotEmpty() })
    }.getOrNull()
}

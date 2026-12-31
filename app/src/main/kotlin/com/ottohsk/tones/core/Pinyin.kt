package com.ottohsk.tones.core

import java.text.Normalizer

/**
 * Pinyin for tone practice: split a word's pinyin into one syllable per
 * character, read each syllable's tone, and work out the tones as actually
 * spoken (tone sandhi). Tones are 1–4, and 5 for the neutral tone.
 */
data class Syllable(
    /** Toneless, lower case, with ü ("lü"). */
    val base: String,
    val tone: Int,
)

private val MARKS: Map<Char, Pair<Char, Int>> = buildMap {
    listOf('a' to "āáǎà", 'e' to "ēéěè", 'i' to "īíǐì", 'o' to "ōóǒò", 'u' to "ūúǔù", 'ü' to "ǖǘǚǜ")
        .forEach { (base, marks) -> marks.forEachIndexed { i, ch -> put(ch, base to i + 1) } }
    // 嗯 and 呣 are written ńg, ňg, ǹg, ḿ.
    put('ń', 'n' to 2); put('ň', 'n' to 3); put('ǹ', 'n' to 4); put('ḿ', 'm' to 2)
}

// Tone marks left as combining characters (on ê, m or n) after NFC.
private val COMBINING = mapOf('\u0304' to 1, '\u0301' to 2, '\u030C' to 3, '\u0300' to 4)

private const val INITIAL = "(?:zh|ch|sh|[bpmfdtnlgkhjqxrzcsyw])?"
private const val FINAL =
    "(?:iang|iong|uang|ang|eng|ing|ong|ian|iao|uai|uan|üan|ai|ao|an|ei|en|er|ia|ie|in|iu|ou|ua|ui|un|uo|ue|üe|ün|a|e|ê|i|o|u|ü)"
private val SYLLABLE = Regex("^(?:$INITIAL$FINAL|ng|n|m|hm|hng|r)$")

/** Is `s` (toneless) a pinyin syllable, as far as splitting needs to know? */
fun isSyllable(s: String): Boolean = SYLLABLE.matches(s)

private class Letter(val ch: Char, var tone: Int?)

private fun letters(pinyin: String): List<List<Letter>> {
    // Apostrophes and spaces are hard boundaries; everything else is split by search.
    val nfc = Normalizer.normalize(pinyin.lowercase(), Normalizer.Form.NFC)
    return nfc.split(Regex("[\\s'’\\-·]+")).mapNotNull { raw ->
        val chunk = mutableListOf<Letter>()
        for (ch in raw) {
            val mark = MARKS[ch]
            val combining = COMBINING[ch]
            when {
                mark != null -> chunk += Letter(mark.first, mark.second)
                combining != null && chunk.isNotEmpty() -> chunk.last().tone = combining
                ch == 'v' -> chunk += Letter('ü', null)
                ch in 'a'..'z' || ch == 'ê' || ch == 'ü' -> chunk += Letter(ch, null)
                ch in '1'..'5' && chunk.isNotEmpty() -> chunk.last().tone = ch - '0'
            }
        }
        chunk.takeIf { it.isNotEmpty() }
    }
}

/** Split one reading into exactly `count` syllables, or null. Several readings ("ò, ó") use the first. */
fun splitPinyin(pinyin: String, count: Int): List<Syllable>? {
    if (count <= 0) return null
    val chunks = letters(pinyin.split(Regex("[,，;/]")).first())
    val out = mutableListOf<Syllable>()
    fun solve(ci: Int, left: Int): Boolean {
        if (ci == chunks.size) return left == 0
        val chunk = chunks[ci]
        val remaining = chunks.size - ci - 1
        for (take in minOf(left - remaining, chunk.size) downTo 1) {
            val parts = splitChunk(chunk, take) ?: continue
            val before = out.size
            out += parts
            if (solve(ci + 1, left - take)) return true
            while (out.size > before) out.removeAt(out.size - 1)
        }
        return false
    }
    return if (solve(0, count)) out else null
}

/** Split one unbroken run of letters into `n` syllables, longest first syllable first. */
private fun splitChunk(chunk: List<Letter>, n: Int): List<Syllable>? {
    val memo = HashMap<Long, List<Syllable>?>()
    fun go(start: Int, left: Int): List<Syllable>? {
        if (start == chunk.size) return if (left == 0) emptyList() else null
        if (left == 0) return null
        val key = start.toLong() * 64 + left
        if (memo.containsKey(key)) return memo[key]
        var found: List<Syllable>? = null
        var end = minOf(chunk.size, start + 6)
        while (end > start && found == null) {
            val part = chunk.subList(start, end)
            val base = part.joinToString("") { it.ch.toString() }
            val tones = part.mapNotNull { it.tone }
            // Pinyin puts an apostrophe before a non-first syllable starting with a, o or e ("Xī'ān").
            if (tones.size <= 1 && isSyllable(base) && !(start > 0 && base[0] in "aoeê")) {
                val rest = go(end, left - 1)
                if (rest != null) found = listOf(Syllable(base, tones.firstOrNull() ?: 5)) + rest
            }
            end--
        }
        memo[key] = found
        return found
    }
    return go(0, n)
}

private val VOWEL_MARKS = mapOf('a' to "āáǎà", 'e' to "ēéěè", 'i' to "īíǐì", 'o' to "ōóǒò", 'u' to "ūúǔù", 'ü' to "ǖǘǚǜ")

/** "hao", 3 → "hǎo". Neutral tone stays unmarked. */
fun markSyllable(base: String, tone: Int): String {
    if (tone !in 1..4) return base
    var idx = base.indexOf('a')
    if (idx < 0) idx = base.indexOf('e')
    if (idx < 0 && "ou" in base) idx = base.indexOf('o')
    if (idx < 0) idx = base.indexOfLast { it in "iouü" }
    if (idx < 0) return base
    return base.substring(0, idx) + VOWEL_MARKS.getValue(base[idx])[tone - 1] + base.substring(idx + 1)
}

/**
 * The tones as spoken: 3-3 becomes 2-3 (a run of 3rd tones keeps only the
 * last), 不 before a 4th tone is bú, and 一 is yì before tones 1–3 and yí
 * before a 4th.
 */
fun spokenTones(chars: List<String>, tones: List<Int>): List<Int> {
    val out = tones.toMutableList()
    for (i in 0 until tones.size - 1) if (tones[i] == 3 && tones[i + 1] == 3) out[i] = 2
    for (i in 0 until tones.size - 1) {
        val next = tones[i + 1]
        if (chars[i] == "不" && tones[i] == 4 && next == 4) out[i] = 2
        if (chars[i] == "一" && tones[i] == 1 && next != 5) out[i] = if (next == 4) 2 else 4
    }
    return out
}

/** A word ready for tone practice. */
data class ToneWord(
    /** Stored with results: never change a published one. */
    val id: String,
    val hanzi: String,
    val syllables: List<Syllable>,
    /** Dictionary tones. */
    val tones: List<Int>,
    /** Tones as spoken, after sandhi: what is scored. */
    val spoken: List<Int>,
    val gloss: String,
) {
    val chars: List<String> get() = hanziChars(hanzi)
    fun pinyin(spokenTones: Boolean = false): String =
        syllables.mapIndexed { i, s -> markSyllable(s.base, if (spokenTones) spoken[i] else s.tone) }.joinToString(" ")
    val hasSandhi: Boolean get() = spoken != tones
}

fun hanziChars(s: String): List<String> {
    val out = mutableListOf<String>()
    var i = 0
    val t = s.trim()
    while (i < t.length) {
        val n = Character.charCount(t.codePointAt(i))
        out += t.substring(i, i + n)
        i += n
    }
    return out
}

/** Build a practice word, or null when its pinyin can't be matched to its characters. */
fun toneWord(id: String, hanzi: String, pinyin: String, gloss: String = ""): ToneWord? {
    val chars = hanziChars(hanzi)
    val syllables = splitPinyin(pinyin, chars.size) ?: return null
    val tones = syllables.map { it.tone }
    return ToneWord(id, chars.joinToString(""), syllables, tones, spokenTones(chars, tones), gloss)
}

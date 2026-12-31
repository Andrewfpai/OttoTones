package com.ottohsk.tones

import com.ottohsk.tones.core.ALL_WORDS
import com.ottohsk.tones.core.Attempt
import com.ottohsk.tones.core.Codec
import com.ottohsk.tones.core.Mode
import com.ottohsk.tones.core.PAIR_WORDS
import com.ottohsk.tones.core.Syllable
import com.ottohsk.tones.core.SyllableRecord
import com.ottohsk.tones.core.dailySeries
import com.ottohsk.tones.core.markSyllable
import com.ottohsk.tones.core.pairGrid
import com.ottohsk.tones.core.spokenAccuracy
import com.ottohsk.tones.core.splitPinyin
import com.ottohsk.tones.core.streak
import com.ottohsk.tones.core.summariseTest
import com.ottohsk.tones.core.testWords
import com.ottohsk.tones.core.toneBreakdown
import com.ottohsk.tones.core.toneWord
import com.ottohsk.tones.core.weakItemIds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PinyinStatsTest {
    @Test
    fun splitsJoinedPinyin() {
        assertEquals(listOf(Syllable("biao", 3), Syllable("xian", 4)), splitPinyin("biǎoxiàn", 2))
        assertEquals(listOf(Syllable("xi", 1), Syllable("an", 1)), splitPinyin("Xī'ān", 2))
        assertEquals(listOf(Syllable("hao", 3)), splitPinyin("hǎo", 1))
        assertEquals(listOf("peng", "you"), splitPinyin("péngyou", 2)!!.map { it.base })
        assertEquals(listOf(Syllable("ng", 4)), splitPinyin("ǹg", 1))
        assertEquals(listOf(Syllable("lü", 4)), splitPinyin("lv4", 1))
        assertEquals(listOf(Syllable("o", 4)), splitPinyin("ò, ó", 1))
        assertNull(splitPinyin("hǎo", 2))
    }

    @Test
    fun appliesSandhi() {
        assertEquals(listOf(2, 3), toneWord("x", "你好", "nǐ hǎo")!!.spoken)
        assertEquals(listOf(2, 2, 3), toneWord("x", "展览馆", "zhǎnlǎnguǎn")!!.spoken)
        assertEquals(listOf(2, 4), toneWord("x", "不是", "bù shì")!!.spoken)
        assertEquals(listOf(4, 1), toneWord("x", "一天", "yī tiān")!!.spoken)
        assertEquals(listOf(2, 4), toneWord("x", "一样", "yī yàng")!!.spoken)
    }

    @Test
    fun marksSyllables() {
        assertEquals("hǎo", markSyllable("hao", 3))
        assertEquals("guǒ", markSyllable("guo", 3))
        assertEquals("liù", markSyllable("liu", 4))
        assertEquals("lǜ", markSyllable("lü", 4))
        assertEquals("zi", markSyllable("zi", 5))
    }

    @Test
    fun builtInWordsCoverEveryPairOnceWithUniqueIds() {
        assertEquals(20, PAIR_WORDS.map { it.tones.joinToString("-") }.toSet().size)
        assertEquals(ALL_WORDS.size, ALL_WORDS.map { it.id }.toSet().size)
        assertEquals(testWords(1).map { it.id }, testWords(1).map { it.id })
        assertEquals(PAIR_WORDS.toSet(), testWords(5).toSet())
    }

    private fun a(id: String, day: String, vararg s: SyllableRecord, mode: Mode = Mode.PRACTICE) = Attempt(id, mode, day, s.toList())

    private val rows = listOf(
        a("tone:苹果", "2026-12-28", SyllableRecord(2, 2, 90), SyllableRecord(3, 2, 40)),
        a("tone:朋友", "2026-12-29", SyllableRecord(2, 2, 95), SyllableRecord(5, null, null)),
        a("tone:苹果", "2026-12-30", SyllableRecord(2, 2, 92), SyllableRecord(3, 3, 88)),
        a("tone:马", "2026-12-30", SyllableRecord(3, 4, null), mode = Mode.HEARING),
    )

    @Test
    fun computesProgress() {
        assertEquals(4, spokenAccuracy(rows).right)
        assertEquals(5, spokenAccuracy(rows).total)
        val t3 = toneBreakdown(rows)[2]
        assertEquals(listOf(0, 1, 1, 0), t3.heardAs)
        assertEquals(1, pairGrid(rows, "2026-12-01")["2-3"]!!.right)
        assertEquals(2, pairGrid(rows, "2026-12-01")["2-3"]!!.total)
        assertEquals(listOf("2026-12-28" to 50, "2026-12-29" to 100, "2026-12-30" to 100), dailySeries(rows, "2026-12-01"))
        assertEquals(listOf("tone:苹果"), weakItemIds(rows))
        assertEquals(3, streak(setOf("2026-12-28", "2026-12-29", "2026-12-30"), "2026-12-31"))
        assertEquals(0, streak(setOf("2026-12-28"), "2026-12-31"))
    }

    @Test
    fun summarisesATest() {
        val t = summariseTest("2026-12-31", listOf(
            "a" to listOf(SyllableRecord(1, 1, 90), SyllableRecord(5, null, null)),
            "b" to listOf(SyllableRecord(4, 2, 30), SyllableRecord(2, 2, 80)),
        ))
        assertEquals(2, t.words); assertEquals(1, t.wordsRight); assertEquals(3, t.syllables)
        assertEquals(2, t.syllablesRight); assertEquals(67, t.avgScore); assertEquals(listOf("b"), t.wrongIds)
        assertEquals(67, t.percent)
    }

    @Test
    fun savedLinesReadBack() {
        for (r in rows) assertEquals(r, Codec.parseAttempt(Codec.attempt(r)))
        val t = summariseTest("2026-12-31", listOf("a" to listOf(SyllableRecord(4, 2, 30))))
        assertEquals(t, Codec.parseTest(Codec.test(t)))
        assertNull(Codec.parseAttempt("garbage"))
    }
}

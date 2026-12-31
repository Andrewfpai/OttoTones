package com.ottohsk.tones

import com.ottohsk.tones.core.Contrast
import com.ottohsk.tones.core.SOUND_ITEMS
import com.ottohsk.tones.core.SoundAttempt
import com.ottohsk.tones.core.SoundCheckRecord
import com.ottohsk.tones.core.SoundCodec
import com.ottohsk.tones.core.checksFor
import com.ottohsk.tones.core.optionsFor
import com.ottohsk.tones.core.pickOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SoundsTest {
    private val all = Contrast.entries.toSet()

    @Test
    fun everyItemHasSomethingToJudge() {
        SOUND_ITEMS.forEach { assertTrue(it.word.hanzi, checksFor(it.word, all).isNotEmpty()) }
        assertEquals(SOUND_ITEMS.size, SOUND_ITEMS.map { it.word.id }.toSet().size)
    }

    @Test
    fun shiHasBothLookAlikes() {
        val shi = SOUND_ITEMS.first { it.word.hanzi == "是" }.word
        val check = checksFor(shi, all).single()
        assertEquals(setOf("si", "she"), check.rivals.map { it.base }.toSet())
        assertEquals(listOf("是", "四", "社"), optionsFor(shi, check))
        // Only s/sh chosen: no -i/-e look-alike.
        assertEquals(listOf("si"), checksFor(shi, setOf(Contrast.S_SH)).single().rivals.map { it.base })
    }

    @Test
    fun phrasesSwapOneSyllableAtATime() {
        val w = SOUND_ITEMS.first { it.word.hanzi == "诗人私人" }.word
        val checks = checksFor(w, all)
        assertEquals(listOf(0, 2), checks.map { it.index })
        assertEquals(listOf("诗 人 私 人", "私 人 私 人"), optionsFor(w, checks[0]))
    }

    @Test
    fun picksTheClosestOption() {
        val opts = listOf("诗 人", "私 人")
        assertEquals(0, pickOption("诗 人", opts))
        assertEquals(1, pickOption("私 人", opts))
        assertEquals(0, pickOption("诗", opts)) // a word cut short still counts
        assertNull(pickOption("[unk]", opts))
        assertNull(pickOption("", opts))
    }

    @Test
    fun codecRoundTrips() {
        val a = SoundAttempt("sound:是", 0, "2026-12-31", listOf(
            SoundCheckRecord("shi", 4, "si", false, setOf(Contrast.S_SH, Contrast.I_E)),
            SoundCheckRecord("ri", 4, null, true, setOf(Contrast.I_E)),
        ))
        assertEquals(a, SoundCodec.decode(SoundCodec.encode(a)))
    }

    /** Writes every judging question to build/sound-checks.json, for checking against the real model. */
    @Test
    fun dumpChecks() {
        val rows = SOUND_ITEMS.flatMap { item ->
            checksFor(item.word, all).map { c ->
                val opts = optionsFor(item.word, c).joinToString(",") { "\"$it\"" }
                val bases = (listOf(item.word.syllables[c.index].base) + c.rivals.map { it.base }).joinToString(",") { "\"$it\"" }
                "{\"hanzi\":\"${item.word.hanzi}\",\"index\":${c.index},\"options\":[$opts],\"bases\":[$bases]}"
            }
        }
        File("build").mkdirs()
        File("build/sound-checks.json").writeText(rows.joinToString(",\n", "[\n", "\n]\n"))
    }
}

package com.ottohsk.tones.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ottohsk.tones.audio.AudioOutput
import com.ottohsk.tones.audio.OfflineSpeech
import com.ottohsk.tones.audio.Recording
import com.ottohsk.tones.core.Check
import com.ottohsk.tones.core.Contrast
import com.ottohsk.tones.core.Rival
import com.ottohsk.tones.core.SOUND_ITEMS
import com.ottohsk.tones.core.SOUND_LEVELS
import com.ottohsk.tones.core.SoundAttempt
import com.ottohsk.tones.core.SoundCheckRecord
import com.ottohsk.tones.core.SoundItem
import com.ottohsk.tones.core.checksFor
import com.ottohsk.tones.core.contrastAccuracy
import com.ottohsk.tones.core.markSyllable
import com.ottohsk.tones.core.optionsFor
import com.ottohsk.tones.core.pickOption
import com.ottohsk.tones.core.readyForNext
import com.ottohsk.tones.core.tipFor
import kotlinx.coroutines.launch

/** One judged syllable on screen: `heard` is the look-alike that won, or null when the target did. */
private class Judged(val check: Check, val heard: Rival?, val unclear: Boolean)

/**
 * Sound pairs: say the word, and the offline recogniser decides whether each
 * tricky syllable sounded like itself or like its look-alike (shū or sū).
 */
@Composable
fun SoundsScreen(deps: Deps) {
    val store = deps.store
    val level by store.soundLevel.collectAsState()
    val contrasts by store.contrasts.collectAsState()
    val history by store.sounds.collectAsState()
    val recording by deps.recorder.recording.collectAsState()
    val micLevel by deps.recorder.level.collectAsState()
    val engine by deps.offline.state.collectAsState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { deps.offline.prepare() }

    val pool = remember(level, contrasts) {
        SOUND_ITEMS.filter { it.level == level && checksFor(it.word, contrasts).isNotEmpty() }.shuffled()
    }
    var index by remember(pool) { mutableIntStateOf(0) }
    val item: SoundItem? = pool.getOrNull(index % maxOf(1, pool.size))
    val checks = remember(item, contrasts) { item?.let { checksFor(it.word, contrasts) }.orEmpty() }

    var judged by remember(item) { mutableStateOf<List<Judged>?>(null) }
    var take by remember(item) { mutableStateOf<Recording?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var sessionRight by remember { mutableIntStateOf(0) }
    var sessionDone by remember { mutableIntStateOf(0) }

    val record = rememberWithMic(onDenied = { error = MIC_DENIED }) {
        val it = item ?: return@rememberWithMic
        error = null
        judged = null
        scope.launch {
            try {
                val rec = deps.recordFor(it.word.syllables.size)
                take = rec
                busy = true
                val out = checks.map { c ->
                    val options = optionsFor(it.word, c)
                    val k = pickOption(deps.offline.choose(rec.samples, rec.sampleRate, options), options)
                    Judged(c, if (k != null && k > 0) c.rivals[k - 1] else null, k == null)
                }
                judged = out
                if (out.any { j -> !j.unclear }) {
                    val attempt = SoundAttempt(it.word.id, it.level, store.today(), out.map { j ->
                        val s = it.word.syllables[j.check.index]
                        SoundCheckRecord(s.base, s.tone, j.heard?.base, j.unclear, j.check.rivals.map { r -> r.contrast }.toSet())
                    })
                    store.addSound(attempt)
                    sessionDone++
                    if (attempt.right) sessionRight++
                }
            } catch (e: Exception) {
                error = e.message ?: "Couldn't use the microphone."
            } finally {
                busy = false
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Sound pairs", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            Text("", Modifier.weight(1f))
            if (sessionDone > 0) Muted("$sessionRight / $sessionDone right this session", size = 13)
        }

        val acc = remember(history) { contrastAccuracy(history) }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Contrast.entries.forEach { c ->
                val on = c in contrasts
                FilterChip(
                    selected = on,
                    onClick = { if (!recording && !busy) store.setContrasts(if (on) contrasts - c else contrasts + c) },
                    label = { Text(c.label + (acc[c]?.percent?.let { "  $it%" } ?: "")) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Palette.Raised, selectedLabelColor = Palette.Accent),
                )
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SOUND_LEVELS.forEachIndexed { i, name ->
                FilterChip(
                    selected = level == i,
                    onClick = { if (!recording && !busy) store.setSoundLevel(i) },
                    label = { Text("${i + 1} · $name") },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Palette.Raised, selectedLabelColor = Palette.Accent),
                )
            }
        }

        if (readyForNext(history, level)) {
            Card(title = "Ready for level ${level + 2}") {
                Muted("You got at least 12 of your last 15 right at this level. Step up to: ${SOUND_LEVELS[level + 1]}.")
                Button(onClick = { store.setSoundLevel(level + 1) }) { Text("Go to level ${level + 2}") }
            }
        }

        when (engine) {
            OfflineSpeech.State.LOADING -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.padding(2.dp), strokeWidth = 2.dp)
                Muted("Getting the speech model ready. The first time takes a few seconds.", size = 13)
            }
            OfflineSpeech.State.FAILED -> Text("The speech model couldn't be loaded. Restart the app; if it keeps failing, reinstall it.", color = Palette.Wrong, fontSize = 14.sp)
            else -> {}
        }

        if (item == null) {
            Card { Muted("Nothing at this level for the sounds you picked. Pick another sound or level.") }
            return@Column
        }

        Card {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Muted("${index % pool.size + 1} / ${pool.size}", size = 13)
                Text("", Modifier.weight(1f))
                val tries = history.count { it.itemId == item.word.id }
                Muted(if (tries == 0) "new" else "$tries ${if (tries == 1) "try" else "tries"}", size = 13)
            }
            SoundHeading(item, checks.map { it.index }.toSet(), judged)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { deps.speak(item.word.hanzi) }, enabled = !recording) { Text("▶  Listen") }
                RecordButton(recording, micLevel, enabled = !busy && engine != OfflineSpeech.State.FAILED, onRecord = record, onStop = { deps.recorder.stop() })
                OutlinedButton(
                    onClick = { take?.let { AudioOutput.playRecording(it.samples, it.sampleRate) } },
                    enabled = take != null && !recording,
                ) { Text("Your voice") }
            }
            // For one tricky syllable, let the learner hear the two side by side.
            checks.singleOrNull()?.let { c ->
                val s = item.word.syllables[c.index]
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Muted("Compare", size = 13)
                    TextButton(onClick = { deps.speak(c.targetChar) }) { Text("▶ ${c.targetChar} ${markSyllable(s.base, s.tone)}") }
                    c.rivals.forEach { r -> TextButton(onClick = { deps.speak(r.char) }) { Text("▶ ${r.char} ${r.pinyin}", color = Palette.Muted) } }
                }
            }
        }

        error?.let { Text(it, color = Palette.Wrong, fontSize = 14.sp) }
        if (busy) Muted("Checking…", size = 14)

        val result = judged
        if (result != null) {
            ResultCard(item, result)
        } else if (!busy) {
            Muted(
                "Say the word. The underlined syllables are the ones checked: each is judged against its look-alike, so you see exactly which sound slipped.",
                size = 13,
            )
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { index = (index - 1 + pool.size) % pool.size }, enabled = !recording && !busy) { Text("‹ Previous") }
            TextButton(onClick = { index++ }, enabled = !recording && !busy) { Text("Next ›") }
        }
    }
}

/** The item, with checked syllables underlined; after a try they turn green or red. */
@Composable
private fun SoundHeading(item: SoundItem, checked: Set<Int>, judged: List<Judged>?) {
    val word = item.word
    val size = when (item.display.length) { in 0..2 -> 60; in 3..4 -> 44; in 5..7 -> 34; else -> 28 }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(item.display, fontSize = size.sp, lineHeight = (size * 1.2).sp, textAlign = TextAlign.Center)
        Text(
            buildAnnotatedString {
                word.syllables.forEachIndexed { i, s ->
                    if (i > 0) append(" ")
                    val j = judged?.firstOrNull { it.check.index == i }
                    val color = when {
                        j == null -> if (i in checked) Palette.Text else Palette.Muted
                        j.unclear -> Palette.Muted
                        j.heard == null -> Palette.Right
                        else -> Palette.Wrong
                    }
                    withStyle(SpanStyle(color = color, fontWeight = if (i in checked) FontWeight.SemiBold else FontWeight.Normal,
                        textDecoration = if (i in checked) TextDecoration.Underline else null)) {
                        append(markSyllable(s.base, s.tone))
                    }
                }
            },
            fontSize = 22.sp, textAlign = TextAlign.Center,
        )
        if (word.gloss.isNotEmpty()) Muted(word.gloss)
    }
}

@Composable
private fun ResultCard(item: SoundItem, list: List<Judged>) {
    val word = item.word
    val wrong = list.filter { it.heard != null }
    val unclear = list.count { it.unclear }
    Card {
        Text(
            when {
                unclear == list.size -> "Didn't catch a clear word"
                wrong.isNotEmpty() -> "Not quite"
                unclear > 0 -> "No slips heard"
                else -> "All sounds right"
            },
            color = when { unclear == list.size -> Palette.Muted; wrong.isNotEmpty() -> Palette.Wrong; else -> Palette.Right },
            fontWeight = FontWeight.SemiBold, fontSize = 17.sp,
        )
        if (unclear == list.size) {
            Muted("Say it a little louder, about 20 cm from the phone, and start speaking once the button turns red.")
            return@Card
        }
        // Every checked syllable on one line: ✓ right, ✗ slipped, ? unclear.
        Text(
            buildAnnotatedString {
                list.forEachIndexed { n, j ->
                    if (n > 0) append("   ")
                    val s = word.syllables[j.check.index]
                    val (mark, color) = when {
                        j.unclear -> "?" to Palette.Muted
                        j.heard == null -> "✓" to Palette.Right
                        else -> "✗" to Palette.Wrong
                    }
                    withStyle(SpanStyle(color = color)) { append("${markSyllable(s.base, s.tone)} $mark") }
                }
            },
            fontSize = 17.sp, lineHeight = 26.sp,
        )
        wrong.forEach { j ->
            val s = word.syllables[j.check.index]
            Text("${markSyllable(s.base, s.tone)} sounded like ${j.heard!!.pinyin} (${j.heard.char})", color = Palette.Wrong, fontSize = 15.sp)
        }
        if (unclear > 0) Muted("? means the recogniser couldn't tell: say that part a bit slower.", size = 12)
        wrong.firstOrNull()?.let { j ->
            Text("• " + tipFor(word.syllables[j.check.index].base, j.heard!!), fontSize = 14.sp, lineHeight = 20.sp)
        }
    }
}

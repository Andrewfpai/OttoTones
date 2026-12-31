package com.ottohsk.tones.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ottohsk.tones.audio.Speaker
import com.ottohsk.tones.core.HEARING_WORDS
import com.ottohsk.tones.core.Attempt
import com.ottohsk.tones.core.Mode
import com.ottohsk.tones.core.SyllableRecord
import com.ottohsk.tones.core.markSyllable

/**
 * Hearing check: the phone says a word, you pick its tones. If you can't hear
 * a tone, you can't copy it, so this shows where listening is the problem.
 */
@Composable
fun HearingScreen(deps: Deps, openVoice: () -> Unit) {
    val speaker by deps.speaker.state.collectAsState()
    val seed = rememberSaveable { System.currentTimeMillis() }
    var length by rememberSaveable { mutableStateOf(0) }
    val order = remember(seed, length) {
        HEARING_WORDS.filter { w ->
            when (length) { 1 -> w.syllables.size == 1; 2 -> w.syllables.size == 2; 3 -> w.syllables.size >= 3; else -> true }
        }.shuffled(java.util.Random(seed))
    }
    var round by rememberSaveable { mutableStateOf(0) }
    var right by rememberSaveable { mutableStateOf(0) }
    var done by rememberSaveable { mutableStateOf(0) }
    val word = order[round % order.size]
    val picks = remember(round) { mutableStateListOf<Int?>().apply { repeat(word.syllables.size) { add(null) } } }
    var checked by remember(round) { mutableStateOf(false) }

    // Say each new word once by itself.
    LaunchedEffect(round) { deps.speak(word.hanzi) }

    // Either the dictionary tone or the tone as spoken (after sandhi) counts.
    fun ok(i: Int) = picks[i] == word.tones[i] || picks[i] == word.spoken[i]

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Hearing check", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            Text("", Modifier.weight(1f))
            if (done > 0) Muted("$right / $done right this session", size = 13)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Mix", "1 syllable", "2 syllables", "3–4 syllables").forEachIndexed { i, name ->
                FilterChip(
                    selected = length == i,
                    onClick = { if (length != i) { length = i; round++ } },
                    label = { Text(name) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Palette.Raised, selectedLabelColor = Palette.Accent),
                )
            }
        }
        Muted("${order.size} words in this set", size = 12)
        if (speaker != Speaker.State.READY && speaker != Speaker.State.LOADING) {
            Card(title = "No Mandarin voice") {
                Muted("The hearing check needs the phone to speak Mandarin. Install a voice first; it's free and works offline.")
                Button(onClick = openVoice) { Text("Set up the voice") }
            }
        }
        Card {
            WordHeading(word, hidden = !checked)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                OutlinedButton(onClick = { deps.speak(word.hanzi) }) { Text("▶  Play again") }
            }
        }
        Card(title = "Which tones did you hear?") {
            word.syllables.forEachIndexed { i, s ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (checked) markSyllable(s.base, word.spoken[i]) else "${i + 1}.",
                        Modifier.padding(end = 4.dp).fillMaxWidth(0.16f),
                        color = if (checked) (if (ok(i)) Palette.Right else Palette.Wrong) else Palette.Muted,
                        fontSize = 16.sp,
                    )
                    for (t in 1..5) {
                        ToneChip(t, picks[i] == t, onClick = { if (!checked) picks[i] = t }, Modifier.weight(1f))
                    }
                }
            }
            Muted("· is the neutral tone.", size = 12)
        }
        if (!checked) {
            Button(
                onClick = {
                    checked = true
                    done++
                    if (word.syllables.indices.all(::ok)) right++
                    deps.store.addAttempt(
                        Attempt(word.id, Mode.HEARING, deps.store.today(), word.syllables.indices.map { i ->
                            SyllableRecord(word.tones[i], if (ok(i)) word.tones[i] else picks[i], null)
                        }),
                    )
                },
                enabled = picks.all { it != null },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Check") }
        } else {
            val allOk = word.syllables.indices.all(::ok)
            Text(
                if (allOk) "Right" else "It was " + word.spoken.joinToString("-") { if (it == 5) "neutral" else "$it" },
                color = if (allOk) Palette.Right else Palette.Wrong, fontWeight = FontWeight.SemiBold, fontSize = 17.sp,
            )
            if (!allOk) Muted("Play it again and listen for the shape: flat, rising, low, or falling.", size = 13)
            Button(onClick = { round++ }, modifier = Modifier.fillMaxWidth()) { Text("Next word") }
        }
    }
}

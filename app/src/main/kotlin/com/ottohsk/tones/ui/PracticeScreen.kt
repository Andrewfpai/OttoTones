package com.ottohsk.tones.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ottohsk.tones.audio.AudioOutput
import com.ottohsk.tones.audio.Speaker
import com.ottohsk.tones.audio.Recording
import com.ottohsk.tones.core.Attempt
import com.ottohsk.tones.core.AttemptResult
import com.ottohsk.tones.core.Mode
import com.ottohsk.tones.core.PAIR_WORDS
import com.ottohsk.tones.core.SINGLE_WORDS
import com.ottohsk.tones.core.toRecord
import com.ottohsk.tones.core.weakItemIds
import com.ottohsk.tones.core.wordById
import kotlinx.coroutines.launch

private val LISTS = listOf("Tone pairs", "Single tones", "Weak words")

@Composable
fun PracticeScreen(deps: Deps, list: Int, setList: (Int) -> Unit, openVoice: () -> Unit) {
    val store = deps.store
    val attempts by store.attempts.collectAsState()
    val low by store.low.collectAsState()
    val high by store.high.collectAsState()
    val cal = remember(low, high) { store.calibration() }
    val recording by deps.recorder.recording.collectAsState()
    val level by deps.recorder.level.collectAsState()
    val scope = rememberCoroutineScope()
    val speaker by deps.speaker.state.collectAsState()

    // The weak list is fixed when opened, so words don't vanish mid-practice as they improve.
    val weak = remember(list) { weakItemIds(store.attempts.value).mapNotNull(::wordById) }
    val words = when (list) {
        0 -> PAIR_WORDS
        1 -> SINGLE_WORDS
        else -> weak
    }
    var index by rememberSaveable(list) { mutableStateOf(0) }
    val word = words.getOrNull(index.coerceAtMost(words.size - 1).coerceAtLeast(0))

    var result by remember(word?.id) { mutableStateOf<AttemptResult?>(null) }
    var take by remember(word?.id) { mutableStateOf<Recording?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val tries = attempts.count { it.itemId == word?.id && it.mode != Mode.HEARING }

    val record = rememberWithMic(onDenied = { error = MIC_DENIED }) {
        val w = word ?: return@rememberWithMic
        val c = cal ?: return@rememberWithMic
        error = null
        scope.launch {
            try {
                val (rec, res) = deps.attempt(w, c)
                take = rec
                result = res
                if (res is AttemptResult.Ok) {
                    store.addAttempt(Attempt(w.id, Mode.PRACTICE, store.today(), res.syllables.map { it.toRecord() }))
                }
            } catch (e: Exception) {
                error = e.message ?: "Couldn't use the microphone."
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LISTS.forEachIndexed { i, name ->
                FilterChip(
                    selected = list == i,
                    onClick = { if (!recording) setList(i) },
                    label = { Text(name) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Palette.Raised, selectedLabelColor = Palette.Accent),
                )
            }
        }

        if (cal == null) {
            Card(title = "First, set your voice range") {
                Muted("Scoring needs to know where your high and low are. It takes a minute, once.")
                Button(onClick = openVoice) { Text("Set up my voice") }
            }
        }

        if (word == null) {
            Card(title = "No weak words") {
                Muted("Words land here when one of your last three tries had a wrong tone or scored under 65. Practise the tone pairs first.")
            }
            return@Column
        }

        Card {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Muted("${index + 1} / ${words.size}", size = 13)
                Text("", Modifier.weight(1f))
                Muted(if (tries == 0) "new" else "$tries ${if (tries == 1) "try" else "tries"}", size = 13)
            }
            WordHeading(word)
            ContourChart(word.spoken, (result as? AttemptResult.Ok)?.syllables)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = { deps.speak(word.hanzi) }, enabled = !recording) { Text("▶  Listen") }
                RecordButton(recording, level, enabled = cal != null, onRecord = record, onStop = { deps.recorder.stop() })
                OutlinedButton(
                    onClick = { take?.let { AudioOutput.playRecording(it.samples, it.sampleRate) } },
                    enabled = take != null && !recording,
                ) { Text("Your voice") }
            }
        }

        if (speaker == Speaker.State.NO_CHINESE || speaker == Speaker.State.FAILED) {
            Muted("Listen needs a Mandarin voice on this phone: set one up in the Voice tab.", size = 13)
        }
        error?.let { Text(it, color = Palette.Wrong, fontSize = 14.sp) }

        when (val r = result) {
            is AttemptResult.Failed -> Card { Text(r.reason, fontSize = 15.sp) }
            is AttemptResult.Ok -> Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (r.allRight) "All tones right" else "Not quite",
                        color = if (r.allRight) Palette.Right else Palette.Wrong,
                        fontWeight = FontWeight.SemiBold, fontSize = 17.sp,
                    )
                    Text("", Modifier.weight(1f))
                    r.score?.let { Muted("score $it", size = 14) }
                }
                SyllableResults(word, r.syllables)
            }
            null -> Muted(
                "Listen, then record. The coloured band is the target shape; your pitch is drawn over it as a white line.",
                size = 13,
            )
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { index = (index - 1 + words.size) % words.size }, enabled = !recording) { Text("‹ Previous") }
            TextButton(onClick = { index = (index + 1) % words.size }, enabled = !recording) { Text("Next ›") }
        }
    }
}

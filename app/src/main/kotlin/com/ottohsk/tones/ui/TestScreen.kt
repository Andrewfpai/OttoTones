package com.ottohsk.tones.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ottohsk.tones.core.Attempt
import com.ottohsk.tones.core.AttemptResult
import com.ottohsk.tones.core.Mode
import com.ottohsk.tones.core.SyllableRecord
import com.ottohsk.tones.core.TestRun
import com.ottohsk.tones.core.ToneWord
import com.ottohsk.tones.core.summariseTest
import com.ottohsk.tones.core.testVerdict
import com.ottohsk.tones.core.testWords
import com.ottohsk.tones.core.toRecord
import com.ottohsk.tones.core.wordById
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** A test in progress. Held by the activity, so switching tabs doesn't lose it. */
class TestSession {
    var words by mutableStateOf<List<ToneWord>?>(null)
    var index by mutableStateOf(0)
    val results = mutableStateListOf<Pair<String, List<SyllableRecord>>>()
    var current by mutableStateOf<AttemptResult?>(null)
    var finished by mutableStateOf<TestRun?>(null)
}

/**
 * The test: all 20 tone-pair words, one recording each, no model voice first.
 * Take it once a week; the percentage is the number to watch.
 */
@Composable
fun TestScreen(deps: Deps, session: TestSession, openVoice: () -> Unit) {
    val store = deps.store
    val tests by store.tests.collectAsState()
    val low by store.low.collectAsState()
    val high by store.high.collectAsState()
    val cal = remember(low, high) { store.calibration() }
    val recording by deps.recorder.recording.collectAsState()
    val level by deps.recorder.level.collectAsState()
    val scope = rememberCoroutineScope()

    var words by session::words
    var index by session::index
    val results = session.results
    var current by session::current
    var finished by session::finished
    var error by remember { mutableStateOf<String?>(null) }

    val list = words
    val word = list?.getOrNull(index)

    val record = rememberWithMic(onDenied = { error = MIC_DENIED }) {
        val w = word ?: return@rememberWithMic
        val c = cal ?: return@rememberWithMic
        error = null
        scope.launch {
            try {
                current = deps.attempt(w, c).second
            } catch (e: Exception) {
                error = e.message ?: "Couldn't use the microphone."
            }
        }
    }

    fun next() {
        val l = list ?: return
        val r = current as? AttemptResult.Ok ?: return
        results += l[index].id to r.syllables.map { it.toRecord() }
        current = null
        if (index + 1 < l.size) {
            index++
        } else {
            val today = store.today()
            val run = summariseTest(today, results.toList())
            store.addTest(run, results.map { (id, s) -> Attempt(id, Mode.TEST, today, s) })
            finished = run
            words = null
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (list == null || word == null) {
            finished?.let { run ->
                Card(title = "Test done") {
                    Text("${run.percent}%", fontSize = 44.sp, fontWeight = FontWeight.Bold)
                    Text(testVerdict(run.percent), fontSize = 16.sp)
                    Muted("${run.syllablesRight} of ${run.syllables} tones right · ${run.wordsRight} of ${run.words} words all right · average shape score ${run.avgScore}")
                    if (run.wrongIds.isNotEmpty()) {
                        Muted("Missed: " + run.wrongIds.mapNotNull { wordById(it)?.hanzi }.joinToString("  "))
                        Muted("They're now in Practice › Weak words.", size = 13)
                    }
                }
            }
            Card(title = "Weekly tone test") {
                Muted("Say each of the 20 tone-pair words once, from memory of how it should sound: there's no Listen button in the test. One try per word; if the app couldn't hear you, try again.")
                Muted("Under 60% the tones are fossilised · 60–80% improving · 80–90% good · 90%+ solid.", size = 13)
                val last = tests.lastOrNull()
                if (last != null) {
                    val days = ChronoUnit.DAYS.between(LocalDate.parse(last.day), LocalDate.now())
                    Muted(
                        "Last test: ${last.percent}%, " + when (days) {
                            0L -> "today."
                            1L -> "yesterday."
                            else -> "$days days ago." + if (days >= 7) " Time for this week's." else ""
                        },
                    )
                }
                if (cal == null) {
                    Button(onClick = openVoice) { Text("Set up my voice first") }
                } else {
                    Button(
                        onClick = {
                            words = testWords(System.currentTimeMillis())
                            index = 0
                            results.clear()
                            current = null
                            finished = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Palette.Start, contentColor = Palette.Ink),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Start test", fontWeight = FontWeight.SemiBold) }
                }
            }
            return@Column
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Test", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            Text("", Modifier.weight(1f))
            Muted("${index + 1} / ${list.size}", size = 14)
        }
        Card {
            WordHeading(word)
            ContourChart(word.spoken, (current as? AttemptResult.Ok)?.syllables)
            Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                if (current is AttemptResult.Ok) {
                    Button(onClick = ::next, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                        Text(if (index + 1 < list.size) "Next word ›" else "See result", fontSize = 16.sp)
                    }
                } else {
                    RecordButton(recording, level, enabled = true, onRecord = record, onStop = { deps.recorder.stop() })
                }
            }
        }
        error?.let { Text(it, color = Palette.Wrong, fontSize = 14.sp) }
        when (val r = current) {
            is AttemptResult.Failed -> Card { Text(r.reason + " Record again.", fontSize = 15.sp) }
            is AttemptResult.Ok -> Card { SyllableResults(word, r.syllables) }
            null -> {}
        }
        TextButton(onClick = { words = null; current = null }, enabled = !recording) { Text("Quit test (not saved)") }
    }
}

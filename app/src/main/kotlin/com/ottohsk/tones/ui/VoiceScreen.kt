package com.ottohsk.tones.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.ottohsk.tones.audio.Speaker
import com.ottohsk.tones.core.MIN_RANGE
import com.ottohsk.tones.core.calibrationPoint
import com.ottohsk.tones.core.stToHz
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun VoiceScreen(deps: Deps, onCalibrated: () -> Unit) {
    val store = deps.store
    val context = LocalContext.current
    val low by store.low.collectAsState()
    val high by store.high.collectAsState()
    val rate by store.rate.collectAsState()
    val voiceName by store.voice.collectAsState()
    val speakerState by deps.speaker.state.collectAsState()
    val voices by deps.speaker.voices.collectAsState()
    val recording by deps.recorder.recording.collectAsState()
    val level by deps.recorder.level.collectAsState()
    val scope = rememberCoroutineScope()
    var which by remember { mutableStateOf<Boolean?>(null) } // true = high, false = low, while recording
    var message by remember { mutableStateOf<String?>(null) }
    var confirmReset by remember { mutableStateOf(false) }

    // Coming back from installing a voice: look again.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) deps.speaker.refresh() }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    fun calibrate(isHigh: Boolean) {
        message = null
        which = isHigh
        scope.launch {
            try {
                val rec = deps.recorder.record(maxMs = 4000, holdSilenceMs = 900)
                val st = withContext(Dispatchers.Default) { calibrationPoint(rec.samples, rec.sampleRate, isHigh) }
                if (st == null) {
                    message = "Didn't catch a clear voice. Hold the sound for about two seconds, a little louder."
                } else {
                    val other = if (isHigh) store.low.value else store.high.value
                    if (!other.isNaN() && (if (isHigh) st <= other else st >= other)) {
                        message = if (isHigh) "That came out lower than your low. Try the high again, higher." else "That came out higher than your high. Go lower."
                    } else {
                        if (isHigh) store.setHigh(st) else store.setLow(st)
                    }
                }
            } catch (e: Exception) {
                message = e.message ?: "Couldn't use the microphone."
            } finally {
                which = null
            }
        }
    }
    val recordHigh = rememberWithMic(onDenied = { message = MIC_DENIED }) { calibrate(true) }
    val recordLow = rememberWithMic(onDenied = { message = MIC_DENIED }) { calibrate(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Your voice", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)

        Card(title = "1 · Your range") {
            Muted("Tones are judged against your own high and low, so the app needs both. Somewhere quiet, phone about 20 cm away.")
            CalRow(
                title = "High",
                how = "Say “mā” and hold it flat for two seconds, high but comfortable: your 1st tone.",
                value = high,
                busy = which == true, recording = recording, level = level,
                onRecord = recordHigh, onStop = { deps.recorder.stop() },
            )
            CalRow(
                title = "Low",
                how = "Say “mǎ” and let it sink as low as is comfortable, like a sigh: the bottom of your 3rd tone.",
                value = low,
                busy = which == false, recording = recording, level = level,
                onRecord = recordLow, onStop = { deps.recorder.stop() },
            )
            message?.let { Text(it, color = Palette.Wrong, fontSize = 14.sp) }
            if (!low.isNaN() && !high.isNaN()) {
                val range = high - low
                if (range < MIN_RANGE) {
                    Muted("Your range came out narrow (${range.roundToInt()} semitones). Tones need room: try a higher high or a lower low. Scoring widens it to $MIN_RANGE meanwhile.", size = 13)
                } else {
                    Muted("Range ${range.roundToInt()} semitones. Good.", size = 13)
                }
                Button(onClick = onCalibrated, modifier = Modifier.fillMaxWidth()) { Text("Done: go to practice") }
            }
        }

        Card(title = "2 · Model voice") {
            when (speakerState) {
                Speaker.State.LOADING -> Muted("Starting the phone's speech engine…")
                Speaker.State.FAILED -> Muted("This phone's text-to-speech engine didn't start. Install or enable Google's “Speech Recognition & Synthesis” app, then come back.")
                Speaker.State.NO_CHINESE -> {
                    Muted("Your phone has no Mandarin voice yet. Install one (free, offline): in the screen that opens, find Chinese (China) and download it.")
                    Button(onClick = {
                        try {
                            context.startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
                        } catch (_: ActivityNotFoundException) {
                            context.startActivity(Intent("com.android.settings.TTS_SETTINGS"))
                        }
                    }) { Text("Install a Mandarin voice") }
                }
                Speaker.State.READY -> {
                    if (voices.size > 1) {
                        Muted("Pick the voice that sounds clearest to you.", size = 13)
                        voices.forEachIndexed { i, v ->
                            val selected = v.name == voiceName || (voiceName == null && i == 0)
                            Row(
                                Modifier.fillMaxWidth().selectable(selected = selected, onClick = { store.setVoice(v.name); deps.speak("你好，我是老师") }),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = selected, onClick = null)
                                Text("Voice ${i + 1}" + if (v.isNetworkConnectionRequired) " (online)" else "", fontSize = 14.sp)
                            }
                        }
                    }
                    Muted("Speed", size = 13)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0.6f to "Slow", 0.8f to "Clear", 1.0f to "Natural").forEach { (r, name) ->
                            FilterChip(
                                selected = rate == r,
                                onClick = { store.setRate(r); deps.speaker.speak("学校", r, voiceName) },
                                label = { Text(name) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Palette.Raised, selectedLabelColor = Palette.Accent),
                            )
                        }
                    }
                    OutlinedButton(onClick = { deps.speak("飞机，中国，经理，音乐") }) { Text("▶  Test the voice") }
                }
            }
        }

        Card(title = "Your data") {
            Muted("Everything stays on this phone. Nothing is sent anywhere.", size = 13)
            TextButton(onClick = { confirmReset = true }) { Text("Clear all progress", color = Palette.Wrong) }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Clear all progress?") },
            text = { Text("Deletes every practice try, test result and sound-pair try on this phone. Your voice range stays. This can't be undone.") },
            confirmButton = { TextButton(onClick = { store.clearProgress(); confirmReset = false }) { Text("Clear", color = Palette.Wrong) } },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun CalRow(
    title: String,
    how: String,
    value: Double,
    busy: Boolean,
    recording: Boolean,
    level: Float,
    onRecord: () -> Unit,
    onStop: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                HSpace(8)
                Text(if (value.isNaN()) "not set" else "${stToHz(value).roundToInt()} Hz", color = if (value.isNaN()) Palette.Muted else Palette.Accent, fontSize = 14.sp)
            }
            Muted(how, size = 13)
        }
        HSpace(8)
        RecordButton(recording = busy && recording, level = level, enabled = !recording, onRecord = onRecord, onStop = onStop)
    }
}

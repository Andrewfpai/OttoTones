package com.ottohsk.tones

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.TextButton
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.ottohsk.tones.audio.Recorder
import com.ottohsk.tones.audio.Recording
import com.ottohsk.tones.ui.Deps
import com.ottohsk.tones.ui.Glyphs
import com.ottohsk.tones.ui.HearingScreen
import com.ottohsk.tones.ui.Palette
import com.ottohsk.tones.ui.PracticeScreen
import com.ottohsk.tones.ui.ProgressScreen
import com.ottohsk.tones.ui.SoundsScreen
import com.ottohsk.tones.ui.TONE_LISTS
import com.ottohsk.tones.ui.TalkScreen
import com.ottohsk.tones.ui.TalkSession
import com.ottohsk.tones.ui.TestScreen
import com.ottohsk.tones.ui.TestSession
import com.ottohsk.tones.ui.TonesTheme
import com.ottohsk.tones.ui.VoiceScreen

private const val VOICE = 5

class MainActivity : ComponentActivity() {
    private val recorder by lazy { Recorder(lifecycleScope) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as TonesApp
        val deps = Deps(app.store, app.speaker, recorder, app.offline, fakeInput = if (BuildConfig.DEBUG) ::debugRecording else null)
        setContent {
            TonesTheme {
                // Tabs 0–4 are in the bar; 5 is Voice & settings, opened from Progress or when the voice isn't set up.
                var tab by rememberSaveable { mutableStateOf(if (app.store.calibration() == null) VOICE else 0) }
                var back by rememberSaveable { mutableStateOf(0) }
                var toneList by rememberSaveable { mutableStateOf(0) }
                val testSession = remember { TestSession() }
                val talkSession = remember { TalkSession() }
                val openVoice = { back = if (tab == VOICE) back else tab; tab = VOICE }
                val tabs = listOf(
                    "Tones" to Glyphs.Practice,
                    "Sounds" to Glyphs.Sounds,
                    "Hearing" to Glyphs.Hearing,
                    "Talk" to Glyphs.Talk,
                    "Progress" to Glyphs.Progress,
                )
                BackHandler(enabled = tab == VOICE) { tab = back }
                Scaffold(
                    containerColor = Palette.Ink,
                    bottomBar = {
                        NavigationBar(containerColor = Palette.Surface) {
                            tabs.forEachIndexed { i, (label, icon) ->
                                NavigationBarItem(
                                    selected = tab == i,
                                    onClick = { if (!recorder.recording.value) tab = i },
                                    icon = { Icon(icon, contentDescription = null) },
                                    label = { Text(label) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = Palette.Accent,
                                        selectedTextColor = Palette.Accent,
                                        indicatorColor = Palette.Raised,
                                        unselectedIconColor = Palette.Muted,
                                        unselectedTextColor = Palette.Muted,
                                    ),
                                )
                            }
                        }
                    },
                ) { pad ->
                    Box(Modifier.fillMaxSize().padding(pad)) {
                        when (tab) {
                            0 -> Column(Modifier.fillMaxSize()) {
                                Row(
                                    Modifier.horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    TONE_LISTS.forEachIndexed { i, name ->
                                        FilterChip(
                                            selected = toneList == i,
                                            onClick = { if (!recorder.recording.value) toneList = i },
                                            label = { Text(name) },
                                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Palette.Raised, selectedLabelColor = Palette.Accent),
                                        )
                                    }
                                }
                                Box(Modifier.weight(1f)) {
                                    if (toneList == 3) TestScreen(deps, testSession, openVoice = openVoice)
                                    else PracticeScreen(deps, toneList, { toneList = it }, openVoice = openVoice)
                                }
                            }
                            1 -> SoundsScreen(deps)
                            2 -> HearingScreen(deps, openVoice = openVoice)
                            3 -> TalkScreen(deps, talkSession)
                            4 -> ProgressScreen(deps, openWeak = { toneList = 2; tab = 0 }, openVoice = openVoice)
                            else -> Column(Modifier.fillMaxSize()) {
                                TextButton(onClick = { tab = back }, modifier = Modifier.padding(start = 4.dp, top = 4.dp)) { Text("‹ Back") }
                                Box(Modifier.weight(1f)) { VoiceScreen(deps, onCalibrated = { tab = 0 }) }
                            }
                        }
                    }
                }
            }
        }
    }

    /** Debug builds: files/fake.raw (16 kHz mono float32, little-endian) replaces the mic while it exists. */
    private fun debugRecording(): Recording? {
        val f = java.io.File(filesDir, "fake.raw")
        if (!f.exists()) return null
        val buf = java.nio.ByteBuffer.wrap(f.readBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        return Recording(FloatArray(buf.remaining()).also { buf.get(it) }, Recorder.SAMPLE_RATE)
    }

    override fun onStop() {
        super.onStop()
        recorder.close() // let go of the microphone while the app is in the background
    }
}

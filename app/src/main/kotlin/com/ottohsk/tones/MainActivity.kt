package com.ottohsk.tones

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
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
import com.ottohsk.tones.ui.TestScreen
import com.ottohsk.tones.ui.TestSession
import com.ottohsk.tones.ui.TonesTheme
import com.ottohsk.tones.ui.VoiceScreen

class MainActivity : ComponentActivity() {
    private val recorder by lazy { Recorder(lifecycleScope) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as TonesApp
        val deps = Deps(app.store, app.speaker, recorder, fakeInput = if (BuildConfig.DEBUG) ::debugRecording else null)
        setContent {
            TonesTheme {
                var tab by rememberSaveable { mutableStateOf(if (app.store.calibration() == null) 4 else 0) }
                var practiceList by rememberSaveable { mutableStateOf(0) }
                val testSession = remember { TestSession() }
                val tabs = listOf(
                    "Practice" to Glyphs.Practice,
                    "Hearing" to Glyphs.Hearing,
                    "Test" to Glyphs.Test,
                    "Progress" to Glyphs.Progress,
                    "Voice" to Glyphs.Voice,
                )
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
                            0 -> PracticeScreen(deps, practiceList, { practiceList = it }, openVoice = { tab = 4 })
                            1 -> HearingScreen(deps, openVoice = { tab = 4 })
                            2 -> TestScreen(deps, testSession, openVoice = { tab = 4 })
                            3 -> ProgressScreen(deps, openWeak = { practiceList = 2; tab = 0 })
                            else -> VoiceScreen(deps, onCalibrated = { tab = 0 })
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

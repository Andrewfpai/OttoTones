package com.ottohsk.tones.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ottohsk.tones.audio.Dictation
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private val TOPICS = listOf(
    "介绍一下你自己。" to "Introduce yourself.",
    "你周末一般做什么？" to "What do you usually do at the weekend?",
    "说说你最喜欢的食物。" to "Talk about your favourite food.",
    "你为什么学中文？" to "Why do you study Chinese?",
    "描述一下你的家乡。" to "Describe your hometown.",
    "你昨天做了什么？" to "What did you do yesterday?",
    "你最喜欢的电影是什么？为什么？" to "What's your favourite film, and why?",
    "说说你的一个好朋友。" to "Talk about a good friend.",
    "如果你有一百万，你会做什么？" to "What would you do with a million?",
    "你觉得网上学习好不好？" to "Is studying online good or not?",
    "说说你的大学生活。" to "Talk about your university life.",
    "你最近遇到了什么问题？" to "What problem have you run into lately?",
    "你理想的工作是什么？" to "What's your ideal job?",
    "介绍一个你去过的地方。" to "Describe a place you've been.",
    "手机对我们的生活有什么影响？" to "How do phones affect our lives?",
    "说说你小时候的一件事。" to "Tell a story from your childhood.",
    "你喜欢城市还是农村？为什么？" to "City or countryside, and why?",
    "你最拿手的菜怎么做？" to "How do you cook your best dish?",
    "你明年有什么计划？" to "What are your plans for next year?",
    "说说一本你喜欢的书。" to "Talk about a book you like.",
    "你觉得什么是成功？" to "What does success mean to you?",
    "描述一下你的房间。" to "Describe your room.",
    "你怎么放松自己？" to "How do you relax?",
    "说说你今天的心情。" to "How do you feel today?",
)

/** What was said this session, kept by the activity so switching tabs doesn't lose it. */
class TalkSession {
    val sentences = mutableStateListOf<String>()
    var topic by mutableIntStateOf(TOPICS.indices.random())
    var offline by mutableStateOf(false)
}

/** Pinyin for hanzi, from the phone's own Unicode library (Android 10+). */
private fun pinyinOf(text: String): String? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        runCatching { android.icu.text.Transliterator.getInstance("Han-Latin").transliterate(text) }.getOrNull()
    } else null

/**
 * Free talk: speak freely and see what a listener would have understood. If the
 * words come out different from what you meant, that's the sentence to work on.
 */
@Composable
fun TalkScreen(deps: Deps, session: TalkSession) {
    val context = LocalContext.current
    val dictation = remember { Dictation(context.applicationContext) { session.sentences += it } }
    val googleOk = remember { dictation.available }
    val offline = session.offline || !googleOk
    val listening by dictation.listening.collectAsState()
    val partial by dictation.partial.collectAsState()
    val dictLevel by dictation.level.collectAsState()
    val dictError by dictation.error.collectAsState()
    val recording by deps.recorder.recording.collectAsState()
    val micLevel by deps.recorder.level.collectAsState()
    val scope = rememberCoroutineScope()
    var offlineJob by remember { mutableStateOf<Job?>(null) }
    var offlineWanted by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            dictation.release()
            offlineJob?.cancel()
            deps.recorder.stop()
        }
    }

    val active = listening || offlineJob != null
    val start = rememberWithMic(onDenied = { error = MIC_DENIED }) {
        error = null
        if (offline) {
            offlineWanted = true
            offlineJob = scope.launch {
                // Sentence after sentence: record until a pause, write it down, listen again.
                try {
                    while (isActive && offlineWanted) {
                        val rec = deps.fakeRecording()?.also { offlineWanted = false }
                            ?: deps.recorder.record(maxMs = 20000, holdSilenceMs = 1200)
                        busy = true
                        val text = deps.offline.transcribe(rec.samples, rec.sampleRate)
                        busy = false
                        if (text.isNotBlank()) session.sentences += text
                    }
                } catch (e: Exception) {
                    if (isActive) error = e.message ?: "Couldn't use the microphone."
                } finally {
                    busy = false
                    offlineJob = null
                }
            }
        } else {
            deps.recorder.close() // the phone's recogniser needs the microphone to itself
            dictation.start()
        }
    }
    fun stop() {
        // Offline: end the current sentence; it is still written down, then the loop ends.
        offlineWanted = false
        deps.recorder.stop()
        dictation.stop()
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Free talk", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
        Muted("Talk freely in Mandarin. It writes down what it understood: when that isn't what you meant, that sentence needs work.", size = 13)

        Card(title = "Topic") {
            val (zh, en) = TOPICS[session.topic]
            Text(zh, fontSize = 22.sp)
            Muted(en, size = 13)
            TextButton(onClick = { session.topic = (session.topic + 1 + (0 until TOPICS.size - 1).random()) % TOPICS.size }) { Text("New topic") }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(
                selected = !offline, enabled = googleOk && !active,
                onClick = { session.offline = false },
                label = { Text("Phone's recogniser") },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Palette.Raised, selectedLabelColor = Palette.Accent),
            )
            FilterChip(
                selected = offline, enabled = !active,
                onClick = { session.offline = true },
                label = { Text("Offline") },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Palette.Raised, selectedLabelColor = Palette.Accent),
            )
        }
        Muted(
            if (!googleOk) "This phone has no speech recogniser app, so the built-in offline one is used. It's less accurate on long sentences."
            else if (offline) "Offline: works with no internet, but makes more mistakes on long sentences."
            else "The phone's recogniser (usually Google's) is the most accurate. It needs the internet unless its offline Chinese pack is installed.",
            size = 12,
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            RecordButton(
                recording = active, level = if (offline) micLevel else dictLevel, enabled = !busy,
                onRecord = start, onStop = ::stop,
            )
        }
        if (active && !offline) Muted("Listening. Pause to end a sentence; it keeps listening until you tap stop.", size = 13)
        if (active && offline) Muted(if (busy) "Writing it down…" else if (recording) "Listening. Pause to end a sentence." else "", size = 13)
        if (partial.isNotEmpty()) Text(partial, color = Palette.Muted, fontStyle = FontStyle.Italic, fontSize = 18.sp)
        (dictError ?: error)?.let { Text(it, color = Palette.Wrong, fontSize = 14.sp) }

        if (session.sentences.isNotEmpty()) {
            Card(title = "What it heard") {
                session.sentences.forEach { s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s, fontSize = 20.sp, lineHeight = 28.sp)
                            pinyinOf(s)?.let { Muted(it, size = 13) }
                        }
                        TextButton(onClick = { deps.speak(s) }) { Text("▶") }
                    }
                }
                val chars = session.sentences.sumOf { s -> s.count { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN } }
                val n = session.sentences.size
                Muted("$n ${if (n == 1) "sentence" else "sentences"} · $chars characters", size = 12)
                Row {
                    TextButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Free talk", session.sentences.joinToString("\n")))
                    }) { Text("Copy all") }
                    TextButton(onClick = { session.sentences.clear() }, enabled = !active) { Text("Clear", color = Palette.Wrong) }
                }
            }
        } else {
            Muted("Tip: ▶ next to a sentence reads it back in a native voice, so you can compare it with how you said it.", size = 12)
        }
    }
}

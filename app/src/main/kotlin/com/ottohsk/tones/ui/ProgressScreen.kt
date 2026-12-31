package com.ottohsk.tones.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ottohsk.tones.core.dailySeries
import com.ottohsk.tones.core.daysBefore
import com.ottohsk.tones.core.hearingAccuracy
import com.ottohsk.tones.core.pairGrid
import com.ottohsk.tones.core.spokenAccuracy
import com.ottohsk.tones.core.streak
import com.ottohsk.tones.core.testVerdict
import com.ottohsk.tones.core.toneBreakdown
import com.ottohsk.tones.core.weakItemIds
import com.ottohsk.tones.core.wordById

@Composable
fun ProgressScreen(deps: Deps, openWeak: () -> Unit, openVoice: () -> Unit) {
    val store = deps.store
    val attempts by store.attempts.collectAsState()
    val tests by store.tests.collectAsState()
    val sounds by store.sounds.collectAsState()
    val today = remember { store.today() }
    val week = daysBefore(today, 6)
    val lastWeek = attempts.filter { it.day >= daysBefore(today, 13) && it.day < week }
    val thisWeek = attempts.filter { it.day >= week }
    val acc = spokenAccuracy(thisWeek)
    val before = spokenAccuracy(lastWeek)
    val hearing = hearingAccuracy(attempts.filter { it.day >= daysBefore(today, 29) })
    val days = attempts.map { it.day }.toSet()
    val series = dailySeries(attempts, daysBefore(today, 29))
    val tones = toneBreakdown(attempts)
    val grid = pairGrid(attempts, daysBefore(today, 29))
    val weak = weakItemIds(attempts).mapNotNull(::wordById)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Progress", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            Text("", Modifier.weight(1f))
            androidx.compose.material3.TextButton(onClick = openVoice) { Text("Voice & settings ›") }
        }
        if (attempts.isEmpty()) {
            Card { Muted("Nothing yet. Practise a few words and your numbers show up here.") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val change = if (acc.percent != null && before.percent != null) acc.percent!! - before.percent!! else null
            Stat(
                "Tones right, 7 days", acc.percent?.let { "$it%" } ?: "–", Modifier.weight(1f),
                sub = change?.let { (if (it >= 0) "+" else "") + "$it vs week before" } ?: "${acc.total} tones",
            )
            Stat("Hearing, 30 days", hearing.percent?.let { "$it%" } ?: "–", Modifier.weight(1f), sub = "${hearing.total} heard")
            Stat("Streak", "${streak(days, today)}", Modifier.weight(0.7f), sub = "days")
        }

        Card(title = "Tones right per day") {
            if (series.size < 2) Muted("Practise on two different days to see a trend.")
            else TrendChart(series.map { it.second })
            if (series.isNotEmpty()) Muted("Last 30 days. Aim for a line that climbs past 80% and stays there.", size = 12)
        }

        Card(title = "By tone") {
            Muted("Your last 500 scored syllables: how often each tone came out right, and what it sounded like when it didn't.", size = 13)
            tones.forEach { t ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Tone ${t.tone}", color = toneColor(t.tone), modifier = Modifier.width(64.dp), fontSize = 14.sp)
                    val p = if (t.total == 0) null else t.right.toFloat() / t.total
                    Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(Palette.Raised)) {
                        if (p != null) Box(Modifier.fillMaxWidth(p).height(10.dp).clip(RoundedCornerShape(5.dp)).background(toneColor(t.tone)))
                    }
                    Text(p?.let { "${(it * 100).toInt()}%" } ?: "–", Modifier.width(48.dp), textAlign = TextAlign.End, fontSize = 14.sp)
                }
                if (t.total > t.right) {
                    val worst = (1..4).filter { it != t.tone }.maxBy { t.heardAs[it - 1] }
                    if (t.heardAs[worst - 1] > 0) {
                        Muted("   often sounds like tone $worst (${t.heardAs[worst - 1] * 100 / t.total}%)", size = 12)
                    }
                }
            }
        }

        if (sounds.isNotEmpty()) {
            Card(title = "Sound pairs") {
                val acc = com.ottohsk.tones.core.contrastAccuracy(sounds)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.ottohsk.tones.core.Contrast.entries.forEach { c ->
                        val r = acc.getValue(c)
                        Stat(c.label, r.percent?.let { "$it%" } ?: "–", Modifier.weight(1f), sub = "${r.total} judged")
                    }
                }
                Muted("Each sound's last 40 judged syllables. Aim for 90% before moving on to harder levels.", size = 12)
            }
        }

        Card(title = "Tone pairs, 30 days") {
            Muted("Words fully right, by spoken pattern. Rows: first syllable; columns: second. 3-3 is said 2-3.", size = 13)
            Row {
                Box(Modifier.width(28.dp))
                for (b in 1..5) Text(if (b == 5) "·" else "$b", Modifier.weight(1f), color = toneColor(b), textAlign = TextAlign.Center)
            }
            for (a in 1..4) Row(Modifier.padding(vertical = 2.dp)) {
                Text("$a", Modifier.width(28.dp), color = toneColor(a))
                for (b in 1..5) {
                    val cell = grid["$a-$b"]
                    val p = cell?.percent
                    Box(
                        Modifier.weight(1f).padding(2.dp).height(34.dp).clip(RoundedCornerShape(6.dp))
                            .background(if (p == null) Palette.Raised else Palette.Accent.copy(alpha = 0.12f + 0.6f * p / 100f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            when { a == 3 && b == 3 -> "→2-3"; p == null -> ""; else -> "$p" },
                            fontSize = if (a == 3 && b == 3) 10.sp else 13.sp,
                            color = if (p != null && p > 55) Palette.Ink else Palette.Muted,
                        )
                    }
                }
            }
        }

        Card(title = "Weekly tests") {
            if (tests.isEmpty()) Muted("No test yet. Take one in the Test tab to get your starting number.")
            tests.takeLast(8).reversed().forEach { t ->
                Row {
                    Text(t.day, Modifier.weight(1f), fontSize = 14.sp)
                    Text("${t.percent}%", Modifier.width(52.dp), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Muted(testVerdict(t.percent).substringBefore(":"), size = 13)
                }
            }
        }

        Card(title = "Words to work on") {
            if (weak.isEmpty()) Muted("None right now.")
            else {
                Text(weak.joinToString("  ") { it.hanzi }, fontSize = 22.sp)
                TextButton(onClick = openWeak) { Text("Practise these ›") }
            }
        }

        Card(title = "Am I doing well?") {
            Muted("• Weekly test: under 60% the tones are fossilised · 60–80% improving · 80–90% good · 90%+ solid.", size = 13)
            Muted("• Tones right per day should climb over 2–4 weeks of 10–15 minutes a day.", size = 13)
            Muted("• Hearing under 90% means train your ear first: you can't copy what you can't hear.", size = 13)
            Muted("• The real check: record a sentence now and again in a month, and listen to both.", size = 13)
        }
    }
}

@Composable
private fun TrendChart(values: List<Int>) {
    Canvas(
        Modifier.fillMaxWidth().height(120.dp).semantics { contentDescription = "Tones right per day, latest ${values.last()}%" },
    ) {
        val pad = 6.dp.toPx()
        fun y(v: Int) = pad + (size.height - 2 * pad) * (1 - v / 100f)
        val paint = android.graphics.Paint().apply {
            color = android.graphics.Color.rgb(0x8B, 0x93, 0xA7)
            textSize = 10.sp.toPx()
            isAntiAlias = true
        }
        for (g in listOf(50, 80, 100)) {
            drawLine(Palette.Line, Offset(0f, y(g)), Offset(size.width - 30.dp.toPx(), y(g)), 1.dp.toPx())
            drawContext.canvas.nativeCanvas.drawText("$g%", size.width - 26.dp.toPx(), y(g) + 4.dp.toPx(), paint)
        }
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = (size.width - 36.dp.toPx()) * i / (values.size - 1)
            if (i == 0) path.moveTo(x, y(v)) else path.lineTo(x, y(v))
            drawCircle(Palette.Accent, 3.dp.toPx(), Offset(x, y(v)))
        }
        drawPath(path, Palette.Accent, style = Stroke(2.dp.toPx()))
    }
}

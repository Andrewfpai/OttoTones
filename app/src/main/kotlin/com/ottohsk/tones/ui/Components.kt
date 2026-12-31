package com.ottohsk.tones.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ottohsk.tones.core.SyllableResult
import com.ottohsk.tones.core.ToneWord
import com.ottohsk.tones.core.markSyllable
import com.ottohsk.tones.core.templateFor

@Composable
fun Card(modifier: Modifier = Modifier, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Palette.Surface)
            .border(1.dp, Palette.Line, RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (title != null) Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        content()
    }
}

@Composable
fun Muted(text: String, modifier: Modifier = Modifier, size: Int = 14, align: TextAlign? = null) =
    Text(text, modifier, color = Palette.Muted, fontSize = size.sp, lineHeight = (size + 6).sp, textAlign = align)

/** Hanzi, pinyin coloured by tone, the meaning, and how it's said when sandhi changes a tone. */
@Composable
fun WordHeading(word: ToneWord, hidden: Boolean = false) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            if (hidden) word.chars.joinToString(" ") { "？" } else word.hanzi,
            fontSize = 60.sp, lineHeight = 72.sp, color = if (hidden) Palette.Muted else Palette.Text,
        )
        if (!hidden) {
            Text(
                buildAnnotatedString {
                    word.syllables.forEachIndexed { i, s ->
                        if (i > 0) append(" ")
                        withStyle(SpanStyle(color = toneColor(s.tone))) { append(markSyllable(s.base, s.tone)) }
                    }
                },
                fontSize = 24.sp,
            )
            if (word.gloss.isNotEmpty()) Muted(word.gloss)
            if (word.hasSandhi) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = Palette.Muted)) { append("Said as ") }
                        word.syllables.forEachIndexed { i, s ->
                            if (i > 0) append(" ")
                            withStyle(SpanStyle(color = toneColor(word.spoken[i]), fontWeight = FontWeight.SemiBold)) {
                                append(markSyllable(s.base, word.spoken[i]))
                            }
                        }
                    },
                    fontSize = 15.sp,
                )
            }
        }
    }
}

/**
 * The target shape of each syllable as a wide coloured band on the Chao scale
 * (1 low … 5 high), with the learner's pitch drawn over it.
 */
@Composable
fun ContourChart(spoken: List<Int>, results: List<SyllableResult>?, modifier: Modifier = Modifier) {
    val n = spoken.size
    val desc = if (results == null) "Target pitch shapes" else "Your pitch drawn over the target shapes"
    Canvas(
        modifier
            .fillMaxWidth()
            .height(170.dp)
            .semantics { contentDescription = desc },
    ) {
        val left = 22.dp.toPx()
        val gap = 14.dp.toPx()
        val top = 8.dp.toPx()
        val bottom = size.height - 8.dp.toPx()
        val colW = (size.width - left - gap * (n - 1)) / n
        fun y(level: Double) = (bottom - (level - 0.3) / 5.4 * (bottom - top)).toFloat()
        for (l in 1..5) {
            drawLine(Palette.Line, Offset(left, y(l.toDouble())), Offset(size.width, y(l.toDouble())), 1.dp.toPx())
        }
        drawContext.canvas.nativeCanvas.apply {
            val paint = android.graphics.Paint().apply {
                color = android.graphics.Color.rgb(0x8B, 0x93, 0xA7)
                textSize = 11.sp.toPx()
                isAntiAlias = true
            }
            for (l in 1..5) drawText("$l", 4.dp.toPx(), y(l.toDouble()) + 4.dp.toPx(), paint)
        }
        for (i in 0 until n) {
            val x0 = left + i * (colW + gap)
            fun line(levels: List<Double>): Path = Path().apply {
                levels.forEachIndexed { k, v ->
                    val x = x0 + colW * k / (levels.size - 1)
                    if (k == 0) moveTo(x, y(v)) else lineTo(x, y(v))
                }
            }
            val target = templateFor(spoken[i], i == n - 1)
            val color = toneColor(spoken[i])
            if (target != null) {
                drawPath(line(target), color.copy(alpha = 0.28f), style = Stroke(22.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            } else {
                drawLine(color.copy(alpha = 0.3f), Offset(x0, y(2.8)), Offset(x0 + colW * 0.4f, y(2.6)), 22.dp.toPx(), StrokeCap.Round)
            }
            results?.getOrNull(i)?.levels?.let { lv ->
                drawPath(line(lv), Palette.Text, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

/** Each syllable's score and whether it was the right tone, with a hint when not. */
@Composable
fun SyllableResults(word: ToneWord, results: List<SyllableResult>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        results.forEachIndexed { i, r ->
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Palette.Raised)
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(markSyllable(word.syllables[i].base, r.target), color = toneColor(r.target), fontSize = 18.sp)
                when {
                    r.target == 5 -> Muted("neutral", size = 13)
                    r.score == null -> Muted("–")
                    else -> {
                        Text("${r.score}", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                        Text(
                            if (r.heard == r.target) "Tone ${r.target} ✓" else if (r.heard == null) "Not heard" else "Sounded like tone ${r.heard}",
                            color = if (r.heard == r.target) Palette.Right else Palette.Wrong,
                            fontSize = 13.sp, textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
    results.filter { it.hint.isNotEmpty() && it.target != 5 }.forEach { r ->
        Text("• ${r.hint}", fontSize = 14.sp, lineHeight = 20.sp)
    }
}

/** The big round Record button; while recording it shows the mic level and stops on tap. */
@Composable
fun RecordButton(recording: Boolean, level: Float, enabled: Boolean, onRecord: () -> Unit, onStop: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(96.dp)) {
            if (recording) {
                Canvas(Modifier.size(96.dp)) {
                    drawCircle(Palette.Wrong.copy(alpha = 0.18f + 0.5f * level), radius = size.minDimension / 2 * (0.78f + 0.22f * level))
                }
            }
            Button(
                onClick = if (recording) onStop else onRecord,
                enabled = enabled || recording,
                shape = CircleShape,
                modifier = Modifier.size(76.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (recording) Palette.Wrong else Palette.Accent),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            ) {
                if (recording) {
                    Box(Modifier.size(22.dp).clip(RoundedCornerShape(4.dp)).background(Color.White))
                } else {
                    Box(Modifier.size(26.dp).clip(CircleShape).background(Palette.Ink))
                }
            }
        }
        Muted(if (recording) "Listening… tap to stop" else "Record", size = 13)
    }
}

@Composable
fun ToneChip(tone: Int, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = toneColor(tone)
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.height(44.dp),
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = if (selected) c.copy(alpha = 0.3f) else Palette.Raised,
            contentColor = if (selected) c else Palette.Text,
        ),
        border = if (selected) androidx.compose.foundation.BorderStroke(1.5.dp, c) else null,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
    ) { Text(if (tone == 5) "·" else "$tone", fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
fun Stat(label: String, value: String, modifier: Modifier = Modifier, sub: String? = null) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(Palette.Raised).padding(12.dp),
    ) {
        Muted(label, size = 12)
        Text(value, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        if (sub != null) Muted(sub, size = 12)
    }
}

@Composable
fun VSpace(h: Int) = Spacer(Modifier.height(h.dp))

@Composable
fun HSpace(w: Int) = Spacer(Modifier.width(w.dp))

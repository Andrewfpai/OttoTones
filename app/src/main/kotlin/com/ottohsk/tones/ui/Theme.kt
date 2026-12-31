package com.ottohsk.tones.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** OttoHSK's dark palette. Green and red mean right and wrong only; orange is only for Start. */
object Palette {
    val Ink = Color(0xFF0B0E14)
    val Surface = Color(0xFF151A23)
    val Raised = Color(0xFF1E2531)
    val Line = Color(0xFF2A3240)
    val Text = Color(0xFFE6E8EE)
    val Muted = Color(0xFF8B93A7)
    val Accent = Color(0xFF2DD4BF)
    val Start = Color(0xFFF97316)
    val Right = Color(0xFF22C55E)
    val Wrong = Color(0xFFEF4444)
}

/** Tone colours: 1 sky, 2 yellow, 3 fuchsia, 4 indigo, neutral grey. The same as the website. */
fun toneColor(tone: Int): Color = when (tone) {
    1 -> Color(0xFF38BDF8)
    2 -> Color(0xFFFACC15)
    3 -> Color(0xFFE879F9)
    4 -> Color(0xFF818CF8)
    else -> Palette.Muted
}

@Composable
fun TonesTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.Accent,
            onPrimary = Palette.Ink,
            secondary = Palette.Accent,
            background = Palette.Ink,
            onBackground = Palette.Text,
            surface = Palette.Ink,
            onSurface = Palette.Text,
            surfaceVariant = Palette.Surface,
            onSurfaceVariant = Palette.Muted,
            surfaceContainer = Palette.Surface,
            surfaceContainerHigh = Palette.Raised,
            outline = Palette.Line,
            outlineVariant = Palette.Line,
            secondaryContainer = Palette.Raised,
            onSecondaryContainer = Palette.Text,
            error = Palette.Wrong,
        ),
        content = content,
    )
}

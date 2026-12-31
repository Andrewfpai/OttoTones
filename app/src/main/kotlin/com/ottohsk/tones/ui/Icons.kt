package com.ottohsk.tones.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Line icons for the tab bar, drawn here so the app needs no icon library. */
object Glyphs {
    private fun icon(name: String, draw: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).path(
            stroke = SolidColor(Color.White),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = draw,
        ).build()

    /** The four tone shapes. */
    val Practice = icon("practice") {
        moveTo(2f, 8f); lineTo(5.5f, 8f)
        moveTo(7.5f, 15f); lineTo(10.5f, 8f)
        moveTo(12.5f, 11f); quadTo(14.5f, 21f, 16.5f, 14f)
        moveTo(18.5f, 8f); lineTo(22f, 15f)
    }

    val Hearing = icon("hearing") {
        moveTo(7f, 9f)
        arcTo(5f, 5f, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = 17f, y1 = 9f)
        curveTo(17f, 12.5f, 13.5f, 13.5f, 13.5f, 17f)
        arcTo(3f, 3f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 7.5f, y1 = 17f)
        moveTo(10f, 9f)
        arcTo(2f, 2f, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = 14f, y1 = 9f)
    }

    val Test = icon("test") {
        moveTo(4f, 7f); lineTo(6f, 9f); lineTo(9.5f, 5.5f)
        moveTo(13f, 7.5f); lineTo(20f, 7.5f)
        moveTo(4f, 16f); lineTo(6f, 18f); lineTo(9.5f, 14.5f)
        moveTo(13f, 16.5f); lineTo(20f, 16.5f)
    }

    val Progress = icon("progress") {
        moveTo(5f, 20f); lineTo(5f, 14f)
        moveTo(10f, 20f); lineTo(10f, 9f)
        moveTo(15f, 20f); lineTo(15f, 13f)
        moveTo(20f, 20f); lineTo(20f, 5f)
    }

    val Voice = icon("voice") {
        moveTo(4f, 8f); lineTo(12f, 8f)
        moveTo(18f, 8f); lineTo(20f, 8f)
        moveTo(12f, 8f); arcTo(3f, 3f, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = 18f, y1 = 8f)
        arcTo(3f, 3f, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = 12f, y1 = 8f)
        moveTo(4f, 16f); lineTo(6f, 16f)
        moveTo(12f, 16f); lineTo(20f, 16f)
        moveTo(6f, 16f); arcTo(3f, 3f, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = 12f, y1 = 16f)
        arcTo(3f, 3f, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = 6f, y1 = 16f)
    }

    /** Two arrows swapping: sound pairs like s and sh. */
    val Sounds = icon("sounds") {
        moveTo(4f, 8f); lineTo(20f, 8f); moveTo(16f, 4f); lineTo(20f, 8f); lineTo(16f, 12f)
        moveTo(20f, 16f); lineTo(4f, 16f); moveTo(8f, 12f); lineTo(4f, 16f); lineTo(8f, 20f)
    }

    /** A speech bubble. */
    val Talk = icon("talk") {
        moveTo(5f, 4.5f); lineTo(19f, 4.5f); quadTo(21f, 4.5f, 21f, 6.5f); lineTo(21f, 14f); quadTo(21f, 16f, 19f, 16f)
        lineTo(11f, 16f); lineTo(7f, 19.5f); lineTo(7f, 16f); lineTo(5f, 16f); quadTo(3f, 16f, 3f, 14f)
        lineTo(3f, 6.5f); quadTo(3f, 4.5f, 5f, 4.5f); close()
    }
}

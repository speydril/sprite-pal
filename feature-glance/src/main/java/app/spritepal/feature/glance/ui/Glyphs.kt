package app.spritepal.feature.glance.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale

/** The few symbols the layer needs, drawn as vectors so they are sharp at any size. */
internal enum class Glyph { PLAY, PAUSE, NEXT, PREVIOUS, NOTE, PIN }

@Composable
internal fun GlyphIcon(glyph: Glyph, color: Color, modifier: Modifier) {
    Canvas(modifier) { draw(glyph, color) }
}

/** A triangle and a bar: skip forward. Previous is its mirror image. */
private fun DrawScope.drawNext(c: Color) {
    val w = size.width
    val h = size.height
    val p = Path().apply {
        moveTo(w * 0.14f, h * 0.18f)
        lineTo(w * 0.70f, h * 0.5f)
        lineTo(w * 0.14f, h * 0.82f)
        close()
    }
    drawPath(p, c)
    val bw = w * 0.12f
    drawRoundRect(c, Offset(w * 0.74f, h * 0.18f), Size(bw, h * 0.64f), CornerRadius(bw * 0.4f))
}

private fun DrawScope.draw(g: Glyph, c: Color) {
    val w = size.width
    val h = size.height
    when (g) {
        Glyph.PLAY -> {
            // Optically centred: a triangle sits a little right of the middle.
            val p = Path().apply {
                moveTo(w * 0.26f, h * 0.14f)
                lineTo(w * 0.88f, h * 0.5f)
                lineTo(w * 0.26f, h * 0.86f)
                close()
            }
            drawPath(p, c)
        }
        Glyph.PAUSE -> {
            val bw = w * 0.24f
            val r = CornerRadius(bw * 0.3f)
            drawRoundRect(c, Offset(w * 0.18f, h * 0.14f), Size(bw, h * 0.72f), r)
            drawRoundRect(c, Offset(w * 0.58f, h * 0.14f), Size(bw, h * 0.72f), r)
        }
        Glyph.NEXT -> drawNext(c)
        Glyph.PREVIOUS -> scale(-1f, 1f) { drawNext(c) }
        Glyph.NOTE -> {
            val stroke = w * 0.1f
            drawLine(c, Offset(w * 0.62f, h * 0.16f), Offset(w * 0.62f, h * 0.72f), stroke, StrokeCap.Round)
            val flag = Path().apply {
                moveTo(w * 0.62f, h * 0.16f)
                quadraticTo(w * 0.70f, h * 0.30f, w * 0.86f, h * 0.36f)
            }
            drawPath(flag, c, style = Stroke(stroke, cap = StrokeCap.Round))
            drawOval(c, Offset(w * 0.30f, h * 0.62f), Size(w * 0.36f, h * 0.26f))
        }
        Glyph.PIN -> {
            val head = Path().apply {
                moveTo(w * 0.30f, h * 0.12f)
                lineTo(w * 0.70f, h * 0.12f)
                lineTo(w * 0.64f, h * 0.46f)
                lineTo(w * 0.80f, h * 0.60f)
                lineTo(w * 0.20f, h * 0.60f)
                lineTo(w * 0.36f, h * 0.46f)
                close()
            }
            drawPath(head, c)
            drawLine(c, Offset(w * 0.5f, h * 0.60f), Offset(w * 0.5f, h * 0.90f), w * 0.09f, StrokeCap.Round)
        }
    }
}

package app.spritepal.feature.pet.hud

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import app.spritepal.stage.PixelFont
import app.spritepal.stage.PixelImage
import kotlin.math.ceil
import kotlin.math.max

/**
 * HUD text for any script. Text the hand-made [PixelFont] covers (plain Latin names, most song
 * titles) is drawn in it, so it matches the clock. Anything else (Cyrillic, CJK, emoji...) is
 * drawn by Android WITHOUT anti-aliasing straight at world-pixel size and then reduced to
 * binary transparency, so it keeps the pixel look and sits on the world's grid; colour emoji
 * keep their colours.
 */
class AndroidHudArt : HudArt {
    private val paint = TextPaint().apply {
        isAntiAlias = false
        isFilterBitmap = false
        isDither = false
        isSubpixelText = false
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    override fun text(text: String, scale: Int, color: Int, maxWidth: Int): PixelImage? {
        if (text.isBlank()) return null
        if (PixelFont.covers(text)) return PixelFontArt.text(text, scale, color, maxWidth)
        return runCatching { draw(text, scale, color, maxWidth) }.getOrNull()
    }

    private fun draw(text: String, scale: Int, color: Int, maxWidth: Int): PixelImage? {
        // About as tall as the pixel font at this scale, but never below what still reads.
        paint.textSize = max(MIN_TEXT_PX, PixelFont.CAP * scale / CAP_RATIO)
        paint.color = color
        val fitted = if (maxWidth == Int.MAX_VALUE) text else TextUtils.ellipsize(text, paint, maxWidth.toFloat(), TextUtils.TruncateAt.END).toString()
        if (fitted.isBlank()) return null
        val fm = paint.fontMetrics
        val w = ceil(paint.measureText(fitted)).toInt().coerceIn(1, 4096)
        val h = ceil(fm.descent - fm.ascent).toInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawText(fitted, 0f, -fm.ascent, paint)
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        bmp.recycle()
        var any = false
        for (i in px.indices) {
            val c = px[i]
            px[i] = if (c ushr 24 >= 128) {
                any = true
                c or OPAQUE
            } else 0
        }
        return if (any) PixelImage(w, h, px) else null
    }

    private companion object {
        const val OPAQUE = 0xFF000000.toInt()
        /** Cap height as a share of the text size, for typical fonts. */
        const val CAP_RATIO = 0.72f
        /** Below this many world pixels non-anti-aliased text stops being readable. */
        const val MIN_TEXT_PX = 11f
    }
}

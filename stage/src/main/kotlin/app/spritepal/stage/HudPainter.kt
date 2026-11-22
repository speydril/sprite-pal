package app.spritepal.stage

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Draws a [Hud] (the clock) into the stage's pixels. The outlined time and date are built once
 * per distinct content and kept, so a drawn frame only copies pixels; nothing is allocated while
 * the clock stays the same.
 */
internal class HudPainter(private val width: Int, private val height: Int) {
    private var clockKey: Any? = null
    private var timeImg: PixelImage? = null
    private var dateImg: PixelImage? = null

    fun drawClock(out: IntArray, clock: HudClock?, layout: HudLayout, hour: Int, dx: Int, dy: Int) {
        if (clock == null) {
            timeImg = null
            clockKey = null
            return
        }
        val night = hour >= 20 || hour < 6
        val key = listOf(clock, night, layout.timeScale, layout.dateScale)
        if (key != clockKey) {
            clockKey = key
            val fill = if (night) CLOCK_NIGHT else CLOCK_DAY
            val t = outlineFor(layout.timeScale)
            val time = PixelFont.render(clock.time, layout.timeScale, fill, descenders = false)
            val suffix = if (clock.suffix.isBlank()) null else PixelFont.render(clock.suffix, layout.suffixScale, fill, descenders = false)
            timeImg = (if (time != null && suffix != null) PixelImage.beside(time, suffix, layout.suffixScale * 2) else time)
                ?.let { outlined(it, CLOCK_OUTLINE, t, shadow = t) }
            dateImg = PixelFont.render(clock.date, layout.dateScale, fill, descenders = false)
                ?.let { outlined(it, CLOCK_OUTLINE, outlineFor(layout.dateScale), shadow = outlineFor(layout.dateScale)) }
        }
        val ti = timeImg ?: return
        val di = dateImg
        val p = layout.clockPlacement(ti.width, ti.height, di?.width ?: 0, di?.height ?: 0)
        blit(out, ti, p[0] + dx, p[1] + dy)
        if (di != null) blit(out, di, p[2] + dx, p[3] + dy)
    }

    private fun blit(out: IntArray, img: PixelImage, x: Int, y: Int) {
        val src = img.argb
        for (sy in 0 until img.height) {
            val oy = y + sy
            if (oy < 0 || oy >= height) continue
            val row = oy * width
            val srow = sy * img.width
            for (sx in max(0, -x) until min(img.width, width - x)) {
                val c = src[srow + sx]
                if (c != 0) out[row + x + sx] = c
            }
        }
    }

    companion object {
        private val CLOCK_DAY = rgb(0xffffff)
        private val CLOCK_NIGHT = rgb(0xd9e1ff)
        private val CLOCK_OUTLINE = rgb(0x1a2033)

        /** Outline thickness for text at font scale [k]: one world pixel, two for the biggest. */
        fun outlineFor(k: Int) = max(1, (k + 1) / 3)

        /** [img] with an outline [t] pixels thick all round and a drop shadow [shadow] pixels lower. */
        fun outlined(img: PixelImage, outline: Int, t: Int, shadow: Int = 0): PixelImage {
            val w = img.width + 2 * t
            val h = img.height + 2 * t + shadow
            val out = IntArray(w * h)
            val src = img.argb
            for (y in 0 until img.height) for (x in 0 until img.width) {
                if (src[y * img.width + x] == 0) continue
                for (oy in -t..t + shadow) for (ox in -t..t) {
                    // Round the outline's corners for thicker outlines.
                    if (t > 1 && abs(ox) == t && (oy == -t || oy == t + shadow)) continue
                    out[(y + t + oy) * w + x + t + ox] = outline
                }
            }
            for (y in 0 until img.height) for (x in 0 until img.width) {
                val c = src[y * img.width + x]
                if (c != 0) out[(y + t) * w + x + t] = c
            }
            return PixelImage(w, h, out)
        }
    }
}

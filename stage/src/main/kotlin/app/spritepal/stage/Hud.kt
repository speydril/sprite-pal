package app.spritepal.stage

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/*
 * The HUD: what the scene shows besides the creature, drawn into the same low-resolution world
 * so it looks like part of it: the clock in the sky. (Notifications and music are not part of
 * the creature's world; they live in the rear display's native layer above it.) The host says
 * WHAT to show with a [Hud] value each frame; the stage decides WHERE ([HudLayout]) and draws it.
 * A [Hud] equal to the last one drawn changes nothing, which is how Stage.wouldChange keeps an
 * idle scene with a clock to one drawn frame a minute.
 */

/**
 * A small picture with binary transparency: [argb] row-major, 0 = empty, anything else drawn as
 * is. Compared by content, so a host may rebuild one without causing a redraw.
 */
class PixelImage(val width: Int, val height: Int, val argb: IntArray) {
    init {
        require(width > 0 && height > 0 && argb.size == width * height) { "bad image ${width}x$height (${argb.size})" }
    }

    private val hash = (width * 31 + height) * 31 + argb.contentHashCode()

    override fun equals(other: Any?) = other === this ||
        (other is PixelImage && other.hash == hash && other.width == width && other.height == height && other.argb.contentEquals(argb))

    override fun hashCode() = hash
    override fun toString() = "PixelImage(${width}x$height)"

    /** Whether column [x] has any drawn pixel. */
    fun columnUsed(x: Int): Boolean {
        for (y in 0 until height) if (argb[y * width + x] != 0) return true
        return false
    }

    /** The first [w] columns. */
    fun cropWidth(w: Int): PixelImage {
        val nw = w.coerceIn(1, width)
        return PixelImage(nw, height, IntArray(nw * height) { argb[(it / nw) * width + it % nw] })
    }

    companion object {
        /** [a] then [b] after [gap] columns, bottoms aligned (or centred, with [centred]). */
        fun beside(a: PixelImage, b: PixelImage, gap: Int = 0, centred: Boolean = false): PixelImage {
            val w = a.width + gap + b.width
            val h = max(a.height, b.height)
            val out = IntArray(w * h)
            fun put(img: PixelImage, ox: Int) {
                val oy = if (centred) (h - img.height) / 2 else h - img.height
                for (y in 0 until img.height) for (x in 0 until img.width) {
                    val c = img.argb[y * img.width + x]
                    if (c != 0) out[(oy + y) * w + ox + x] = c
                }
            }
            put(a, 0)
            put(b, a.width + gap)
            return PixelImage(w, h, out)
        }
    }
}

/** What the HUD shows this frame. */
data class Hud(
    val clock: HudClock? = null,
) {
    companion object {
        val NONE = Hud()
    }
}

/**
 * The time and date, in [PixelFont] (characters it lacks are skipped). [time] is "12:41" or
 * "9:41"; [suffix] is "" or "AM"/"PM", drawn small after the time; [date] is short ("Sat 22 Nov").
 */
data class HudClock(val time: String, val suffix: String = "", val date: String = "")

/**
 * The screen the HUD lives on, in WORLD pixels (screen pixels divided by [worldScale]). See
 * [fromScreen].
 */
data class HudMetrics(
    /** Screen pixels per world pixel. Text is sized in screen pixels, so it reads the same at every scale. */
    val worldScale: Int = 3,
    /** Lens column on the left: nothing informative is drawn there. */
    val safeLeft: Int = 0,
    /** Rounded corner radius. */
    val cornerRadius: Int = 0,
) {
    companion object {
        /** From screen pixels; the lens column rounds up so nothing lands in it. */
        fun fromScreen(worldScale: Int, lensRightPx: Int, cornerPx: Int): HudMetrics {
            val s = max(1, worldScale)
            fun up(px: Int) = ceil(max(0, px).toFloat() / s).toInt()
            return HudMetrics(s, up(lensRightPx), up(cornerPx))
        }
    }
}

/** Where the clock goes on a [width] x [height] world. Pure arithmetic. */
class HudLayout(val width: Int, val height: Int, val metrics: HudMetrics) {
    private val s = max(1, metrics.worldScale)

    /** World pixels for [screenPx] screen pixels, at least [min]. */
    private fun w(screenPx: Float, min: Int = 1) = max(min, (screenPx / s).roundToInt())

    /** Font scale whose pixel is about [screenPx] screen pixels. */
    private fun fontScale(screenPx: Float) = max(1, (screenPx / s).roundToInt())

    val margin = w(14f, 2)
    val top = w(10f, 1)
    /** Left edge of the area the clock may use (right of the lens column). */
    val left = (metrics.safeLeft + margin).coerceAtMost(width - 1)
    /** Right edge (exclusive) of that area, clear of the rounded corner. */
    val right = max(left + 1, width - max(1, (metrics.cornerRadius * 0.4f).roundToInt()) - margin)

    // Digits about 63-70 screen px tall, the date about half that.
    val timeScale = fontScale(9.5f)
    val dateScale = fontScale(4.5f)
    val suffixScale = max(1, timeScale / 2)
    /** Space between the time and its outline/shadow and whatever comes next. */
    val gap = w(8f, 2)

    /**
     * Where the time and date go for images of the given sizes: the time at the top left of the
     * free area, the date at the top right on the same line when both fit, else under the time.
     * Returns [timeX, timeY, dateX, dateY, bottom] (bottom = first row below the clock).
     */
    fun clockPlacement(timeW: Int, timeH: Int, dateW: Int, dateH: Int): IntArray {
        val tx = left
        val ty = top
        val sameLine = dateW == 0 || tx + timeW + gap + dateW <= right
        return if (sameLine) {
            val dx = right - dateW
            val dy = ty + timeH - dateH // bottoms aligned
            intArrayOf(tx, ty, dx, dy, ty + timeH + gap)
        } else {
            val dy = ty + timeH + gap
            intArrayOf(tx, ty, tx, dy, dy + dateH + gap)
        }
    }
}

package app.spritepal.stage

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * The HUD: what the scene shows besides the creature, drawn into the same low-resolution world
 * so it looks like part of it. The host describes WHAT to show with a [Hud] value each frame;
 * the stage decides WHERE ([HudLayout]) and draws it. A [Hud] equal to the last one drawn
 * changes nothing, which is how Stage.wouldChange keeps an idle scene with a clock to one
 * drawn frame a minute.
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

/** What the HUD shows this frame. Every part is optional. */
data class Hud(
    val clock: HudClock? = null,
    val bubble: HudBubble? = null,
    val tray: HudTray? = null,
    val strip: HudStrip? = null,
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
 * A speech bubble beside the creature's head: an [icon] (already coloured; null for none) and a
 * [label]. [side] is +1 to put it up and to the right of the head, -1 to the left.
 */
data class HudBubble(val icon: PixelImage?, val label: PixelImage, val side: Int = 1)

/**
 * A tidy row of small icons under the clock (one per resting notification, newest first) and a
 * "+[more]" badge when there are more than fit.
 */
data class HudTray(val icons: List<PixelImage>, val more: Int = 0)

enum class HudButton { PREVIOUS, PLAY_PAUSE, NEXT }

/**
 * A now-playing strip along the bottom. [text] is the title and artist, as tall as
 * [HudLayout.stripTextHeight]; it is clipped to [HudLayout.stripTextWidth], shifted left by
 * [scroll] pixels (a marquee). [playing] picks the pause or play symbol; [pressed] is drawn
 * pushed in; buttons not in [enabled] are drawn faded.
 */
data class HudStrip(
    val text: PixelImage?,
    val scroll: Int = 0,
    val playing: Boolean = false,
    val pressed: HudButton? = null,
    val enabled: Set<HudButton> = HudButton.entries.toSet(),
)

/** A rectangle in world pixels, right and bottom exclusive. */
data class HudRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
    fun contains(x: Float, y: Float) = x >= left && x < right && y >= top && y < bottom
}

/**
 * The screen the HUD lives on, in WORLD pixels (screen pixels divided by [worldScale]): the
 * strips the system keeps for itself and the smallest comfortable touch target. See
 * [fromScreen].
 */
data class HudMetrics(
    /** Screen pixels per world pixel. Text is sized in screen pixels, so it reads the same at every scale. */
    val worldScale: Int = 3,
    /** Lens column on the left: nothing informative is drawn there. */
    val safeLeft: Int = 0,
    /** The system's Back band on the right. */
    val safeRight: Int = 0,
    /** The strip along the bottom where the system takes touches. */
    val reservedBottom: Int = 0,
    /** Rounded corner radius. */
    val cornerRadius: Int = 0,
    /** Smallest touch target side (48 dp). */
    val minTouch: Int = 16,
) {
    companion object {
        /** From screen pixels; strips round up so nothing lands in them. */
        fun fromScreen(worldScale: Int, lensRightPx: Int, backBandPx: Int, bottomStripPx: Int, cornerPx: Int, minTouchPx: Int): HudMetrics {
            val s = max(1, worldScale)
            fun up(px: Int) = ceil(max(0, px).toFloat() / s).toInt()
            return HudMetrics(s, up(lensRightPx), up(backBandPx), up(bottomStripPx), up(cornerPx), max(1, up(minTouchPx)))
        }
    }
}

/**
 * Where the HUD goes on a [width] x [height] world whose ground starts at [floorY]. Pure
 * arithmetic, also used by the host for touch targets ([buttonHit]) and to size what it renders
 * itself ([labelHeight], [stripTextHeight], [iconSize], [trayIconSize], [stripTextWidth]).
 */
class HudLayout(val width: Int, val height: Int, val floorY: Int, val metrics: HudMetrics) {
    private val s = max(1, metrics.worldScale)

    /** World pixels for [screenPx] screen pixels, at least [min]. */
    private fun w(screenPx: Float, min: Int = 1) = max(min, (screenPx / s).roundToInt())

    /** Font scale whose pixel is about [screenPx] screen pixels. */
    private fun fontScale(screenPx: Float) = max(1, (screenPx / s).roundToInt())

    val margin = w(14f, 2)
    val top = w(10f, 1)
    /** Left edge of the area information may use (right of the lens column). */
    val left = min(width - 1, metrics.safeLeft + margin)
    /**
     * Right edge (exclusive) of that area at the top, for what is only looked at (the date):
     * clear of the rounded corner. The Back band only matters for touches.
     */
    val right = max(left + 1, width - max(1, (metrics.cornerRadius * 0.4f).roundToInt()) - margin)

    // ---- clock: digits about 63-70 screen px tall, the date about half that.
    val timeScale = fontScale(9.5f)
    val dateScale = fontScale(4.5f)
    val suffixScale = max(1, timeScale / 2)
    /** Space between the time and its outline/shadow and whatever comes next. */
    val gap = w(8f, 2)

    // ---- labels (bubble text) and icons: capitals about 30-45 screen px.
    val labelScale = max(1, (36f / (PixelFont.CAP * s)).roundToInt())
    val labelHeight = PixelFont.ROWS * labelScale
    val iconSize = max(8, 8 * labelScale)
    val trayIconSize = w(30f, 7)
    /** Widest a bubble's label may be. */
    val labelMaxWidth = max(20, (right - left) * 3 / 5)
    val trayMax = 5

    // ---- now-playing strip, in the ground band along the bottom.
    private val groundHeight = height - floorY
    val stripScale: Int = run {
        var k = labelScale
        while (k > 1 && PixelFont.ROWS * k + 2 * k > groundHeight) k--
        k
    }
    val stripPad = stripScale
    /** Side of a button's symbol. */
    val buttonSize = 7 * stripScale
    private val visualRight = width - max(metrics.safeRight, (metrics.cornerRadius * 0.7f).roundToInt()) - margin / 2
    private val bandBottom = height - w(6f, 1)
    private val bandTop = bandBottom - PixelFont.ROWS * stripScale - 2 * stripPad
    /** The strip's visible band. */
    val stripBand: HudRect

    /** Where the play/pause symbol is centred; the others sit [buttonStep] to either side. */
    private val centre: Int
    val buttonStep: Int
    private val touch = max(1, metrics.minTouch)
    private val hitTop: Int

    /**
     * Where the title and artist go. In the band beside the buttons when about nine letters fit
     * there; otherwise (a dense screen, where three 48 dp targets take most of the width) on a
     * line of its own under the clock, and the band holds only the buttons.
     */
    val stripTextOnTop: Boolean
    /** Font scale the host renders the title at. */
    val stripTextScale: Int
    /** Height of that text. */
    val stripTextHeight: Int
    /**
     * The text window: the title is clipped to this. In the band it is in world coordinates;
     * on top only its left, right and height count (it goes right under the clock).
     */
    val stripText: HudRect
    val stripTextWidth get() = stripText.width
    /** Room for the music note before the text. */
    val noteRoom: Int

    init {
        // Symbols as close as their touch targets allow: the outer symbols sit wholly in their
        // own targets, just past the edges of the centre one.
        buttonStep = max(buttonSize + 3 * stripPad, touch / 2 + buttonSize / 2 + stripPad)
        val touchRight = width - metrics.safeRight
        centre = min(visualRight - stripPad - buttonSize / 2 - buttonStep, touchRight - touch / 2 - touch)
        // The band ends just after the last symbol.
        val bandRight = min(visualRight, centre + buttonStep + buttonSize / 2 + 2 * stripPad + 1)
        val bandNote = 9 * stripScale + 2 * stripPad
        val textLeft = left + stripPad + bandNote
        val textRight = centre - buttonStep - buttonSize / 2 - 2 * stripPad
        stripTextOnTop = textRight - textLeft < 9 * (PixelFont.CAP - 1) * stripScale
        if (!stripTextOnTop) {
            stripTextScale = stripScale
            stripTextHeight = PixelFont.ROWS * stripScale
            noteRoom = bandNote
            stripBand = HudRect(left, bandTop, max(left + 1, bandRight), bandBottom)
            stripText = HudRect(textLeft, bandTop + stripPad, max(textLeft, textRight), bandTop + stripPad + stripTextHeight)
        } else {
            stripTextScale = dateScale
            stripTextHeight = PixelFont.ROWS * dateScale
            noteRoom = 9 * dateScale + 2 * dateScale
            val bandLeft = max(left, centre - buttonStep - buttonSize / 2 - 2 * stripPad - 1)
            stripBand = HudRect(bandLeft, bandTop, max(bandLeft + 1, bandRight), bandBottom)
            stripText = HudRect(left + noteRoom, 0, max(left + noteRoom + 1, right), stripTextHeight)
        }
        // Hit areas reach above the system's bottom strip by a full touch target.
        hitTop = min(bandTop - stripPad, height - metrics.reservedBottom - touch)
    }

    /** Centre x of [b]'s symbol. */
    fun buttonCentre(b: HudButton): Int = centre + (b.ordinal - 1) * buttonStep

    /** The symbol's box. */
    fun buttonBox(b: HudButton): HudRect {
        val cx = buttonCentre(b)
        val cy = (stripBand.top + stripBand.bottom) / 2
        return HudRect(cx - buttonSize / 2, cy - buttonSize / 2, cx - buttonSize / 2 + buttonSize, cy - buttonSize / 2 + buttonSize)
    }

    /**
     * Where a touch counts as pressing [b], in world pixels: a full touch target wide (play/pause
     * centred on its symbol, the others beside it), from above the system's bottom strip down to
     * the bottom edge, never into the Back band.
     */
    fun buttonHit(b: HudButton): HudRect {
        val half = touch / 2
        val (l, r) = when (b) {
            HudButton.PREVIOUS -> centre - half - touch to centre - half
            HudButton.PLAY_PAUSE -> centre - half to centre - half + touch
            HudButton.NEXT -> centre - half + touch to min(centre - half + 2 * touch, width - metrics.safeRight)
        }
        return HudRect(l, hitTop, r, height)
    }

    /** The button whose hit area contains world point ([x], [y]), or null. */
    fun buttonAt(x: Float, y: Float): HudButton? = HudButton.entries.firstOrNull { buttonHit(it).contains(x, y) }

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

/** Colours the host draws its HUD images in, so they match what the stage draws around them. */
object HudColors {
    /** Bubble labels and outlines (on the light bubble). */
    val INK = rgb(0x2a2440)
    /** Strip title (on the dark strip)... */
    val STRIP_TITLE = rgb(0xf3f5ff)
    /** ...and artist. */
    val STRIP_ARTIST = rgb(0xa3abcb)
}

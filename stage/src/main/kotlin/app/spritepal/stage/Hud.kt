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
    /** The notification list, open over the dimmed scene; null while closed. */
    val list: HudList? = null,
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

/**
 * The notification list, a panel over the scene (which is dimmed a step behind it): a header
 * with the [count] and a close mark, then one row per notification, newest first. It unrolls
 * downward from the top as [reveal] goes from 0 to [FULL]. [scroll] moves the rows up by that
 * many world pixels (the host keeps it within [HudLayout.listMaxScroll]).
 */
data class HudList(
    val rows: List<HudListRow>,
    val count: Int = rows.size,
    val scroll: Int = 0,
    val reveal: Int = FULL,
    /** A finger is on the header (which closes the list). */
    val closePressed: Boolean = false,
) {
    /** Height of the rows together, world pixels. */
    fun contentHeight(layout: HudLayout): Int = rows.sumOf { max(0, layout.listRowHeight - it.shrink) }

    companion object {
        const val FULL = 1000
    }
}

/**
 * One notification in the list: its [icon] (coloured, [HudLayout.listIconSize]), the [app] name
 * and [age] ("5 min") on the first line, the [title] (the sender) on the second, all already
 * drawn by the host in the list's colours ([HudColors]). Never the message. [slide] moves it
 * sideways while it is swiped away; [shrink] takes that much off its height as it collapses
 * after leaving. One that is not [clearable] carries a pin instead of offering the swipe.
 */
data class HudListRow(
    val icon: PixelImage?,
    val app: PixelImage?,
    val title: PixelImage?,
    val age: PixelImage?,
    val clearable: Boolean = true,
    val slide: Int = 0,
    val shrink: Int = 0,
)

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

    // ---- notification list: a panel right of the lens column, clear of the Back band and the
    // bottom strip; rows and header each a full touch target tall.
    val listTitleScale = labelScale
    /** The app name and the age, a size smaller where the scale allows. */
    val listSmallScale = max(1, labelScale - 1)
    val listPad = labelScale + 1
    val listIconSize = iconSize
    val listRowHeight = max(touch, PixelFont.ROWS * listSmallScale + 1 + labelHeight + 2 * listPad)
    val listHeaderHeight = touch
    /** The most the panel may cover. */
    val listBounds = HudRect(
        left,
        top,
        max(left + 1, width - metrics.safeRight - max(1, margin / 2)),
        max(top + 1, height - metrics.reservedBottom - top),
    )
    /** Width of the scroll bar inside the right rim. */
    val listBarWidth = max(1, (5f / s).roundToInt())
    /** Rows are drawn this far in from the panel's left edge (its rim). */
    private val rowInset = 1
    /** Text starts this far into a row. */
    val listTextLeft = listPad + listIconSize + listPad
    /** Room a non-clearable row's pin takes at the end of its second line. */
    val listPinRoom = 5 * listSmallScale + listPad
    /** Widest the text of a row may be (the app name and age together, or the title). */
    val listTextWidth = max(10, listBounds.width - 2 * rowInset - listTextLeft - listPad - listBarWidth - 1)
    /** Most the rows can show at once without scrolling. */
    val listMaxViewport = max(1, listBounds.height - listHeaderHeight - rowInset)

    /** The panel for rows [contentHeight] tall together: as tall as they need, up to [listBounds]. */
    fun listPanel(contentHeight: Int): HudRect =
        HudRect(listBounds.left, listBounds.top, listBounds.right, min(listBounds.bottom, listBounds.top + listHeaderHeight + max(0, contentHeight) + rowInset))

    /** The header of [panel]; a touch there closes the list. */
    fun listHeader(panel: HudRect): HudRect = HudRect(panel.left, panel.top, panel.right, panel.top + listHeaderHeight)

    /** Where the rows of [panel] show (they are clipped to it). */
    fun listViewport(panel: HudRect): HudRect =
        HudRect(panel.left + rowInset, panel.top + listHeaderHeight, panel.right - rowInset, max(panel.top + listHeaderHeight, panel.bottom - rowInset))

    /** How far rows [contentHeight] tall can scroll. */
    fun listMaxScroll(contentHeight: Int): Int = max(0, contentHeight - listMaxViewport)

    /**
     * [r] grown to a full touch target where it is smaller, around its centre, kept right of the
     * lens column, left of the Back band and above the bottom strip.
     */
    fun touchTarget(r: HudRect): HudRect {
        val w = max(r.width, touch)
        val h = max(r.height, touch)
        val l = (r.left - (w - r.width) / 2).coerceIn(metrics.safeLeft, max(metrics.safeLeft, width - metrics.safeRight - w))
        val t = (r.top - (h - r.height) / 2).coerceIn(0, max(0, height - metrics.reservedBottom - h))
        return HudRect(l, t, l + w, t + h)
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
    /** The list's app names and ages (on the light panel), quieter than [INK]. */
    val LIST_QUIET = rgb(0x6e6787)
    /** Strip title (on the dark strip)... */
    val STRIP_TITLE = rgb(0xf3f5ff)
    /** ...and artist. */
    val STRIP_ARTIST = rgb(0xa3abcb)
}

package app.spritepal.rear

import kotlin.math.roundToInt

/**
 * The frosted-glass material of the rear display's native layer, shared by the host (which
 * frosts what is behind: the page under an open sheet, the scene under the peek card and the
 * handles) and the sheets (whose cards sit on that frosted page). Using these values, a sheet's
 * cards look like the same glass as the host's frames.
 *
 * Glass here is: the scene behind, blurred and darkened (with its colour kept lively), a faint
 * white veil over it, and a hairline edge brighter at the top, as light from above would catch
 * it. White text keeps its contrast on it in a bright snow scene at noon as in a dark cave at
 * night.
 */
object RearGlass {
    /** Blur of what is behind the glass, in dp. */
    const val BLUR_DP = 22f

    /** What is behind the glass keeps this share of its brightness... */
    const val BACKDROP_BRIGHTNESS = 0.42f

    /** ...with its colour this much more saturated, so it does not turn muddy. */
    const val BACKDROP_SATURATION = 1.25f

    /** The veil over a card or frame. */
    val VEIL: Int = 0x1CFFFFFF

    /** A pressed card or button. */
    val VEIL_PRESSED: Int = 0x33FFFFFF

    /** The hairline edge at the top of a pane... */
    val HAIRLINE_TOP: Int = 0x4DFFFFFF

    /** ...fading to this at its bottom. */
    val HAIRLINE_BOTTOM: Int = 0x12FFFFFF

    /** Text: names, titles. */
    val TEXT_PRIMARY: Int = 0xF5FFFFFF.toInt()

    /** Text: app names, times, artists. */
    val TEXT_SECONDARY: Int = 0xA6FFFFFF.toInt()

    /** Text and controls that are there but do nothing now. */
    val TEXT_DISABLED: Int = 0x52FFFFFF

    /** Sizes on one display, in pixels; see [of]. */
    data class Metrics(
        /** Space between the free column's edges (and the display's top and bottom) and anything on glass. */
        val gutterPx: Int,
        /** Left edge of the free column: right of the lens column. */
        val columnLeftPx: Int,
        /** Right edge (exclusive) of the free column: left of the Back band. */
        val columnRightPx: Int,
        /** Corners of a large pane (a player), in keeping with the display's own corners. */
        val panelRadiusPx: Int,
        /** Corners of a card (a notification, the peek). */
        val cardRadiusPx: Int,
        /** Blur radius of the frosted backdrop. */
        val blurPx: Float,
    ) {
        val columnWidthPx: Int get() = columnRightPx - columnLeftPx
    }

    /** Gutter around glass, dp. */
    const val GUTTER_DP = 8f

    /**
     * Sizes for a [widthPx] display at [density] with [geometry] (null on the main display: no
     * lens column, no Back band). Radii follow the display's corner radius: a pane inset by the
     * gutter has the display's radius less the gutter, as concentric corners do; cards a little
     * over half of that.
     */
    fun of(geometry: RearGeometry?, widthPx: Int, density: Float): Metrics {
        val gutter = (GUTTER_DP * density).roundToInt()
        val corner = geometry?.cornerRadiusPx ?: (24 * density).roundToInt()
        val panel = (corner - gutter).coerceIn((16 * density).roundToInt(), (40 * density).roundToInt())
        val card = (panel * 0.6f).roundToInt().coerceIn((14 * density).roundToInt(), (24 * density).roundToInt())
        val left = (geometry?.lensRightPx ?: 0) + gutter
        val right = (widthPx - (geometry?.backBandPx ?: 0) - gutter).coerceAtLeast(left + 1)
        return Metrics(gutter, left, right, panel, card, BLUR_DP * density)
    }
}

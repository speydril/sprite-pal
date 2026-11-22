package app.spritepal.rear

import android.graphics.Point
import android.view.Display
import android.view.RoundedCorner
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Rear-panel layout in display pixels (landscape, as the panel is used).
 *
 * Only the size, the lens cutout and the corner radius can be read from the system. The Back
 * band and the bottom strip covered by Xiaomi's own window have no API; they are the Xiaomi 17
 * Pro measurements (Magic Rear, MIT) scaled to the actual panel. Nothing is known about the 18
 * Pro, so on that phone every fallback value is a guess until checked on the device.
 */
data class RearGeometry(
    val widthPx: Int,
    val heightPx: Int,
    /** Lens column covers x < lensRightPx (still lit, scenery may draw under it). */
    val lensRightPx: Int,
    val cornerRadiusPx: Int,
    /** System Back gesture band at the right edge, this wide. */
    val backBandPx: Int,
    /** Strip at the bottom where Xiaomi's window sits, this tall. */
    val bottomStripPx: Int,
    /** lensRightPx came from the display cutout rather than the fallback. */
    val lensMeasured: Boolean = false,
    /** cornerRadiusPx came from the display rather than the fallback. */
    val cornerMeasured: Boolean = false,
) {
    companion object {
        // Xiaomi 17 Pro rear panel.
        const val REF_W = 904
        const val REF_H = 572
        const val REF_LENS_RIGHT = 296
        const val REF_CORNER = 97
        const val REF_BACK_BAND = 904 - 842
        const val REF_BOTTOM_STRIP = 93

        val XIAOMI_17_PRO = RearGeometry(REF_W, REF_H, REF_LENS_RIGHT, REF_CORNER, REF_BACK_BAND, REF_BOTTOM_STRIP)

        /** The 17 Pro numbers scaled to a [width] x [height] panel. */
        fun fallback(width: Int, height: Int): RearGeometry {
            if (width <= 0 || height <= 0) return XIAOMI_17_PRO
            val sx = width.toFloat() / REF_W
            val sy = height.toFloat() / REF_H
            return RearGeometry(
                widthPx = width,
                heightPx = height,
                lensRightPx = (REF_LENS_RIGHT * sx).roundToInt(),
                cornerRadiusPx = (REF_CORNER * min(sx, sy)).roundToInt(),
                backBandPx = (REF_BACK_BAND * sx).roundToInt(),
                bottomStripPx = (REF_BOTTOM_STRIP * sy).roundToInt(),
            )
        }

        /** Combine what the display reported (null/0 = not reported) with the fallback. */
        fun from(width: Int, height: Int, cutoutLeftPx: Int?, cornerPx: Int?): RearGeometry {
            val base = fallback(width, height)
            val lens = cutoutLeftPx?.takeIf { it in 1 until base.widthPx }
            val corner = cornerPx?.takeIf { it > 0 }
            return base.copy(
                lensRightPx = lens ?: base.lensRightPx,
                cornerRadiusPx = corner ?: base.cornerRadiusPx,
                lensMeasured = lens != null,
                cornerMeasured = corner != null,
            )
        }

        fun read(display: Display): RearGeometry {
            val size = Point()
            @Suppress("DEPRECATION")
            display.getRealSize(size)
            val cutoutLeft = runCatching { display.cutout?.safeInsetLeft }.getOrNull()
            val corner = runCatching { display.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius }.getOrNull()
            return from(size.x, size.y, cutoutLeft, corner)
        }
    }
}

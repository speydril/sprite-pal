package app.spritepal.pet

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Implementation behind [SpriteWarp]. Port of the decided technique in tools/sprite-lab/spritelib.py:
 * a fixed breathing seam row, whole-pixel lean, nearest-neighbour scale about the feet.
 */
internal object Warp {
    /** Breathing seam is searched for in this band of the box height, measured from the top. */
    private const val SEAM_BAND_LO = 0.30f
    private const val SEAM_BAND_HI = 0.80f

    /** Rows at the bottom of the box whose opaque pixels define the foot anchor. */
    private const val FOOT_ROWS = 3

    /** A sprite whose box ends at or above this fraction of the image height is drawn hovering. */
    private const val FLOATY_BOTTOM = 0.69f

    /** Scales are clamped to this range, so a bad pose can never divide by zero or overflow. */
    private const val MIN_SCALE = 0.05f
    private const val MAX_SCALE = 8f

    fun analyze(argb: IntArray, width: Int, height: Int): SpriteInfo {
        val w = max(width, 0)
        val h = max(height, 0)
        var left = Int.MAX_VALUE
        var top = Int.MAX_VALUE
        var right = Int.MIN_VALUE
        var bottom = Int.MIN_VALUE
        val n = min(argb.size, w * h)
        for (i in 0 until n) {
            if (argb[i] ushr 24 == 0) continue
            val x = i % w
            val y = i / w
            if (x < left) left = x
            if (x > right) right = x
            if (y < top) top = y
            if (y > bottom) bottom = y
        }
        if (left == Int.MAX_VALUE) {
            return SpriteInfo(w, h, 0, 0, 0, 0, footX = w / 2f, breathRow = 0, floaty = false)
        }
        right += 1
        bottom += 1

        var footSum = 0L
        var footCount = 0
        for (y in max(top, bottom - FOOT_ROWS) until bottom) {
            for (x in left until right) {
                if (argb[y * w + x] ushr 24 != 0) {
                    footSum += x
                    footCount++
                }
            }
        }
        val footX = footSum.toFloat() / footCount // footCount > 0: the bottom row has an opaque pixel

        return SpriteInfo(
            width = w,
            height = h,
            left = left,
            top = top,
            right = right,
            bottom = bottom,
            footX = footX,
            breathRow = pickBreathRow(argb, w, h, top, bottom),
            floaty = bottom <= FLOATY_BOTTOM * h,
        )
    }

    /** The row in the body band that differs least from the row below it (first one on ties). */
    private fun pickBreathRow(argb: IntArray, w: Int, h: Int, top: Int, bottom: Int): Int {
        val boxH = bottom - top
        val r0 = top + (boxH * SEAM_BAND_LO).toInt()
        val r1 = max(r0 + 1, top + (boxH * SEAM_BAND_HI).toInt())
        var best = -1
        var bestCost = Long.MAX_VALUE
        for (r in r0 until min(r1, h - 1)) {
            var cost = 0L
            val a = r * w
            val b = a + w
            for (x in 0 until w) cost += pixelDistance(argb[a + x], argb[b + x])
            if (cost < bestCost) {
                bestCost = cost
                best = r
            }
        }
        return if (best >= 0) best else r0.coerceIn(top, bottom - 1)
    }

    private fun pixelDistance(p: Int, q: Int): Int {
        var d = 0
        var shift = 0
        while (shift < 32) {
            d += abs(((p ushr shift) and 0xFF) - ((q ushr shift) and 0xFF))
            shift += 8
        }
        return d
    }

    /**
     * Inverse-maps every destination pixel in the deformed sprite's bounds back to a source pixel.
     * Undo order (reverse of the conceptual order): translate, flip, scale, lean, breath.
     *
     * The anchor is the pixel boundary nearest the measured foot centre ([SpriteInfo.footX] is a
     * mean of pixel indices, so its continuous position is footX + 0.5). Mirroring about a boundary
     * keeps symmetric art symmetric and the flip exact.
     *
     * leanPx is screen-space (positive = right) whether or not the sprite is flipped, as the
     * contract says; internally it is applied before the flip with its sign adjusted.
     */
    fun draw(
        src: IntArray,
        info: SpriteInfo,
        pose: SpritePose,
        out: IntArray,
        outWidth: Int,
        outHeight: Int,
        footX: Int,
        footY: Int,
    ) {
        if (info.boxWidth <= 0 || info.boxHeight <= 0 || outWidth <= 0 || outHeight <= 0) return
        if (src.size < info.width * info.height || out.size < outWidth * outHeight) return

        val sx = sanitizeScale(pose.scaleX)
        val sy = sanitizeScale(pose.scaleY)
        val flip = pose.flip
        val breath = pose.breath.coerceIn(-1, 1)
        val lean = if (flip) -pose.leanPx else pose.leanPx
        val anchor = floor(info.footX + 0.5f).toInt()
        val seam = info.breathRow.coerceIn(info.top, info.bottom - 1)
        val bottom = info.bottom
        val top = info.top - breath // top row of the box after breathing
        val boxH = bottom - top
        val leanAbs = abs(lean)

        // Destination bounds: the breathed, leaned box relative to the anchor, scaled and flipped.
        val relL = (info.left - leanAbs - anchor) * sx
        val relR = (info.right + leanAbs - anchor) * sx
        val dl = if (flip) floor(-relR).toInt() else floor(relL).toInt()
        val dr = if (flip) ceil(-relL).toInt() else ceil(relR).toInt()
        val x0 = max(0, footX + dl - 1)
        val x1 = min(outWidth, footX + dr + 1)
        val y0 = max(0, footY + floor((top - bottom) * sy).toInt() - 1)
        val y1 = min(outHeight, footY)

        for (y in y0 until y1) {
            val by = floor((y + 0.5f - footY) / sy).toInt() + bottom // row in breathed space
            if (by < top || by >= bottom) continue
            val srcRow = when {
                breath > 0 && by < seam -> by + 1
                breath < 0 && by <= seam -> by - 1
                else -> by
            }
            val shift = leanShift(lean, bottom - 1 - by, boxH)
            val rowBase = srcRow * info.width
            val outBase = y * outWidth
            for (x in x0 until x1) {
                var u = x + 0.5f - footX
                if (flip) u = -u
                val srcX = floor(u / sx).toInt() + anchor - shift
                if (srcX < info.left || srcX >= info.right) continue
                val c = src[rowBase + srcX]
                if (c ushr 24 != 0) out[outBase + x] = c
            }
        }
    }

    /** Sideways shift of a row [rowsAboveFeet] rows above the feet: 0 there, [lean] at the top. */
    private fun leanShift(lean: Int, rowsAboveFeet: Int, boxH: Int): Int {
        if (lean == 0) return 0
        val t = rowsAboveFeet.toFloat() / max(boxH - 1, 1)
        val s = (abs(lean) * t).roundToInt()
        return if (lean > 0) s else -s
    }

    private fun sanitizeScale(s: Float): Float = if (s.isNaN()) 1f else s.coerceIn(MIN_SCALE, MAX_SCALE)
}

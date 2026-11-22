package app.spritepal.rear.host

import app.spritepal.rear.ShellGesture
import kotlin.math.abs

/** What makes a swipe a swipe. All the shell's gesture thresholds are here. */
internal data class SwipeThresholds(
    /** The finger must travel at least this far sideways. */
    val minDistancePx: Float,
    /** ...within this long after touching down: slower is a drag, and left to the page. */
    val maxDurationMs: Long = MAX_DURATION_MS,
    /** ...and at least this many times further sideways than up or down. */
    val minHorizontalRatio: Float = MIN_HORIZONTAL_RATIO,
) {
    companion object {
        const val MIN_DISTANCE_DP = 64f
        const val MAX_DURATION_MS = 400L
        const val MIN_HORIZONTAL_RATIO = 2f

        fun forDensity(density: Float) = SwipeThresholds(minDistancePx = MIN_DISTANCE_DP * density)
    }
}

/**
 * Recognises a quick horizontal swipe across the rear display. Pure: fed coordinates and times,
 * so it is unit-tested without a device.
 *
 * A swipe only counts when it starts where the page does not claim the touch, and inside the
 * start area: the system keeps a Back band along the right edge and a strip along the bottom
 * for itself (see RearGeometry), so swipes starting there are not ours. A tap never travels far
 * enough; a slow drag runs out of time; a second finger ends the attempt.
 *
 * Directions are as seen on the rear display: [ShellGesture.SWIPE_LEFT] moves the finger left.
 */
internal class SwipeRecognizer(var thresholds: SwipeThresholds) {
    private var areaWidth = Float.MAX_VALUE
    private var areaHeight = Float.MAX_VALUE

    private var tracking = false
    private var downX = 0f
    private var downY = 0f
    private var downAtMs = 0L

    /** Swipes may start at x < width - [excludeRightPx] and y < height - [excludeBottomPx]. */
    fun setStartArea(widthPx: Int, heightPx: Int, excludeRightPx: Int, excludeBottomPx: Int) {
        areaWidth = (widthPx - excludeRightPx.coerceAtLeast(0)).toFloat()
        areaHeight = (heightPx - excludeBottomPx.coerceAtLeast(0)).toFloat()
    }

    /** The first finger touched down. [claimedByPage]: the page said the touch is its own. */
    fun down(x: Float, y: Float, timeMs: Long, claimedByPage: Boolean) {
        tracking = !claimedByPage && x < areaWidth && y < areaHeight
        downX = x
        downY = y
        downAtMs = timeMs
    }

    /** The finger moved. Returns the gesture the moment it is recognised (once per touch). */
    fun move(x: Float, y: Float, timeMs: Long): ShellGesture? {
        if (!tracking) return null
        if (timeMs - downAtMs > thresholds.maxDurationMs) {
            tracking = false // too slow: a drag
            return null
        }
        val dx = x - downX
        val dy = y - downY
        if (abs(dx) < thresholds.minDistancePx || abs(dx) < thresholds.minHorizontalRatio * abs(dy)) return null
        tracking = false
        return if (dx < 0) ShellGesture.SWIPE_LEFT else ShellGesture.SWIPE_RIGHT
    }

    /** The finger lifted at ([x], [y]): the last chance to recognise it. */
    fun up(x: Float, y: Float, timeMs: Long): ShellGesture? = move(x, y, timeMs).also { tracking = false }

    /** Cancelled, or a second finger came down: this touch is not a swipe. */
    fun abandon() {
        tracking = false
    }
}

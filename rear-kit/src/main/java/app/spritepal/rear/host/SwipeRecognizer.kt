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
    /** A touch the page claims must have travelled this far sideways when the finger lifts... */
    val claimedMinDistancePx: Float,
    /** ...which must be within this long after it touched down... */
    val claimedMaxDurationMs: Long = CLAIMED_MAX_DURATION_MS,
    /** ...and this much straighter. */
    val claimedMinHorizontalRatio: Float = CLAIMED_MIN_HORIZONTAL_RATIO,
) {
    companion object {
        const val MIN_DISTANCE_DP = 40f
        const val MAX_DURATION_MS = 500L
        const val MIN_HORIZONTAL_RATIO = 1.5f
        const val CLAIMED_MIN_DISTANCE_DP = 56f
        const val CLAIMED_MAX_DURATION_MS = 300L
        const val CLAIMED_MIN_HORIZONTAL_RATIO = 2f

        fun forDensity(density: Float) = SwipeThresholds(
            minDistancePx = MIN_DISTANCE_DP * density,
            claimedMinDistancePx = CLAIMED_MIN_DISTANCE_DP * density,
        )
    }
}

/**
 * Recognises a quick horizontal swipe across the rear display. Pure: fed coordinates and times,
 * so it is unit-tested without a device.
 *
 * A swipe only counts when it starts inside the start area: the system keeps a Back band along
 * the right edge and a strip along the bottom for itself (see RearGeometry), so swipes starting
 * there are not ours. A tap never travels far enough; a slow drag runs out of time; a second
 * finger ends the attempt.
 *
 * The thresholds are a thumb's flick on a three-inch screen, not a stroke across a phone: on the
 * owner's phone, flicks 70 to 270 ms long were all missed by the first, stricter set (64 dp, and
 * 128 dp on the creature, which at its largest fills most of the area beside the lenses).
 *
 * A touch that starts where the page claims it can still be a swipe, but it is judged only when
 * the finger lifts: a quick flick and off is a swipe; a rub goes back and forth and a
 * press-and-hold stays down, and both are long over the time by then.
 *
 * A touch the page claims exclusively (a progress bar that is scrubbed, where a quick sideways
 * drag means something) is never a swipe at all.
 *
 * Directions are as seen on the rear display: [ShellGesture.SWIPE_LEFT] moves the finger left.
 */
internal class SwipeRecognizer(var thresholds: SwipeThresholds) {
    private var areaWidth = Float.MAX_VALUE
    private var areaHeight = Float.MAX_VALUE

    private var tracking = false
    private var claimed = false
    private var downX = 0f
    private var downY = 0f
    private var downAtMs = 0L

    /** Swipes may start at x < width - [excludeRightPx] and y < height - [excludeBottomPx]. */
    fun setStartArea(widthPx: Int, heightPx: Int, excludeRightPx: Int, excludeBottomPx: Int) {
        areaWidth = (widthPx - excludeRightPx.coerceAtLeast(0)).toFloat()
        areaHeight = (heightPx - excludeBottomPx.coerceAtLeast(0)).toFloat()
    }

    /**
     * The first finger touched down. [claimedByPage]: the page said the touch is its own;
     * [exclusive]: wholly its own, not even a decisive flick is a swipe.
     */
    fun down(x: Float, y: Float, timeMs: Long, claimedByPage: Boolean, exclusive: Boolean = false) {
        tracking = !exclusive && x < areaWidth && y < areaHeight
        claimed = claimedByPage
        downX = x
        downY = y
        downAtMs = timeMs
    }

    /**
     * The finger moved. Returns the gesture the moment it is recognised (once per touch); a
     * touch the page claims is never recognised here, only in [up].
     */
    fun move(x: Float, y: Float, timeMs: Long): ShellGesture? {
        if (!tracking) return null
        val t = thresholds
        if (timeMs - downAtMs > (if (claimed) t.claimedMaxDurationMs else t.maxDurationMs)) {
            tracking = false // too slow: a drag, a rub, a hold
            return null
        }
        if (claimed) return null
        return judge(x, y, t.minDistancePx, t.minHorizontalRatio)
    }

    /** The finger lifted at ([x], [y]): the last chance to recognise it. */
    fun up(x: Float, y: Float, timeMs: Long): ShellGesture? {
        val g = move(x, y, timeMs)
        val t = thresholds
        val late = if (g == null && tracking && claimed) judge(x, y, t.claimedMinDistancePx, t.claimedMinHorizontalRatio) else null
        tracking = false
        return g ?: late
    }

    private fun judge(x: Float, y: Float, minDistance: Float, minRatio: Float): ShellGesture? {
        val dx = x - downX
        val dy = y - downY
        if (abs(dx) < minDistance || abs(dx) < minRatio * abs(dy)) return null
        tracking = false
        return if (dx < 0) ShellGesture.SWIPE_LEFT else ShellGesture.SWIPE_RIGHT
    }

    /** Cancelled, or a second finger came down: this touch is not a swipe. */
    fun abandon() {
        tracking = false
    }
}

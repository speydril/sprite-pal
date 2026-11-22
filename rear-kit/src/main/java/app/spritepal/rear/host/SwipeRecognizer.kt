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
    /** A touch the page claims must travel this many times further to count... */
    val claimedDistanceFactor: Float = CLAIMED_DISTANCE_FACTOR,
    /** ...in at most this long... */
    val claimedMaxDurationMs: Long = CLAIMED_MAX_DURATION_MS,
    /** ...and this much straighter. */
    val claimedMinHorizontalRatio: Float = CLAIMED_MIN_HORIZONTAL_RATIO,
) {
    companion object {
        const val MIN_DISTANCE_DP = 64f
        const val MAX_DURATION_MS = 400L
        const val MIN_HORIZONTAL_RATIO = 2f
        const val CLAIMED_DISTANCE_FACTOR = 2f
        const val CLAIMED_MAX_DURATION_MS = 250L
        const val CLAIMED_MIN_HORIZONTAL_RATIO = 3f

        fun forDensity(density: Float) = SwipeThresholds(minDistancePx = MIN_DISTANCE_DP * density)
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
 * A touch that starts where the page claims it can still be a swipe, but only as a decisive
 * flick: twice as far, in a quarter of a second, and straighter. Excluding claimed touches
 * outright left nowhere to swipe: on the phone a creature at its largest size fills nearly the
 * whole area beside the lenses. A rub or a press-and-hold never moves that far that fast.
 *
 * A touch the page claims exclusively (a modal panel of its own, where a quick sideways flick
 * means something there) is never a swipe at all.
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

    /** The finger moved. Returns the gesture the moment it is recognised (once per touch). */
    fun move(x: Float, y: Float, timeMs: Long): ShellGesture? {
        if (!tracking) return null
        val t = thresholds
        val maxDuration = if (claimed) t.claimedMaxDurationMs else t.maxDurationMs
        if (timeMs - downAtMs > maxDuration) {
            tracking = false // too slow: a drag
            return null
        }
        val minDistance = if (claimed) t.minDistancePx * t.claimedDistanceFactor else t.minDistancePx
        val minRatio = if (claimed) t.claimedMinHorizontalRatio else t.minHorizontalRatio
        val dx = x - downX
        val dy = y - downY
        if (abs(dx) < minDistance || abs(dx) < minRatio * abs(dy)) return null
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

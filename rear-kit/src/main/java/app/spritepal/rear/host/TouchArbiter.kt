package app.spritepal.rear.host

import app.spritepal.rear.SheetEdge
import app.spritepal.rear.ShellGesture
import kotlin.math.abs

/** What makes a pull from an edge a pull. All the sheet gesture thresholds are here. */
internal data class PullThresholds(
    /** Travel before a touch counts as moving at all (and picks an axis). */
    val slopPx: Float,
    /** A pull from the top starts in this band along the top edge. */
    val topZonePx: Float,
    /**
     * A pull up that starts on something the page claims (a figure the page draws standing in
     * the lower part, say) must travel this far up...
     */
    val claimedPullPx: Float,
    /** ...within this long, and at least [CLAIMED_RATIO] times as far up as sideways. */
    val claimedPullMaxMs: Long = CLAIMED_PULL_MAX_MS,
    /**
     * A touch that has not moved by this long after touching down is a press, not a pull: a
     * press-and-hold then drag (picking something up) stays the page's even at an edge.
     */
    val holdMs: Long = HOLD_MS,
) {
    companion object {
        const val SLOP_DP = 8f
        const val TOP_ZONE_DP = 32f
        const val CLAIMED_PULL_DP = 28f
        const val CLAIMED_PULL_MAX_MS = 300L
        const val CLAIMED_RATIO = 2f
        const val HOLD_MS = 350L
        /** Pulls up may start in the lower part of the display: below this share of its height. */
        const val BOTTOM_ZONE_FROM = 2f / 3f

        fun forDensity(density: Float) = PullThresholds(
            slopPx = SLOP_DP * density,
            topZonePx = TOP_ZONE_DP * density,
            claimedPullPx = CLAIMED_PULL_DP * density,
        )
    }
}

/** What is under a touch and on screen when it starts; gathered by the host for [TouchArbiter.down]. */
internal data class TouchContext(
    /** The edge of the sheet that is open or moving, if one is. */
    val sheet: SheetEdge? = null,
    /** That sheet is moving by itself (settling, no finger on it): a touch anywhere catches it. */
    val sheetSettling: Boolean = false,
    /** The touch is on that sheet's content. */
    val onSheet: Boolean = false,
    /** The touch is on the peek card. */
    val onPeek: Boolean = false,
    /** The edge of the sheet whose peek it is (a drag down on a top sheet's peek pulls it open). */
    val peekSheet: SheetEdge? = null,
    /** The touch is on the handle of the closed sheet at this edge. */
    val onHandle: SheetEdge? = null,
    /** Closed sheets that a pull from their edge would open now. */
    val canPull: Set<SheetEdge> = emptySet(),
    /** The page says the touch is its own ([app.spritepal.rear.RearPageInstance.claimsTouch]). */
    val pageClaims: Boolean = false,
    /** ...wholly its own ([app.spritepal.rear.RearPageInstance.claimsTouchExclusively]). */
    val pageExclusive: Boolean = false,
)

/** Who a touch belongs to. */
internal sealed interface Route {
    /** The page: it gets the events; a swipe or a pull may still take the touch away. */
    data object Page : Route
    /** The open sheet's content: it gets the events; a drag toward the edge may still take it. */
    data object Sheet : Route
    /** Beside the open sheet: a tap closes it, a drag toward its edge drags it shut. */
    data object Scrim : Route
    /** The peek card: a tap opens its sheet, a drag up puts it away, a drag down pulls its sheet open. */
    data object Peek : Route
    /** A closed sheet's handle: a tap opens, a drag away from the edge pulls it open. */
    data class Handle(val edge: SheetEdge) : Route
    /** The host moves the sheet at [edge] with the finger. */
    data class DragSheet(val edge: SheetEdge) : Route
    /** The host moves the peek card with the finger. */
    data object DragPeek : Route
    /** Nobody: the rest of the touch is dropped (after a shell swipe). */
    data object Nobody : Route
}

/** What the host must do after an event, besides passing it on to whoever has the touch. */
internal sealed interface Outcome {
    /**
     * The touch is taken from whoever had it (the page or the content gets ACTION_CANCEL) and is
     * [route] from now on. A drag counts from [anchorY] (where the finger was when the sheet was
     * where it is now), so the sheet sits exactly under the finger: no jump, no dead zone.
     */
    data class Take(val route: Route, val anchorY: Float) : Outcome

    /** A shell swipe: the touch is taken from the page and the gesture's action runs. */
    data class Swipe(val gesture: ShellGesture) : Outcome

    /** The finger lifted without travelling: a tap on [route]. */
    data class Tap(val route: Route) : Outcome
}

/**
 * Decides who each touch on the rear display belongs to: the page, a shell swipe, a pull that
 * opens a sheet, the open sheet's content, a drag that shuts it, the peek card or a handle.
 * Pure: fed coordinates and times, so every rule is unit-tested without a device.
 *
 * Where a touch can start:
 *  - nothing a pull or a swipe is: in the system's Back band (the right edge) or its strip along
 *    the bottom (touches starting there never reach the app on the phone anyway);
 *  - pulls only right of the lens column;
 *  - a pull down from the top: in [PullThresholds.topZonePx] along the top edge, once the
 *    finger has moved [PullThresholds.slopPx] more down than sideways, unless it was held still
 *    first ([PullThresholds.holdMs]: a press-and-hold is the page's);
 *  - a pull up: in the lower part ([PullThresholds.BOTTOM_ZONE_FROM]) above the system strip;
 *    on something the page claims (what it draws often stands there) only a quick, decisive one;
 *  - a shell swipe: as [SwipeRecognizer] says, from page touches only. Never from a sheet, the
 *    space beside it, the peek or a handle: nothing on glass opens the camera.
 *
 * While a sheet is open the page gets nothing. The first axis the finger moves along decides a
 * touch on the content: sideways stays the content's (a row swiped away, a scrub); toward the
 * edge, the content scrolls while it can, then the sheet follows the finger shut.
 */
internal class TouchArbiter(var pulls: PullThresholds, swipes: SwipeThresholds) {
    private val swipe = SwipeRecognizer(swipes)

    private var width = Float.MAX_VALUE
    private var height = Float.MAX_VALUE
    private var lensRight = 0f
    private var backBand = 0f
    private var bottomStrip = 0f

    var route: Route = Route.Nobody
        private set

    private var downX = 0f
    private var downY = 0f
    private var downAt = 0L
    private var moved = false
    private var movedAt = 0L
    private var axisLocked = false
    private var horizontal = false

    // Page touches: which pulls this touch may still become.
    private var topPull = false
    private var bottomPull = false
    private var claimed = false

    // Content touches: the open sheet's edge and where the content last scrolled.
    private var sheetEdge: SheetEdge? = null
    private var peekEdge: SheetEdge? = null
    private var scrollAnchorY = 0f
    private var contentScrolled = false

    /**
     * The edges whose sheet this touch might still pull open (while it is a page touch), so the
     * host can get the sheet ready before the finger has moved far enough to tell.
     */
    val pullCandidates: Set<SheetEdge>
        get() = if (route != Route.Page) emptySet() else buildSet {
            if (topPull) add(SheetEdge.TOP)
            if (bottomPull) add(SheetEdge.BOTTOM)
        }

    var swipeThresholds: SwipeThresholds
        get() = swipe.thresholds
        set(v) {
            swipe.thresholds = v
        }

    /** The display in view pixels and the strips the system keeps (0 for none). */
    fun setArea(widthPx: Int, heightPx: Int, lensRightPx: Int, backBandPx: Int, bottomStripPx: Int) {
        width = widthPx.toFloat()
        height = heightPx.toFloat()
        lensRight = lensRightPx.coerceAtLeast(0).toFloat()
        backBand = backBandPx.coerceAtLeast(0).toFloat()
        bottomStrip = bottomStripPx.coerceAtLeast(0).toFloat()
        swipe.setStartArea(widthPx, heightPx, backBandPx, bottomStripPx)
    }

    /** The first finger touched down. Returns who has the touch from now on. */
    fun down(x: Float, y: Float, timeMs: Long, ctx: TouchContext): Route {
        downX = x
        downY = y
        downAt = timeMs
        moved = false
        axisLocked = false
        horizontal = false
        topPull = false
        bottomPull = false
        claimed = ctx.pageClaims
        sheetEdge = ctx.sheet
        peekEdge = ctx.peekSheet
        scrollAnchorY = y
        contentScrolled = false
        swipe.abandon()
        route = when {
            ctx.sheet != null && ctx.sheetSettling -> Route.DragSheet(ctx.sheet)
            ctx.sheet != null -> if (ctx.onSheet) Route.Sheet else Route.Scrim
            ctx.onPeek -> Route.Peek
            ctx.onHandle != null -> Route.Handle(ctx.onHandle)
            else -> {
                val inColumn = x >= lensRight && x < width - backBand && y < height - bottomStrip
                val free = inColumn && !ctx.pageExclusive
                topPull = free && SheetEdge.TOP in ctx.canPull && y < pulls.topZonePx
                bottomPull = free && SheetEdge.BOTTOM in ctx.canPull && y >= height * PullThresholds.BOTTOM_ZONE_FROM
                swipe.down(x, y, timeMs, claimedByPage = ctx.pageClaims || ctx.pageExclusive, exclusive = ctx.pageExclusive)
                Route.Page
            }
        }
        return route
    }

    /**
     * The finger moved. [canScrollTowardEdge]: what the open sheet's content says now (only
     * asked about for content touches). Returns what the host must do, if anything.
     */
    fun move(x: Float, y: Float, timeMs: Long, canScrollTowardEdge: Boolean = false): Outcome? {
        val dx = x - downX
        val dy = y - downY
        if (!moved && (abs(dx) >= pulls.slopPx || abs(dy) >= pulls.slopPx)) {
            moved = true
            movedAt = timeMs
        }
        if (moved && !axisLocked) {
            axisLocked = true
            horizontal = abs(dx) > abs(dy)
        }
        return when (val r = route) {
            Route.Page -> pageMove(x, y, dx, dy, timeMs)
            Route.Sheet -> contentMove(y, dy, canScrollTowardEdge)
            Route.Scrim -> towardEdge(dy).takeIf { moved && !horizontal && it > 0f }
                ?.let { take(Route.DragSheet(sheetEdge!!), downY) }
            Route.Peek -> if (moved && !horizontal) {
                when {
                    dy < 0f -> take(Route.DragPeek, downY)
                    peekEdge == SheetEdge.TOP -> take(Route.DragSheet(SheetEdge.TOP), downY)
                    else -> null
                }
            } else null
            is Route.Handle -> if (moved && !horizontal && opening(r.edge, dy) > 0f) take(Route.DragSheet(r.edge), downY) else null
            is Route.DragSheet, Route.DragPeek, Route.Nobody -> null
        }
    }

    /** The finger lifted at ([x], [y]). */
    fun up(x: Float, y: Float, timeMs: Long, canScrollTowardEdge: Boolean = false): Outcome? {
        val o = move(x, y, timeMs, canScrollTowardEdge)
        if (o != null) return o
        return when (route) {
            Route.Scrim, Route.Peek, is Route.Handle -> if (!moved) Outcome.Tap(route) else null
            else -> null
        }.also { swipe.abandon() }
    }

    /** Cancelled, or a second finger: no pull or swipe from this touch any more. */
    fun abandon() {
        swipe.abandon()
        topPull = false
        bottomPull = false
    }

    private fun pageMove(x: Float, y: Float, dx: Float, dy: Float, timeMs: Long): Outcome? {
        val heldFirst = if (moved) movedAt - downAt > pulls.holdMs else timeMs - downAt > pulls.holdMs
        if ((moved && horizontal) || heldFirst) {
            // Sideways first, or pressed and held (picking something up): the page's, whatever follows.
            topPull = false
            bottomPull = false
        }
        if (topPull && moved && dy >= pulls.slopPx && dy >= abs(dx)) return take(Route.DragSheet(SheetEdge.TOP), downY)
        if (bottomPull && moved) {
            val up = -dy
            val ok = if (!claimed) up >= pulls.slopPx && up >= abs(dx)
            else up >= pulls.claimedPullPx && up >= PullThresholds.CLAIMED_RATIO * abs(dx) && timeMs - downAt <= pulls.claimedPullMaxMs
            if (ok) return take(Route.DragSheet(SheetEdge.BOTTOM), downY)
            if (claimed && timeMs - downAt > pulls.claimedPullMaxMs) bottomPull = false
        }
        val g = swipe.move(x, y, timeMs) ?: return null
        route = Route.Nobody
        return Outcome.Swipe(g)
    }

    private fun contentMove(y: Float, dy: Float, canScroll: Boolean): Outcome? {
        if (!moved || horizontal) return null
        val edge = sheetEdge ?: return null
        if (canScroll) {
            // The content scrolls this way itself; a hand-over counts from where it stopped.
            scrollAnchorY = y
            contentScrolled = true
            return null
        }
        return when {
            // Already toward the edge with nothing to scroll: the drag counts from the touch-down.
            !contentScrolled -> if (towardEdge(dy) >= pulls.slopPx) take(Route.DragSheet(edge), downY) else null
            // The content scrolled to its end under the finger: the sheet takes over from there.
            towardEdge(y - scrollAnchorY) > 0f -> take(Route.DragSheet(edge), scrollAnchorY)
            else -> {
                scrollAnchorY = if (towardEdge(y - scrollAnchorY) < 0f) y else scrollAnchorY
                null
            }
        }
    }

    /** How far [dy] moves toward the open sheet's edge (positive) or away from it. */
    private fun towardEdge(dy: Float): Float = when (sheetEdge) {
        SheetEdge.TOP -> -dy
        SheetEdge.BOTTOM -> dy
        null -> 0f
    }

    /** How far [dy] moves away from [edge], i.e. opens a sheet there. */
    private fun opening(edge: SheetEdge, dy: Float): Float = if (edge == SheetEdge.TOP) dy else -dy

    private fun take(to: Route, anchorY: Float): Outcome {
        route = to
        swipe.abandon()
        return Outcome.Take(to, anchorY)
    }
}

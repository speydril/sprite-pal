package app.spritepal.rear.host

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import app.spritepal.rear.RearGeometry
import app.spritepal.rear.RearGlass
import app.spritepal.rear.ShellGesture

/**
 * The root of the rear display: the page that is showing (in a [PageFrame], see [PageDeck]) and, over it, the sheet layer's
 * views (sheets, the peek card), which [SheetLayer] adds and removes as they show.
 *
 * Every touch passes through here first and [TouchArbiter] decides whose it is: the page's (a
 * shell swipe or a pull from an edge may still take it, the page then gets ACTION_CANCEL), the
 * open sheet's content (a drag toward its edge may still take it), or the host's own (dragging a
 * sheet or the peek, a tap beside a sheet). Events go only to whoever has the touch, in that
 * view's own coordinates, as one consistent stream ending in UP or CANCEL.
 */
@SuppressLint("ViewConstructor")
internal class ShellGestureLayout(
    context: Context,
    private val claims: (x: Float, y: Float) -> Boolean,
    private val claimsExclusively: (x: Float, y: Float) -> Boolean,
    /** Returns true when the gesture ran an action (then the page slides out of the way). */
    private val onGesture: (ShellGesture) -> Boolean,
) : FrameLayout(context) {

    val page = PageFrame(context)

    /** Set once by the activity, right after construction. */
    lateinit var sheets: SheetLayer

    var geometry: RearGeometry? = null
        private set

    val density: Float get() = resources.displayMetrics.density

    var glassMetrics: RearGlass.Metrics = RearGlass.of(null, 0, density)
        private set

    private val arbiter = TouchArbiter(PullThresholds.forDensity(density), SwipeThresholds.forDensity(density))
    private val velocity = VelocityEstimator()
    private var pointerId = INVALID_POINTER
    /** Who gets the events of the touch in progress; null: nobody (the host has it, or no one). */
    private var target: View? = null

    // Where and how the touch in progress began, for the note about a flick that was not a swipe.
    private var downX = 0f
    private var downY = 0f
    private var downAt = 0L
    private var downClaim = ""

    /** The page view that is showing, or sliding in. */
    private var shown: View? = null

    /** One page sliding in over another; [replaced] runs once the old one is out of sight. */
    private class Transition(val incoming: View, val outgoing: View, val replaced: (View) -> Unit)

    private var transition: Transition? = null

    /** -1 or +1 while the page is slid out to the left or right; 0 while it is in place. */
    private var slidOut = 0
    private val slideBack = Runnable { slideIn() }

    init {
        setBackgroundColor(Color.BLACK)
        addView(page, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    // ================================================================ page and overlays

    /**
     * Shows [view] full-size as the page, at once. The view it replaces, if any, is handed to
     * [replaced], which decides what becomes of it (removed from [page], or kept there hidden).
     */
    fun show(view: View, replaced: (View) -> Unit) {
        finishTransition()
        endSlideOut()
        val old = shown
        place(view)
        shown = view
        if (old != null && old !== view) replaced(old)
    }

    /**
     * Shows [view] as the page by sliding it in, from the right or the left, while the page it
     * replaces slides out the other way; [replaced] gets that one once it is out of sight.
     */
    fun slideTo(view: View, fromRight: Boolean, replaced: (View) -> Unit) {
        finishTransition()
        endSlideOut()
        val old = shown
        if (old == null || old === view || width <= 0) {
            show(view, replaced)
            return
        }
        place(view)
        shown = view
        val side = if (fromRight) 1f else -1f
        view.translationX = side * width
        // Whatever the new page needs to build happens now, not in the slide's first frame.
        layoutNow()
        val t = Transition(view, old, replaced)
        transition = t
        old.animate().translationX(-side * width).setDuration(PAGE_MS).setInterpolator(DecelerateInterpolator(1.6f)).start()
        view.animate().translationX(0f).setDuration(PAGE_MS).setInterpolator(DecelerateInterpolator(1.6f))
            .withEndAction { if (transition === t) finishTransition() }
            .start()
    }

    private fun place(view: View) {
        view.animate().cancel()
        if (view.parent !== page) {
            (view.parent as? ViewGroup)?.removeView(view)
            page.addView(view, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
        view.translationX = 0f
        view.visibility = VISIBLE
    }

    private fun finishTransition() {
        val t = transition ?: return
        transition = null
        t.incoming.animate().cancel()
        t.outgoing.animate().cancel()
        t.incoming.translationX = 0f
        t.outgoing.translationX = 0f
        t.replaced(t.outgoing)
    }

    /** The page is back in place at once, if an action's swipe had slid it out. */
    private fun endSlideOut() {
        removeCallbacks(slideBack)
        if (slidOut == 0) return
        slidOut = 0
        shown?.let {
            it.animate().cancel()
            it.translationX = 0f
        }
    }

    /** Adds an overlay view: right above [above], else on top. */
    fun addOverlay(view: View, params: ViewGroup.LayoutParams, above: View?) {
        val i = if (above == null) -1 else indexOfChild(above) + 1
        addView(view, i, params)
    }

    fun removeOverlay(view: View) {
        if (view === target) target = null
        removeView(view)
    }

    /** Measures and lays out now, so a view just added knows its size before the next frame. */
    fun layoutNow() {
        if (width <= 0 || height <= 0) return
        measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
        layout(left, top, right, bottom)
    }

    /** The rear display's reserved strips; null on the main display, where there are none. */
    fun setGeometry(geometry: RearGeometry?) {
        this.geometry = geometry
        updateArea()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // Moving to another display changes size and density together.
        arbiter.pulls = PullThresholds.forDensity(density)
        arbiter.swipeThresholds = SwipeThresholds.forDensity(density)
        updateArea()
    }

    private fun updateArea() {
        val g = geometry
        arbiter.setArea(width, height, g?.lensRightPx ?: 0, g?.backBandPx ?: 0, g?.bottomStripPx ?: 0)
        glassMetrics = RearGlass.of(g, width, density)
        if (::sheets.isInitialized) sheets.relayout()
    }

    // ================================================================ touch routing

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!::sheets.isInitialized) return super.dispatchTouchEvent(ev)
        val action = ev.actionMasked
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_UP) sheets.onTouchActivity()
        try {
            when (action) {
                MotionEvent.ACTION_DOWN -> onDown(ev)
                MotionEvent.ACTION_MOVE -> onMove(ev)
                MotionEvent.ACTION_UP -> onUp(ev)
                MotionEvent.ACTION_CANCEL -> onCancel(ev)
                else -> {
                    // A second finger: no pull or swipe from this touch; whoever has it keeps it.
                    arbiter.abandon()
                    if (action == MotionEvent.ACTION_POINTER_UP && ev.getPointerId(ev.actionIndex) == pointerId) releaseDrag()
                    target?.let { deliver(it, ev) }
                }
            }
        } catch (t: Throwable) {
            if (t is VirtualMachineError) throw t
            Log.w(TAG, "touch routing failed", t)
        }
        return true
    }

    private fun onDown(ev: MotionEvent) {
        val x = ev.x
        val y = ev.y
        pointerId = ev.getPointerId(0)
        velocity.clear()
        velocity.add(ev.eventTime, y)
        target = null
        val active = sheets.active
        val ctx = if (active != null) {
            TouchContext(
                sheet = active.sheet.edge,
                sheetSettling = active.phase == SheetLayer.Phase.SETTLING,
                onSheet = sheets.onActiveContent(x, y),
            )
        } else {
            val peek = sheets.peek
            val onPeek = peek.hits(x, y)
            val onPage = !onPeek
            TouchContext(
                onPeek = onPeek,
                peekSheet = peek.owner?.sheet?.edge,
                canPull = if (onPage) sheets.pullable() else emptySet(),
                pageClaims = onPage && claims(x, y),
                pageExclusive = onPage && claimsExclusively(x, y),
            )
        }
        downX = x
        downY = y
        downAt = ev.eventTime
        downClaim = when {
            ctx.pageExclusive -> "exclusively claimed"
            ctx.pageClaims -> "claimed"
            else -> "free"
        }
        val route = arbiter.down(x, y, ev.eventTime, ctx)
        // A touch that may become a pull: build the sheet now, while the finger travels the slop.
        arbiter.pullCandidates.forEach { sheets.slotAt(it)?.prepare() }
        if (route == Route.Peek) sheets.peek.owner?.prepare()
        when (route) {
            Route.Page -> deliverTo(page, ev)
            Route.Sheet -> active?.view?.let { deliverTo(it, ev) }
            Route.Peek -> sheets.peek.hold()
            is Route.DragSheet -> if (active?.beginDrag(y) != true) arbiter.abandon()
            Route.Scrim, Route.DragPeek, Route.Nobody -> Unit
        }
    }

    private fun onMove(ev: MotionEvent) {
        val i = ev.findPointerIndex(pointerId)
        if (i < 0) return
        val x = ev.getX(i)
        val y = ev.getY(i)
        // Every sample, batched ones included: after a slow frame they are all that tells the speed.
        for (h in 0 until ev.historySize) velocity.add(ev.getHistoricalEventTime(h), ev.getHistoricalY(i, h))
        velocity.add(ev.eventTime, y)
        arbiter.move(x, y, ev.eventTime, canScrollTowardEdge())?.let { outcome(it) }
        follow(ev, y)
    }

    private fun onUp(ev: MotionEvent) {
        val i = ev.actionIndex
        val x = ev.getX(i)
        val y = ev.getY(i)
        velocity.add(ev.eventTime, y)
        val wasPeek = arbiter.route == Route.Peek
        val wasPage = arbiter.route == Route.Page
        val result = arbiter.up(x, y, ev.eventTime, canScrollTowardEdge())
        result?.let { outcome(it) }
        if (wasPage && result == null) noteMissedFlick(x, y, ev.eventTime)
        when (val r = arbiter.route) {
            is Route.DragSheet -> sheets.slotAt(r.edge)?.let { s ->
                s.dragTo(y)
                s.release(velocity.perSecond())
            }
            Route.DragPeek -> sheets.peek.release(velocity.perSecond())
            else -> target?.let { deliver(it, ev) }
        }
        if (wasPeek && arbiter.route == Route.Peek) sheets.peek.unhold()
        target = null
        pointerId = INVALID_POINTER
        sheets.discardPrepared()
    }

    /**
     * A sideways movement on the page that was not taken for a swipe: one line in the log, with
     * its measure, so the thresholds can be set from what a real thumb does.
     */
    private fun noteMissedFlick(x: Float, y: Float, timeMs: Long) {
        val dx = (x - downX) / density
        val dy = (y - downY) / density
        if (kotlin.math.abs(dx) < MISSED_FLICK_NOTE_DP) return
        Log.i(TAG, "no swipe: ${dx.toInt()} dp sideways, ${dy.toInt()} dp down, ${timeMs - downAt} ms, touch $downClaim")
    }

    /**
     * The finger that was dragging a sheet or the peek lifted while another is still down: the
     * drag ends here, where that finger was, and the other finger moves nothing.
     */
    private fun releaseDrag() {
        when (val r = arbiter.route) {
            is Route.DragSheet -> sheets.slotAt(r.edge)?.release(velocity.perSecond())
            Route.DragPeek -> sheets.peek.release(velocity.perSecond())
            else -> return
        }
        arbiter.drop()
        sheets.discardPrepared()
    }

    private fun onCancel(ev: MotionEvent) {
        when (val r = arbiter.route) {
            is Route.DragSheet -> sheets.slotAt(r.edge)?.release(0f)
            Route.DragPeek -> sheets.peek.release(0f)
            Route.Peek -> sheets.peek.unhold()
            else -> target?.let { deliver(it, ev) }
        }
        arbiter.abandon()
        target = null
        pointerId = INVALID_POINTER
        sheets.discardPrepared()
    }

    /** The rest of a touch goes where it now belongs. */
    private fun follow(ev: MotionEvent, y: Float) {
        when (val r = arbiter.route) {
            is Route.DragSheet -> sheets.slotAt(r.edge)?.dragTo(y)
            Route.DragPeek -> sheets.peek.dragTo(y)
            else -> target?.let { deliver(it, ev) }
        }
    }

    private fun outcome(o: Outcome) {
        when (o) {
            is Outcome.Take -> {
                cancelTarget()
                when (val r = o.route) {
                    is Route.DragSheet -> {
                        val slot = sheets.slotAt(r.edge)
                        if (sheets.peek.visible && slot != null && slot === sheets.peek.owner) sheets.peek.leave(fast = true)
                        if (slot?.beginDrag(o.anchorY) != true) arbiter.abandon()
                    }
                    Route.DragPeek -> sheets.peek.beginDrag(o.anchorY)
                    else -> Unit
                }
            }
            is Outcome.Swipe -> {
                cancelTarget()
                if (onGesture(o.gesture)) slideOut(o.gesture)
            }
            is Outcome.Tap -> when (o.route) {
                Route.Scrim -> sheets.active?.close()
                Route.Peek -> sheets.peek.openOwner()?.open()
                else -> Unit
            }
        }
    }

    private fun canScrollTowardEdge(): Boolean {
        if (arbiter.route != Route.Sheet) return false
        val s = sheets.active ?: return false
        return runCatching { s.instance.canScrollTowardEdge() }.getOrDefault(false)
    }

    /** Takes the touch away from whoever had it. */
    private fun cancelTarget() {
        val t = target ?: return
        target = null
        val cancel = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
        try {
            t.dispatchTouchEvent(cancel)
        } finally {
            cancel.recycle()
        }
    }

    private fun deliverTo(view: View, ev: MotionEvent) {
        target = view
        deliver(view, ev)
    }

    /** [ev] in [view]'s own coordinates; returns what the view said. */
    private fun deliver(view: View, ev: MotionEvent): Boolean {
        var dx = 0f
        var dy = 0f
        var v: View? = view
        while (v != null && v !== this) {
            dx += v.left + v.translationX
            dy += v.top + v.translationY
            v = v.parent as? View
        }
        val e = MotionEvent.obtain(ev)
        return try {
            e.offsetLocation(-dx, -dy)
            view.dispatchTouchEvent(e)
        } finally {
            e.recycle()
        }
    }

    // ================================================================ the page making way for an action

    /**
     * The page follows the finger off the screen, so whatever the action brings up (a camera)
     * appears from the side the swipe uncovered. It comes back the same way when this window is
     * in front again, or by itself after [RETURN_AFTER_MS] if nothing took its place.
     */
    private fun slideOut(gesture: ShellGesture) {
        finishTransition()
        val p = shown ?: return
        slidOut = if (gesture == ShellGesture.SWIPE_LEFT) -1 else 1
        removeCallbacks(slideBack)
        p.animate().cancel()
        p.animate().translationX(slidOut * width.toFloat()).setDuration(SLIDE_MS)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction { postDelayed(slideBack, RETURN_AFTER_MS) }
            .start()
    }

    private fun slideIn() {
        removeCallbacks(slideBack)
        if (slidOut == 0) return
        slidOut = 0
        val p = shown ?: return
        p.animate().cancel()
        p.animate().translationX(0f).setDuration(SLIDE_MS).setInterpolator(DecelerateInterpolator()).start()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        // Something came up over the panel: stay out of the way until it leaves.
        if (hasWindowFocus) slideIn() else removeCallbacks(slideBack)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(slideBack)
        super.onDetachedFromWindow()
    }

    private companion object {
        const val TAG = "SpritePal/Rear"
        const val INVALID_POINTER = -1
        const val MISSED_FLICK_NOTE_DP = 20f
        const val SLIDE_MS = 180L
        /** One page of the deck taking another's place. */
        const val PAGE_MS = 260L
        /** How long the page stays away when nothing came up in its place. */
        const val RETURN_AFTER_MS = 1200L
    }
}

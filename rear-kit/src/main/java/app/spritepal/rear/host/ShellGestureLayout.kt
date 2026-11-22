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
 * The root of the rear display: the page (in a [PageFrame]) and, over it, the sheet layer's
 * views (handles, sheets, the peek card), which [SheetLayer] adds and removes as they show.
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
    /** Returns true when the gesture set something off (then the page slides out of the way). */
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
    val touchSlopPx: Float get() = arbiter.pulls.slopPx

    private val velocity = VelocityEstimator()
    private var pointerId = INVALID_POINTER
    /** Who gets the events of the touch in progress; null: nobody (the host has it, or no one). */
    private var target: View? = null

    /** -1 or +1 while the page is slid out to the left or right; 0 while it is in place. */
    private var slidOut = 0
    private val slideBack = Runnable { slideIn() }

    init {
        setBackgroundColor(Color.BLACK)
        addView(page, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    // ================================================================ page and overlays

    /** Shows [view] full-size as the page, replacing whatever page was there. */
    fun show(view: View) {
        removeCallbacks(slideBack)
        slidOut = 0
        page.removeAllViews()
        page.addView(view, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    /** Adds an overlay view: right above [above] (handles sit just over the page), else on top. */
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
            val handle = if (onPeek) null else sheets.handleAt(x, y)
            val onPage = !onPeek && handle == null
            TouchContext(
                onPeek = onPeek,
                peekSheet = peek.owner?.sheet?.edge,
                onHandle = handle?.sheet?.edge,
                canPull = if (onPage) sheets.pullable() else emptySet(),
                pageClaims = onPage && claims(x, y),
                pageExclusive = onPage && claimsExclusively(x, y),
            )
        }
        val route = arbiter.down(x, y, ev.eventTime, ctx)
        // A touch that may become a pull: build the sheet now, while the finger travels the slop.
        arbiter.pullCandidates.forEach { sheets.slotAt(it)?.prepare() }
        when (route) {
            Route.Peek -> sheets.peek.owner?.prepare()
            is Route.Handle -> sheets.slotAt(route.edge)?.prepare()
            else -> Unit
        }
        when (route) {
            Route.Page -> deliverTo(page, ev)
            Route.Sheet -> active?.view?.let { deliverTo(it, ev) }
            is Route.Handle -> {
                // The handle's content takes what it handles (a play button); a tap elsewhere opens.
                val h = sheets.slotAt(route.edge)?.handleView
                if (h != null && deliver(h, ev)) target = h
            }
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
        arbiter.up(x, y, ev.eventTime, canScrollTowardEdge())?.let { outcome(it) }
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
            is Outcome.Tap -> when (val r = o.route) {
                Route.Scrim -> sheets.active?.close()
                Route.Peek -> sheets.peek.openOwner()?.open()
                is Route.Handle -> if (target == null) sheets.slotAt(r.edge)?.open()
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
        val p = page.getChildAt(0) ?: return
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
        val p = page.getChildAt(0) ?: return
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
        const val SLIDE_MS = 180L
        /** How long the page stays away when nothing came up in its place. */
        const val RETURN_AFTER_MS = 1200L
    }
}

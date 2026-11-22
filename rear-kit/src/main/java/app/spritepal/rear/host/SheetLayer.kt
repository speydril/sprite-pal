package app.spritepal.rear.host

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import app.spritepal.rear.RearGeometry
import app.spritepal.rear.RearGlass
import app.spritepal.rear.RearHost
import app.spritepal.rear.RearSheet
import app.spritepal.rear.RearSheetHost
import app.spritepal.rear.RearSheetInstance
import app.spritepal.rear.RearSignals
import app.spritepal.rear.SheetEdge
import kotlin.math.max
import kotlin.math.min

/**
 * The sheets, their handles and the peek card over the page: their state, their motion and their
 * views, which exist only while shown. [ShellGestureLayout] owns the views' parent and routes
 * touches here; nothing in this class runs while everything is closed and hidden (no frame
 * callback, no timer, no view).
 *
 * At most one sheet is open or moving at a time. While one is, the page is covered: frosted with
 * the sheet's progress, told so ([Listener.onCovered]), and the handles and the peek step aside.
 */
internal class SheetLayer(
    private val root: ShellGestureLayout,
    private val base: RearHost,
    private val listener: Listener,
) {
    interface Listener {
        /** A sheet started to cover the page, or none does any more. */
        fun onCovered(covered: Boolean)
    }

    enum class Phase { CLOSED, DRAGGING, SETTLING, OPEN }

    private val slots = ArrayList<Slot>(2)
    private val handler = Handler(Looper.getMainLooper())
    private val choreographer: Choreographer by lazy { Choreographer.getInstance() }
    private var ticking = false
    private var lastFrameNanos = 0L
    private val frame = Choreographer.FrameCallback { onFrame(it) }
    private val autoClose = Runnable { closeAll(animated = true) }
    private var backRegistered = false
    private val back = OnBackInvokedCallback { closeAll(animated = true) }
    private var covered = false

    /** The display is dimmed: nothing peeks, open sheets close. */
    var dimmed = false
        set(v) {
            if (v == field) return
            field = v
            if (v) {
                closeAll(animated = true)
                peek.leave(fast = true)
            }
        }

    /** The activity is started on a lit display; false: everything goes at once, without animating. */
    var showing = true
        set(v) {
            if (v == field) return
            field = v
            if (!v) {
                closeAll(animated = false)
                peek.remove()
            }
            updateHandles()
        }

    val peek = Peek()

    private val metrics: RearGlass.Metrics get() = root.glassMetrics

    // ================================================================ set-up

    fun install(sheets: List<RearSheet>) {
        for (sheet in sheets) {
            val slot = Slot(sheet)
            val instance = runCatching { sheet.create(slot) }
                .onFailure { Log.e(TAG, "sheet ${sheet.id} could not be created", it) }
                .getOrNull() ?: continue
            slot.instance = instance
            slots += slot
        }
    }

    fun destroy() {
        closeAll(animated = false)
        peek.remove()
        slots.forEach { s ->
            s.removeHandle()
            runCatching { s.instance.onDestroy() }
        }
        slots.clear()
        handler.removeCallbacksAndMessages(null)
        stopTicking()
        unregisterBack()
    }

    fun onSignals(s: RearSignals) = slots.forEach { slot -> guarded(slot, "signals") { slot.instance.onSignals(s) } }

    fun onGeometry(g: RearGeometry?) {
        slots.forEach { slot -> guarded(slot, "geometry") { slot.instance.onGeometry(g) } }
        relayout()
    }

    /** The free column or the strips changed: put everything where it now belongs. */
    fun relayout() {
        slots.forEach { s ->
            s.view?.let { it.layoutParams = sheetParams(s.sheet.edge) }
            s.handleFrame?.let { it.layoutParams = handleParams(s.sheet.edge); it.blurPx = metrics.blurPx }
        }
        peek.relayout()
    }

    /** Any touch: an open sheet stays another [RearSheet.AUTO_CLOSE_MS]. */
    fun onTouchActivity() {
        if (active == null) return
        handler.removeCallbacks(autoClose)
        handler.postDelayed(autoClose, RearSheet.AUTO_CLOSE_MS)
    }

    // ================================================================ queries for touch routing

    /** The sheet open or moving, if any. */
    val active: Slot? get() = slots.firstOrNull { it.phase != Phase.CLOSED }

    fun slotAt(edge: SheetEdge): Slot? = slots.firstOrNull { it.sheet.edge == edge }

    /** Closed sheets a pull would open now. */
    fun pullable(): Set<SheetEdge> =
        if (active != null) emptySet()
        else slots.filter { s -> guarded(s, "canOpen") { s.instance.canOpen } == true }.mapTo(HashSet()) { it.sheet.edge }

    /** The closed sheet whose handle is at ([x], [y]), with a little room around it. */
    fun handleAt(x: Float, y: Float): Slot? {
        if (active != null) return null
        val slop = root.touchSlopPx
        return slots.firstOrNull { s ->
            val f = s.handleFrame ?: return@firstOrNull false
            f.alpha > 0.5f && hits(f, x, y, slop)
        }
    }

    /** Whether ([x], [y]) is on the active sheet's content. */
    fun onActiveContent(x: Float, y: Float): Boolean = active?.view?.let { hits(it, x, y, 0f) } == true

    // ================================================================ the frame loop (only while something moves)

    private fun ensureTicking() {
        if (ticking) return
        ticking = true
        lastFrameNanos = 0L
        choreographer.postFrameCallback(frame)
    }

    private fun stopTicking() {
        if (!ticking) return
        ticking = false
        choreographer.removeFrameCallback(frame)
    }

    private fun onFrame(nanos: Long) {
        if (!ticking) return
        val dt = if (lastFrameNanos == 0L) 1f / 60f else ((nanos - lastFrameNanos) / 1e9f)
        lastFrameNanos = nanos
        var moving = false
        for (s in slots) if (s.phase == Phase.SETTLING) moving = s.stepSpring(dt) || moving
        moving = peek.step(dt) || moving
        if (moving) choreographer.postFrameCallback(frame) else ticking = false
    }

    // ================================================================ covering, Back, auto-close

    private fun updateCovered() {
        val now = active != null
        if (now != covered) {
            covered = now
            listener.onCovered(now)
            if (now) {
                registerBack()
                onTouchActivity()
                peek.leave(fast = true)
            } else {
                unregisterBack()
                handler.removeCallbacks(autoClose)
                root.page.setCover(0f, metrics.blurPx)
            }
            updateHandles()
        }
    }

    private fun registerBack() {
        if (backRegistered) return
        val d = root.findOnBackInvokedDispatcher() ?: return
        d.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, back)
        backRegistered = true
    }

    private fun unregisterBack() {
        if (!backRegistered) return
        backRegistered = false
        runCatching { root.findOnBackInvokedDispatcher()?.unregisterOnBackInvokedCallback(back) }
    }

    /** Back (also as a key): closes the open sheet. True when there was one. */
    fun onBack(): Boolean {
        if (active == null) return false
        closeAll(animated = true)
        return true
    }

    fun closeAll(animated: Boolean) {
        for (s in slots) if (s.phase != Phase.CLOSED) {
            if (animated) s.settle(0f, 0f) else s.finishClose()
        }
    }

    private fun updateHandles() = slots.forEach { it.updateHandle() }

    /** The touch ended: views built in case it became a pull, and not used, go again. */
    fun discardPrepared() = slots.forEach { it.discardPrepared() }

    // ================================================================ layout

    private fun sheetParams(edge: SheetEdge): FrameLayout.LayoutParams {
        val m = metrics
        return FrameLayout.LayoutParams(m.columnWidthPx, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.LEFT or if (edge == SheetEdge.TOP) Gravity.TOP else Gravity.BOTTOM
            leftMargin = m.columnLeftPx
            topMargin = m.gutterPx
            bottomMargin = m.gutterPx
        }
    }

    private fun handleParams(edge: SheetEdge): FrameLayout.LayoutParams {
        val m = metrics
        val strip = root.geometry?.bottomStripPx ?: 0
        return FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.RIGHT or if (edge == SheetEdge.TOP) Gravity.TOP else Gravity.BOTTOM
            rightMargin = root.width - m.columnRightPx
            topMargin = m.gutterPx
            // Above the strip the system keeps: touches starting there never reach the app.
            bottomMargin = strip + m.gutterPx
        }
    }

    private fun hits(v: View, x: Float, y: Float, slop: Float): Boolean {
        val l = v.left + v.translationX
        val t = v.top + v.translationY
        return x >= l - slop && x < l + v.width + slop && y >= t - slop && y < t + v.height + slop
    }

    private inline fun <T> guarded(slot: Slot, what: String, block: () -> T): T? = try {
        block()
    } catch (t: Throwable) {
        if (t is VirtualMachineError) throw t
        Log.w(TAG, "sheet ${slot.sheet.id}: $what failed", t)
        null
    }

    // ================================================================ one sheet

    inner class Slot(val sheet: RearSheet) : RearSheetHost {
        lateinit var instance: RearSheetInstance
        var phase = Phase.CLOSED
            private set
        var progress = 0f
            private set
        var view: View? = null
            private set
        private val spring = Spring()
        private var drag: SheetDrag? = null
        private var handleShown = false
        var handleFrame: GlassFrame? = null
            private set
        private var handleContent: View? = null

        // ---- RearHost
        override val context: Context get() = base.context
        override fun onUserActivity() = base.onUserActivity()
        override fun requestAction(actionId: String, argument: String?) = base.requestAction(actionId, argument)

        // ---- RearSheetHost
        override val isOpen: Boolean get() = phase != Phase.CLOSED

        override fun open() {
            if (!showing || dimmed) return
            if (phase == Phase.CLOSED && guarded(this, "canOpen") { instance.canOpen } != true) return
            slots.forEach { if (it !== this && it.phase != Phase.CLOSED) it.finishClose() }
            if (!ensureView()) return
            settle(1f, 0f)
        }

        override fun close() {
            if (phase != Phase.CLOSED) settle(0f, 0f)
        }

        override fun setHandleShown(shown: Boolean) {
            if (shown == handleShown) return
            handleShown = shown
            updateHandle()
        }

        override fun peek(durationMs: Long, content: (Context) -> View): Boolean = peek.show(this, durationMs, content)

        override fun withdrawPeek() {
            if (peek.owner === this) peek.leave(fast = false)
        }

        // ---- motion

        /** How far the sheet travels from closed to open: its height and the gutter. */
        val travelPx: Float get() = ((view?.height ?: 0) + metrics.gutterPx).toFloat()

        /** The finger takes the sheet, at [anchorY], where it is now. False when it cannot open. */
        fun beginDrag(anchorY: Float): Boolean {
            if (phase == Phase.CLOSED) {
                if (!showing || dimmed) return false
                slots.forEach { if (it !== this && it.phase != Phase.CLOSED) it.finishClose() }
                if (!ensureView()) return false
            }
            phase = Phase.DRAGGING
            drag = SheetDrag(sheet.edge, travelPx, progress, anchorY, RUBBER_DP * root.density)
            return true
        }

        fun dragTo(y: Float) {
            val d = drag ?: return
            progress = d.progressAt(y)
            apply()
        }

        /** The finger lifted, moving at [velocityY] px/s: settle open or shut. */
        fun release(velocityY: Float) {
            val d = drag ?: return
            drag = null
            val v = d.progressVelocity(velocityY)
            val open = SheetSettle.opens(progress, v, travelPx, root.density)
            settle(if (open) 1f else 0f, v)
        }

        fun settle(target: Float, velocity: Float) {
            if (view == null) return
            drag = null
            phase = Phase.SETTLING
            // Opening may overshoot a hair (it lands); closing never bounces back into view.
            spring.dampingRatio = if (target > 0f) OPEN_DAMPING else 1f
            spring.stiffness = Spring.STIFFNESS
            spring.start(progress, target, velocity)
            ensureTicking()
        }

        /** One frame of settling; false once at rest. */
        fun stepSpring(dt: Float): Boolean {
            val rest = spring.step(dt)
            progress = spring.position
            if (!rest) {
                apply()
                return true
            }
            if (spring.target >= 1f) {
                phase = Phase.OPEN
                progress = 1f
                apply()
                guarded(this, "opened") { instance.onOpened() }
            } else {
                finishClose()
            }
            return false
        }

        /** The view was built ahead of a pull that may not come ([prepare]); not open, nothing covered. */
        private var prepared = false

        /**
         * A touch that may open this sheet just started: build the view now, out of sight, so
         * the cost of building it is spent while the finger travels the slop rather than as a
         * stutter when the sheet starts to follow it. [discardPrepared] drops it if no pull came.
         */
        fun prepare() {
            if (view != null || phase != Phase.CLOSED || !showing || dimmed) return
            if (guarded(this, "canOpen") { instance.canOpen } != true) return
            if (!buildView()) return
            prepared = true
        }

        fun discardPrepared() {
            if (!prepared || phase != Phase.CLOSED) return
            prepared = false
            val v = view ?: return
            view = null
            root.removeOverlay(v)
            guarded(this, "viewDestroyed") { instance.onViewDestroyed() }
        }

        private fun buildView(): Boolean {
            val v = guarded(this, "createView") { instance.createView(root.context) } ?: return false
            view = v
            progress = 0f
            root.addOverlay(v, sheetParams(sheet.edge), above = null)
            // Measured now, so the very first frame already knows how far the sheet travels.
            root.layoutNow()
            apply(coverPage = false)
            return true
        }

        private fun ensureView(): Boolean {
            if (view == null && !buildView()) return false
            prepared = false
            phase = Phase.SETTLING // not closed any more; the caller sets what comes next
            apply()
            updateCovered()
            return true
        }

        /** Gone at once: the view is dropped and the page uncovered. */
        fun finishClose() {
            val v = view
            prepared = false
            phase = Phase.CLOSED
            progress = 0f
            drag = null
            view = null
            if (v != null) {
                root.removeOverlay(v)
                guarded(this, "closed") { instance.onClosed() }
                guarded(this, "viewDestroyed") { instance.onViewDestroyed() }
            }
            updateCovered()
        }

        /** Puts the view where [progress] says and frosts the page as much. */
        private fun apply(coverPage: Boolean = true) {
            val v = view ?: return
            val t = travelPx
            v.translationY = when (sheet.edge) {
                SheetEdge.TOP -> -(1f - progress) * t
                SheetEdge.BOTTOM -> (1f - progress) * t
            }
            if (coverPage) root.page.setCover(min(1f, max(0f, progress)), metrics.blurPx)
        }

        // ---- handle

        fun updateHandle() {
            val want = handleShown && showing && active == null
            val f = handleFrame
            if (want && f == null) {
                val content = guarded(this, "createHandleView") { instance.createHandleView(root.context) } ?: return
                val frame = GlassFrame(root.context, root.page).apply {
                    pill = true
                    blurPx = metrics.blurPx
                    addView(content, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                    alpha = 0f
                    translationY = HANDLE_RISE_DP * root.density
                }
                handleFrame = frame
                handleContent = content
                root.addOverlay(frame, handleParams(sheet.edge), above = root.page)
                frame.animate().alpha(1f).translationY(0f).setDuration(HANDLE_FADE_MS).withEndAction(null).start()
            } else if (!want && f != null) {
                if (!showing) removeHandle() else f.animate().alpha(0f).translationY(HANDLE_RISE_DP * root.density)
                    .setDuration(HANDLE_FADE_MS).withEndAction { if (!(handleShown && showing && active == null)) removeHandle() else updateHandle() }
                    .start()
            } else if (want && f != null && f.alpha < 1f) {
                f.animate().alpha(1f).translationY(0f).setDuration(HANDLE_FADE_MS).withEndAction(null).start()
            }
        }

        fun removeHandle() {
            val f = handleFrame ?: return
            f.animate().cancel()
            handleFrame = null
            handleContent = null
            root.removeOverlay(f)
        }

        val handleView: View? get() = handleContent
    }

    // ================================================================ the peek card

    inner class Peek {
        var owner: Slot? = null
            private set
        var frame: GlassFrame? = null
            private set
        private val spring = Spring(stiffness = 300f, dampingRatio = 0.74f)
        private var offset = 0f
        private var settling = false
        private var leaving = false
        private var anchorY = 0f
        private val timer = PeekTimer()
        private val expire = Runnable { leave(fast = false) }

        val visible: Boolean get() = frame != null && !leaving

        fun show(by: Slot, durationMs: Long, content: (Context) -> View): Boolean {
            if (!showing || dimmed || active != null || root.width == 0) return false
            val now = SystemClock.uptimeMillis()
            if (frame != null && owner === by && !leaving) {
                timer.start(now, durationMs)
                schedule()
                return true
            }
            remove()
            val v = runCatching { content(root.context) }.onFailure { Log.w(TAG, "peek content failed", it) }.getOrNull() ?: return false
            val f = GlassFrame(root.context, root.page).apply {
                cornerRadius = metrics.cardRadiusPx.toFloat()
                blurPx = metrics.blurPx
                addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
            owner = by
            frame = f
            leaving = false
            root.addOverlay(f, params(), above = null)
            root.layoutNow()
            offset = hiddenOffset()
            f.translationY = offset
            spring.dampingRatio = 0.74f
            spring.start(offset, 0f, 0f)
            settling = true
            ensureTicking()
            timer.start(now, durationMs)
            schedule()
            return true
        }

        /** Slides away (faster with [fast]), then is removed. */
        fun leave(fast: Boolean, velocity: Float = 0f) {
            if (frame == null || leaving) return
            leaving = true
            timer.clear()
            handler.removeCallbacks(expire)
            spring.dampingRatio = 1f
            spring.stiffness = if (fast) 900f else 380f
            spring.start(offset, hiddenOffset(), velocity)
            settling = true
            ensureTicking()
        }

        /** Gone at once. */
        fun remove() {
            val f = frame ?: return
            val by = owner
            frame = null
            owner = null
            settling = false
            leaving = false
            timer.clear()
            handler.removeCallbacks(expire)
            root.removeOverlay(f)
            spring.stiffness = 300f
            by?.let { s -> guarded(s, "peekGone") { s.instance.onPeekGone() } }
        }

        fun relayout() {
            frame?.let {
                it.layoutParams = params()
                it.cornerRadius = metrics.cardRadiusPx.toFloat()
                it.blurPx = metrics.blurPx
            }
        }

        fun hits(x: Float, y: Float): Boolean = frame?.let { visible && hits(it, x, y, 0f) } == true

        // ---- touch: hold, drag up, open

        fun hold() = timer.hold(SystemClock.uptimeMillis()).also { handler.removeCallbacks(expire) }

        fun unhold() {
            if (!timer.held) return
            timer.release(SystemClock.uptimeMillis())
            schedule()
        }

        fun beginDrag(y: Float) {
            anchorY = y - offset
            settling = false
        }

        fun dragTo(y: Float) {
            val f = frame ?: return
            val d = y - anchorY
            // Up follows the finger; down gives a little and holds.
            offset = if (d <= 0f) d else RUBBER_DP * root.density * (1f - kotlin.math.exp(-d / (RUBBER_DP * root.density)))
            f.translationY = offset
        }

        fun release(velocityY: Float) {
            val f = frame ?: return
            unhold()
            val flingUp = velocityY < -SheetSettle.FLING_DP_PER_SEC * root.density
            if (flingUp || offset < -f.height * 0.35f) {
                leave(fast = true, velocity = velocityY)
            } else {
                spring.dampingRatio = 0.8f
                spring.start(offset, 0f, velocityY)
                settling = true
                ensureTicking()
            }
        }

        /** The peek's sheet opens: the card makes way. */
        fun openOwner(): Slot? = owner.also { leave(fast = true) }

        fun step(dt: Float): Boolean {
            val f = frame ?: return false
            if (!settling) return false
            val rest = spring.step(dt)
            offset = spring.position
            f.translationY = offset
            if (!rest) return true
            settling = false
            if (leaving) remove()
            return false
        }

        private fun hiddenOffset(): Float = -((frame?.height ?: 0) + metrics.gutterPx + 2 * root.density)

        private fun schedule() {
            handler.removeCallbacks(expire)
            val due = timer.dueAt() ?: return
            handler.postDelayed(expire, max(0L, due - SystemClock.uptimeMillis()))
        }

        private fun params(): FrameLayout.LayoutParams {
            val m = metrics
            return FrameLayout.LayoutParams(m.columnWidthPx, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.LEFT or Gravity.TOP
                leftMargin = m.columnLeftPx
                topMargin = m.gutterPx
            }
        }
    }

    private companion object {
        const val TAG = "SpritePal/Sheets"
        const val RUBBER_DP = 28f
        const val OPEN_DAMPING = 0.86f
        const val HANDLE_FADE_MS = 180L
        const val HANDLE_RISE_DP = 10f
    }
}

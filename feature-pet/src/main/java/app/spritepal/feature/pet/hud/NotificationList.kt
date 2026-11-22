package app.spritepal.feature.pet.hud

import app.spritepal.rear.RearNotification
import app.spritepal.stage.HudLayout
import app.spritepal.stage.HudList
import app.spritepal.stage.HudRect
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The notification list that opens from the tray: whether it is open, how far it has unrolled,
 * where it is scrolled, which row a finger is swiping and which rows are on their way out. Pure:
 * time (uptime ms) and touches (world pixels) come in as arguments, so it is unit-tested on the
 * JVM; [HudPresenter] turns [frame] into a [HudList] with the rows' pictures.
 *
 * Touch, while open: a drag on the rows scrolls them; a sideways drag swipes one row (clearable
 * ones only) and past [dismissDistance], or flung, dismisses it ([up] returns its key, for the
 * host to cancel it on the phone); the header closes the list; a touch outside it closes it and
 * goes nowhere else. While closed, a tap on the tray's touch target opens it.
 *
 * It closes by itself [AUTO_CLOSE_MS] after the last touch, when nothing is left in it, and when
 * the host says so (the screen dimmed). A dismissed row stays hidden until the phone's snapshot
 * no longer has it, or [DISMISS_TIMEOUT_MS] passes (the phone refused: it comes back).
 */
class NotificationList {

    /** One row as shown this frame. */
    data class Row(val notification: RearNotification, val slide: Int = 0, val shrink: Int = 0)

    /** What the list shows this frame; null while it is fully closed. */
    data class Frame(val rows: List<Row>, val count: Int, val scroll: Int, val reveal: Int, val closePressed: Boolean)

    private enum class Mode { NONE, TRAY, PENDING, SCROLL, SWIPE, HEADER, OUTSIDE }

    private var layout: HudLayout? = null
    private var items: List<RearNotification> = emptyList()

    // ---- open / close
    /** Taking touches. False while closing (the panel rolls up under the finger). */
    var isOpen = false
        private set
    private var revealFrom = 0
    private var revealTo = 0
    private var revealAt = 0L
    private var lastTouchMs = 0L

    // ---- scroll and the finger
    private var scroll = 0
    private var mode = Mode.NONE
    private var downX = 0f
    private var downY = 0f
    private var downScroll = 0
    private var dragKey: String? = null
    private var dragDx = 0
    private var lastMoveX = 0f
    private var lastMoveMs = 0L
    private var velocityX = 0f // world px per second

    // ---- rows on the move
    private class Leaving(val n: RearNotification, val fromSlide: Int, val dir: Int, val at: Long)
    private class Returning(val key: String, val fromSlide: Int, val at: Long)
    private val leaving = LinkedHashMap<String, Leaving>()
    private val returning = HashMap<String, Returning>()
    /** Keys swiped away, and when: hidden until the phone drops them or this times out. */
    private val dismissed = HashMap<String, Long>()

    fun setLayout(l: HudLayout) {
        layout = l
    }

    /** The current notifications (any order; shown newest alert first). */
    fun setItems(list: List<RearNotification>, nowMs: Long) {
        items = list.sortedWith(ORDER)
        val keys = items.mapTo(HashSet()) { it.key }
        // The phone removed them: done waiting.
        dismissed.keys.retainAll(keys + leaving.keys)
        if (dragKey != null && dragKey !in keys) {
            // Gone from the phone while being swiped (cleared there): let go of it.
            dragKey = null
            dragDx = 0
            if (mode == Mode.SWIPE || mode == Mode.PENDING) mode = Mode.OUTSIDE
        }
        if (isOpen && visibleRows(nowMs).isEmpty()) close(nowMs)
    }

    /** Whether [key] is hidden because it was swiped away and the phone has not dropped it yet. */
    fun isHidden(key: String): Boolean = key in dismissed

    /** Shown at all (open, opening or closing). */
    fun visible(nowMs: Long): Boolean = reveal(nowMs) > 0

    fun open(nowMs: Long) {
        if (isOpen) return
        if (items.none { it.key !in dismissed }) return
        startReveal(nowMs, HudList.FULL, OPEN_MS)
        isOpen = true
        scroll = 0
        lastTouchMs = nowMs
        resetFinger()
    }

    fun close(nowMs: Long) {
        if (!isOpen) return
        isOpen = false
        startReveal(nowMs, 0, CLOSE_MS)
        // A row mid-swipe goes back where it was.
        dragKey?.let { k -> if (dragDx != 0) returning[k] = Returning(k, dragDx, nowMs) }
        resetFinger()
    }

    /** Closed at once, no animation (the display went off). */
    fun closeNow() {
        isOpen = false
        revealFrom = 0
        revealTo = 0
        leaving.clear()
        returning.clear()
        resetFinger()
    }

    /** Something is moving: the host should step at full rate. */
    fun animating(nowMs: Long): Boolean {
        val revealing = revealFrom != revealTo && nowMs - revealAt < durationOf(revealTo)
        return revealing || leaving.values.any { nowMs - it.at < SLIDE_OUT_MS + COLLAPSE_MS } ||
            returning.values.any { nowMs - it.at < SNAP_BACK_MS }
    }

    // ============================================================== touch (world pixels)

    /**
     * A finger went down at ([x], [y]). [tray] is where the tray is drawn (null: not shown) and
     * [onCreature] whether the creature is under the finger: outside the tray's own pixels the
     * creature wins over the tray's larger touch target. True when the touch is the list's.
     */
    fun down(x: Float, y: Float, nowMs: Long, tray: HudRect?, onCreature: Boolean): Boolean {
        val l = layout ?: return false
        resetFinger()
        downX = x
        downY = y
        lastMoveX = x
        lastMoveMs = nowMs
        if (!isOpen) {
            if (!trayHit(x, y, tray, onCreature)) return false
            mode = Mode.TRAY
            return true
        }
        lastTouchMs = nowMs
        val panel = panel(nowMs, l)
        when {
            !panel.contains(x, y) -> {
                mode = Mode.OUTSIDE
                close(nowMs)
                mode = Mode.OUTSIDE // close() reset the finger; the rest of this touch goes nowhere
            }
            l.listHeader(panel).contains(x, y) -> mode = Mode.HEADER
            else -> {
                mode = Mode.PENDING
                downScroll = scroll
                dragKey = rowAt(y, nowMs, l)?.notification?.key
            }
        }
        return true
    }

    /** True when the touch is the list's (the host then gives it to nobody else). */
    fun move(x: Float, y: Float, nowMs: Long): Boolean {
        val l = layout ?: return false
        if (mode == Mode.NONE) return false
        if (isOpen) lastTouchMs = nowMs
        val dt = (nowMs - lastMoveMs).coerceAtLeast(1)
        velocityX = (x - lastMoveX) * 1000f / dt
        lastMoveX = x
        lastMoveMs = nowMs
        val dx = x - downX
        val dy = y - downY
        val slop = slop(l)
        when (mode) {
            Mode.PENDING -> when {
                abs(dy) > slop && abs(dy) > abs(dx) -> mode = Mode.SCROLL
                abs(dx) > slop && abs(dx) > abs(dy) && swipeable(dragKey) -> {
                    mode = Mode.SWIPE
                    returning.remove(dragKey)
                }
            }
            // A tap closes; a drag across the header is no tap.
            Mode.HEADER -> if (abs(dx) > slop * 2 || abs(dy) > slop * 2 || !l.listHeader(panel(nowMs, l)).contains(x, y)) mode = Mode.OUTSIDE
            Mode.TRAY -> if (abs(dx) > slop * 2 || abs(dy) > slop * 2) mode = Mode.OUTSIDE
            else -> Unit
        }
        when (mode) {
            Mode.SCROLL -> scroll = (downScroll - dy).roundToInt().coerceIn(0, maxScroll(nowMs, l))
            Mode.SWIPE -> dragDx = dx.roundToInt()
            else -> Unit
        }
        return true
    }

    /**
     * The finger came up. Returns the key of a notification just swiped away (the host asks the
     * phone to dismiss it), else null.
     */
    fun up(x: Float, y: Float, nowMs: Long): String? {
        val l = layout
        var dismissedKey: String? = null
        if (l != null) when (mode) {
            Mode.TRAY -> open(nowMs)
            Mode.HEADER -> close(nowMs)
            Mode.SWIPE -> {
                val key = dragKey
                val n = key?.let { k -> items.firstOrNull { it.key == k } }
                val far = abs(dragDx) >= dismissDistance(l)
                val flung = abs(velocityX) >= flingSpeed(l) && abs(dragDx) >= slop(l) * 2 && velocityX * dragDx > 0
                if (n != null && (far || flung)) {
                    leaving[n.key] = Leaving(n, dragDx, if (dragDx < 0) -1 else 1, nowMs)
                    dismissed[n.key] = nowMs
                    dismissedKey = n.key
                } else if (key != null && dragDx != 0) {
                    returning[key] = Returning(key, dragDx, nowMs)
                }
            }
            else -> Unit
        }
        if (isOpen) lastTouchMs = nowMs
        resetFinger()
        return dismissedKey
    }

    fun cancel(nowMs: Long) {
        dragKey?.let { k -> if (mode == Mode.SWIPE && dragDx != 0) returning[k] = Returning(k, dragDx, nowMs) }
        resetFinger()
    }

    /** A touch is under way that belongs to the list. */
    val fingerDown: Boolean get() = mode != Mode.NONE

    /**
     * Whether a touch starting at ([x], [y]) is the list's: anywhere while open (the scene behind
     * takes none), else on the tray's touch target (see [down] for the creature's precedence).
     */
    fun claims(x: Float, y: Float, tray: HudRect?, onCreature: Boolean): Boolean =
        isOpen || trayHit(x, y, tray, onCreature)

    private fun trayHit(x: Float, y: Float, tray: HudRect?, onCreature: Boolean): Boolean {
        val l = layout ?: return false
        if (tray == null || items.none { it.key !in dismissed }) return false
        if (tray.contains(x, y)) return true
        return !onCreature && l.touchTarget(tray).contains(x, y)
    }

    // ============================================================== the frame

    /** What shows at [nowMs]; null while fully closed. Closes the list when it is due to. */
    fun frame(nowMs: Long): Frame? {
        val l = layout ?: return null
        expire(nowMs)
        if (isOpen && mode == Mode.NONE && nowMs - lastTouchMs >= AUTO_CLOSE_MS) close(nowMs)
        val rows = visibleRows(nowMs)
        if (isOpen && rows.isEmpty()) close(nowMs)
        val reveal = reveal(nowMs)
        if (reveal <= 0) return null
        scroll = scroll.coerceIn(0, maxScroll(rows, l))
        val count = rows.count { it.notification.key !in leaving }
        return Frame(rows, count, scroll, reveal, closePressed = mode == Mode.HEADER)
    }

    private fun expire(nowMs: Long) {
        leaving.values.removeAll { nowMs - it.at >= SLIDE_OUT_MS + COLLAPSE_MS }
        returning.values.removeAll { nowMs - it.at >= SNAP_BACK_MS }
        // Still on the phone long after it was dismissed: that failed, so show it again.
        dismissed.entries.removeAll { (k, at) -> k !in leaving && nowMs - at >= DISMISS_TIMEOUT_MS }
    }

    /** The rows on show with their slide and shrink: the current ones, plus those still leaving. */
    private fun visibleRows(nowMs: Long): List<Row> {
        val l = layout ?: return emptyList()
        val rowW = l.listViewport(l.listBounds).width
        val all = ArrayList<RearNotification>(items.size + leaving.size)
        items.filterTo(all) { it.key !in dismissed || it.key in leaving }
        leaving.values.forEach { lv -> if (all.none { it.key == lv.n.key }) all += lv.n }
        all.sortWith(ORDER)
        return all.mapNotNull { n ->
            val lv = leaving[n.key]
            val rt = returning[n.key]
            when {
                lv != null -> {
                    val t = nowMs - lv.at
                    if (t >= SLIDE_OUT_MS + COLLAPSE_MS) return@mapNotNull null
                    val out = lv.dir * rowW
                    val slide = if (t < SLIDE_OUT_MS) lerp(lv.fromSlide, out, easeOut(t.toFloat() / SLIDE_OUT_MS)) else out
                    val shrink = if (t < SLIDE_OUT_MS) 0 else (l.listRowHeight * easeInOut((t - SLIDE_OUT_MS).toFloat() / COLLAPSE_MS)).roundToInt()
                    Row(n, slide, shrink)
                }
                mode == Mode.SWIPE && n.key == dragKey -> Row(n, dragDx)
                rt != null && nowMs - rt.at < SNAP_BACK_MS -> Row(n, lerp(rt.fromSlide, 0, easeOut((nowMs - rt.at).toFloat() / SNAP_BACK_MS)))
                else -> Row(n)
            }
        }
    }

    private fun swipeable(key: String?): Boolean = key != null && key !in leaving && items.any { it.key == key && it.clearable }

    private fun rowAt(y: Float, nowMs: Long, l: HudLayout): Row? {
        val rows = visibleRows(nowMs)
        val vp = l.listViewport(l.listPanel(contentHeight(rows, l)))
        if (y < vp.top || y >= vp.bottom) return null
        var top = vp.top - scroll
        for (r in rows) {
            val h = max(0, l.listRowHeight - r.shrink)
            if (y >= top && y < top + h) return r
            top += h
        }
        return null
    }

    private fun panel(nowMs: Long, l: HudLayout): HudRect = l.listPanel(contentHeight(visibleRows(nowMs), l))

    private fun contentHeight(rows: List<Row>, l: HudLayout) = rows.sumOf { max(0, l.listRowHeight - it.shrink) }

    private fun maxScroll(rows: List<Row>, l: HudLayout) = l.listMaxScroll(contentHeight(rows, l))

    private fun maxScroll(nowMs: Long, l: HudLayout) = maxScroll(visibleRows(nowMs), l)

    private fun resetFinger() {
        mode = Mode.NONE
        dragKey = null
        dragDx = 0
        velocityX = 0f
    }

    // ---- reveal

    private fun startReveal(nowMs: Long, to: Int, durationMs: Long) {
        revealFrom = reveal(nowMs)
        revealTo = to
        revealAt = nowMs
        // Already part-way (closing while it opened): only the rest of the way takes time.
        if (revealFrom == to) revealAt = nowMs - durationMs
    }

    private fun durationOf(to: Int) = if (to > 0) OPEN_MS else CLOSE_MS

    /** 0..[HudList.FULL]. */
    fun reveal(nowMs: Long): Int {
        if (revealFrom == revealTo) return revealTo
        val d = durationOf(revealTo)
        val t = ((nowMs - revealAt).toFloat() / d).coerceIn(0f, 1f)
        if (t >= 1f) {
            revealFrom = revealTo
            return revealTo
        }
        val e = if (revealTo > revealFrom) easeOut(t) else easeIn(t)
        return lerp(revealFrom, revealTo, e)
    }

    companion object {
        const val OPEN_MS = 160L
        const val CLOSE_MS = 120L
        const val SLIDE_OUT_MS = 140L
        const val COLLAPSE_MS = 140L
        const val SNAP_BACK_MS = 140L
        const val AUTO_CLOSE_MS = 20_000L
        const val DISMISS_TIMEOUT_MS = 5_000L

        /** Newest alert first, then newest post, then by key: stable. */
        val ORDER: Comparator<RearNotification> =
            compareByDescending<RearNotification> { it.alertTime }.thenByDescending { it.postTime }.thenBy { it.key }

        /** Movement before a touch counts as a drag: a sixth of a touch target (8 dp). */
        fun slop(l: HudLayout): Float = max(2f, l.metrics.minTouch / 6f)

        /** How far a row must be dragged to go when let go: 40% of its width. */
        fun dismissDistance(l: HudLayout): Int = (l.listViewport(l.listBounds).width * 0.4f).roundToInt()

        /** A flick this fast (ten touch targets a second, ~480 dp/s) dismisses from a short drag. */
        fun flingSpeed(l: HudLayout): Float = l.metrics.minTouch * 10f

        private fun lerp(a: Int, b: Int, t: Float): Int = (a + (b - a) * t.coerceIn(0f, 1f)).roundToInt()
        private fun easeOut(t: Float): Float { val u = 1f - t.coerceIn(0f, 1f); return 1f - u * u * u }
        private fun easeIn(t: Float): Float { val u = t.coerceIn(0f, 1f); return u * u }
        private fun easeInOut(t: Float): Float { val u = t.coerceIn(0f, 1f); return u * u * (3f - 2f * u) }
    }
}

package app.spritepal.rear.host

import app.spritepal.rear.SheetEdge
import app.spritepal.rear.ShellGesture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Who a touch belongs to, on the phone's rear screen: 912 x 596 px at density 2.8125, lens column
 * x < 296, Back band the rightmost 63 px, the system's strip the bottom 97 px.
 */
class TouchArbiterTest {
    private val density = 2.8125f
    private val w = 912
    private val h = 596
    private val lens = 296
    private val band = 63
    private val strip = 97
    private val slop = PullThresholds.SLOP_DP * density

    private fun arbiter() = TouchArbiter(PullThresholds.forDensity(density), SwipeThresholds.forDensity(density))
        .apply { setArea(w, h, lens, band, strip) }

    private val closed = TouchContext(canPull = setOf(SheetEdge.TOP, SheetEdge.BOTTOM))

    /** Down, then [steps] even moves to (x1, y1) over [ms], then up; every outcome in order. */
    private fun drag(
        a: TouchArbiter, x0: Float, y0: Float, x1: Float, y1: Float, ms: Long,
        ctx: TouchContext = closed, steps: Int = 10, canScroll: (Int) -> Boolean = { false },
    ): List<Outcome> {
        val out = ArrayList<Outcome>()
        a.down(x0, y0, 1000L, ctx)
        for (i in 1..steps) {
            val f = i / steps.toFloat()
            a.move(x0 + (x1 - x0) * f, y0 + (y1 - y0) * f, 1000L + (ms * f).toLong(), canScroll(i))?.let { out += it }
        }
        a.up(x1, y1, 1000L + ms, canScroll(steps))?.let { out += it }
        return out
    }

    private fun takes(o: List<Outcome>) = o.filterIsInstance<Outcome.Take>()
    private fun swipes(o: List<Outcome>) = o.filterIsInstance<Outcome.Swipe>()

    // ------------------------------------------------------------------ pulling down from the top

    @Test fun `a drag down from the top edge pulls the top sheet, counted from the touch-down`() {
        val a = arbiter()
        assertEquals(Route.Page, a.down(600f, 20f, 0L, closed))
        assertNull("not yet past the slop", a.move(600f, 20f + slop / 2, 16L))
        val o = a.move(600f, 20f + slop + 1, 32L)
        assertEquals(Outcome.Take(Route.DragSheet(SheetEdge.TOP), 20f), o)
        assertEquals(Route.DragSheet(SheetEdge.TOP), a.route)
        assertNull("taken once; the host follows the finger", a.move(600f, 200f, 48L))
    }

    @Test fun `a pull from the top starts only right of the lenses, left of the Back band, near the edge`() {
        assertTrue(takes(drag(arbiter(), 200f, 20f, 200f, 300f, 300)).isEmpty())
        assertTrue(takes(drag(arbiter(), (w - 20).toFloat(), 20f, (w - 20).toFloat(), 300f, 300)).isEmpty())
        val belowZone = PullThresholds.TOP_ZONE_DP * density + 4
        assertTrue(takes(drag(arbiter(), 600f, belowZone, 600f, 400f, 300)).isEmpty())
        assertEquals(1, takes(drag(arbiter(), lens.toFloat(), 2f, lens.toFloat(), 300f, 300)).size)
    }

    @Test fun `nothing to pull means a drag from the top is the page's`() {
        val o = drag(arbiter(), 600f, 20f, 600f, 300f, 300, ctx = TouchContext(canPull = setOf(SheetEdge.BOTTOM)))
        assertTrue(o.isEmpty())
    }

    @Test fun `pressing and holding at the top, then dragging down, stays the page's`() {
        val a = arbiter()
        a.down(600f, 20f, 0L, closed)
        assertNull(a.move(601f, 21f, PullThresholds.HOLD_MS + 50))
        assertNull(a.move(600f, 200f, PullThresholds.HOLD_MS + 100))
        assertEquals(Route.Page, a.route)
    }

    @Test fun `a sideways flick along the top edge is the camera swipe, not a pull`() {
        val o = drag(arbiter(), 400f, 20f, 800f, 30f, 150)
        assertTrue(takes(o).isEmpty())
        assertEquals(listOf(Outcome.Swipe(ShellGesture.SWIPE_RIGHT)), swipes(o))
    }

    @Test fun `a page that claims the touch exclusively gets no pull`() {
        val o = drag(arbiter(), 600f, 20f, 600f, 300f, 200, ctx = closed.copy(pageClaims = true, pageExclusive = true))
        assertTrue(o.isEmpty())
    }

    @Test fun `a quick flick down from the top is recognised even with few move events`() {
        val o = drag(arbiter(), 600f, 10f, 600f, 300f, 60, steps = 1)
        assertEquals(listOf(Outcome.Take(Route.DragSheet(SheetEdge.TOP), 10f)), o)
    }

    // ------------------------------------------------------------------ pulling up from the bottom

    @Test fun `a drag up from the lower part, above the system strip, pulls the bottom sheet`() {
        val start = (h - strip - 10).toFloat()
        val o = drag(arbiter(), 600f, start, 600f, 200f, 300)
        assertEquals(listOf(Outcome.Take(Route.DragSheet(SheetEdge.BOTTOM), start)), o)
    }

    @Test fun `nothing starts in the system's bottom strip - no pull, no swipe`() {
        val y = (h - strip / 2).toFloat()
        assertTrue(drag(arbiter(), 600f, y, 600f, 100f, 200).isEmpty())
        assertTrue(drag(arbiter(), 400f, y, 850f, y, 150).isEmpty())
    }

    @Test fun `a drag up from the upper part is the page's`() {
        assertTrue(drag(arbiter(), 600f, 250f, 600f, 20f, 300).isEmpty())
    }

    @Test fun `on the creature only a quick, decisive drag up pulls, a slow or short one is the page's`() {
        val claimed = closed.copy(pageClaims = true)
        val y = 470f
        assertTrue("short", takes(drag(arbiter(), 600f, y, 600f, y - 40f, 150, ctx = claimed)).isEmpty())
        assertTrue("slow", takes(drag(arbiter(), 600f, y, 600f, y - 200f, 1_500, ctx = claimed)).isEmpty())
        assertTrue("slanted", takes(drag(arbiter(), 600f, y, 760f, y - 100f, 150, ctx = claimed)).isEmpty())
        assertEquals(1, takes(drag(arbiter(), 600f, y, 600f, y - 160f, 150, ctx = claimed)).size)
    }

    // ------------------------------------------------------------------ the shell swipe stays

    @Test fun `with sheets closed, a decisive flick on the creature still opens the camera`() {
        val o = drag(arbiter(), 400f, 300f, 820f, 305f, 140, ctx = closed.copy(pageClaims = true))
        assertEquals(listOf(Outcome.Swipe(ShellGesture.SWIPE_RIGHT)), o)
        assertEquals(Route.Nobody, arbiter().apply { drag(this, 400f, 300f, 820f, 305f, 140) }.route)
    }

    @Test fun `nothing starts in the Back band`() {
        val x = (w - 20).toFloat()
        assertTrue(drag(arbiter(), x, 300f, 300f, 300f, 150).isEmpty())
        assertTrue(drag(arbiter(), x, 10f, x, 300f, 150).isEmpty())
    }

    // ------------------------------------------------------------------ an open sheet

    private val shadeOpen = TouchContext(sheet = SheetEdge.TOP, onSheet = true)

    @Test fun `while a sheet is open the page gets nothing and nothing opens the camera`() {
        for (ctx in listOf(shadeOpen, shadeOpen.copy(onSheet = false))) {
            val a = arbiter()
            val o = drag(a, 400f, 300f, 850f, 300f, 120, ctx = ctx)
            assertTrue("$ctx: $o", swipes(o).isEmpty())
            assertTrue(a.route != Route.Page)
        }
    }

    @Test fun `a row swiped sideways on the content stays the content's`() {
        val a = arbiter()
        assertEquals(Route.Sheet, a.down(500f, 200f, 0L, shadeOpen))
        val o = drag(a, 500f, 200f, 850f, 160f, 300, ctx = shadeOpen)
        assertTrue(o.isEmpty())
        assertEquals(Route.Sheet, a.route)
    }

    @Test fun `dragging the content toward the edge with nothing to scroll drags the sheet shut from the touch-down`() {
        val o = drag(arbiter(), 500f, 300f, 500f, 100f, 300, ctx = shadeOpen)
        assertEquals(listOf(Outcome.Take(Route.DragSheet(SheetEdge.TOP), 300f)), o)
    }

    @Test fun `the list scrolls while it can, then the sheet follows the finger shut in the same gesture`() {
        val a = arbiter()
        a.down(500f, 400f, 0L, shadeOpen)
        assertNull(a.move(500f, 380f, 16L, canScrollTowardEdge = true))
        assertNull(a.move(500f, 300f, 32L, canScrollTowardEdge = true))
        assertNull("the list reached its end exactly here", a.move(500f, 250f, 48L, canScrollTowardEdge = true))
        val o = a.move(500f, 240f, 64L, canScrollTowardEdge = false)
        assertEquals(Outcome.Take(Route.DragSheet(SheetEdge.TOP), 250f), o)
    }

    @Test fun `dragging the content away from the edge is the content's`() {
        assertTrue(drag(arbiter(), 500f, 100f, 500f, 400f, 300, ctx = shadeOpen).isEmpty())
    }

    @Test fun `a bottom sheet closes by a drag down`() {
        val music = TouchContext(sheet = SheetEdge.BOTTOM, onSheet = true)
        assertEquals(listOf(Outcome.Take(Route.DragSheet(SheetEdge.BOTTOM), 200f)), drag(arbiter(), 500f, 200f, 500f, 450f, 300, ctx = music))
        assertTrue("a scrub along the bar", drag(arbiter(), 400f, 300f, 800f, 310f, 400, ctx = music).isEmpty())
    }

    @Test fun `beside the sheet a tap closes and a drag toward the edge drags it shut`() {
        val beside = shadeOpen.copy(onSheet = false)
        assertEquals(listOf(Outcome.Tap(Route.Scrim)), drag(arbiter(), 100f, 500f, 102f, 501f, 80, ctx = beside, steps = 2))
        assertEquals(listOf(Outcome.Take(Route.DragSheet(SheetEdge.TOP), 500f)), drag(arbiter(), 400f, 500f, 400f, 200f, 300, ctx = beside))
        assertTrue("a drag away from the edge does nothing", drag(arbiter(), 400f, 200f, 400f, 500f, 300, ctx = beside).isEmpty())
    }

    @Test fun `a sheet moving by itself is caught by a touch anywhere`() {
        val a = arbiter()
        assertEquals(Route.DragSheet(SheetEdge.TOP), a.down(100f, 500f, 0L, shadeOpen.copy(sheetSettling = true, onSheet = false)))
    }

    // ------------------------------------------------------------------ the peek and the handles

    private val onPeek = TouchContext(onPeek = true, peekSheet = SheetEdge.TOP)

    @Test fun `the peek - a tap opens, up puts it away, down pulls its sheet open, sideways does nothing`() {
        assertEquals(listOf(Outcome.Tap(Route.Peek)), drag(arbiter(), 500f, 60f, 501f, 61f, 80, ctx = onPeek, steps = 2))
        assertEquals(listOf(Outcome.Take(Route.DragPeek, 60f)), drag(arbiter(), 500f, 60f, 500f, 10f, 150, ctx = onPeek))
        assertEquals(listOf(Outcome.Take(Route.DragSheet(SheetEdge.TOP), 60f)), drag(arbiter(), 500f, 60f, 500f, 300f, 200, ctx = onPeek))
        assertTrue(drag(arbiter(), 400f, 60f, 850f, 60f, 120, ctx = onPeek).isEmpty())
    }

    @Test fun `a handle - a tap opens, a drag away from its edge pulls, a flick sideways is no camera`() {
        val pill = TouchContext(onHandle = SheetEdge.BOTTOM)
        assertEquals(listOf(Outcome.Tap(Route.Handle(SheetEdge.BOTTOM))), drag(arbiter(), 700f, 440f, 701f, 440f, 80, ctx = pill, steps = 2))
        assertEquals(listOf(Outcome.Take(Route.DragSheet(SheetEdge.BOTTOM), 440f)), drag(arbiter(), 700f, 440f, 700f, 200f, 200, ctx = pill))
        assertTrue(drag(arbiter(), 400f, 440f, 850f, 440f, 120, ctx = pill).isEmpty())
    }

    @Test fun `a second finger ends any pull`() {
        val a = arbiter()
        a.down(600f, 20f, 0L, closed)
        a.abandon()
        assertNull(a.move(600f, 300f, 50L))
    }
}

class SpringTest {
    @Test fun `critically damped - reaches the target without overshoot and stops`() {
        val s = Spring(dampingRatio = 1f).apply { start(0f, 1f, 0f) }
        var max = 0f
        var frames = 0
        while (!s.step(1f / 120f)) {
            max = maxOf(max, s.position)
            frames++
            assertTrue("settles", frames < 240)
        }
        assertTrue("no overshoot: $max", max <= 1.0005f)
        assertEquals(1f, s.position)
        assertEquals(0f, s.velocity)
    }

    @Test fun `opening damping lands with at most a hair of overshoot`() {
        val s = Spring(dampingRatio = 0.86f).apply { start(0.3f, 1f, 2f) }
        var max = 0f
        repeat(240) { s.step(1f / 120f); max = maxOf(max, s.position) }
        assertTrue("overshoot $max", max < 1.04f)
        assertTrue(s.atRest)
    }

    @Test fun `a fling toward the target carries on from the finger's speed`() {
        val s = Spring().apply { start(0.5f, 1f, 4f) }
        s.step(0.016f)
        assertTrue(s.position > 0.5f + 0.04f)
    }

    @Test fun `long frames are clamped, not exploded`() {
        val s = Spring().apply { start(0f, 1f, 0f) }
        s.step(5f)
        assertTrue(s.position in 0f..1.2f)
    }
}

class VelocityEstimatorTest {
    @Test fun `a steady drag gives its speed`() {
        val v = VelocityEstimator()
        for (i in 0..10) v.add(1000L + i * 8, 100f + i * 8f) // 1 px/ms
        assertEquals(1000f, v.perSecond(), 30f)
    }

    @Test fun `after a stall the step from the last sample before it still gives the speed`() {
        val v = VelocityEstimator()
        v.add(0, 6f)
        v.add(60, 30f)
        v.add(190, 200f) // the app was busy 130 ms: the next sample came late
        assertEquals(1307f, v.perSecond(), 5f)
        val held = VelocityEstimator()
        held.add(0, 6f)
        held.add(400, 200f) // a pause, then a jump: no fling
        assertEquals(0f, held.perSecond(), 0f)
    }

    @Test fun `only the last moments count, and one sample is no speed`() {
        val v = VelocityEstimator()
        v.add(0, 0f)
        assertEquals(0f, v.perSecond(), 0f)
        for (i in 0..10) v.add(i * 10L, i * 50f) // fast early on
        for (i in 1..12) v.add(100L + i * 10L, 500f) // then held still
        assertTrue(abs(v.perSecond()) < 50f)
    }
}

class SheetDragTest {
    @Test fun `one pixel of finger is one pixel of sheet, from where it was`() {
        val top = SheetDrag(SheetEdge.TOP, travelPx = 400f, startProgress = 0f, anchorY = 10f, rubberPx = 80f)
        assertEquals(0f, top.progressAt(10f), 0f)
        assertEquals(0.5f, top.progressAt(210f), 1e-4f)
        assertEquals(0f, top.progressAt(-50f), 0f)
        val bottom = SheetDrag(SheetEdge.BOTTOM, 400f, startProgress = 1f, anchorY = 300f, rubberPx = 80f)
        assertEquals(0.75f, bottom.progressAt(400f), 1e-4f)
        assertEquals(-0.0025f, bottom.progressVelocity(1f), 1e-6f)
    }

    @Test fun `past fully open it gives way less and less, never more than the band`() {
        val d = SheetDrag(SheetEdge.TOP, 400f, 1f, 0f, rubberPx = 80f)
        val a = d.progressAt(40f)
        val b = d.progressAt(400f)
        val c = d.progressAt(4000f)
        assertTrue(a > 1f && b > a && c >= b)
        assertTrue("bounded", (c - 1f) * 400f <= 80.01f)
        assertTrue("held back", (a - 1f) * 400f < 40f)
    }
}

class SheetSettleTest {
    private val d = 2.8125f

    @Test fun `a fling goes its way wherever the sheet is`() {
        assertTrue(SheetSettle.opens(0.1f, velocity = 5f, travelPx = 400f, density = d))
        assertFalse(SheetSettle.opens(0.95f, velocity = -5f, travelPx = 400f, density = d))
    }

    @Test fun `a slow release settles by where it would coast to`() {
        assertTrue(SheetSettle.opens(0.6f, 0f, 400f, d))
        assertFalse(SheetSettle.opens(0.4f, 0f, 400f, d))
        assertTrue("drifting open past half", SheetSettle.opens(0.45f, 1f, 400f, d))
        assertFalse("drifting shut", SheetSettle.opens(0.55f, -1f, 400f, d))
    }
}

class PeekTimerTest {
    @Test fun `it goes after its time, a new arrival starts the time again`() {
        val t = PeekTimer()
        t.start(1_000, 4_000)
        assertEquals(5_000L, t.dueAt())
        t.start(3_000, 4_000)
        assertEquals(7_000L, t.dueAt())
    }

    @Test fun `a finger holds it, and after it lifts it stays a moment more`() {
        val t = PeekTimer()
        t.start(0, 4_000)
        t.hold(3_900)
        assertNull(t.dueAt())
        t.start(5_000, 4_000) // something new arrives while held
        assertNull(t.dueAt())
        t.release(20_000)
        assertEquals(24_000L, t.dueAt())
        t.start(0, 4_000)
        t.hold(3_950)
        t.release(10_000)
        assertEquals(10_000L + PeekTimer.AFTER_TOUCH_MS, t.dueAt())
    }
}

package app.spritepal.feature.pet.hud

import app.spritepal.feature.pet.view.FramePacer
import app.spritepal.pet.Activity
import app.spritepal.pet.PetFrame
import app.spritepal.pet.SpriteInfo
import app.spritepal.pet.SpritePose
import app.spritepal.rear.RearClock
import app.spritepal.rear.RearIcon
import app.spritepal.rear.RearNotification
import app.spritepal.rear.RearSignals
import app.spritepal.stage.HudLayout
import app.spritepal.stage.HudList
import app.spritepal.stage.HudMetrics
import app.spritepal.stage.HudRect
import app.spritepal.stage.SpritePixels
import app.spritepal.stage.Stage
import app.spritepal.stage.StageStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class NotificationListTest {
    /** The phone at world scale 3: 912 x 596 px, lens 296, Back band 63, bottom strip 97, 48 dp = 132 px. */
    private val layout = HudLayout(304, 199, 177, HudMetrics.fromScreen(3, 296, 63, 97, 106, 132))
    private val icon = RearIcon.of(4, IntArray(16) { 255 })
    private fun note(key: String, alert: Long, clearable: Boolean = true) =
        RearNotification(key, "com.chat", "Chat", "Sender $key", alert, alert, 0, icon, clearable)

    private fun list(vararg items: RearNotification, openAt: Long? = 0L): NotificationList = NotificationList().also {
        it.setLayout(layout)
        it.setItems(items.toList(), 0)
        if (openAt != null) it.open(openAt)
    }

    private fun viewport(n: Int) = layout.listViewport(layout.listPanel(n * layout.listRowHeight))
    /** Centre of row [i] (unscrolled) in a list of [n]. */
    private fun rowY(i: Int, n: Int) = viewport(n).top + layout.listRowHeight * i + layout.listRowHeight / 2f
    private fun rowX(n: Int) = viewport(n).left + 30f

    private fun NotificationList.swipe(i: Int, n: Int, dx: Float, t0: Long, durationMs: Long = 300): String? {
        val x = rowX(n)
        val y = rowY(i, n)
        down(x, y, t0, null, false)
        val steps = 6
        for (s in 1..steps) move(x + dx * s / steps, y, t0 + durationMs * s / steps)
        return up(x + dx, y, t0 + durationMs)
    }

    @Test fun `rows are newest alert first, whatever order they came in`() {
        val l = list(note("old", 10), note("new", 30), note("mid", 20))
        assertEquals(listOf("new", "mid", "old"), l.frame(1_000)!!.rows.map { it.notification.key })
    }

    @Test fun `ages read now, minutes, hours, days`() {
        val now = 1_800_000_000_000L
        assertEquals("now", AgeText.of(now - 59_000, now))
        assertEquals("now", AgeText.of(now + 5_000, now)) // a clock a little ahead
        assertEquals("1 min", AgeText.of(now - 60_000, now))
        assertEquals("59 min", AgeText.of(now - 59 * 60_000L, now))
        assertEquals("2 h", AgeText.of(now - 150 * 60_000L, now))
        assertEquals("3 d", AgeText.of(now - 3 * 24 * 3_600_000L - 1, now))
    }

    @Test fun `it unrolls when opened, then holds still`() {
        val l = list(note("a", 1), openAt = 1_000)
        assertTrue(l.isOpen)
        val mid = l.frame(1_000 + NotificationList.OPEN_MS / 2)!!.reveal
        assertTrue(mid in 1 until HudList.FULL)
        assertTrue(l.animating(1_000 + NotificationList.OPEN_MS / 2))
        assertEquals(HudList.FULL, l.frame(1_000 + NotificationList.OPEN_MS)!!.reveal)
        assertFalse(l.animating(1_000 + NotificationList.OPEN_MS))
        assertNull("closed lists show nothing", list(note("a", 1), openAt = null).frame(0))
    }

    @Test fun `scrolling stays within bounds, and a short list does not scroll`() {
        val items = (1..8).map { note("k$it", it.toLong()) }.toTypedArray()
        val l = list(*items)
        val x = rowX(8)
        val y = viewport(8).bottom - 3f
        l.down(x, y, 500, null, false)
        l.move(x, y - 2_000f, 520)
        assertEquals(layout.listMaxScroll(8 * layout.listRowHeight), l.frame(530)!!.scroll)
        l.move(x, y + 2_000f, 540)
        assertEquals(0, l.frame(550)!!.scroll)
        assertNull("a scroll is no dismissal", l.up(x, y, 560))

        val short = list(note("a", 1))
        short.down(x, rowY(0, 1), 500, null, false)
        short.move(x, rowY(0, 1) - 500f, 520)
        assertEquals(0, short.frame(530)!!.scroll)
    }

    @Test fun `a row dragged past the threshold is dismissed, short of it it slides back`() {
        val l = list(note("a", 2), note("b", 1))
        val w = viewport(2).width
        val far = NotificationList.dismissDistance(layout)
        assertTrue(far in (w * 0.35f).toInt()..(w * 0.45f).toInt())

        assertNull(l.swipe(0, 2, far - 4f, 1_000, durationMs = 600))
        assertTrue("still sliding back", l.frame(1_610)!!.rows[0].slide > 0)
        assertEquals(0, l.frame(1_600 + NotificationList.SNAP_BACK_MS)!!.rows[0].slide)

        assertEquals("a", l.swipe(0, 2, far + 2f, 3_000, durationMs = 600))
        val leaving = l.frame(3_610)!!
        assertEquals("one left to count", 1, leaving.count)
        assertTrue(leaving.rows.first { it.notification.key == "a" }.slide > far)
        val collapsing = l.frame(3_600 + NotificationList.SLIDE_OUT_MS + NotificationList.COLLAPSE_MS / 2)!!
        assertTrue(collapsing.rows.first { it.notification.key == "a" }.shrink in 1 until layout.listRowHeight)
        val after = l.frame(3_600 + NotificationList.SLIDE_OUT_MS + NotificationList.COLLAPSE_MS)!!
        assertEquals(listOf("b"), after.rows.map { it.notification.key })
        assertTrue("hidden until the phone drops it", l.isHidden("a"))
        l.setItems(listOf(note("b", 1)), 4_000)
        assertFalse(l.isHidden("a"))
    }

    @Test fun `a quick flick dismisses from a short drag, either way`() {
        val l = list(note("a", 2), note("b", 1))
        val slop = NotificationList.slop(layout)
        assertEquals("a", l.swipe(0, 2, -(slop * 3), 1_000, durationMs = 40))
        val far = NotificationList.dismissDistance(layout)
        assertNull("the same distance slowly is not enough", l.swipe(1, 2, slop * 3, 2_000, durationMs = 900).also { assertTrue(slop * 3 < far) })
    }

    @Test fun `a row that cannot be cleared does not slide, and a vertical drag scrolls instead`() {
        val l = list(note("pin", 2, clearable = false), note("b", 1))
        assertNull(l.swipe(0, 2, viewport(2).width.toFloat(), 1_000))
        assertTrue(l.frame(1_400)!!.rows.all { it.slide == 0 })
        assertFalse(l.isHidden("pin"))

        val x = rowX(2)
        val y = rowY(1, 2)
        l.down(x, y, 2_000, null, false)
        l.move(x + 6f, y - 30f, 2_050)
        assertTrue("diagonal, mostly vertical: no swipe", l.frame(2_060)!!.rows.all { it.slide == 0 })
        assertNull(l.up(x + 6f, y - 30f, 2_070))
    }

    @Test fun `it closes by itself after twenty seconds without a touch, and a touch restarts that`() {
        val l = list(note("a", 1), openAt = 0)
        assertNotNull(l.frame(10_000))
        // A touch at 10 s (a scroll attempt on a short list) restarts the wait.
        l.down(rowX(1), rowY(0, 1), 10_000, null, false)
        l.up(rowX(1), rowY(0, 1), 10_050)
        l.frame(NotificationList.AUTO_CLOSE_MS + 1)
        assertTrue(l.isOpen)
        l.frame(10_050 + NotificationList.AUTO_CLOSE_MS)
        assertFalse(l.isOpen)
        assertNull(l.frame(10_050 + NotificationList.AUTO_CLOSE_MS + NotificationList.CLOSE_MS))
    }

    @Test fun `a tap outside closes it and goes nowhere, the header closes it, sliding off the header does not`() {
        val l = list(note("a", 1))
        assertTrue("open: every touch is the list's", l.claims(1f, 1f, null, onCreature = true))
        assertTrue(l.down(layout.width - 2f, layout.height - 2f, 500, null, onCreature = false))
        assertFalse(l.isOpen)
        assertTrue("the rest of that touch is still the list's", l.move(layout.width - 30f, layout.height - 2f, 520))
        assertNull(l.up(layout.width - 30f, layout.height - 2f, 540))

        val h = list(note("a", 1))
        val header = layout.listHeader(layout.listPanel(layout.listRowHeight))
        val hx = header.right - 10f
        val hy = header.top + header.height / 2f
        h.down(hx, hy, 500, null, false)
        assertTrue(h.frame(510)!!.closePressed)
        h.move(hx, header.bottom + 30f, 520)
        h.up(hx, header.bottom + 30f, 530)
        assertTrue(h.isOpen)
        h.down(header.left + 20f, hy, 560, null, false)
        h.move(header.right - 20f, hy, 580)
        h.up(header.right - 20f, hy, 590)
        assertTrue("a flick along the header is no tap", h.isOpen)
        h.down(hx, hy, 600, null, false)
        h.up(hx, hy, 650)
        assertFalse(h.isOpen)
    }

    @Test fun `the tray opens it, the creature keeps its own touches outside the tray's pixels`() {
        val l = list(note("a", 1), openAt = null)
        val tray = HudRect(layout.left, 40, layout.left + 30, 48)
        assertTrue(layout.touchTarget(tray).height >= layout.metrics.minTouch)
        assertFalse("no tray drawn: nothing to tap", l.claims(tray.left + 1f, tray.top + 1f, null, false))
        assertTrue(l.claims(tray.left + 1f, tray.top + 1f, tray, onCreature = true))
        val belowTray = tray.bottom + 6f
        assertTrue("the larger target", l.claims(tray.left + 5f, belowTray, tray, onCreature = false))
        assertFalse("the creature wins there", l.claims(tray.left + 5f, belowTray, tray, onCreature = true))
        assertTrue(l.down(tray.left + 5f, belowTray, 100, tray, false))
        assertNull(l.up(tray.left + 6f, belowTray, 150))
        assertTrue(l.isOpen)

        val dragged = list(note("a", 1), openAt = null)
        dragged.down(tray.left + 5f, 44f, 100, tray, false)
        dragged.move(tray.left + 5f + layout.metrics.minTouch, 44f, 150)
        dragged.up(tray.left + 5f + layout.metrics.minTouch, 44f, 200)
        assertFalse("a drag off the tray does not open it", dragged.isOpen)
    }

    @Test fun `when the last row goes the list closes, and so it does when the phone clears everything`() {
        val l = list(note("a", 1))
        assertEquals("a", l.swipe(0, 1, viewport(1).width * 0.6f, 1_000))
        assertTrue("open while the row slides out", l.isOpen)
        l.frame(1_300 + NotificationList.SLIDE_OUT_MS + NotificationList.COLLAPSE_MS)
        assertFalse(l.isOpen)

        val m = list(note("a", 1), note("b", 2))
        m.setItems(emptyList(), 500)
        assertFalse(m.isOpen)
    }

    @Test fun `a row the phone would not dismiss comes back`() {
        val l = list(note("a", 1))
        l.swipe(0, 1, viewport(1).width * 0.6f, 1_000)
        l.frame(1_300 + NotificationList.DISMISS_TIMEOUT_MS)
        assertFalse(l.isHidden("a"))
    }

    @Test fun `a row cleared on the phone mid-swipe is let go`() {
        val l = list(note("a", 2), note("b", 1))
        val x = rowX(2)
        val y = rowY(0, 2)
        l.down(x, y, 1_000, null, false)
        l.move(x + 40f, y, 1_100)
        l.setItems(listOf(note("b", 1)), 1_150)
        assertNull(l.up(x + 200f, y, 1_200))
        assertEquals(listOf("b"), l.frame(1_300)!!.rows.map { it.notification.key })
    }
}

class NotificationListPresenterTest {
    private val day = LocalDate.of(2026, 11, 22)
    private val icon = RearIcon.of(4, IntArray(16) { 255 })
    private fun note(key: String, alert: Long) = RearNotification(key, "com.chat", "Chat", "Sender $key", alert, alert, 0, icon)
    private val layout = HudLayout(304, 199, 177, HudMetrics.fromScreen(3, 296, 63, 97, 106, 132))
    private fun presenter() = HudPresenter(PixelFontArt).also { it.setLayout(layout) }

    @Test fun `while it shows nothing bubbles, the tray and the clock step aside, and a new one appears at the top`() {
        val p = presenter()
        p.setSignals(RearSignals(RearClock(true), listOf(note("a", 1))), 0, 1)
        p.list.open(100)
        val open = p.hud(1_000, 12, 41, day, wallMs = 10_000)
        assertNotNull(open.list)
        assertNull(open.tray)
        assertNull(open.clock)
        assertTrue("the creature may still look up", p.setSignals(RearSignals(RearClock(true), listOf(note("b", 5), note("a", 1))), 2_000, 1))
        val after = p.hud(2_100, 12, 41, day, wallMs = 10_000)
        assertNull("no bubble over the list", after.bubble)
        assertEquals(2, after.list!!.rows.size)
        assertEquals(2, after.list!!.count)
        p.list.close(3_000)
        val closed = p.hud(3_000 + NotificationList.CLOSE_MS, 12, 41, day)
        assertNull("not bubbled later either: it was seen in the list", closed.bubble)
        assertEquals(2, closed.tray!!.icons.size)
        assertNotNull(closed.clock)
    }

    @Test fun `a row swiped away leaves the tray too while the phone catches up`() {
        val p = presenter()
        p.setSignals(RearSignals(notifications = listOf(note("a", 2), note("b", 1))), 0, 1)
        p.list.open(0)
        val vp = layout.listViewport(layout.listPanel(2 * layout.listRowHeight))
        val y = vp.top + layout.listRowHeight / 2f
        p.list.down(vp.left + 20f, y, 1_000, null, false)
        p.list.move(vp.left + 20f + vp.width * 0.6f, y, 1_200)
        assertEquals("a", p.list.up(vp.left + 20f + vp.width * 0.6f, y, 1_250))
        p.list.close(1_300)
        assertEquals(1, p.hud(2_000, 12, 41, day).tray!!.icons.size)
    }

    /**
     * End to end without a device: presenter and stage stepped at the resting rate for a minute
     * with the list opened and then left alone. The unrolling draws a handful of frames, then
     * nothing until the list closes by itself at 20 s (a few frames again) and the minute turns.
     */
    @Test fun `an open list nobody touches does not draw`() {
        val stage = Stage(304, 199).also {
            it.setStyle(StageStyle(black = true))
            it.setHudMetrics(HudMetrics.fromScreen(3, 296, 63, 97, 106, 132))
        }
        val p = HudPresenter(PixelFontArt).also { it.setLayout(stage.hudLayout) }
        p.setSignals(RearSignals(RearClock(true), (1..8).map { note("k$it", it.toLong()) }), 0, 1)
        val sprite = SpritePixels(IntArray(16 * 16) { if (it % 16 in 4..11 && it / 16 >= 4) -1 else 0 }, SpriteInfo(16, 16, 4, 4, 12, 16, 7.5f, 8, false))
        val frame = PetFrame(150f, stage.floorY.toFloat(), SpritePose(), false, Activity.IDLE)
        val dt = FramePacer.RESTING_INTERVAL_NANOS / 1e9f
        stage.render(0f, frame, sprite, null, 12, 41, p.hud(0, 12, 41, day, 0))
        p.list.open(1_000)
        val drawnAt = ArrayList<Long>()
        for (step in 1..300) { // 30 s at 10 steps a second
            val t = 1_000L + step * 100L
            val hud = p.hud(t, 12, 41, day, 0)
            if (stage.wouldChange(dt, frame, 12, 41, hud)) {
                stage.render(dt, frame, sprite, null, 12, 41, hud)
                drawnAt += t
            }
        }
        val opening = drawnAt.filter { it <= 1_000 + NotificationList.OPEN_MS + 100 }
        val idle = drawnAt.filter { it > 1_000 + NotificationList.OPEN_MS + 100 && it < 1_000 + NotificationList.AUTO_CLOSE_MS }
        val closing = drawnAt.filter { it >= 1_000 + NotificationList.AUTO_CLOSE_MS }
        assertTrue("the unrolling is drawn: $drawnAt", opening.size >= 2)
        assertEquals("open and untouched: nothing drawn", emptyList<Long>(), idle)
        assertTrue("then it rolls up by itself: $closing", closing.size in 1..4)
        assertFalse(p.list.animating(31_000))
    }
}

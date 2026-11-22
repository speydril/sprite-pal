package app.spritepal.feature.pet.hud

import app.spritepal.feature.pet.view.FramePacer
import app.spritepal.feature.pet.view.PaceGovernor
import app.spritepal.feature.pet.view.clockDue
import app.spritepal.pet.Activity
import app.spritepal.pet.PetFrame
import app.spritepal.pet.SpritePose
import app.spritepal.rear.RearClock
import app.spritepal.rear.RearIcon
import app.spritepal.rear.RearMedia
import app.spritepal.rear.RearNotification
import app.spritepal.rear.RearSignals
import app.spritepal.stage.HudButton
import app.spritepal.stage.HudClock
import app.spritepal.stage.HudLayout
import app.spritepal.stage.HudMetrics
import app.spritepal.stage.Stage
import app.spritepal.stage.StageStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class HudPresenterTest {
    private val day = LocalDate.of(2026, 11, 22)
    private val icon = RearIcon.of(4, IntArray(16) { 255 })
    private fun note(key: String, alert: Long, title: String = key) = RearNotification(key, "com.chat", "Chat", title, alert, alert, 0, icon)
    private val song = RearMedia("com.music", "Music", "Bohemian Rhapsody", "Queen", playing = true, canPlayPause = true, canNext = true, canPrevious = true)

    private fun presenter(touchPx: Int = 132): HudPresenter = HudPresenter(PixelFontArt).also {
        it.setLayout(HudLayout(304, 199, 177, HudMetrics.fromScreen(3, 296, 63, 97, 106, touchPx)))
    }

    private fun HudPresenter.at(t: Long) = hud(t, 12, 41, day)

    @Test fun `notifications already there when the page starts never bubble`() {
        val p = presenter()
        assertFalse(p.setSignals(RearSignals(notifications = listOf(note("a", 1), note("b", 2))), 0, 1))
        val h = p.at(0)
        assertNull(h.bubble)
        assertEquals(2, h.tray!!.icons.size)
    }

    @Test fun `a new one bubbles for a few seconds, then rests in the tray`() {
        val p = presenter()
        p.setSignals(RearSignals(notifications = listOf(note("a", 1))), 0, 1)
        assertTrue(p.setSignals(RearSignals(notifications = listOf(note("b", 5), note("a", 1))), 1_000, -1))
        val during = p.at(2_000)
        assertNotNull(during.bubble)
        assertEquals(-1, during.bubble!!.side)
        assertEquals("the bubbled one is not also in the tray", 1, during.tray!!.icons.size)
        val after = p.at(1_000 + HudPresenter.BUBBLE_MS)
        assertNull(after.bubble)
        assertEquals(2, after.tray!!.icons.size)
    }

    @Test fun `a burst gives one bubble, the newest, and one alert`() {
        val p = presenter()
        p.setSignals(RearSignals.NONE, 0, 1)
        val burst = (1..10).map { note("k$it", it.toLong(), "Sender $it") }.reversed()
        assertTrue(p.setSignals(RearSignals(notifications = burst), 100, 1))
        assertEquals(p.at(200).bubble, presenterBubbleFor("Sender 10"))
        assertFalse("the same snapshot again alerts nothing", p.setSignals(RearSignals(notifications = burst), 300, 1))
        val tray = p.at(10_000).tray!!
        assertEquals(5, tray.icons.size)
        assertEquals(5, tray.more)
    }

    private fun presenterBubbleFor(title: String) = presenter().let { q ->
        q.setSignals(RearSignals.NONE, 0, 1)
        q.setSignals(RearSignals(notifications = listOf(note("x", 99, title))), 0, 1)
        q.at(1).bubble
    }

    @Test fun `an update that alerts again bubbles again, a removal clears the bubble`() {
        val p = presenter()
        p.setSignals(RearSignals(notifications = listOf(note("a", 1))), 0, 1)
        assertTrue(p.setSignals(RearSignals(notifications = listOf(note("a", 9))), 10, 1))
        assertNotNull(p.at(20).bubble)
        p.setSignals(RearSignals.NONE, 30, 1)
        val h = p.at(40)
        assertNull(h.bubble)
        assertNull(h.tray)
    }

    @Test fun `switching notifications off and on does not bubble the old ones again`() {
        val p = presenter()
        p.setSignals(RearSignals(notifications = listOf(note("a", 1))), 0, 1)
        p.setSignals(RearSignals.NONE, 10, 1)
        assertFalse(p.setSignals(RearSignals(notifications = listOf(note("a", 1))), 20, 1))
        assertNull(p.at(30).bubble)
    }

    @Test fun `the clock follows the signals' format, and is absent without them`() {
        val p = presenter()
        assertNull(p.at(0).clock)
        p.setSignals(RearSignals(clock = RearClock(true)), 0, 1)
        assertEquals(HudClock("12:41", "", "Sun 22 Nov"), p.at(0).clock)
        p.setSignals(RearSignals(clock = RearClock(false)), 0, 1)
        assertEquals(HudClock("12:41", "PM", "Sun 22 Nov"), p.at(0).clock)
    }

    @Test fun `the strip shows while playing and for a while after a pause`() {
        val p = presenter()
        p.setSignals(RearSignals(media = song.copy(playing = false)), 0, 1)
        assertNull("paused when first heard of: not shown", p.at(0).strip)
        p.setSignals(RearSignals(media = song), 1_000, 1)
        assertTrue(p.musicPlaying)
        assertNotNull(p.at(1_000).strip)
        p.setSignals(RearSignals(media = song.copy(playing = false)), 2_000, 1)
        assertFalse(p.at(3_000).strip!!.playing)
        assertNotNull(p.at(2_000 + HudPresenter.PAUSE_LINGER_MS - 1).strip)
        assertNull(p.at(2_000 + HudPresenter.PAUSE_LINGER_MS).strip)
        p.setSignals(RearSignals(), 200_000, 1)
        assertNull(p.at(200_000).strip)
    }

    @Test fun `play-pause flips at once and waits for the player`() {
        val p = presenter()
        p.setSignals(RearSignals(media = song), 0, 1)
        p.press(HudButton.PLAY_PAUSE, 100)
        assertEquals(HudButton.PLAY_PAUSE, p.at(120).strip!!.pressed)
        assertEquals(HudButton.PLAY_PAUSE, p.release(130))
        assertEquals("pushed in for a moment after a quick tap", HudButton.PLAY_PAUSE, p.at(200).strip!!.pressed)
        assertNull(p.at(100 + HudPresenter.MIN_PRESS_MS).strip!!.pressed)
        assertFalse("shown paused before the player says so", p.at(300).strip!!.playing)
        assertTrue("the player never confirmed: back to the truth", p.at(130 + HudPresenter.PENDING_MS).strip!!.playing)
    }

    @Test fun `a disabled button or a cancelled press asks for nothing`() {
        val p = presenter()
        p.setSignals(RearSignals(media = song.copy(canNext = false)), 0, 1)
        assertFalse(HudButton.NEXT in p.at(0).strip!!.enabled)
        p.press(HudButton.NEXT, 10)
        assertNull(p.release(20))
        p.press(HudButton.PREVIOUS, 30)
        p.cancelPress()
        assertNull(p.release(40))
    }

    @Test fun `a long title scrolls once, a step at a time, then rests cut`() {
        val p = presenter()
        p.setSignals(RearSignals(media = song.copy(title = "A very long song title that never ends at all")), 0, 1)
        val scrolls = (0L..40_000L step 100).map { p.at(it).strip!!.scroll }
        assertEquals(0, scrolls.first())
        assertTrue(scrolls.max() > 0)
        assertTrue("whole pixels, never backwards while scrolling", scrolls.zipWithNext().takeWhile { (a, b) -> b >= a }.all { (a, b) -> b - a <= 2 })
        assertEquals("then still", 0, scrolls.last())
        val rest = p.at(40_000).strip!!.text!!
        assertTrue(rest.width <= HudLayout(304, 199, 177, HudMetrics.fromScreen(3, 296, 63, 97, 106, 132)).stripTextWidth)
    }
}

class HudPiecesTest {
    @Test fun `clock text in both formats`() {
        val d = LocalDate.of(2026, 9, 28)
        assertEquals(HudClock("09:05", "", "Mon 28 Sep"), ClockText.clock(9, 5, d, true))
        assertEquals(HudClock("12:00", "AM", "Mon 28 Sep"), ClockText.clock(0, 0, d, false))
        assertEquals(HudClock("12:30", "PM", "Mon 28 Sep"), ClockText.clock(12, 30, d, false))
        assertEquals(HudClock("11:59", "PM", "Mon 28 Sep"), ClockText.clock(23, 59, d, false))
        assertEquals("Sun 1 Jan", ClockText.date(LocalDate.of(2023, 1, 1)))
    }

    @Test fun `icons shrink by area and keep their shape`() {
        val full = RearIcon.of(24, IntArray(576) { i -> if ((i % 24) < 12) 255 else 0 })
        val img = IconArt.image(full, 8, 0xff00ff00.toInt())!!
        assertEquals(8, img.width)
        assertTrue((0 until 8).all { y -> img.argb[y * 8] != 0 && img.argb[y * 8 + 7] == 0 })
        assertNull(IconArt.image(RearIcon.of(4, IntArray(16)), 4, 0))
    }

    @Test fun `icon colours stay visible on the light bubble`() {
        val ink = 0xff2a2440.toInt()
        assertEquals(ink, IconArt.colorOn(0, ink))
        val pale = IconArt.colorOn(0xfff0f0f0.toInt(), ink)
        val r = (pale shr 16) and 0xff
        assertTrue(r < 200)
        assertEquals(0xff25b04f.toInt(), IconArt.colorOn(0xff25b04f.toInt(), ink))
    }

    @Test fun `the marquee holds, scrolls in whole pixels, holds, ends`() {
        assertNull(Marquee.offset(0, 0, 10))
        assertEquals(0, Marquee.offset(1_999, 30, 10))
        assertEquals(10, Marquee.offset(3_000, 30, 10))
        assertEquals(30, Marquee.offset(5_000 + Marquee.HOLD_END_MS - 1, 30, 10))
        assertNull(Marquee.offset(5_000 + Marquee.HOLD_END_MS, 30, 10))
    }

    @Test fun `cutting an image ends at a gap and adds the ellipsis`() {
        val text = app.spritepal.stage.PixelFont.render("Bohemian", 1, -1)!!
        val dots = app.spritepal.stage.PixelFont.render("…", 1, -1)!!
        val cut = ellipsized(text, 25, dots)
        assertTrue(cut.width <= 25)
        assertEquals(text, ellipsized(text, 500, dots))
    }
}

class HudPacingTest {
    @Test fun `the clock is read on the first step and then once a second`() {
        assertTrue(clockDue(5_000_000, Long.MIN_VALUE, 1_000))
        assertFalse(clockDue(5_000_500, 5_000_000, 1_000))
        assertTrue(clockDue(5_001_000, 5_000_000, 1_000))
    }

    @Test fun `a note hummed while standing calmly does not raise the frame rate`() {
        val g = PaceGovernor()
        val idle = PetFrame(10f, 10f, SpritePose(leanPx = 1), false, Activity.IDLE)
        repeat(30) { g.onStep(0.1f, idle, fxSpawned = false, fingerDown = false) }
        assertFalse(g.active)
        g.onStep(0.1f, idle, fxSpawned = true, fingerDown = false)
        assertFalse(g.active)
        g.onStep(0.1f, idle.copy(activity = Activity.HAPPY), fxSpawned = true, fingerDown = false)
        assertTrue(g.active)
    }

    /**
     * End to end without a device: the presenter and the stage stepped at the resting rate for a
     * minute of a standing creature with clock and tray. Only the minute turning draws a frame.
     */
    @Test fun `an idle minute with clock and tray draws one frame`() {
        val stage = Stage(304, 199).also {
            it.setStyle(StageStyle(black = true))
            it.setHudMetrics(HudMetrics.fromScreen(3, 296, 63, 97, 106, 132))
        }
        val p = HudPresenter(PixelFontArt).also { it.setLayout(stage.hudLayout) }
        p.setSignals(RearSignals(RearClock(true), listOf(RearNotification("a", "p", "A", "Anna", 1, 1, 0, RearIcon.of(4, IntArray(16) { 255 })))), 0, 1)
        val sprite = app.spritepal.stage.SpritePixels(IntArray(16 * 16) { if (it % 16 in 4..11 && it / 16 >= 4) -1 else 0 },
            app.spritepal.pet.SpriteInfo(16, 16, 4, 4, 12, 16, 7.5f, 8, false))
        val frame = PetFrame(150f, stage.floorY.toFloat(), SpritePose(), false, Activity.IDLE)
        val dt = FramePacer.RESTING_INTERVAL_NANOS / 1e9f
        var drawn = 0
        var minute = 41
        stage.render(0f, frame, sprite, null, 12, minute, p.hud(0, 12, minute, LocalDate.of(2026, 11, 22)))
        for (step in 1..600) { // 60 s at 10 steps a second
            val t = step * 100L
            if (step == 300) minute = 42
            val hud = p.hud(t, 12, minute, LocalDate.of(2026, 11, 22))
            if (stage.wouldChange(dt, frame, 12, minute, hud)) {
                stage.render(dt, frame, sprite, null, 12, minute, hud)
                drawn++
            }
        }
        assertEquals(1, drawn)
    }
}

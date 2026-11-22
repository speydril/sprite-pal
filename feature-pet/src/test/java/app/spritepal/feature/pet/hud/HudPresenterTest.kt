package app.spritepal.feature.pet.hud

import app.spritepal.feature.pet.view.FramePacer
import app.spritepal.feature.pet.view.PaceGovernor
import app.spritepal.feature.pet.view.SignalReactions
import app.spritepal.feature.pet.view.clockDue
import app.spritepal.pet.Activity
import app.spritepal.pet.PetFrame
import app.spritepal.pet.SpritePose
import app.spritepal.rear.RearClock
import app.spritepal.rear.RearIcon
import app.spritepal.rear.RearMedia
import app.spritepal.rear.RearNotification
import app.spritepal.rear.RearSignals
import app.spritepal.stage.Hud
import app.spritepal.stage.HudClock
import app.spritepal.stage.HudMetrics
import app.spritepal.stage.Stage
import app.spritepal.stage.StageStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class HudPresenterTest {
    private val day = LocalDate.of(2026, 11, 22)

    @Test fun `the clock follows the signals' format, and is absent without them`() {
        val p = HudPresenter()
        assertNull(p.hud(12, 41, day).clock)
        p.setSignals(RearSignals(clock = RearClock(true)))
        assertEquals(HudClock("12:41", "", "Sun 22 Nov"), p.hud(12, 41, day).clock)
        p.setSignals(RearSignals(clock = RearClock(false)))
        assertEquals(HudClock("12:41", "PM", "Sun 22 Nov"), p.hud(12, 41, day).clock)
    }

    @Test fun `the world shows the clock only - notifications and music are not drawn in it`() {
        val p = HudPresenter()
        val n = RearNotification("a", "com.chat", "Chat", "Anna", 1, 1, icon = RearIcon.of(4, IntArray(16) { 255 }))
        val m = RearMedia("com.music", "Music", "Song", "Artist", true, true, true, true)
        p.setSignals(RearSignals(RearClock(true), listOf(n), m))
        assertEquals(Hud(clock = HudClock("12:41", "", "Sun 22 Nov")), p.hud(12, 41, day))
    }

    @Test fun `the same hud is handed out until the minute, the date or the format changes`() {
        val p = HudPresenter()
        assertSame(Hud.NONE, p.hud(12, 41, day))
        p.setSignals(RearSignals(clock = RearClock(true)))
        val first = p.hud(12, 41, day)
        assertSame(first, p.hud(12, 41, day))
        // Other signals with the same clock change nothing the HUD shows.
        p.setSignals(RearSignals(clock = RearClock(true), media = RearMedia("m", "M", "Song", "", true, true, true, true)))
        assertSame(first, p.hud(12, 41, day))

        val nextMinute = p.hud(12, 42, day)
        assertNotSame(first, nextMinute)
        assertEquals(HudClock("12:42", "", "Sun 22 Nov"), nextMinute.clock)
        val nextDay = p.hud(12, 42, day.plusDays(1))
        assertEquals(HudClock("12:42", "", "Mon 23 Nov"), nextDay.clock)
        p.setSignals(RearSignals(clock = RearClock(false)))
        assertEquals(HudClock("12:42", "PM", "Mon 23 Nov"), p.hud(12, 42, day.plusDays(1)).clock)
        // Clock switched off, then on again: shown again, at the current time.
        p.setSignals(RearSignals.NONE)
        assertSame(Hud.NONE, p.hud(12, 43, day))
        p.setSignals(RearSignals(clock = RearClock(true)))
        assertEquals(HudClock("12:43", "", "Sun 22 Nov"), p.hud(12, 43, day).clock)
    }

    @Test fun `clock text in both formats`() {
        val d = LocalDate.of(2026, 9, 28)
        assertEquals(HudClock("09:05", "", "Mon 28 Sep"), ClockText.clock(9, 5, d, true))
        assertEquals(HudClock("12:00", "AM", "Mon 28 Sep"), ClockText.clock(0, 0, d, false))
        assertEquals(HudClock("12:30", "PM", "Mon 28 Sep"), ClockText.clock(12, 30, d, false))
        assertEquals(HudClock("11:59", "PM", "Mon 28 Sep"), ClockText.clock(23, 59, d, false))
        assertEquals("Sun 1 Jan", ClockText.date(LocalDate.of(2023, 1, 1)))
    }
}

class SignalReactionsTest {
    private fun note(key: String, alert: Long) = RearNotification(key, "com.chat", "Chat", key, alert, alert)
    private val song = RearMedia("com.music", "Music", "Song", "Artist", playing = true, canPlayPause = true, canNext = true, canPrevious = true)

    @Test fun `notifications there when the page starts are no news, an arrival makes it perk up once`() {
        val r = SignalReactions()
        assertFalse(r.onSignals(RearSignals(notifications = listOf(note("a", 1)))))
        assertTrue(r.onSignals(RearSignals(notifications = listOf(note("b", 5), note("a", 1)))))
        assertFalse("the same snapshot again", r.onSignals(RearSignals(notifications = listOf(note("b", 5), note("a", 1)))))
    }

    @Test fun `a burst is one perk-up, and a repost that alerts again is another`() {
        val r = SignalReactions()
        r.onSignals(RearSignals.NONE)
        assertTrue(r.onSignals(RearSignals(notifications = (1..10).map { note("k$it", it.toLong()) })))
        assertTrue(r.onSignals(RearSignals(notifications = listOf(note("k1", 99)))))
    }

    @Test fun `switching notifications off and on does not make it perk up for the old ones`() {
        val r = SignalReactions()
        r.onSignals(RearSignals(notifications = listOf(note("a", 1))))
        r.onSignals(RearSignals.NONE)
        assertFalse(r.onSignals(RearSignals(notifications = listOf(note("a", 1)))))
    }

    @Test fun `it sways while music plays, not while paused or without a player`() {
        val r = SignalReactions()
        assertFalse(r.musicPlaying)
        r.onSignals(RearSignals(media = song))
        assertTrue(r.musicPlaying)
        r.onSignals(RearSignals(media = song.copy(playing = false)))
        assertFalse(r.musicPlaying)
        r.onSignals(RearSignals(media = song))
        r.onSignals(RearSignals())
        assertFalse(r.musicPlaying)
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
     * minute of a standing creature, with a clock and notifications and music in the signals.
     * Only the minute turning draws a frame.
     */
    @Test fun `an idle minute with the clock draws one frame, whatever else the signals carry`() {
        val stage = Stage(304, 199).also {
            it.setStyle(StageStyle(black = true))
            it.setHudMetrics(HudMetrics.fromScreen(3, 296, 106))
        }
        val p = HudPresenter()
        p.setSignals(
            RearSignals(
                RearClock(true),
                listOf(RearNotification("a", "p", "A", "Anna", 1, 1, 0, RearIcon.of(4, IntArray(16) { 255 }))),
                RearMedia("m", "M", "Song", "", true, true, true, true),
            ),
        )
        val sprite = app.spritepal.stage.SpritePixels(IntArray(16 * 16) { if (it % 16 in 4..11 && it / 16 >= 4) -1 else 0 },
            app.spritepal.pet.SpriteInfo(16, 16, 4, 4, 12, 16, 7.5f, 8, false))
        val frame = PetFrame(150f, stage.floorY.toFloat(), SpritePose(), false, Activity.IDLE)
        val dt = FramePacer.RESTING_INTERVAL_NANOS / 1e9f
        var drawn = 0
        var minute = 41
        val day = LocalDate.of(2026, 11, 22)
        stage.render(0f, frame, sprite, null, 12, minute, p.hud(12, minute, day))
        for (step in 1..600) { // 60 s at 10 steps a second
            if (step == 300) minute = 42
            val hud = p.hud(12, minute, day)
            if (stage.wouldChange(dt, frame, 12, minute, hud)) {
                stage.render(dt, frame, sprite, null, 12, minute, hud)
                drawn++
            }
        }
        assertEquals(1, drawn)
    }
}

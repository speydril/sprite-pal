package app.spritepal.feature.glance

import app.spritepal.feature.glance.music.NowPlaying
import app.spritepal.feature.glance.music.PlaybackClock
import app.spritepal.feature.glance.shade.PeekPlanner
import app.spritepal.feature.glance.shade.ShadeModel
import app.spritepal.feature.glance.ui.Accent
import app.spritepal.rear.RearMedia
import app.spritepal.rear.RearNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatsTest {
    @Test fun `relative times read now, minutes, hours, days`() {
        val t = 1_000_000_000L
        assertEquals("now", RelativeTime.of(t, t))
        assertEquals("now", RelativeTime.of(t, t + 59_999))
        assertEquals("now", RelativeTime.of(t + 5_000, t)) // a clock a little behind
        assertEquals("1 min", RelativeTime.of(t, t + 60_000))
        assertEquals("59 min", RelativeTime.of(t, t + 59 * 60_000L))
        assertEquals("1 h", RelativeTime.of(t, t + 60 * 60_000L))
        assertEquals("23 h", RelativeTime.of(t, t + 23 * 3_600_000L + 59 * 60_000L))
        assertEquals("3 d", RelativeTime.of(t, t + 3 * 86_400_000L))
    }

    @Test fun `the label next changes on the next whole minute since`() {
        assertEquals(60_000L, RelativeTime.nextChangeAt(0, 10_000))
        assertEquals(120_000L, RelativeTime.nextChangeAt(0, 60_000))
    }

    @Test fun `positions and lengths read as clocks do`() {
        assertEquals("0:00", TimeText.of(0))
        assertEquals("0:42", TimeText.of(42_900))
        assertEquals("3:27", TimeText.of(207_000))
        assertEquals("1:02:03", TimeText.of(3_723_000))
        assertEquals("0:00", TimeText.of(-5))
    }
}

class ShadeModelTest {
    private fun n(key: String, alert: Long, clearable: Boolean = true) = RearNotification(key, "p", "App", key, alert, alert, clearable = clearable)

    @Test fun `newest first`() {
        val m = ShadeModel()
        m.setItems(listOf(n("a", 1), n("c", 3), n("b", 2)), 0)
        assertEquals(listOf("c", "b", "a"), m.visible(0).map { it.key })
    }

    @Test fun `a swiped card hides at once and stays hidden until the phone drops it`() {
        val m = ShadeModel()
        m.setItems(listOf(n("a", 1), n("b", 2)), 0)
        assertTrue(m.dismiss("a", 100))
        assertEquals(listOf("b"), m.visible(200).map { it.key })
        m.setItems(listOf(n("b", 2)), 300) // the phone dropped it
        m.setItems(listOf(n("a", 9), n("b", 2)), 400) // posted again later: shows
        assertEquals(listOf("a", "b"), m.visible(400).map { it.key })
    }

    @Test fun `if the phone refuses, the card comes back after a while`() {
        val m = ShadeModel()
        m.setItems(listOf(n("a", 1)), 0)
        m.dismiss("a", 1_000)
        assertEquals(1_000 + ShadeModel.REFUSED_AFTER_MS, m.nextExpiryAt())
        assertTrue(m.visible(1_000 + ShadeModel.REFUSED_AFTER_MS - 1).isEmpty())
        assertEquals(listOf("a"), m.visible(1_000 + ShadeModel.REFUSED_AFTER_MS).map { it.key })
        assertNull(m.nextExpiryAt())
    }

    @Test fun `a card that cannot be cleared does not go, and clear leaves it`() {
        val m = ShadeModel()
        m.setItems(listOf(n("a", 1), n("pin", 2, clearable = false), n("b", 3)), 0)
        assertFalse(m.dismiss("pin", 10))
        assertFalse(m.dismiss("unknown", 10))
        assertTrue(m.anyClearable)
        assertEquals(setOf("a", "b"), m.dismissAll(20).toSet())
        assertEquals(listOf("pin"), m.visible(30).map { it.key })
        assertFalse(m.anyClearable)
        assertTrue("nothing left to clear", m.dismissAll(40).isEmpty())
    }
}

class PeekPlannerTest {
    private fun n(key: String, alert: Long, title: String = key, pkg: String = "p.$key") = RearNotification(key, pkg, "App $key", title, alert, alert)

    @Test fun `one arrival is one card, with its app and sender`() {
        val p = PeekPlanner().arrive(listOf(n("a", 1, "Anna")))!!
        assertEquals(1, p.count)
        assertEquals("a", p.lead.key)
        assertEquals(listOf("Anna"), p.names)
    }

    @Test fun `arrivals while it shows join it - one card saying how many and from whom, newest first`() {
        val planner = PeekPlanner()
        planner.arrive(listOf(n("a", 1, "Anna")))
        val p = planner.arrive(listOf(n("c", 3, "Gmail", pkg = "mail"), n("b", 2, "Ben")))!!
        assertEquals(3, p.count)
        assertEquals("c", p.lead.key)
        assertEquals(listOf("Gmail", "Ben", "Anna"), p.names)
        assertEquals(3, p.icons.size)
        assertNull(planner.arrive(emptyList()))
    }

    @Test fun `the same sender twice is one name, the same app one icon, and a re-alert moves to the front`() {
        val planner = PeekPlanner()
        planner.arrive(listOf(n("a", 1, "Anna", pkg = "chat"), n("b", 2, "Anna", pkg = "chat")))
        val p = planner.arrive(listOf(n("a", 5, "Anna", pkg = "chat")))!!
        assertEquals(2, p.count)
        assertEquals("a", p.lead.key)
        assertEquals(listOf("Anna"), p.names)
        assertEquals(1, p.icons.size)
    }

    @Test fun `dismissed on the phone meanwhile - off the card, and no card when none is left`() {
        val planner = PeekPlanner()
        planner.arrive(listOf(n("a", 1), n("b", 2)))
        assertEquals(1, planner.retain(setOf("a", "x"))!!.count)
        assertNull(planner.retain(emptySet()))
    }

    @Test fun `after the card goes the next arrival starts afresh`() {
        val planner = PeekPlanner()
        planner.arrive(listOf(n("a", 1), n("b", 2)))
        planner.clear()
        assertEquals(1, planner.arrive(listOf(n("c", 3)))!!.count)
    }
}

class NowPlayingTest {
    private val song = RearMedia(
        "m", "Music", "Song", "Artist", playing = true, canPlayPause = true, canNext = true, canPrevious = true,
        durationMs = 200_000, positionMs = 10_000, speed = 1f, positionUpdatedAt = 50_000, canSeek = true,
    )

    @Test fun `the pill shows while playing and for a while after a pause, not for one already paused`() {
        val n = NowPlaying()
        n.update(song.copy(playing = false, speed = 0f), 0, 0)
        assertFalse(n.pillShown(0))
        n.update(song, 1_000, 0)
        assertTrue(n.pillShown(1_000))
        n.update(song.copy(playing = false, speed = 0f), 2_000, 0)
        assertTrue(n.pillShown(2_000 + NowPlaying.LINGER_MS - 1))
        assertEquals(2_000 + NowPlaying.LINGER_MS, n.pillRecheckAt())
        assertFalse(n.pillShown(2_000 + NowPlaying.LINGER_MS))
        n.update(null, 3_000, 0)
        assertFalse(n.pillShown(3_000))
        assertNull(n.pillRecheckAt())
    }

    @Test fun `play-pause shows its result at once and waits for the player, then the truth`() {
        val n = NowPlaying()
        n.update(song, 0, 0)
        assertTrue(n.tapPlayPause(100))
        assertFalse("shows paused before the player says so", n.displayedPlaying(200))
        assertTrue("the player never confirmed", n.displayedPlaying(100 + NowPlaying.PENDING_MS))
        n.tapPlayPause(5_000)
        n.update(song.copy(playing = false, speed = 0f), 5_100, 0)
        assertFalse(n.displayedPlaying(5_200 + NowPlaying.PENDING_MS))
        assertFalse(NowPlaying().apply { update(song.copy(canPlayPause = false), 0, 0) }.tapPlayPause(1))
    }

    @Test fun `the position moves on by itself while playing and stands while paused`() {
        val n = NowPlaying()
        n.update(song, 0, 50_000)
        assertEquals(10_000L, n.position(50_000))
        assertEquals(15_000L, n.position(55_000))
        n.update(song.copy(playing = false, speed = 0f, positionMs = 15_000, positionUpdatedAt = 55_000), 0, 55_000)
        assertEquals(15_000L, n.position(90_000))
    }

    @Test fun `a scrub shows its position until the player reports one near it, or a while passes`() {
        val n = NowPlaying()
        n.update(song, 0, 50_000)
        assertTrue(n.seek(120_000, 51_000))
        assertEquals(120_000L, n.position(51_000))
        assertEquals("moves on from there", 121_000L, n.position(52_000))
        n.update(song.copy(positionMs = 120_500, positionUpdatedAt = 52_000), 0, 52_000)
        assertEquals(121_500L, n.position(53_000))
        n.seek(500_000, 60_000)
        assertEquals("kept within the track", 200_000L, n.position(60_000))
        assertEquals("the player ignored it", song.positionAt(60_000 + NowPlaying.PENDING_MS), NowPlaying().apply { update(song, 0, 0); seek(1, 60_000) }.position(60_000 + NowPlaying.PENDING_MS))
    }

    @Test fun `no seeking where the player cannot, or the length is unknown`() {
        assertFalse(NowPlaying().apply { update(song.copy(canSeek = false), 0, 0) }.seek(1, 0))
        assertFalse(NowPlaying().apply { update(song.copy(durationMs = 0), 0, 0) }.seek(1, 0))
        assertFalse(NowPlaying().seek(1, 0))
    }
}

class PlaybackClockTest {
    @Test fun `while playing it ticks when the shown second changes, and not at all while paused`() {
        assertEquals(1000L, PlaybackClock.nextTickMs(42_000, 1f))
        assertEquals(250L, PlaybackClock.nextTickMs(42_750, 1f))
        assertEquals(500L, PlaybackClock.nextTickMs(42_000, 2f))
        assertEquals("never a busy loop", 50L, PlaybackClock.nextTickMs(42_999, 1f))
        assertNull(PlaybackClock.nextTickMs(42_000, 0f))
        assertNull(PlaybackClock.nextTickMs(-1, 1f))
    }

    @Test fun `a minute of playback costs sixty ticks`() {
        var pos = 0L
        var ticks = 0
        while (pos < 60_000) {
            pos += PlaybackClock.nextTickMs(pos, 1f)!!
            ticks++
        }
        assertEquals(60, ticks)
    }

    @Test fun `the bar's share stays within the track`() {
        assertEquals(0.5f, PlaybackClock.fraction(100, 200), 0f)
        assertEquals(1f, PlaybackClock.fraction(300, 200), 0f)
        assertEquals(0f, PlaybackClock.fraction(100, 0), 0f)
    }
}

class WashTest {
    @Test fun `the wash blur evens out colours and keeps a flat field flat`() {
        val n = 8
        val flat = IntArray(n * n) { 0xFF336699.toInt() }
        app.spritepal.feature.glance.music.Wash.blur(flat, n)
        assertTrue(flat.all { it == 0xFF336699.toInt() })
        val split = IntArray(n * n) { if (it % n < n / 2) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        app.spritepal.feature.glance.music.Wash.blur(split, n)
        val mid = split[3] and 0xFF
        assertTrue("the edge softened: $mid", mid in 1..254)
        assertTrue("opaque", split.all { it ushr 24 == 0xFF })
    }
}

class AccentTest {
    @Test fun `every app colour is lifted until it reads on dark glass`() {
        for (c in listOf(0xFF000000.toInt(), 0xFF1A237E.toInt(), 0xFF25B04F.toInt(), 0xFFD93025.toInt(), 0xFF8E44D0.toInt())) {
            assertTrue(Integer.toHexString(c), Accent.luminance(Accent.onDark(c)) >= Accent.MIN_LUMINANCE)
        }
        assertEquals("already light enough: kept", 0xFFFFD54F.toInt(), Accent.onDark(0xFFFFD54F.toInt()))
        assertTrue("no colour: near white", Accent.luminance(Accent.onDark(0)) > 0.8f)
    }
}

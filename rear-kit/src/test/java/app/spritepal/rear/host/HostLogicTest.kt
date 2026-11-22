package app.spritepal.rear.host

import app.spritepal.rear.PanelConfig
import app.spritepal.rear.RearConfig
import app.spritepal.rear.ShellGesture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RearWindowPolicyTest {
    @Test
    fun keepScreenOnOnlyOnTheRear() {
        assertTrue(RearWindowPolicy.keepScreenOn(onDefaultDisplay = false))
        assertFalse(RearWindowPolicy.keepScreenOn(onDefaultDisplay = true))
    }
}

class RearLaunchConfigTest {
    private val saved = RearConfig(PanelConfig(dimAfterMinutes = 1), mapOf("pet" to """{"spriteId":"0143"}"""))
    private val shown = RearConfig(PanelConfig(dimAfterMinutes = 2), mapOf("pet" to """{"spriteId":"0006"}"""))

    @Test
    fun extraWinsThenProcessMemoryThenSavedNeverBareDefaults() {
        val extra = RearConfig(PanelConfig(dimAfterMinutes = 3), mapOf("pet" to """{"spriteId":"0025"}"""))
        assertEquals(
            extra to RearLaunchConfig.Source.LAUNCH_EXTRA,
            RearLaunchConfig.choose(RearLaunchConfig.sign(extra.toJson(), "t0ken"), "t0ken", shown, "pet") { saved },
        )
        assertEquals(shown to RearLaunchConfig.Source.PROCESS_MEMORY, RearLaunchConfig.choose(null, "t0ken", shown, "pet") { saved })
        assertEquals(saved to RearLaunchConfig.Source.SAVED, RearLaunchConfig.choose(null, "t0ken", null, "pet") { saved })
        assertEquals(saved to RearLaunchConfig.Source.SAVED, RearLaunchConfig.choose("", "t0ken", null, "pet") { saved })
    }

    @Test
    fun oldFlatExtraIsReadForTheDefaultPage() {
        val (c, source) = RearLaunchConfig.choose(RearLaunchConfig.sign("""{"spriteId":"0025","dimAfterMinutes":9}""", "t0ken"), "t0ken", null, "pet") { saved }
        assertEquals(RearLaunchConfig.Source.LAUNCH_EXTRA, source)
        assertEquals(9, c.panel.dimAfterMinutes)
        assertTrue(c.pageConfig("pet")!!.contains("0025"))
    }

    @Test
    fun anExtraThatIsNotOursIsIgnored() {
        val forged = """{"gestures":{"swipeRight":"notifications.dismissall"},"dimAfterMinutes":0}"""
        // No token, a wrong token, or no token made yet on this phone: never the extra.
        assertEquals(shown to RearLaunchConfig.Source.PROCESS_MEMORY, RearLaunchConfig.choose(forged, "t0ken", shown, "pet") { saved })
        assertEquals(saved to RearLaunchConfig.Source.SAVED, RearLaunchConfig.choose(RearLaunchConfig.sign(forged, "guess"), "t0ken", null, "pet") { saved })
        assertEquals(saved to RearLaunchConfig.Source.SAVED, RearLaunchConfig.choose(forged, null, null, "pet") { saved })
        assertFalse(RearLaunchConfig.trusted("not json", "t0ken"))
        assertFalse(RearLaunchConfig.trusted(RearLaunchConfig.sign(forged, ""), ""))
        assertTrue(RearLaunchConfig.trusted(RearLaunchConfig.sign(forged, "t0ken"), "t0ken"))
    }

    @Test
    fun savedIsOnlyReadWhenNeeded() {
        var reads = 0
        RearLaunchConfig.choose(RearLaunchConfig.sign("{}", "t0ken"), "t0ken", null, "pet") { reads++; saved }
        RearLaunchConfig.choose(null, "t0ken", shown, "pet") { reads++; saved }
        assertEquals(0, reads)
    }
}

class SwipeRecognizerTest {
    // At density 2.8 (the fake rear screen's 450 dpi): 40 dp is 112 px, 56 dp about 157 px.
    private val t = SwipeThresholds.forDensity(2.8f)
    private val w = 904
    private val h = 572
    private val backBand = 62
    private val bottomStrip = 93

    private fun recognizer() = SwipeRecognizer(t).apply { setStartArea(w, h, backBand, bottomStrip) }

    /** Down at (x0, y0), moves in [steps] even steps to (x1, y1) over [ms], then up. */
    private fun swipe(
        r: SwipeRecognizer,
        x0: Float, y0: Float, x1: Float, y1: Float,
        ms: Long, steps: Int = 10, claimed: Boolean = false,
    ): ShellGesture? {
        r.down(x0, y0, 1000L, claimed)
        for (i in 1..steps) {
            val f = i / steps.toFloat()
            r.move(x0 + (x1 - x0) * f, y0 + (y1 - y0) * f, 1000L + (ms * f).toLong())?.let { return it }
        }
        return r.up(x1, y1, 1000L + ms)
    }

    @Test fun `thresholds live in one place and scale with density`() {
        assertEquals(40f * 2.8f, t.minDistancePx, 0.01f)
        assertEquals(56f * 2.8f, t.claimedMinDistancePx, 0.01f)
        assertEquals(SwipeThresholds.MAX_DURATION_MS, t.maxDurationMs)
        assertEquals(1.5f, t.minHorizontalRatio)
    }

    @Test fun `quick horizontal swipes in both directions`() {
        assertEquals(ShellGesture.SWIPE_LEFT, swipe(recognizer(), 700f, 300f, 350f, 310f, ms = 200))
        assertEquals(ShellGesture.SWIPE_RIGHT, swipe(recognizer(), 350f, 300f, 700f, 290f, ms = 200))
    }

    @Test fun `recognised the moment the distance is covered, and only once`() {
        val r = recognizer()
        r.down(400f, 300f, 0L, claimedByPage = false)
        assertNull(r.move(500f, 300f, 50L))
        assertEquals(ShellGesture.SWIPE_RIGHT, r.move(520f, 300f, 100L))
        assertNull(r.move(700f, 300f, 150L))
        assertNull(r.up(750f, 300f, 200L))
    }

    @Test fun `a tap or a short flick is not a swipe`() {
        assertNull(swipe(recognizer(), 500f, 300f, 502f, 301f, ms = 80, steps = 2))
        assertNull(swipe(recognizer(), 500f, 300f, 600f, 300f, ms = 100))
        // A thumb's flick as measured on the phone: a third of the free column in 130 ms.
        assertEquals(ShellGesture.SWIPE_RIGHT, swipe(recognizer(), 500f, 300f, 680f, 250f, ms = 130))
    }

    @Test fun `a slow drag is left to the page`() {
        assertNull(swipe(recognizer(), 700f, 300f, 300f, 300f, ms = 3_000))
        // Covers the distance only after the time is up.
        val r = recognizer()
        r.down(700f, 300f, 0L, claimedByPage = false)
        assertNull(r.move(690f, 300f, SwipeThresholds.MAX_DURATION_MS + 1))
        assertNull(r.move(300f, 300f, SwipeThresholds.MAX_DURATION_MS + 20))
    }

    @Test fun `mostly vertical or diagonal is not a horizontal swipe`() {
        assertNull(swipe(recognizer(), 500f, 100f, 520f, 450f, ms = 200))
        assertNull(swipe(recognizer(), 400f, 100f, 650f, 300f, ms = 200)) // dx 250 < 1.5 * dy 200
    }

    @Test fun `a quick flick and off is a swipe even on a touch the page claims, judged at the lift`() {
        val r = recognizer()
        r.down(700f, 300f, 0L, claimedByPage = true)
        assertNull("not while the finger is down: it may yet turn back", r.move(450f, 300f, 100L))
        assertEquals(ShellGesture.SWIPE_LEFT, r.up(450f, 300f, 130L))
        // A thumb's flick across the creature, as measured on the phone.
        assertEquals(ShellGesture.SWIPE_RIGHT, swipe(recognizer(), 400f, 300f, 580f, 270f, ms = 200, claimed = true))
    }

    @Test fun `a rub, a short or a slanted swipe on a claimed touch stays with the page`() {
        // Far enough for an unclaimed swipe, not for a claimed one.
        assertNull(swipe(recognizer(), 700f, 300f, 570f, 300f, ms = 150, claimed = true))
        // Far enough, but the finger stayed down as long as a rub does.
        assertNull(swipe(recognizer(), 700f, 300f, 300f, 300f, ms = 350, claimed = true))
        // Far and fast, but slanted.
        assertNull(swipe(recognizer(), 700f, 300f, 400f, 120f, ms = 150, claimed = true))
        // A rub: across and back again, ending where it began.
        val r = recognizer()
        r.down(500f, 300f, 0L, claimedByPage = true)
        assertNull(r.move(700f, 300f, 120L))
        assertNull(r.up(510f, 300f, 240L))
    }

    @Test fun `a press and hold then a throw on a claimed touch is not a swipe`() {
        val r = recognizer()
        r.down(700f, 300f, 0L, claimedByPage = true)
        assertNull(r.move(700f, 300f, 260L)) // held: the page has picked it up
        assertNull(r.move(300f, 300f, 320L))
        assertNull(r.up(200f, 300f, 340L))
    }

    @Test fun `a touch the page claims exclusively is never a swipe, however decisive`() {
        val r = recognizer()
        r.down(700f, 300f, 0L, claimedByPage = true, exclusive = true)
        assertNull(r.move(400f, 300f, 60L))
        assertNull(r.up(100f, 300f, 100L))
        // The next touch is judged afresh.
        assertEquals(ShellGesture.SWIPE_LEFT, swipe(r, 700f, 300f, 300f, 300f, ms = 150))
    }

    @Test fun `swipes may not start in the Back band or the bottom strip`() {
        assertNull(swipe(recognizer(), (w - 10).toFloat(), 300f, 400f, 300f, ms = 150))
        assertNull(swipe(recognizer(), 400f, (h - 20).toFloat(), 750f, (h - 30).toFloat(), ms = 150))
        // Just inside both is fine, and ending in them is fine.
        assertEquals(ShellGesture.SWIPE_LEFT, swipe(recognizer(), (w - backBand - 1).toFloat(), (h - bottomStrip - 1).toFloat(), 400f, 470f, ms = 150))
        assertEquals(ShellGesture.SWIPE_RIGHT, swipe(recognizer(), 400f, 300f, (w - 2).toFloat(), 300f, ms = 150))
    }

    @Test fun `without reserved strips the whole view is a start area`() {
        val r = SwipeRecognizer(t).apply { setStartArea(w, h, 0, 0) }
        assertEquals(ShellGesture.SWIPE_LEFT, swipe(r, (w - 2).toFloat(), (h - 2).toFloat(), 300f, (h - 2).toFloat(), ms = 150))
    }

    @Test fun `a second finger or a cancel ends the attempt`() {
        val r = recognizer()
        r.down(700f, 300f, 0L, claimedByPage = false)
        r.abandon()
        assertNull(r.move(300f, 300f, 100L))
        // The next touch is judged afresh.
        assertEquals(ShellGesture.SWIPE_LEFT, swipe(r, 700f, 300f, 300f, 300f, ms = 150))
    }

    @Test fun `recognised on lift when there were no moves in between`() {
        val r = recognizer()
        r.down(700f, 300f, 0L, claimedByPage = false)
        assertEquals(ShellGesture.SWIPE_LEFT, r.up(300f, 300f, 120L))
    }
}

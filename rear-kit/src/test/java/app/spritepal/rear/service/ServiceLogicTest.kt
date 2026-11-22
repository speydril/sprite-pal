package app.spritepal.rear.service

import app.spritepal.rear.RearAction
import app.spritepal.rear.RearActionScope
import app.spritepal.rear.shell.RearUserService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RearPowerTrackerTest {
    private val window = 1_500L

    @Test
    fun litNowCounts() {
        val t = RearPowerTracker(window)
        assertTrue(t.litAtLock(10_000L, onNow = true))
    }

    @Test
    fun wentDarkJustBeforeTheLockCounts() {
        val t = RearPowerTracker(window)
        t.observe(true, 0L)
        // Lit for an hour without any display event, then the lock's own power-down edge.
        t.observe(false, 3_600_000L)
        assertTrue(t.litAtLock(3_600_400L, onNow = false))
    }

    @Test
    fun darkLongBeforeTheLockDoesNot() {
        val t = RearPowerTracker(window)
        t.observe(true, 0L)
        t.observe(false, 10_000L)
        t.observe(false, 20_000L) // another event while dark is not an edge
        assertFalse(t.litAtLock(30_000L, onNow = false))
    }

    @Test
    fun unobservedDarkDoesNotCount() {
        // Seen on long ago, no edge seen since: not proof it was lit at the lock.
        val t = RearPowerTracker(window)
        t.observe(true, 0L)
        assertFalse(t.litAtLock(600_000L, onNow = false))
        assertFalse(RearPowerTracker(window).litAtLock(600_000L, onNow = false))
    }
}

class ActionDispatchTest {
    private val wake = object : RearAction {
        override val id = "wake"
        override val labelRes = 0
        override suspend fun run(scope: RearActionScope) = "woke"
    }

    @Test fun `runs a known action while the panel is on and Shizuku is ready`() {
        assertEquals(ActionDispatch.Decision.Run(wake), ActionDispatch.decide(wake, panelOn = true, shellReady = true))
    }

    @Test fun `unknown ids are skipped whatever the state`() {
        val d = ActionDispatch.decide(null, panelOn = true, shellReady = true)
        assertTrue(d is ActionDispatch.Decision.Skip)
        assertEquals("unknown action", (d as ActionDispatch.Decision.Skip).reason)
    }

    @Test fun `nothing runs while the panel is off or Shizuku is not ready`() {
        assertTrue(ActionDispatch.decide(wake, panelOn = false, shellReady = true) is ActionDispatch.Decision.Skip)
        assertTrue(ActionDispatch.decide(wake, panelOn = true, shellReady = false) is ActionDispatch.Decision.Skip)
        assertTrue(ActionDispatch.decide(wake, panelOn = false, shellReady = false) is ActionDispatch.Decision.Skip)
    }

    @Test fun `the built-in wake action is a real registered action`() {
        assertEquals("wake", WakeRearAction.id)
    }
}

class WatchdogPolicyTest {
    private val cooldown = WatchdogPolicy.RELAUNCH_COOLDOWN_MS

    @Test fun `an explicit start is served by a place-and-wake within the wake window only`() {
        assertEquals(TickStep.PlaceAndWake, WatchdogPolicy.plan(100_000, 99_000, 0, ignoreCooldown = false, lent = false))
        val late = WatchdogPolicy.plan(100_000 + WatchdogPolicy.WAKE_WINDOW_MS, 100_000, 0, ignoreCooldown = false, lent = false)
        assertTrue(late is TickStep.Ensure)
    }

    @Test fun `no pending start means an ensure step that never wakes`() {
        assertEquals(TickStep.Ensure(allowRelaunch = true, recoverCovered = true), WatchdogPolicy.plan(100_000, 0, 0, false, false))
    }

    @Test fun `relaunches are rate-limited unless the cooldown is ignored`() {
        val now = 100_000L
        assertEquals(TickStep.Ensure(false, true), WatchdogPolicy.plan(now, 0, now - cooldown + 1, false, false))
        assertEquals(TickStep.Ensure(true, true), WatchdogPolicy.plan(now, 0, now - cooldown, false, false))
        assertEquals(TickStep.Ensure(true, true), WatchdogPolicy.plan(now, 0, now - 1, ignoreCooldown = true, lent = false))
    }

    @Test fun `a lent display is not taken back from the app it was lent to`() {
        assertEquals(TickStep.Ensure(true, recoverCovered = false), WatchdogPolicy.plan(100_000, 0, 0, false, lent = true))
    }

    @Test fun `results are read the way the shell words them`() {
        assertTrue(WatchdogPolicy.relaunched("ensure: task gone, relaunching -> place: ok task 9 on display 1 via direct"))
        assertTrue(WatchdogPolicy.relaunched("ensure: covered by another app, relaunching -> place: ok"))
        assertFalse(WatchdogPolicy.relaunched("ensure: task gone, relaunch on cooldown"))
        assertTrue(WatchdogPolicy.quiet("ensure: ok"))
        assertTrue(WatchdogPolicy.quiet(RearUserService.COVERED_LENT))
        assertFalse(WatchdogPolicy.quiet("ensure: task 9 was on display 0, moved -> ok"))
        assertEquals(PanelStatus.TROUBLE, WatchdogPolicy.status("place: FAILED, no task after direct start"))
        assertEquals(PanelStatus.TROUBLE, WatchdogPolicy.status("place: task 9 stuck on display 0 (fallback)"))
        assertEquals(PanelStatus.ON, WatchdogPolicy.status("ensure: ok"))
    }
}

class RearLendTest {
    @Test fun `not lent until started`() {
        assertFalse(RearLend().active(0L))
    }

    @Test fun `covered then seen on top again ends the lend`() {
        val l = RearLend()
        l.start(0L)
        // The other app has not come up yet: still the panel on top. Not the end.
        l.observe(coveredWhileLent = false, onTop = true)
        assertTrue(l.active(1_000L))
        l.observe(coveredWhileLent = true, onTop = false)
        assertTrue(l.active(60_000L)) // covered for as long as the user likes
        l.observe(coveredWhileLent = false, onTop = true)
        assertFalse(l.active(61_000L))
    }

    @Test fun `a lend the other app never used runs out`() {
        val l = RearLend(graceMs = 15_000L)
        l.start(0L)
        assertTrue(l.active(14_999L))
        assertFalse(l.active(15_000L))
    }

    @Test fun `ending it (a lock) is immediate, and a new lend starts afresh`() {
        val l = RearLend()
        l.start(0L)
        l.observe(coveredWhileLent = true, onTop = false)
        l.end()
        assertFalse(l.active(1L))
        l.start(100L)
        l.observe(coveredWhileLent = false, onTop = true) // seen covered belonged to the old lend
        assertTrue(l.active(200L))
    }
}

package app.spritepal.rear.service

import app.spritepal.rear.RearAction
import app.spritepal.rear.XiaomiRearAppState
import app.spritepal.rear.RearActionScope
import app.spritepal.rear.shell.RearUserService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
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

    @Test fun `runs a known available action while the panel is on and Shizuku is ready`() {
        assertEquals(ActionDispatch.Decision.Run(wake), ActionDispatch.decide(wake, available = true, panelOn = true, shellReady = true))
    }

    @Test fun `an argument within limits goes along, a long or malformed one refuses the request`() {
        val key = "0|com.chat|9001|tag|10123"
        assertEquals(ActionDispatch.Decision.Run(wake), ActionDispatch.decide(wake, true, panelOn = true, shellReady = true, argument = key))
        assertEquals(ActionDispatch.Decision.Run(wake), ActionDispatch.decide(wake, true, true, true, argument = "Маша 🎉"))
        assertEquals(ActionDispatch.Decision.Run(wake), ActionDispatch.decide(wake, true, true, true, argument = "k".repeat(RearAction.MAX_ARGUMENT_LENGTH)))
        val refused = ActionDispatch.Decision.Skip("refused, bad argument")
        assertEquals(refused, ActionDispatch.decide(wake, true, true, true, argument = "k".repeat(RearAction.MAX_ARGUMENT_LENGTH + 1)))
        assertEquals(refused, ActionDispatch.decide(wake, true, true, true, argument = ""))
        assertEquals(refused, ActionDispatch.decide(wake, true, true, true, argument = "   "))
        assertEquals(refused, ActionDispatch.decide(wake, true, true, true, argument = "a\nb"))
        assertEquals(refused, ActionDispatch.decide(wake, true, true, true, argument = "a\u0000b"))
        assertEquals("a broken surrogate pair", refused, ActionDispatch.decide(wake, true, true, true, argument = "a\uD83Cb"))
        assertEquals(refused, ActionDispatch.decide(wake, true, true, true, argument = "\uDF89"))
        // No argument at all is how every other action is asked for.
        assertEquals(ActionDispatch.Decision.Run(wake), ActionDispatch.decide(wake, true, true, true, argument = null))
    }

    @Test fun `unknown ids are skipped whatever the state`() {
        val d = ActionDispatch.decide(null, available = false, panelOn = true, shellReady = true)
        assertEquals(ActionDispatch.Decision.Skip("unknown action"), d)
    }

    @Test fun `an action that is not available here does nothing`() {
        val d = ActionDispatch.decide(wake, available = false, panelOn = true, shellReady = true)
        assertEquals(ActionDispatch.Decision.Skip("skipped, not available on this device"), d)
    }

    @Test fun `nothing runs while the panel is off or Shizuku is not ready`() {
        assertTrue(ActionDispatch.decide(wake, true, panelOn = false, shellReady = true) is ActionDispatch.Decision.Skip)
        assertTrue(ActionDispatch.decide(wake, true, panelOn = true, shellReady = false) is ActionDispatch.Decision.Skip)
        assertTrue(ActionDispatch.decide(wake, true, panelOn = false, shellReady = false) is ActionDispatch.Decision.Skip)
    }

    @Test fun `actions are available unless they say otherwise`() {
        assertTrue(wake.isAvailable(android.content.ContextWrapper(null)))
    }

    @Test fun `the built-in actions are real registered actions`() {
        assertEquals("wake", WakeRearAction.id)
        assertEquals("camera", CameraRearAction.id)
        assertEquals(listOf("wake", "camera", "media.playpause", "media.next", "media.previous", "media.seek", "notifications.dismiss", "notifications.dismissall"), app.spritepal.rear.RearKit.registry.actions.map { it.id })
    }
}

class WatchdogPolicyTest {
    private val cooldown = WatchdogPolicy.RELAUNCH_COOLDOWN_MS

    @Test fun `it looks every few seconds while either screen is lit, and rarely while both are dark`() {
        assertEquals(WatchdogPolicy.TICK_MS, WatchdogPolicy.tickDelay(frontInteractive = true, rearOn = true))
        assertEquals(WatchdogPolicy.TICK_MS, WatchdogPolicy.tickDelay(frontInteractive = true, rearOn = false))
        assertEquals("locked with the pet lit", WatchdogPolicy.TICK_MS, WatchdogPolicy.tickDelay(frontInteractive = false, rearOn = true))
        assertEquals(WatchdogPolicy.DARK_TICK_MS, WatchdogPolicy.tickDelay(frontInteractive = false, rearOn = false))
        assertTrue(WatchdogPolicy.DARK_TICK_MS >= 5 * WatchdogPolicy.TICK_MS)
    }

    @Test fun `an explicit start is served by a place-and-wake within the wake window only`() {
        assertEquals(TickStep.PlaceAndWake, WatchdogPolicy.plan(100_000, 99_000, 0, ignoreCooldown = false))
        val late = WatchdogPolicy.plan(100_000 + WatchdogPolicy.WAKE_WINDOW_MS, 100_000, 0, ignoreCooldown = false)
        assertTrue(late is TickStep.Ensure)
    }

    @Test fun `no pending start means an ensure step that never wakes`() {
        assertEquals(TickStep.Ensure(allowRelaunch = true), WatchdogPolicy.plan(100_000, 0, 0, false))
    }

    @Test fun `relaunches are rate-limited unless the cooldown is ignored`() {
        val now = 100_000L
        assertEquals(TickStep.Ensure(false), WatchdogPolicy.plan(now, 0, now - cooldown + 1, false))
        assertEquals(TickStep.Ensure(true), WatchdogPolicy.plan(now, 0, now - cooldown, false))
        assertEquals(TickStep.Ensure(true), WatchdogPolicy.plan(now, 0, now - 1, ignoreCooldown = true))
    }

    @Test fun `results are read the way the shell words them`() {
        assertTrue(WatchdogPolicy.relaunched("ensure: task gone, relaunching -> place: ok task 9 on display 1 via direct"))
        assertTrue(WatchdogPolicy.relaunched("ensure: covered by another app (com.android.settings), relaunching -> place: ok"))
        assertFalse(WatchdogPolicy.relaunched("ensure: task gone, relaunch on cooldown"))
        assertTrue(WatchdogPolicy.quiet("ensure: ok"))
        assertTrue(WatchdogPolicy.quiet(RearUserService.GUEST_IN_FRONT))
        assertTrue(WatchdogPolicy.guestInFront(RearUserService.GUEST_IN_FRONT))
        assertFalse(WatchdogPolicy.guestInFront("ensure: ok"))
        assertFalse(WatchdogPolicy.guestInFront("ensure: covered by another app (com.foo), relaunching -> place: ok"))
        assertFalse(WatchdogPolicy.quiet("ensure: task 9 was on display 0, moved -> ok"))
        assertEquals(PanelStatus.TROUBLE, WatchdogPolicy.status("place: FAILED, no task after direct start"))
        assertEquals(PanelStatus.TROUBLE, WatchdogPolicy.status("place: task 9 stuck on display 0 (fallback)"))
        assertEquals(PanelStatus.ON, WatchdogPolicy.status("ensure: ok"))
        assertEquals(PanelStatus.ON, WatchdogPolicy.status(RearUserService.GUEST_IN_FRONT))
    }
}

class XiaomiRearScreenTest {
    private val active = XiaomiRearAppState.ACTIVE
    private val aside = XiaomiRearAppState.MOVED_ASIDE

    @Test fun `it steps aside only while the panel shows and the owner allows it`() {
        assertEquals(XiaomiRearScreen.Step.ASIDE, XiaomiRearScreen.plan(active, wanted = true, panelShowing = true))
        assertEquals(XiaomiRearScreen.Step.NONE, XiaomiRearScreen.plan(aside, wanted = true, panelShowing = true))
        assertEquals(XiaomiRearScreen.Step.NONE, XiaomiRearScreen.plan(active, wanted = false, panelShowing = true))
    }

    @Test fun `it comes back whenever the panel is not showing, and when the owner takes the choice back`() {
        assertEquals("stopped, shutting down, cannot be shown", XiaomiRearScreen.Step.BACK, XiaomiRearScreen.plan(aside, wanted = true, panelShowing = false))
        assertEquals(XiaomiRearScreen.Step.BACK, XiaomiRearScreen.plan(aside, wanted = false, panelShowing = true))
        assertEquals(XiaomiRearScreen.Step.BACK, XiaomiRearScreen.plan(aside, wanted = false, panelShowing = false))
        assertEquals(XiaomiRearScreen.Step.NONE, XiaomiRearScreen.plan(active, wanted = true, panelShowing = false))
    }

    @Test fun `a phone without that app is left alone`() {
        for (wanted in listOf(true, false)) for (showing in listOf(true, false)) {
            assertEquals(XiaomiRearScreen.Step.NONE, XiaomiRearScreen.plan(XiaomiRearAppState.ABSENT, wanted, showing))
        }
    }

    @Test fun `a hiccup keeps it aside, a panel that stays away gives the display back`() {
        assertTrue(WatchdogPolicy.panelCountsAsShowing(nowMs = 500_000, failingSinceMs = 0))
        assertTrue("a relaunch after a kill or a lock", WatchdogPolicy.panelCountsAsShowing(500_000, 500_000 - 12_000))
        assertFalse(WatchdogPolicy.panelCountsAsShowing(500_000, 500_000 - WatchdogPolicy.GIVE_BACK_AFTER_MS))
    }
}

class RearLendTest {
    private val camera = setOf("com.android.camera", "com.miui.gallery")

    @Test fun `not lent until started`() {
        val l = RearLend<String>()
        assertTrue(l.guests().isEmpty())
        assertNull(l.observe(guestInFront = true))
        assertFalse(l.expire(60_000L))
        assertNull(l.end())
    }

    @Test fun `a lend needs a guest`() {
        assertThrows(IllegalArgumentException::class.java) { RearLend<String>().start(0L, emptySet(), null) }
    }

    @Test fun `start, guest in front, guest gone - clean-up handed back exactly once`() {
        val l = RearLend<String>()
        l.start(0L, camera, "close camera")
        assertEquals(camera, l.guests())
        // The camera has not come up yet: the panel is still on top. Not the end.
        assertNull(l.observe(guestInFront = false))
        assertEquals(LendChange.GuestArrived, l.observe(guestInFront = true))
        // In front for as long as the user likes, and well past the grace time.
        assertNull(l.observe(guestInFront = true))
        assertFalse(l.expire(10 * 60_000L))
        assertEquals(camera, l.guests())
        assertEquals(LendChange.Ended("close camera"), l.observe(guestInFront = false))
        // Over: nothing more, and no lent-to apps for the shell.
        assertTrue(l.guests().isEmpty())
        assertNull(l.observe(guestInFront = false))
        assertNull(l.observe(guestInFront = true))
        assertNull(l.end())
    }

    @Test fun `a guest that never appeared runs out without a clean-up`() {
        val l = RearLend<String>(graceMs = 15_000L)
        l.start(0L, camera, "close camera")
        assertNull(l.observe(guestInFront = false))
        assertFalse(l.expire(14_999L))
        assertEquals(camera, l.guests())
        assertTrue(l.expire(15_000L))
        assertFalse(l.expire(15_001L)) // once
        assertTrue(l.guests().isEmpty())
        assertNull(l.end())
    }

    @Test fun `a lock ends the lend and hands back the clean-up, guest seen or not`() {
        val seen = RearLend<String>()
        seen.start(0L, camera, "close camera")
        seen.observe(guestInFront = true)
        assertEquals(LendChange.Ended("close camera"), seen.end())
        assertTrue(seen.guests().isEmpty())
        assertNull(seen.observe(guestInFront = false)) // no second clean-up

        val starting = RearLend<String>()
        starting.start(0L, camera, "close camera")
        assertEquals(LendChange.Ended("close camera"), starting.end())
    }

    @Test fun `an action without a clean-up still ends the lend`() {
        val l = RearLend<String>()
        l.start(0L, camera, null)
        l.observe(guestInFront = true)
        assertEquals(LendChange.Ended<String>(null), l.observe(guestInFront = false))
    }

    @Test fun `a stop while lent forgets the lend without a clean-up`() {
        val l = RearLend<String>()
        l.start(0L, camera, "close camera")
        l.observe(guestInFront = true)
        l.drop()
        assertTrue(l.guests().isEmpty())
        assertNull(l.observe(guestInFront = false))
        assertNull(l.end())
    }

    @Test fun `a new lend starts afresh`() {
        val l = RearLend<String>()
        l.start(0L, camera, "old")
        l.observe(guestInFront = true)
        l.start(100L, setOf("com.example.other"), "new")
        // The guest seen belonged to the old lend: the new one has not seen its guest yet.
        assertNull(l.observe(guestInFront = false))
        assertEquals(setOf("com.example.other"), l.guests())
        assertEquals(LendChange.GuestArrived, l.observe(guestInFront = true))
        assertEquals(LendChange.Ended("new"), l.observe(guestInFront = false))
    }
}

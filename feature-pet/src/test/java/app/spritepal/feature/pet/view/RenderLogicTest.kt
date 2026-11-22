package app.spritepal.feature.pet.view

import android.view.Display
import app.spritepal.feature.pet.PetConfig
import app.spritepal.pet.Activity
import app.spritepal.pet.PetFrame
import app.spritepal.pet.SpritePose
import app.spritepal.stage.Biome
import app.spritepal.stage.StageStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorldGeometryTest {
    @Test
    fun worldSizeIsViewOverScaleRoundedUp() {
        val g = WorldGeometry(904, 572, 3)
        assertEquals(302, g.worldWidth)
        assertEquals(191, g.worldHeight)
        val g5 = WorldGeometry(904, 572, 5)
        assertEquals(181, g5.worldWidth)
        assertEquals(115, g5.worldHeight)
        assertEquals(300, WorldGeometry(900, 570, 3).worldWidth)
    }

    @Test
    fun degenerateSizesStayPositive() {
        val g = WorldGeometry(0, 0, 0)
        assertEquals(1, g.scale)
        assertEquals(1, g.worldWidth)
        assertEquals(1, g.worldHeight)
    }

    @Test
    fun viewToWorld() {
        val g = WorldGeometry(904, 572, 4)
        assertEquals(25f, g.toWorldX(100f), 1e-4f)
        assertEquals(0.5f, g.toWorldY(2f), 1e-4f)
    }

    @Test
    fun playAreaHonoursKeepOutsAndFloor() {
        val g = WorldGeometry(904, 572, 4) // visible 226 x 143
        val a = g.playArea(keepOutLeftPx = 120, keepOutRightPx = 80, floorY = 121)
        assertEquals(30f + WorldGeometry.MARGIN, a.left, 1e-4f)
        assertEquals(226f - 20f - WorldGeometry.MARGIN, a.right, 1e-4f)
        assertEquals(121f, a.floor, 1e-4f)
        assertTrue(a.ceiling > 0f && a.ceiling < a.floor)
    }

    @Test
    fun playAreaIgnoresKeepOutsThatLeaveNoRoom() {
        val g = WorldGeometry(400, 300, 4) // visible 100 wide
        val a = g.playArea(keepOutLeftPx = 180, keepOutRightPx = 180, floorY = 60)
        assertEquals(WorldGeometry.MARGIN, a.left, 1e-4f)
        assertEquals(100f - WorldGeometry.MARGIN, a.right, 1e-4f)
    }

    @Test
    fun playAreaUsesVisibleWidthNotRoundedWorldWidth() {
        val g = WorldGeometry(905, 572, 3) // world 302, visible 301.67
        val a = g.playArea(0, 0, 160)
        assertEquals(905f / 3f - WorldGeometry.MARGIN, a.right, 1e-3f)
    }
}

class ShakeDetectorTest {
    private val g = ShakeDetector.GRAVITY

    /** Feeds a jolt: one sample far above gravity, then one at rest. */
    private fun ShakeDetector.jolt(t: Long): Boolean {
        val hit = onSample(t, 0f, 0f, g + 15f)
        val rest = onSample(t + 20, 0f, 0f, g)
        return hit || rest
    }

    @Test
    fun threeJoltsWithinWindowIsAShake() {
        val d = ShakeDetector()
        assertFalse(d.jolt(0))
        assertFalse(d.jolt(200))
        assertTrue(d.jolt(400))
    }

    @Test
    fun joltsSpreadTooFarApartAreNot() {
        val d = ShakeDetector()
        assertFalse(d.jolt(0))
        assertFalse(d.jolt(500))
        assertFalse(d.jolt(1200)) // 0 and 500 are both more than 600 ms before this one
        assertFalse(d.jolt(1500)) // only 1200 and 1500 inside the window
        assertTrue(d.jolt(1700))  // 1200, 1500, 1700
    }

    @Test
    fun oneLongJerkCountsOnce() {
        val d = ShakeDetector()
        var shook = false
        for (t in 0L until 400L step 20) shook = shook || d.onSample(t, 0f, 0f, g + 15f)
        assertFalse(shook)
    }

    @Test
    fun cooldownSuppressesRepeatShakes() {
        val d = ShakeDetector()
        d.jolt(0); d.jolt(100)
        assertTrue(d.jolt(200))
        assertFalse(d.jolt(300)); assertFalse(d.jolt(400)); assertFalse(d.jolt(500))
        // After the 2 s cooldown it works again.
        assertFalse(d.jolt(2300)); assertFalse(d.jolt(2400))
        assertTrue(d.jolt(2500))
    }

    @Test
    fun walkingAroundNeverTriggers() {
        val d = ShakeDetector()
        var any = false
        for (t in 0L until 2000L step 20) any = any || d.onSample(t, 3f, 2f, g + 5f)
        assertFalse(any)
    }
}

class TiltFilterTest {
    @Test
    fun frontPreviewMirrorsAxAndIsNeverFaceDown() {
        assertEquals(-0.5f, TiltFilter.targetTilt(9.81f / 2, rear = false), 1e-4f)
        assertFalse(TiltFilter.isFaceDown(9.81f, rear = false))
    }

    @Test
    fun rearScreenUsesAxDirectlyAndDetectsLyingOnItsBack() {
        assertEquals(0.5f, TiltFilter.targetTilt(9.81f / 2, rear = true), 1e-4f)
        assertTrue(TiltFilter.isFaceDown(9.7f, rear = true))
        assertFalse(TiltFilter.isFaceDown(8.0f, rear = true))
        assertFalse(TiltFilter.isFaceDown(-9.7f, rear = true))
    }

    @Test
    fun tiltIsClamped() {
        assertEquals(1f, TiltFilter.targetTilt(30f, rear = true), 0f)
        assertEquals(-1f, TiltFilter.targetTilt(30f, rear = false), 0f)
    }

    @Test
    fun tiltIsSmoothedButConverges() {
        val f = TiltFilter(rearFacing = true)
        f.onGravity(0f, 9.81f, 0f)
        assertEquals(0f, f.tiltX, 1e-4f)
        f.onGravity(9.81f, 0f, 0f)
        assertTrue(f.tiltX > 0f && f.tiltX < 1f)
        repeat(40) { f.onGravity(9.81f, 0f, 0f) }
        assertEquals(1f, f.tiltX, 1e-3f)
    }

    @Test
    fun timedSmoothingMatchesTheOldPerSampleRateAndIsRateIndependent() {
        // 1/15 s closes 30% of the gap, like the per-sample constant did at 15 Hz.
        assertEquals(TiltFilter.SMOOTHING, TiltFilter.smoothing(66_666_667L, known = true), 0.01f)
        // After 0.6 s the result is the same at 20 Hz and at 5 Hz.
        fun after(periodNanos: Long): Float {
            val f = TiltFilter(rearFacing = true)
            var t = 1_000L
            f.onGravity(0f, 9.81f, 0f, t)
            repeat((600_000_000L / periodNanos).toInt()) {
                t += periodNanos
                f.onGravity(9.81f, 0f, 0f, t)
            }
            return f.tiltX
        }
        assertEquals(after(50_000_000L), after(200_000_000L), 0.01f)
        assertTrue(after(200_000_000L) in 0.9f..1f)
    }
}

class FramePacerTest {
    @Test
    fun dueAtTheIntervalWithSlackForJitter() {
        val vsync120 = 8_333_333L
        val active = FramePacer.ACTIVE_INTERVAL_NANOS
        val resting = FramePacer.RESTING_INTERVAL_NANOS
        // 120 Hz: every 4th vsync at full rate, every 12th at rest.
        assertFalse(FramePacer.isDue(vsync120 * 3, active))
        assertTrue(FramePacer.isDue(vsync120 * 4, active))
        assertFalse(FramePacer.isDue(vsync120 * 11, resting))
        assertTrue(FramePacer.isDue(vsync120 * 12, resting))
        // A vsync timestamp a little early still counts.
        assertTrue(FramePacer.isDue(active - 1_000_000L, active))
    }

    @Test
    fun dtIsClamped() {
        assertEquals(0.1f, FramePacer.dtSec(5_000_000_000L), 0f)
        assertEquals(0f, FramePacer.dtSec(-5L), 0f)
        assertEquals(0.05f, FramePacer.dtSec(50_000_000L), 1e-5f)
    }

    @Test
    fun delayAimsJustBeforeTheDueVsync() {
        val last = 1_000_000_000L
        val interval = FramePacer.RESTING_INTERVAL_NANOS // 100 ms
        // Asked 2 ms after the step: wake 100 - 4 - 2 = 94 ms later.
        assertEquals(94L, FramePacer.delayMillis(last, interval, last + 2_000_000L))
        // Already late, or never stepped: at once.
        assertEquals(0L, FramePacer.delayMillis(last, interval, last + 200_000_000L))
        assertEquals(0L, FramePacer.delayMillis(0L, interval, last))
    }
}

class PaceGovernorTest {
    @Test
    fun `a sleeper's particles do not keep the loop at full rate`() {
        val g = PaceGovernor()
        val asleep = PetFrame(50f, 100f, SpritePose(), false, Activity.SLEEPING)
        // Ten seconds asleep with a Zzz spawned every 2.5 s.
        repeat(100) { i -> g.onStep(0.1f, asleep, fxSpawned = i % 25 == 0, fingerDown = false) }
        assertFalse(g.active)
        // Nor do those of an awake creature standing calmly (a note hummed to music)...
        g.onStep(0.1f, asleep.copy(activity = Activity.IDLE), fxSpawned = true, fingerDown = false)
        assertFalse(g.active)
        // ...but those of a reaction do.
        g.onStep(0.1f, asleep.copy(activity = Activity.EXCITED), fxSpawned = true, fingerDown = false)
        assertTrue(g.active)
    }

    private fun frame(x: Float, activity: Activity = Activity.IDLE, breath: Int = 0) =
        PetFrame(x, 100f, SpritePose(breath = breath), false, activity)

    /** Steps [sec] seconds at 30 fps with the given frame. */
    private fun PaceGovernor.run(sec: Float, f: PetFrame, fx: Boolean = false, finger: Boolean = false) {
        repeat((sec * 30).toInt()) { onStep(1f / 30f, f, fx, finger) }
    }

    @Test
    fun startsActiveThenRestsWhenOnlyBreathing() {
        val g = PaceGovernor()
        assertTrue(g.active)
        g.run(1f, frame(50f, breath = 1))
        assertTrue("still within the hold", g.active)
        g.run(1.1f, frame(50f, breath = -1))
        assertFalse(g.active)
        assertEquals(FramePacer.RESTING_INTERVAL_NANOS, g.intervalNanos)
    }

    @Test
    fun movementNonCalmActivityParticlesOrFingerKeepFullRate() {
        val g = PaceGovernor()
        g.run(3f, frame(50f))
        assertFalse(g.active)
        g.onStep(0.1f, frame(51f), false, false) // feet moved
        assertTrue(g.active)

        g.run(3f, frame(51f))
        g.onStep(0.1f, frame(51f, Activity.HAPPY), false, false)
        assertTrue(g.active)

        g.run(3f, frame(51f))
        g.onStep(0.1f, frame(51f, Activity.DIZZY), fxSpawned = true, fingerDown = false)
        assertTrue(g.active)

        g.run(3f, frame(51f))
        g.run(3f, frame(51f), finger = true)
        assertTrue(g.active)
        assertEquals(FramePacer.ACTIVE_INTERVAL_NANOS, g.intervalNanos)
    }

    @Test
    fun kickReturnsToFullRateAtOnce() {
        val g = PaceGovernor()
        g.run(3f, frame(50f, Activity.SLEEPING))
        assertFalse(g.active)
        g.kick()
        assertTrue(g.active)
    }

    @Test
    fun noCreatureRests() {
        val g = PaceGovernor()
        repeat(30) { g.onStep(0.1f, null, false, false) }
        assertFalse(g.active)
    }
}

class FrameSkipperTest {
    @Test
    fun `a sleeping, resting creature is drawn about three times a second`() {
        val s = FrameSkipper()
        s.onRendered()
        var draws = 0
        repeat(100) { // ten seconds of 100 ms steps
            if (s.mayDefer(0.1f, asleep = true, resting = true, dimmed = false)) s.onSkipped(0.1f) else { draws++; s.onRendered() }
        }
        assertTrue("draws=$draws", draws in 30..36)
    }

    @Test
    fun `a dimmed sleeper is drawn less often still`() {
        val s = FrameSkipper()
        s.onRendered()
        var draws = 0
        repeat(100) {
            if (s.mayDefer(0.1f, asleep = true, resting = true, dimmed = true)) s.onSkipped(0.1f) else { draws++; s.onRendered() }
        }
        assertTrue("draws=$draws", draws in 14..18)
    }

    @Test
    fun `nothing is deferred while awake, busy or forced`() {
        val s = FrameSkipper()
        s.onRendered()
        assertFalse(s.mayDefer(0.1f, asleep = false, resting = true, dimmed = false))
        assertFalse(s.mayDefer(0.1f, asleep = true, resting = false, dimmed = false))
        s.force()
        assertFalse(s.mayDefer(0.1f, asleep = true, resting = true, dimmed = true))
    }

    @Test
    fun firstFrameIsForcedAndSkippedTimeIsCarried() {
        val s = FrameSkipper()
        assertTrue(s.forced)
        assertEquals(0.1f, s.renderDt(0.1f), 1e-6f)
        s.onRendered()
        assertFalse(s.forced)
        s.onSkipped(0.1f)
        s.onSkipped(0.1f)
        assertEquals(0.3f, s.renderDt(0.1f), 1e-6f)
        s.onRendered()
        assertEquals(0.1f, s.renderDt(0.1f), 1e-6f)
    }

    @Test
    fun carriedTimeIsCappedAndForceSticksUntilDrawn() {
        val s = FrameSkipper()
        s.onRendered()
        repeat(100) { s.onSkipped(0.1f) }
        assertEquals(FrameSkipper.MAX_CARRY_SEC, s.renderDt(0.1f), 0f)
        s.force()
        s.onSkipped(0.1f)
        assertTrue(s.forced)
        s.onRendered()
        assertFalse(s.forced)
    }
}

class SensorPolicyTest {
    @Test
    fun onWhileRunningExceptAsleepOnADimmedScreen() {
        assertFalse(SensorPolicy.wanted(running = false, asleep = false, dimmed = false))
        assertTrue(SensorPolicy.wanted(running = true, asleep = false, dimmed = false))
        assertTrue(SensorPolicy.wanted(running = true, asleep = true, dimmed = false))
        assertTrue(SensorPolicy.wanted(running = true, asleep = false, dimmed = true))
        assertFalse(SensorPolicy.wanted(running = true, asleep = true, dimmed = true))
    }

    @Test
    fun onlyAnOffDisplayStopsDrawing() {
        assertFalse(displayShowsContent(Display.STATE_OFF))
        assertTrue(displayShowsContent(Display.STATE_ON))
        assertTrue(displayShowsContent(Display.STATE_DOZE))
        assertTrue(displayShowsContent(null))
    }
}

class StageStyleForTest {
    @Test
    fun blackBiomeAutoAndUnknown() {
        assertEquals(StageStyle(black = true), stageStyleFor(PetConfig.BACKGROUND_BLACK, Biome.SNOW))
        assertEquals(StageStyle(biome = Biome.FOREST), stageStyleFor("forest", Biome.SNOW))
        assertEquals(StageStyle(biome = Biome.SNOW), stageStyleFor(PetConfig.BACKGROUND_AUTO, Biome.SNOW))
        assertEquals(StageStyle(biome = Biome.SNOW), stageStyleFor("no-such-place", Biome.SNOW))
        // No sprite yet: the stage default.
        assertEquals(StageStyle(), stageStyleFor(PetConfig.BACKGROUND_AUTO, null))
        assertEquals(StageStyle(biome = Biome.BEACH), stageStyleFor("beach", null))
    }
}

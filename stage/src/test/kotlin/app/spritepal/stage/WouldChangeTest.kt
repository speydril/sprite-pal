package app.spritepal.stage

import app.spritepal.pet.Activity
import app.spritepal.pet.Env
import app.spritepal.pet.FxKind
import app.spritepal.pet.FxSpawn
import app.spritepal.pet.PetFrame
import app.spritepal.pet.Pets
import app.spritepal.pet.PlayArea
import app.spritepal.pet.SpritePose
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WouldChangeTest {
    private val blob = TestSprites.blob()

    private fun stage(biome: Biome = Biome.MEADOW, w: Int = 181, h: Int = 119): Stage =
        Stage(w, h, TestSprites.StandInDrawer).also { it.setStyle(StageStyle(biome = biome)) }

    private fun standing(s: Stage, x: Float = 80f, breath: Int = 0, activity: Activity = Activity.IDLE) =
        PetFrame(x, s.floorY.toFloat(), SpritePose(breath = breath), false, activity)

    @Test
    fun trueBeforeTheFirstFrame() {
        val s = stage()
        assertTrue(s.wouldChange(0.01f, standing(s), 12, 0))
    }

    @Test
    fun identicalFrameWithTinyStepIsFalseInEveryBiomeAndHour() {
        for (biome in Biome.entries) for (hour in listOf(3, 6, 12, 18, 23)) {
            val s = stage(biome)
            val f = standing(s)
            s.render(0f, f, blob, null, hour, 0)
            assertFalse(s.wouldChange(0.001f, f, hour, 0), "$biome at $hour")
            // Same frame object or an equal copy: equality, not identity.
            assertFalse(s.wouldChange(0.001f, f.copy(), hour, 0), "$biome at $hour (copy)")
        }
    }

    @Test
    fun calmDaytimeMeadowStaysFalseForever() {
        val s = stage(Biome.MEADOW)
        val f = standing(s)
        s.render(0f, f, blob, null, 12, 0)
        assertFalse(s.wouldChange(30f, f, 12, 0))
        assertFalse(s.wouldChange(3000f, f, 12, 0))
    }

    @Test
    fun anyVisibleChangeIsTrue() {
        val s = stage()
        val f = standing(s, 80f)
        s.render(0f, f, blob, null, 12, 0)
        assertTrue(s.wouldChange(0.001f, f.copy(pose = SpritePose(breath = 1)), 12, 0), "pose")
        assertTrue(s.wouldChange(0.001f, f.copy(pose = SpritePose(flip = true)), 12, 0), "flip")
        assertTrue(s.wouldChange(0.001f, f.copy(footX = 81f), 12, 0), "moved a pixel")
        assertTrue(s.wouldChange(0.001f, f.copy(footY = f.footY - 1f), 12, 0), "lifted a pixel")
        assertTrue(s.wouldChange(0.001f, f.copy(showBack = true), 12, 0), "turned")
        assertTrue(s.wouldChange(0.001f, f, 12, 1), "minute")
        assertTrue(s.wouldChange(0.001f, f, 13, 0), "hour")
        // Sub-pixel motion that rounds to the same pixel draws the same frame.
        assertFalse(s.wouldChange(0.001f, f.copy(footX = 80.3f), 12, 0), "sub-pixel")
    }

    @Test
    fun particlesStyleAndInvalidateAreTrue() {
        val s = stage()
        val f = standing(s)
        s.render(0f, f, blob, null, 12, 0)
        s.spawn(listOf(FxSpawn(FxKind.HEART, 80f, 40f)))
        assertTrue(s.wouldChange(0.001f, f, 12, 0), "particle")
        repeat(100) { s.render(0.1f, f, blob, null, 12, 0) }
        assertFalse(s.wouldChange(0.001f, f, 12, 0), "particles gone")

        s.setStyle(StageStyle(biome = Biome.DESERT))
        assertTrue(s.wouldChange(0.001f, f, 12, 0), "biome")
        s.render(0f, f, blob, null, 12, 0)
        s.setStyle(StageStyle(black = true, biome = Biome.DESERT))
        assertTrue(s.wouldChange(0.001f, f, 12, 0), "black")
        s.render(0f, f, blob, null, 12, 0)
        assertFalse(s.wouldChange(0.001f, f, 12, 0))
        s.invalidate()
        assertTrue(s.wouldChange(0.001f, f, 12, 0), "invalidate")
    }

    @Test
    fun sceneryOnlyFrameNeverCountsAsTheCreatureFrame() {
        val s = stage()
        val f = standing(s)
        s.renderScenery(0f, 12, 0)
        assertTrue(s.wouldChange(0.001f, f, 12, 0))
    }

    @Test
    fun fallingAsleepRendersAtOnceThenOnlyWhenADimStepIsDue() {
        val s = stage()
        val awake = standing(s)
        val asleep = standing(s, activity = Activity.SLEEPING)
        s.render(0f, awake, blob, null, 12, 0)
        assertTrue(s.wouldChange(0.01f, asleep, 12, 0), "the moment of falling asleep starts the dim clock")
        s.render(0.01f, asleep, blob, null, 12, 0)
        assertFalse(s.wouldChange(0.2f, asleep, 12, 0), "no step due yet")
        assertTrue(s.wouldChange(0.36f, asleep, 12, 0), "a step is due")
    }

    @Test
    fun ambientMotionMakesItTrueOnlyWhenATickPasses() {
        val s = stage(Biome.SNOW)
        val f = standing(s)
        s.render(0f, f, blob, null, 12, 0)
        assertFalse(s.wouldChange(0.2f, f, 12, 0))
        assertTrue(s.wouldChange(0.3f, f, 12, 0))
    }

    /**
     * The contract the host relies on: skipping every frame for which [Stage.wouldChange] is
     * false, and passing the skipped time on, gives exactly the pixels of rendering every frame.
     * Checked frame by frame in every biome, by day and by night, with breathing, falling asleep,
     * a few moves and particles.
     */
    @Test
    fun skippingIsInvisible() {
        val dt = 1 / 32f // exact in binary, so both clocks add up identically
        for (biome in Biome.entries) for (hour in listOf(12, 23)) {
            val every = stage(biome)
            val skip = stage(biome)
            var acc = 0f
            var skipped = 0
            val steps = 32 * 40
            for (i in 0 until steps) {
                val t = i * dt
                val activity = if (t in 20f..30f) Activity.SLEEPING else Activity.IDLE
                val breath = intArrayOf(0, 1, 0, -1)[((t / 0.6f).toInt()) and 3]
                val x = if (t < 10f) 70f else 95f
                val f = standing(every, x, breath, activity)
                if (i == 32 * 15) {
                    val fx = listOf(FxSpawn(FxKind.NOTE, 90f, 40f))
                    every.spawn(fx); skip.spawn(fx)
                }
                every.render(dt, f, blob, null, hour, 0)
                acc += dt
                if (i == 0 || skip.wouldChange(acc, f, hour, 0)) {
                    skip.render(acc, f, blob, null, hour, 0)
                    acc = 0f
                } else {
                    skipped++
                }
                assertTrue(every.pixels.contentEquals(skip.pixels), "$biome h$hour: differs at step $i (t=$t)")
            }
            assertTrue(skipped > steps / 3, "$biome h$hour: only $skipped of $steps frames skipped")
        }
    }

    @Test
    fun longGapsRenderCorrectly() {
        // A host that slept for seconds passes the whole gap as one dt.
        for (biome in Biome.entries) {
            val a = stage(biome)
            val b = stage(biome)
            val f = standing(a)
            a.render(0f, f, blob, null, 23, 0)
            b.render(0f, f, blob, null, 23, 0)
            repeat(32 * 5) { a.render(1 / 32f, f, blob, null, 23, 0) }
            b.render(5f, f, blob, null, 23, 0)
            assertTrue(a.pixels.contentEquals(b.pixels), "$biome")
        }
    }

    /**
     * How often an idle creature lets the host skip a frame at 30 fps: a creature standing and
     * breathing, and the real simulation left alone (it wanders, sits and naps on its own).
     * Writes the table to build/snapshots/biomes/wouldchange.txt.
     */
    @Test
    fun measureSkipRate() {
        val front = TestSprites.load("0025") ?: blob
        val report = StringBuilder("share of 30 fps frames that can be skipped (wouldChange false)\n")
        report.append("%-9s %12s %12s %12s %12s\n".format("biome", "breath noon", "breath night", "sim noon", "sim night"))
        val dt = 1 / 30f
        for (biome in Biome.entries) {
            val cells = ArrayList<String>()
            for (useSim in listOf(false, true)) for (hour in listOf(12, 23)) {
                val s = Stage(302, 191, TestSprites.drawer)
                s.setStyle(StageStyle(biome = biome))
                val sim = Pets.newSim(7)
                sim.reset(PlayArea(10f, s.width - 10f, 0f, s.floorY.toFloat()), front.info, null)
                var acc = 0f
                var skipped = 0
                val frames = 30 * 120
                for (i in 0 until frames) {
                    val f = if (useSim) {
                        sim.step(dt, Env(hour = hour)).also { s.spawn(sim.drainFx()) }
                    } else {
                        val breath = intArrayOf(0, 1, 0, -1)[((i * dt / 0.6f).toInt()) and 3]
                        PetFrame(150f, s.floorY.toFloat(), SpritePose(breath = breath), false, Activity.IDLE)
                    }
                    acc += dt
                    if (i == 0 || s.wouldChange(acc, f, hour, 0)) {
                        s.render(acc, f, front, null, hour, 0)
                        acc = 0f
                    } else skipped++
                }
                cells.add("%11.0f%%".format(100f * skipped / frames))
            }
            report.append("%-9s %s\n".format(biome.id, cells.joinToString(" ")))
        }
        System.getProperty("snapshotDir")?.let { File(it, "biomes").apply { mkdirs() } }?.let {
            File(it, "wouldchange.txt").writeText(report.toString())
        }
        assertEquals(true, report.isNotEmpty())
    }
}

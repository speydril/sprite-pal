package app.spritepal.stage

import app.spritepal.pet.Activity
import app.spritepal.pet.FxKind
import app.spritepal.pet.FxSpawn
import app.spritepal.pet.PetFrame
import app.spritepal.pet.SpritePose
import java.lang.management.ManagementFactory
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StageTest {
    private val blob = TestSprites.blob()

    private fun stage(w: Int = 181, h: Int = 115) = Stage(w, h, TestSprites.StandInDrawer)

    private fun standing(s: Stage, x: Float = s.width / 2f, activity: Activity = Activity.IDLE) =
        PetFrame(x, s.floorY.toFloat(), SpritePose(), false, activity)

    private fun allKinds(x: Float, y: Float) = FxKind.entries.map { FxSpawn(it, x, y) }

    @Test
    fun floorLeavesAGroundStripAboutTwentyTwoPixelsTall() {
        assertEquals(190 - 22, Stage(301, 190).floorY)
        assertEquals(115 - 22, Stage(181, 115).floorY)
        val small = Stage(64, 48)
        assertTrue(small.floorY in 28..40, "floor ${small.floorY}")
    }

    @Test
    fun everyFrameIsFullyOpaque() {
        for (black in listOf(false, true)) for (hour in 0 until 24 step 1) {
            val s = stage()
            s.setStyle(StageStyle(black))
            s.spawn(allKinds(90f, 60f))
            s.render(0.3f, standing(s), blob, null, hour, 30)
            val bad = s.pixels.indexOfFirst { it ushr 24 != 0xFF }
            assertEquals(-1, bad, "transparent pixel at $bad, hour $hour black $black")
        }
    }

    @Test
    fun sameInputsGiveTheSameFrames() {
        fun run(): IntArray {
            val s = stage()
            val out = ArrayList<IntArray>()
            for (i in 0 until 40) {
                if (i % 7 == 0) s.spawn(allKinds(40f + i, 50f))
                s.render(1 / 30f, standing(s, 60f + i), blob, null, 23, 10 + i / 10)
                out.add(s.pixels.copyOf())
            }
            return out.flatMap { it.asList() }.toIntArray()
        }
        assertTrue(run().contentEquals(run()))
    }

    @Test
    fun blackStyleIsBlackOutsideCreatureAndShadow() {
        val s = stage()
        s.setStyle(StageStyle(black = true))
        val frame = standing(s, 70f)
        s.render(0.03f, frame, blob, null, 12, 0)
        val i = blob.info
        val sprL = 70 - (i.footX - i.left).toInt() - 2
        val sprR = 70 + (i.right - i.footX).toInt() + 2
        val sprT = s.floorY - i.boxHeight - 2
        var shadowPixels = 0
        for (y in 0 until s.height) for (x in 0 until s.width) {
            val c = s.pixels[y * s.width + x]
            if (c == BLACK) continue
            val inSprite = x in sprL..sprR && y in sprT until s.floorY
            val inShadow = abs(x - 70) <= 36 && abs(y - s.floorY) <= 4
            assertTrue(inSprite || inShadow, "stray pixel ${Integer.toHexString(c)} at $x,$y")
            if (!inSprite) shadowPixels++
        }
        assertTrue(shadowPixels > 5, "black style still needs a visible shadow")
    }

    @Test
    fun sceneryOnlyMatchesAFrameWithTheCreatureOffStage() {
        val a = Stage(181, 115, SpriteDrawer { _, _, _, _, _, _, _, _ -> })
        val b = stage()
        a.renderScenery(0.1f, 23, 0)
        // Creature and its shadow far off to the left: nothing of them is visible.
        b.render(0.1f, PetFrame(-500f, b.floorY.toFloat(), SpritePose(), false, Activity.IDLE), blob, null, 23, 0)
        assertTrue(a.pixels.contentEquals(b.pixels))
        assertEquals(-1, a.pixels.indexOfFirst { it ushr 24 != 0xFF })
    }

    @Test
    fun floorStaysPutAcrossStyles() {
        val s = stage()
        val f = s.floorY
        s.setStyle(StageStyle(black = true))
        assertEquals(f, s.floorY)
    }

    @Test
    fun minimumSizeSurvivesEverything() {
        val s = Stage(64, 48, TestSprites.StandInDrawer)
        for (black in listOf(false, true)) {
            s.setStyle(StageStyle(black))
            for (hour in 0 until 24) {
                s.spawn(allKinds(2f, 2f) + allKinds(62f, 46f) + allKinds(-50f, 500f))
                for (x in listOf(-40f, 0f, 32f, 63f, 120f)) {
                    s.render(0.1f, PetFrame(x, s.floorY - 30f, SpritePose(1.3f, 0.7f, 3, 1, true), true, Activity.SLEEPING), blob, blob, hour, 59)
                    s.render(0.1f, PetFrame(x, 1000f, SpritePose(), false, Activity.IDLE), blob, null, hour, 0)
                }
            }
        }
        // Degenerate inputs must not throw either.
        s.render(Float.NaN, standing(s), blob, null, 99, -5)
        s.render(-1f, standing(s), blob, null, -3, 400)
    }

    @Test
    fun particleCountIsCapped() {
        val s = stage()
        repeat(200) { s.spawn(allKinds(50f, 50f)) }
        assertTrue(s.particles.liveCount <= Particles.MAX_PARTICLES)
        s.render(0.1f, standing(s), blob, null, 12, 0)
    }

    @Test
    fun particlesExpire() {
        val s = stage()
        s.spawn(allKinds(50f, 50f))
        assertTrue(s.particles.liveCount > 0)
        repeat(40) { s.render(0.1f, standing(s), blob, null, 12, 0) }
        assertEquals(0, s.particles.liveCount)
    }

    @Test
    fun sleepingDimsTheSceneInSteps() {
        val s = stage()
        s.render(0.03f, standing(s), blob, null, 12, 0)
        val awake = s.pixels.sumOf { luma(it) }
        val levels = ArrayList<Long>()
        repeat(30) {
            s.render(0.1f, standing(s, activity = Activity.SLEEPING), blob, null, 12, 0)
            levels.add(s.pixels.sumOf { luma(it) })
        }
        assertTrue(levels.last() < awake * 0.85, "asleep ${levels.last()} vs awake $awake")
        assertTrue(levels.distinct().size in 3..6, "dimming should be a few discrete steps: ${levels.distinct().size}")
        repeat(30) { s.render(0.1f, standing(s), blob, null, 12, 0) }
        assertEquals(awake, s.pixels.sumOf { luma(it) })
    }

    @Test
    fun driftMovesAtMostOnePixelPerMinuteIncludingMidnight() {
        for (m in 0 until 1440) {
            val n = (m + 1) % 1440
            assertTrue(abs(Stage.driftX(m) - Stage.driftX(n)) <= 1, "x jump at $m")
            assertTrue(abs(Stage.driftY(m) - Stage.driftY(n)) <= 1, "y jump at $m")
        }
        val xs = (0 until 1440).map { Stage.driftX(it) }.toSet()
        assertTrue(xs.size >= 3, "scenery should actually drift")
    }

    @Test
    fun shadowShrinksAsTheCreatureRises() {
        fun shadowArea(lift: Float): Int {
            val s = Stage(181, 115, SpriteDrawer { _, _, _, _, _, _, _, _ -> })
            s.render(0f, PetFrame(90f, s.floorY - lift, SpritePose(), false, Activity.IDLE), blob, null, 12, 0)
            val plain = Stage(181, 115, SpriteDrawer { _, _, _, _, _, _, _, _ -> })
            plain.render(0f, PetFrame(-500f, plain.floorY.toFloat(), SpritePose(), false, Activity.IDLE), blob, null, 12, 0)
            return s.pixels.indices.count { s.pixels[it] != plain.pixels[it] }
        }
        val ground = shadowArea(0f)
        val high = shadowArea(40f)
        assertTrue(ground > 0 && high in 1 until ground, "ground $ground high $high")
    }

    @Test
    fun renderDoesNotAllocate() {
        val bean = ManagementFactory.getThreadMXBean() as? com.sun.management.ThreadMXBean ?: return
        if (!bean.isThreadAllocatedMemorySupported) return
        val s = stage()
        val frames = Array(4) { i ->
            PetFrame(60f + i * 10, s.floorY - i * 5f, SpritePose(), i == 3, if (i == 2) Activity.SLEEPING else Activity.IDLE)
        }
        val fx = allKinds(80f, 50f)
        // Warm up (class init, JIT, first background paint).
        repeat(300) { s.spawn(fx); s.render(1 / 30f, frames[it % 4], blob, blob, 23, 0) }
        val tid = Thread.currentThread().id
        val before = bean.getThreadAllocatedBytes(tid)
        for (i in 0 until 600) {
            if (i % 20 == 0) s.spawn(fx)
            s.render(1 / 30f, frames[i % 4], blob, blob, 23, 0)
        }
        val used = bean.getThreadAllocatedBytes(tid) - before
        assertTrue(used < 16_384, "render allocated $used bytes over 600 frames")
    }

    private fun luma(c: Int): Long = (red(c) * 3 + green(c) * 6 + blue(c)).toLong()
}

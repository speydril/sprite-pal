package app.spritepal.pet

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class PetSimTest {
    private val area = PlayArea(left = 0f, right = 240f, ceiling = 0f, floor = 120f)
    // 36x60 box, feet centred on the boundary at x = 48: feet x may range over 18..222.
    private val front = SpriteInfo(96, 96, 30, 20, 66, 80, footX = 47.5f, breathRow = 50, floaty = false)
    private val back = front.copy(breathRow = 48)
    private val minX = 18f
    private val maxX = 222f

    /** Drives a sim at a fixed frame rate and records everything it produced. */
    private inner class Run(seed: Long = 7L, backInfo: SpriteInfo? = back, sprite: SpriteInfo = front, playArea: PlayArea = area) {
        val sim = Pets.newSim(seed).also { it.reset(playArea, sprite, backInfo) }
        var env = Env()
        val frames = ArrayList<PetFrame>()
        val fx = ArrayList<FxSpawn>()
        var last: PetFrame = sim.step(0f, env)

        fun step(dt: Float = DT): PetFrame {
            last = sim.step(dt, env)
            frames += last
            fx += sim.drainFx()
            return last
        }

        fun run(seconds: Float, each: (PetFrame) -> Unit = {}) {
            repeat((seconds / DT).toInt()) { each(step()) }
        }

        /** Steps until [cond] holds; returns the frame, or fails after [maxSec]. */
        fun until(maxSec: Float, what: String, cond: (PetFrame) -> Boolean): PetFrame {
            repeat((maxSec / DT).toInt()) { if (cond(step())) return last }
            error("never reached: $what (last ${last.activity})")
        }

        fun tapPet() = sim.handle(PetEvent.Tap(last.footX, last.footY - 20f, onPet = true))
        fun fxOf(kind: FxKind) = fx.filter { it.kind == kind }
    }

    private fun assertInside(f: PetFrame, why: String = "") {
        assertTrue(f.footX.isFinite() && f.footY.isFinite(), "finite $f $why")
        assertTrue(f.footX - 18f >= area.left - 1e-3f && f.footX + 18f <= area.right + 1e-3f, "x $f $why")
        assertTrue(f.footY <= area.floor + 1e-3f && f.footY - front.boxHeight >= area.ceiling - 1e-3f, "y $f $why")
    }

    // ------------------------------------------------------------------ robustness

    @Test
    fun `step before reset is harmless`() {
        val sim = Pets.newSim(1)
        sim.handle(PetEvent.Shake)
        val f = sim.step(0.016f, Env())
        assertEquals(Activity.IDLE, f.activity)
        assertFalse(f.showBack)
        assertEquals(emptyList(), sim.drainFx())
        assertEquals(Box(0f, 0f, 0f, 0f), sim.hitBox())
    }

    @Test
    fun `odd time steps keep the pet sane`() {
        val r = Run()
        for (dt in listOf(0f, 1e-7f, -1f, Float.NaN, 1000f, Float.POSITIVE_INFINITY, 0.1f)) assertInside(r.step(dt), "dt=$dt")
        r.sim.handle(PetEvent.Grab(100f, 50f))
        r.step(1e-7f)
        r.sim.handle(PetEvent.Release(1e9f, -1e9f))
        repeat(50) { assertInside(r.step(1000f)) }
        assertEquals(area.floor, r.last.footY)
    }

    @Test
    fun `a sprite wider than the area is centred`() {
        val narrow = PlayArea(0f, 30f, 0f, 120f)
        val r = Run(playArea = narrow)
        r.run(20f) { assertEquals(15f, it.footX) }
    }

    @Test
    fun `a new sprite or area keeps the pet inside`() {
        val r = Run()
        r.run(5f)
        r.sim.reset(PlayArea(0f, 60f, 10f, 100f), front, null)
        val f = r.step()
        assertTrue(f.footX in 18f..42f && f.footY == 100f, "$f")
        assertFalse(f.showBack)
    }

    @Test
    fun `stays inside the area over a long run with random events`() {
        val rnd = Random(42)
        val r = Run()
        repeat((30 * 60 / DT).toInt()) { i ->
            if (i % 40 == 0) {
                r.env = Env(
                    tiltX = if (rnd.nextFloat() < 0.2f) rnd.nextFloat() * 2f - 1f else 0f,
                    hour = rnd.nextInt(24),
                    faceDown = rnd.nextFloat() < 0.05f,
                )
                val x = rnd.nextFloat() * 400f - 80f
                val y = rnd.nextFloat() * 300f - 80f
                when (rnd.nextInt(9)) {
                    0 -> r.sim.handle(PetEvent.Tap(x, y, rnd.nextBoolean()))
                    1 -> r.sim.handle(PetEvent.Stroke(x, y))
                    2 -> r.sim.handle(PetEvent.Grab(x, y))
                    3 -> r.sim.handle(PetEvent.Carry(x, y))
                    4 -> r.sim.handle(PetEvent.Release(rnd.nextFloat() * 4000f - 2000f, rnd.nextFloat() * 4000f - 2000f))
                    5 -> r.sim.handle(PetEvent.Shake)
                    6 -> r.sim.handle(PetEvent.PlugIn)
                    7 -> repeat(5) { r.tapPet() }
                    else -> Unit
                }
            }
            assertInside(r.step(), "frame $i")
            val box = r.sim.hitBox()
            assertTrue(box.left < r.last.footX && box.right > r.last.footX && box.bottom > r.last.footY)
        }
        assertTrue(r.frames.map { it.activity }.toSet().size >= 10, "${r.frames.map { it.activity }.toSet()}")
    }

    @Test
    fun `same seed and inputs give identical frames, another seed does not`() {
        fun script(seed: Long): Pair<List<PetFrame>, List<FxSpawn>> {
            val r = Run(seed)
            r.run(30f)
            r.tapPet()
            r.run(3f)
            r.sim.handle(PetEvent.Grab(100f, 40f))
            r.run(0.5f)
            r.sim.handle(PetEvent.Release(300f, -200f))
            r.run(60f)
            r.env = Env(tiltX = 0.5f)
            r.run(5f)
            return r.frames to r.fx
        }
        assertEquals(script(99), script(99))
        assertNotEquals(script(99).first, script(100).first)
    }

    // ------------------------------------------------------------------ autonomous

    @Test
    fun `left alone it breathes, walks, looks around, sits and turns away`() {
        val r = Run()
        r.run(170f)
        val seen = r.frames.map { it.activity }.toSet()
        for (a in listOf(Activity.IDLE, Activity.WALKING, Activity.LOOKING, Activity.SITTING, Activity.TURNED_AWAY)) {
            assertTrue(a in seen, "$a missing from $seen")
        }
        assertEquals(setOf(-1, 0, 1), r.frames.filter { it.activity == Activity.IDLE }.map { it.pose.breath }.toSet())
        // Walking faces the direction of travel and hops off the floor.
        val walk = r.frames.zipWithNext().filter { (a, b) -> a.activity == Activity.WALKING && b.activity == Activity.WALKING && a.footX != b.footX }
        assertTrue(walk.isNotEmpty())
        assertTrue(walk.all { (a, b) -> (b.footX > a.footX) == b.pose.flip })
        assertTrue(r.frames.any { it.activity == Activity.WALKING && it.footY < area.floor })
        assertTrue(r.frames.filter { it.activity == Activity.TURNED_AWAY }.all { it.showBack })
        assertTrue(r.frames.filter { it.activity == Activity.SITTING }.all { it.pose.scaleY == PetTuning.SIT_SCALE_Y })
    }

    @Test
    fun `floaty creatures glide with a gentle bob instead of hopping`() {
        val r = Run(sprite = front.copy(floaty = true))
        r.run(120f)
        val walking = r.frames.filter { it.activity == Activity.WALKING }
        assertTrue(walking.isNotEmpty())
        assertTrue(walking.all { it.pose.scaleX == 1f && it.pose.scaleY == 1f })
        assertTrue(walking.all { area.floor - it.footY <= PetTuning.GLIDE_BOB_PX + 1e-3f })
        assertTrue(walking.any { it.footY < area.floor - 1f })
    }

    @Test
    fun `without a back sprite it never shows its back`() {
        val rnd = Random(3)
        val r = Run(backInfo = null)
        repeat((20 * 60 / DT).toInt()) { i ->
            if (i % 300 == 0) repeat(4) { r.tapPet() }
            if (i % 450 == 0) r.sim.handle(PetEvent.Tap(rnd.nextFloat() * 240f, 50f, false))
            val f = r.step()
            assertFalse(f.showBack)
            assertNotEquals(Activity.TURNED_AWAY, f.activity)
        }
        assertTrue(r.frames.any { it.activity == Activity.ANNOYED })
    }

    @Test
    fun `an awake pet moves at least 8 px within every 45 s window`() {
        val r = Run(seed = 11)
        val xs = ArrayList<Float>()
        val awake = ArrayList<Boolean>()
        repeat((10 * 60 / DT).toInt()) { i ->
            // A stroke every 150 s keeps it from dozing off, without moving it.
            if (i > 0 && i % (150 / DT).toInt() == 0) r.sim.handle(PetEvent.Stroke(r.last.footX, r.last.footY - 30f))
            val f = r.step()
            xs += f.footX
            awake += f.activity != Activity.SLEEPING
        }
        assertTrue(awake.all { it }, "fell asleep")
        val window = (45 / DT).toInt()
        for (start in 0..xs.size - window step 15) {
            val slice = xs.subList(start, start + window)
            val span = slice.max() - slice.min()
            assertTrue(span >= 8f, "only $span px moved in window starting ${start * DT}s")
        }
    }

    // ------------------------------------------------------------------ reactions

    @Test
    fun `tap on the pet makes it hop happily with a heart`() {
        val r = Run()
        r.step()
        r.tapPet()
        r.until(0.2f, "happy") { it.activity == Activity.HAPPY }
        r.run(0.4f)
        assertTrue(r.frames.any { it.activity == Activity.HAPPY && it.footY < area.floor })
        val heart = r.fxOf(FxKind.HEART).single()
        assertTrue(heart.y < r.last.footY - front.boxHeight + 1f)
    }

    @Test
    fun `tap elsewhere turns toward it and walks there`() {
        val r = Run()
        r.step()
        val target = if (r.last.footX > 120f) 30f else 210f
        r.sim.handle(PetEvent.Tap(target, 60f, onPet = false))
        val first = r.step()
        assertEquals(Activity.WALKING, first.activity)
        assertEquals(target > first.footX, first.pose.flip)
        r.until(15f, "arrived") { it.activity != Activity.WALKING }
        assertEquals(target, r.last.footX, 0.01f)
    }

    @Test
    fun `four quick taps annoy it, then it turns away`() {
        val r = Run()
        r.step()
        repeat(4) {
            r.tapPet()
            r.run(0.3f)
        }
        assertTrue(r.frames.any { it.activity == Activity.ANNOYED })
        assertEquals(1, r.fxOf(FxKind.ANGER).size)
        val leans = r.frames.filter { it.activity == Activity.ANNOYED }.map { it.pose.leanPx }.toSet()
        assertEquals(setOf(-2, 2), leans)
        r.until(1f, "turned away") { it.activity == Activity.TURNED_AWAY }
        assertTrue(r.last.showBack)
        r.run(2.5f)
        assertEquals(Activity.TURNED_AWAY, r.last.activity)
        r.until(1f, "turned back") { it.activity != Activity.TURNED_AWAY }
    }

    @Test
    fun `stroking sways with hearts while it continues`() {
        val r = Run()
        r.step()
        repeat(15) { // 1.5 s of stroking
            r.sim.handle(PetEvent.Stroke(r.last.footX, r.last.footY - 30f))
            r.run(0.1f)
            assertEquals(Activity.HAPPY, r.last.activity)
        }
        assertTrue(r.fxOf(FxKind.HEART).size in 3..4, "${r.fxOf(FxKind.HEART).size}")
        val leans = r.frames.filter { it.activity == Activity.HAPPY }.map { it.pose.leanPx }.toSet()
        assertTrue(leans.containsAll(listOf(-2, -1, 1, 2)), "$leans")
        r.until(1f, "stroke over") { it.activity != Activity.HAPPY }
    }

    @Test
    fun `grabbed it dangles from the finger and follows it`() {
        val r = Run()
        r.step()
        r.sim.handle(PetEvent.Grab(r.last.footX, r.last.footY - 40f))
        assertEquals(Activity.HELD, r.step().activity)
        assertEquals(PetTuning.HELD_SCALE_Y, r.last.pose.scaleY)
        r.sim.handle(PetEvent.Carry(100f, 30f))
        r.step()
        assertEquals(100f, r.last.footX)
        assertEquals(30f + 60f * 1.06f * 0.6f, r.last.footY, 0.01f)
        // Dragging right: the feet trail, so the top leans right.
        repeat(10) {
            r.sim.handle(PetEvent.Carry(100f + 4f * (it + 1), 30f))
            r.step()
        }
        assertTrue(r.last.pose.leanPx > 0)
        r.sim.handle(PetEvent.Carry(-500f, -500f))
        assertInside(r.step())
    }

    @Test
    fun `a thrown pet bounces, comes to rest on the floor and lands with dust`() {
        val r = Run()
        r.step()
        r.sim.handle(PetEvent.Grab(120f, 40f))
        r.step()
        r.sim.handle(PetEvent.Release(400f, -300f))
        assertEquals(Activity.AIRBORNE, r.step().activity)
        val landing = r.until(6f, "landing") { it.activity == Activity.LANDING }
        assertEquals(area.floor, landing.footY)
        assertEquals(PetTuning.LAND_SCALE_Y, landing.pose.scaleY, 0.04f) // one frame into the ease
        assertEquals(2, r.fxOf(FxKind.DUST).size)
        r.run(0.4f)
        assertEquals(1f, r.last.pose.scaleY)
        r.run(3f)
        assertEquals(area.floor, r.last.footY)
        assertTrue(r.frames.none { it.activity == Activity.DIZZY }, "soft throw should not daze")
    }

    @Test
    fun `a hard impact leaves it dizzy with stars`() {
        val r = Run()
        r.step()
        r.sim.handle(PetEvent.Grab(120f, 30f))
        r.step()
        r.sim.handle(PetEvent.Release(0f, 2000f))
        r.until(3f, "dizzy") { it.activity == Activity.DIZZY }
        r.run(1.9f)
        assertEquals(Activity.DIZZY, r.last.activity)
        assertTrue(r.fxOf(FxKind.STAR).size >= 4)
        r.until(0.5f, "recovered") { it.activity != Activity.DIZZY }
    }

    @Test
    fun `cancelled grab drops it straight down`() {
        val r = Run()
        r.step()
        r.sim.handle(PetEvent.Grab(150f, 20f))
        r.step()
        r.sim.handle(PetEvent.Release(0f, 0f))
        r.until(3f, "landed") { it.activity == Activity.LANDING }
        assertEquals(150f, r.last.footX)
    }

    @Test
    fun `shake makes it dizzy`() {
        val r = Run()
        r.step()
        r.sim.handle(PetEvent.Shake)
        assertEquals(Activity.DIZZY, r.step().activity)
        r.run(2.3f)
        assertEquals(Activity.DIZZY, r.last.activity)
        assertTrue(r.fxOf(FxKind.STAR).size >= 5)
        r.until(0.5f, "recovered") { it.activity != Activity.DIZZY }
    }

    @Test
    fun `charger makes it hop three times with sparks`() {
        val r = Run()
        r.step()
        r.sim.handle(PetEvent.PlugIn)
        r.run(0.9f)
        val excited = r.frames.filter { it.activity == Activity.EXCITED }
        assertTrue(excited.size >= 24) // 3 hops x 0.28 s at 30 fps
        assertTrue(excited.any { it.footY < area.floor })
        assertEquals(6, r.fxOf(FxKind.SPARK).size)
    }

    @Test
    fun `a notice turns it toward the call with one small hop, and stays put`() {
        val r = Run()
        r.step()
        r.sim.handle(PetEvent.Notice(area.left))
        val x0 = r.last.footX
        r.run(PetTuning.NOTICE_HOP_SEC)
        val hop = r.frames.takeLast((PetTuning.NOTICE_HOP_SEC / DT).toInt())
        assertTrue(hop.all { it.activity == Activity.LOOKING && !it.pose.flip }, "looking left: ${hop.map { it.activity to it.pose.flip }}")
        assertTrue(hop.any { it.footY < area.floor }, "hop")
        assertTrue(hop.all { it.footX == x0 }, "no walking off")

        r.run(0.5f)
        r.sim.handle(PetEvent.Notice(area.right))
        assertTrue(r.step().pose.flip, "looking right")
    }

    @Test
    fun `a notice wakes a sleeper, which then stays up`() {
        val r = Run()
        r.env = Env(hour = 2)
        r.until(1f, "asleep") { it.activity == Activity.SLEEPING }
        r.sim.handle(PetEvent.Notice(area.right))
        r.run(PetTuning.NOTICE_HOP_SEC)
        assertTrue(r.frames.takeLast(9).any { it.footY < area.floor }, "hop")
        r.run(60f) { assertNotEquals(Activity.SLEEPING, it.activity) }
    }

    @Test
    fun `tilting slides it toward the low side until the wall`() {
        val r = Run()
        r.step()
        r.env = Env(tiltX = 0.8f)
        r.step()
        val x0 = r.step().footX
        r.run(0.5f)
        assertTrue(r.last.footX > x0)
        assertEquals(2, r.last.pose.leanPx)
        r.run(8f)
        assertEquals(maxX, r.last.footX)
        r.env = Env(tiltX = -0.3f)
        r.run(1f)
        assertEquals(-1, r.last.pose.leanPx)
        assertTrue(r.last.footX < maxX)
    }

    // ------------------------------------------------------------------ sleep

    @Test
    fun `at night it sleeps with ZZZs, wakes with a hop when tapped and stays up two minutes`() {
        val r = Run()
        r.env = Env(hour = 2)
        val asleep = r.until(1f, "asleep") { it.activity == Activity.SLEEPING }
        assertEquals(PetTuning.SLEEP_SCALE_Y, asleep.pose.scaleY)
        r.run(6f)
        assertTrue(r.fxOf(FxKind.ZZZ).size >= 2)
        assertTrue(r.fxOf(FxKind.ZZZ).all { it.y < area.floor - front.boxHeight * 0.8f })
        // Slow 4 s breathing.
        val breaths = r.frames.takeLast(120).map { it.pose.breath }
        assertTrue(breaths.zipWithNext().count { (a, b) -> a != b } <= 4)

        r.tapPet()
        r.run(0.3f)
        assertTrue(r.frames.takeLast(9).any { it.footY < area.floor }, "wake hop")
        r.run(115f) { assertNotEquals(Activity.SLEEPING, it.activity) }
        r.until(20f, "asleep again") { it.activity == Activity.SLEEPING }
    }

    @Test
    fun `after three quiet minutes it dozes off by day`() {
        val r = Run()
        r.run(175f) { assertNotEquals(Activity.SLEEPING, it.activity) }
        r.until(15f, "dozed off") { it.activity == Activity.SLEEPING }
        r.sim.handle(PetEvent.Stroke(r.last.footX, r.last.footY - 20f))
        r.until(0.2f, "awake") { it.activity != Activity.SLEEPING }
    }

    @Test
    fun `face down sleeps even after being woken, and face up wakes it`() {
        val r = Run()
        r.env = Env(faceDown = true)
        r.until(1f, "asleep") { it.activity == Activity.SLEEPING }
        r.sim.handle(PetEvent.Shake)
        assertEquals(Activity.DIZZY, r.step().activity)
        r.until(12f, "asleep again") { it.activity == Activity.SLEEPING }
        r.env = Env()
        r.until(0.2f, "awake") { it.activity != Activity.SLEEPING }
    }

    @Test
    fun `grab and charger wake a sleeping pet`() {
        val r = Run()
        r.env = Env(hour = 23)
        r.until(1f, "asleep") { it.activity == Activity.SLEEPING }
        r.sim.handle(PetEvent.Grab(100f, 40f))
        assertEquals(Activity.HELD, r.step().activity)
        r.sim.handle(PetEvent.Release(0f, 0f))
        r.run(60f) { assertNotEquals(Activity.SLEEPING, it.activity) }

        val s = Run()
        s.env = Env(hour = 4)
        s.until(1f, "asleep") { it.activity == Activity.SLEEPING }
        s.sim.handle(PetEvent.PlugIn)
        assertEquals(Activity.EXCITED, s.step().activity)
    }

    @Test
    fun `a sleeping pet shuffles a few pixels now and then`() {
        val r = Run()
        r.env = Env(hour = 1)
        r.until(1f, "asleep") { it.activity == Activity.SLEEPING }
        val x0 = r.last.footX
        r.run(85f)
        assertEquals(x0, r.last.footX)
        r.run(10f)
        val moved = kotlin.math.abs(r.last.footX - x0)
        assertTrue(moved in 2f..4f, "shuffled $moved")
        assertTrue(r.frames.takeLast((95 / DT).toInt()).all { it.activity == Activity.SLEEPING })
    }

    private companion object {
        const val DT = 1f / 30f
    }
}

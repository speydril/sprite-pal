package app.spritepal.pet

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** PetEvent.Alert (a notification) and Env.music. */
class AlertAndMusicTest {
    private val area = PlayArea(left = 0f, right = 240f, ceiling = 0f, floor = 120f)
    private val front = SpriteInfo(96, 96, 30, 20, 66, 80, footX = 47.5f, breathRow = 50, floaty = false)
    private val dt = 1f / 30f

    private inner class Run(seed: Long = 3L) {
        val sim = Pets.newSim(seed).also { it.reset(area, front, null) }
        var env = Env()
        val fx = ArrayList<FxSpawn>()
        val frames = ArrayList<PetFrame>()
        var last = sim.step(0f, env)
        fun run(sec: Float) = repeat((sec / dt).toInt()) { last = sim.step(dt, env); frames += last; fx += sim.drainFx() }
        fun count(kind: FxKind) = fx.count { it.kind == kind }
        fun untilAsleep() {
            repeat(((PetTuning.IDLE_SLEEP_SEC + 30f) / dt).toInt()) {
                last = sim.step(dt, env); sim.drainFx()
                if (last.activity == Activity.SLEEPING) return
            }
            error("never fell asleep")
        }
    }

    @Test fun `an awake pet turns toward the alert, hops once and shows an exclamation mark`() {
        val r = Run()
        r.run(0.5f)
        val x = r.last.footX
        r.frames.clear()
        r.sim.handle(PetEvent.Alert(x + 100f))
        r.run(1f)
        assertEquals(1, r.count(FxKind.EXCLAIM))
        assertTrue(r.frames.any { it.footY < area.floor - 1f }, "hopped")
        assertTrue(r.frames.first().pose.flip, "faces right, toward the alert (the art faces left)")
    }

    @Test fun `ten alerts at once are one reaction`() {
        val r = Run()
        r.run(0.5f)
        repeat(10) { r.sim.handle(PetEvent.Alert(r.last.footX + 50f)); r.run(0.1f) }
        r.run(1f)
        assertEquals(1, r.count(FxKind.EXCLAIM))
        // After the cooldown another one gets a reaction again.
        r.run(PetTuning.ALERT_COOLDOWN_SEC)
        r.sim.handle(PetEvent.Alert(r.last.footX + 50f))
        r.run(0.5f)
        assertEquals(2, r.count(FxKind.EXCLAIM))
    }

    @Test fun `asleep at night it only stirs`() {
        val r = Run()
        r.env = Env(hour = 2)
        r.run(1f)
        assertEquals(Activity.SLEEPING, r.last.activity)
        val facing = r.last.pose.flip
        r.sim.handle(PetEvent.Alert(r.last.footX + 50f))
        r.run(2f)
        assertTrue(r.frames.takeLast(60).all { it.activity == Activity.SLEEPING }, "still asleep")
        assertNotEquals(facing, r.last.pose.flip, "turned over")
        assertEquals(0, r.count(FxKind.EXCLAIM))
    }

    @Test fun `face down it only stirs too`() {
        val r = Run()
        r.env = Env(faceDown = true)
        r.run(1f)
        r.sim.handle(PetEvent.Alert(0f))
        r.run(2f)
        assertEquals(Activity.SLEEPING, r.last.activity)
    }

    @Test fun `a daytime nap is broken for a moment, then it dozes off again`() {
        val r = Run()
        r.untilAsleep()
        r.sim.handle(PetEvent.Alert(r.last.footX - 60f))
        r.run(1f)
        assertTrue(r.last.activity != Activity.SLEEPING, "awake")
        assertEquals(1, r.count(FxKind.EXCLAIM))
        // Alerts are not the user: the idle clock kept running, so it sleeps again after the grace.
        r.run(PetTuning.ALERT_WAKE_GRACE_SEC + 15f)
        assertEquals(Activity.SLEEPING, r.last.activity)
    }

    @Test fun `with music it dances while standing about and hums in phrases, staying calm`() {
        val r = Run()
        r.env = Env(music = true)
        // Note counts second by second: a phrase is a few notes close together, then a breath.
        val perSecond = (0 until 40).map { val before = r.count(FxKind.NOTE); r.run(1f); r.count(FxKind.NOTE) - before }
        val standing = r.frames.filter { it.activity in setOf(Activity.IDLE, Activity.LOOKING, Activity.SITTING, Activity.TURNED_AWAY) }
        val sway = PetTuning.MUSIC_SWAY_PX
        assertTrue(standing.any { it.pose.leanPx == sway } && standing.any { it.pose.leanPx == -sway }, "sways both ways")
        assertTrue(standing.filter { it.pose.leanPx != 0 }.all { it.pose.breath == -1 }, "dips with each lean")
        assertTrue(perSecond.sum() >= 15, "hums a lot, got ${perSecond.sum()} notes in 40 s")
        assertTrue(perSecond.any { it >= 2 }, "notes come close together in a phrase: $perSecond")
        assertTrue(perSecond.any { it == 0 }, "and there are breaths between phrases: $perSecond")
        assertTrue(perSecond.all { it <= 4 }, "never a flood: $perSecond")
        assertTrue(r.frames.none { it.activity == Activity.EXCITED || it.activity == Activity.HAPPY }, "stays calm")
    }

    @Test fun `without music there is no sway or humming, and none while asleep`() {
        val quiet = Run()
        quiet.run(20f)
        assertTrue(quiet.frames.filter { it.activity == Activity.IDLE }.all { it.pose.leanPx == 0 })
        assertEquals(0, quiet.count(FxKind.NOTE))

        val night = Run()
        night.env = Env(hour = 1, music = true)
        night.run(30f)
        assertEquals(0, night.count(FxKind.NOTE))
        assertTrue(night.frames.filter { it.activity == Activity.SLEEPING }.all { it.pose.leanPx == 0 })
    }
}

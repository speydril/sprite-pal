package app.spritepal.stage

import app.spritepal.pet.Activity
import app.spritepal.pet.PetFrame
import app.spritepal.pet.SpritePose
import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HudLayoutTest {
    /** The phone: 912 x 596, lens 296, corner 106. */
    private fun layout(scale: Int, w: Int = 912, h: Int = 596): HudLayout {
        val ww = ceil(w / scale.toFloat()).toInt()
        val wh = ceil(h / scale.toFloat()).toInt()
        return HudLayout(ww, wh, HudMetrics.fromScreen(scale, 296, 106))
    }

    @Test fun `the clock keeps out of the lens column and puts the date beside the time when it fits`() {
        for (scale in 2..5) {
            val l = layout(scale)
            assertTrue(l.left * scale >= 296)
            val p = l.clockPlacement(40, 20, 30, 10)
            assertEquals(l.left, p[0])
            assertEquals(l.right - 30, p[2], "same line, right-aligned")
            val stacked = l.clockPlacement(40, 20, l.right, 10)
            assertEquals(l.left, stacked[2])
            assertTrue(stacked[3] >= 20)
        }
    }

    @Test fun `text is sized in screen pixels, so it reads the same at every scale`() {
        for (scale in 2..5) {
            val l = layout(scale)
            val digitPx = PixelFont.CAP * l.timeScale * scale
            assertTrue(digitPx in 50..90, "clock digits $digitPx px at scale $scale")
            val datePx = PixelFont.CAP * l.dateScale * scale
            assertTrue(datePx in 20..45, "date $datePx px at scale $scale")
        }
    }

    @Test fun `the date stays clear of the rounded corner`() {
        val l = layout(3)
        assertTrue(l.right <= l.width - 106 * 0.4f / 3)
    }
}

class PixelFontTest {
    @Test fun `covers Latin, digits and clock punctuation only`() {
        assertTrue(PixelFont.covers("Sat 22 Nov 12:41 PM +3"))
        assertTrue(PixelFont.covers("Ben from accounting"))
        assertFalse(PixelFont.covers("Маша"))
        assertFalse(PixelFont.covers("🎉"))
    }

    @Test fun `widths add up and fitting adds an ellipsis`() {
        assertEquals(0, PixelFont.width("", 2))
        assertEquals(2 * PixelFont.width("12", 1), PixelFont.width("12", 2))
        assertEquals("Anna", PixelFont.fit("Anna", 1, 100))
        val cut = PixelFont.fit("Ben from accounting", 1, 40)
        assertTrue(cut.endsWith("…") && PixelFont.width(cut, 1) <= 40, cut)
    }

    @Test fun `rendering is scaled, coloured and as tall as asked`() {
        val img = assertNotNull(PixelFont.render("1:2", 3, rgb(0xffffff), descenders = false))
        assertEquals(PixelFont.CAP * 3, img.height)
        assertEquals(PixelFont.width("1:2", 3), img.width)
        assertTrue(img.argb.all { it == 0 || it == rgb(0xffffff) })
        assertNull(PixelFont.render("Ж", 1, rgb(0xffffff)))
    }
}

/** HUD changes and frame skipping: only a change of what the clock shows makes a frame. */
class HudWouldChangeTest {
    private val blob = TestSprites.blob()

    private fun stage(): Stage = Stage(301, 191, TestSprites.StandInDrawer).also {
        it.setStyle(StageStyle(biome = Biome.MEADOW))
        it.setHudMetrics(HudMetrics.fromScreen(3, 296, 106))
    }

    private fun standing(s: Stage) = PetFrame(150f, s.floorY.toFloat(), SpritePose(), false, Activity.IDLE)
    private fun asleep(s: Stage) = standing(s).copy(activity = Activity.SLEEPING)

    private val clock = Hud(clock = HudClock("12:41", "", "Sat 22 Nov"))

    @Test fun `an idle scene with a clock changes only when the minute does`() {
        val s = stage()
        val f = standing(s)
        s.render(0f, f, blob, null, 12, 41, clock)
        assertFalse(s.wouldChange(30f, f, 12, 41, clock), "same minute, same clock")
        assertFalse(s.wouldChange(30f, f, 12, 41, Hud(clock = HudClock("12:41", "", "Sat 22 Nov"))), "an equal clock rebuilt")
        val next = Hud(clock = HudClock("12:42", "", "Sat 22 Nov"))
        assertTrue(s.wouldChange(0.1f, f, 12, 42, next), "the minute turns")
        s.render(0.1f, f, blob, null, 12, 42, next)
        assertFalse(s.wouldChange(59f, f, 12, 42, next))
    }

    @Test fun `a sleeping scene with a clock waits for its dim steps as before`() {
        val s = stage()
        val f = asleep(s)
        s.render(0f, standing(s), blob, null, 23, 0, clock)
        s.render(0.01f, f, blob, null, 23, 0, clock)
        repeat(20) { s.render(0.4f, f, blob, null, 23, 0, clock) }
        assertFalse(s.wouldChange(0.3f, f, 23, 0, clock), "fully dimmed, nothing due")
    }

    @Test fun `the HUD is drawn, and dimmed with the scene while asleep`() {
        val awake = stage()
        awake.render(0f, standing(awake), blob, null, 12, 0, Hud.NONE)
        val bare = awake.pixels.copyOf()
        awake.render(0f, standing(awake), blob, null, 12, 0, clock)
        assertTrue(!bare.contentEquals(awake.pixels), "the clock shows")
        val white = awake.pixels.count { it == rgb(0xffffff) }
        assertTrue(white > 50, "clock pixels in white: $white")

        val sleeper = stage()
        sleeper.render(0f, standing(sleeper), blob, null, 12, 0, clock)
        repeat(20) { sleeper.render(0.4f, asleep(sleeper), blob, null, 12, 0, clock) }
        assertEquals(0, sleeper.pixels.count { it == rgb(0xffffff) }, "dimmed with everything else")
    }
}

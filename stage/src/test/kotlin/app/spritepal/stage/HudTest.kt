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
    /** The phone: 912 x 596, lens 296, Back band 63, bottom strip 97, corner 106; 48 dp at a few densities. */
    private fun layout(scale: Int, minTouchPx: Int = 132, w: Int = 912, h: Int = 596): HudLayout {
        val ww = ceil(w / scale.toFloat()).toInt()
        val wh = ceil(h / scale.toFloat()).toInt()
        return HudLayout(ww, wh, wh - Stage.groundHeight(wh), HudMetrics.fromScreen(scale, 296, 63, 97, 106, minTouchPx))
    }

    @Test fun `button targets are full size, above the system strip, clear of the Back band and of each other`() {
        for (scale in 2..5) for (touch in listOf(96, 132, 150)) {
            val l = layout(scale, touch)
            val hits = HudButton.entries.map { l.buttonHit(it) }
            for ((b, r) in HudButton.entries.zip(hits)) {
                assertTrue(r.width * scale >= touch - scale, "$b at $scale/$touch: ${r.width * scale} px wide")
                // The part above the reserved strip is a whole touch target tall.
                val above = (l.height - l.metrics.reservedBottom) - r.top
                assertTrue(above * scale >= touch - scale, "$b at $scale/$touch: ${above * scale} px above the strip")
                assertTrue(r.right <= l.width - l.metrics.safeRight, "$b in the Back band")
                assertTrue(r.left >= l.metrics.safeLeft, "$b in the lens column")
                // Each symbol lies inside its own target.
                val box = l.buttonBox(b)
                assertTrue(box.left >= r.left && box.right <= r.right, "$b symbol outside its target at $scale/$touch")
                assertEquals(b, l.buttonAt(box.left + box.width / 2f, box.top + box.height / 2f))
            }
            hits.zipWithNext().forEach { (a, b) -> assertTrue(a.right <= b.left, "overlap at $scale/$touch") }
        }
    }

    @Test fun `the list keeps clear of the lens, the Back band and the bottom strip, with full-size rows`() {
        for (scale in 2..5) for (touch in listOf(96, 132, 150)) {
            val l = layout(scale, touch)
            val b = l.listBounds
            assertTrue(b.left * scale >= 296, "lens at $scale/$touch")
            assertTrue(b.right <= l.width - l.metrics.safeRight, "Back band at $scale/$touch")
            assertTrue(b.bottom <= l.height - l.metrics.reservedBottom, "bottom strip at $scale/$touch")
            assertTrue(l.listRowHeight * scale >= touch - scale, "row ${l.listRowHeight * scale} px at $scale/$touch")
            assertTrue(l.listHeaderHeight * scale >= touch - scale, "header at $scale/$touch")
            // Two lines of text and the icon fit a row.
            assertTrue(PixelFont.ROWS * l.listSmallScale + l.labelHeight + 2 * l.listPad <= l.listRowHeight)
            assertTrue(l.listIconSize + 2 * l.listPad <= l.listRowHeight)
            // At least two rows show without scrolling.
            assertTrue(l.listMaxViewport >= 2 * l.listRowHeight, "viewport ${l.listMaxViewport} at $scale/$touch")
        }
    }

    @Test fun `the list panel grows with its rows and scrolls only past its bounds`() {
        val l = layout(3)
        val one = l.listPanel(l.listRowHeight)
        val many = l.listPanel(8 * l.listRowHeight)
        assertTrue(one.height < many.height)
        assertEquals(l.listBounds.bottom, many.bottom)
        assertEquals(0, l.listMaxScroll(l.listRowHeight))
        assertEquals(8 * l.listRowHeight - l.listMaxViewport, l.listMaxScroll(8 * l.listRowHeight))
        assertEquals(l.listRowHeight, l.listViewport(one).height)
        assertEquals(l.listHeaderHeight, l.listHeader(one).height)
    }

    @Test fun `a small thing gets a full touch target, never in the system's strips`() {
        for (scale in 2..5) {
            val l = layout(scale)
            val tray = HudRect(l.left, 30, l.left + 20, 30 + 8)
            val t = l.touchTarget(tray)
            assertTrue(t.width >= l.metrics.minTouch && t.height >= l.metrics.minTouch)
            assertTrue(t.left >= l.metrics.safeLeft && t.top >= 0)
            assertTrue(t.contains(tray.left.toFloat(), tray.top.toFloat()) && t.contains(tray.right - 1f, tray.bottom - 1f))
            val low = l.touchTarget(HudRect(l.left, l.height - 2, l.left + 4, l.height))
            assertTrue(low.bottom <= l.height - l.metrics.reservedBottom, "pushed above the bottom strip")
        }
    }

    @Test fun `the title goes on top only where the band has no room`() {
        assertTrue(layout(3, 132).stripTextOnTop)
        val roomy = layout(4, 96)
        assertFalse(roomy.stripTextOnTop)
        assertTrue(roomy.stripTextWidth >= 9 * (PixelFont.CAP - 1) * roomy.stripScale)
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

/** HUD changes and frame skipping: only a change of what the HUD shows makes a frame. */
class HudWouldChangeTest {
    private val blob = TestSprites.blob()

    private fun stage(): Stage = Stage(301, 191, TestSprites.StandInDrawer).also {
        it.setStyle(StageStyle(biome = Biome.MEADOW))
        it.setHudMetrics(HudMetrics.fromScreen(3, 296, 63, 97, 106, 132))
    }

    private fun standing(s: Stage) = PetFrame(150f, s.floorY.toFloat(), SpritePose(), false, Activity.IDLE)
    private fun asleep(s: Stage) = standing(s).copy(activity = Activity.SLEEPING)

    private val ink = rgb(0x2a2440)
    private fun img(text: String) = PixelFont.render(text, 2, ink)!!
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

    @Test fun `a bubble appearing and expiring each make one frame`() {
        val s = stage()
        val f = standing(s)
        s.render(0f, f, blob, null, 12, 0, clock)
        val withBubble = clock.copy(bubble = HudBubble(null, img("Anna")))
        assertTrue(s.wouldChange(0.1f, f, 12, 0, withBubble))
        s.render(0.1f, f, blob, null, 12, 0, withBubble)
        // A bubble rebuilt from the same pixels is the same bubble.
        assertFalse(s.wouldChange(0.1f, f, 12, 0, clock.copy(bubble = HudBubble(null, img("Anna")))))
        assertTrue(s.wouldChange(0.1f, f, 12, 0, clock), "expired")
        s.render(0.1f, f, blob, null, 12, 0, clock.copy(tray = HudTray(listOf(img("A")))))
        assertFalse(s.wouldChange(5f, f, 12, 0, clock.copy(tray = HudTray(listOf(img("A"))))), "resting in the tray")
    }

    @Test fun `a marquee step and a button press each make a frame`() {
        val s = stage()
        val f = standing(s)
        val strip = HudStrip(img("Bohemian Rhapsody"), scroll = 0, playing = true)
        s.render(0f, f, blob, null, 12, 0, Hud(strip = strip))
        assertFalse(s.wouldChange(0.1f, f, 12, 0, Hud(strip = strip.copy())))
        assertTrue(s.wouldChange(0.1f, f, 12, 0, Hud(strip = strip.copy(scroll = 1))), "marquee step")
        assertTrue(s.wouldChange(0.1f, f, 12, 0, Hud(strip = strip.copy(pressed = HudButton.NEXT))), "pressed")
        assertTrue(s.wouldChange(0.1f, f, 12, 0, Hud(strip = strip.copy(playing = false))), "paused")
    }

    private fun listOf3(scroll: Int = 0, reveal: Int = HudList.FULL, slide: Int = 0) = HudList(
        rows = listOf("Anna", "Ben", "Li").mapIndexed { i, n ->
            HudListRow(img("A"), img("Chat"), img(n), img("now"), clearable = i != 2, slide = if (i == 0) slide else 0)
        },
        scroll = scroll,
        reveal = reveal,
    )

    @Test fun `an open list nobody touches draws nothing, while opening, scrolling and swiping each draw`() {
        val s = stage()
        val f = standing(s)
        val open = clock.copy(list = listOf3())
        s.render(0f, f, blob, null, 12, 0, open)
        assertFalse(s.wouldChange(30f, f, 12, 0, clock.copy(list = listOf3())), "the same list rebuilt")
        assertTrue(s.wouldChange(0.03f, f, 12, 0, clock.copy(list = listOf3(scroll = 1))), "scrolled")
        assertTrue(s.wouldChange(0.03f, f, 12, 0, clock.copy(list = listOf3(reveal = 500))), "unrolling")
        assertTrue(s.wouldChange(0.03f, f, 12, 0, clock.copy(list = listOf3(slide = 9))), "a row swiped")
        assertTrue(s.wouldChange(0.03f, f, 12, 0, clock), "closed")
    }

    @Test fun `the open list dims the scene behind it and is drawn on top`() {
        val s = stage()
        val f = standing(s)
        s.render(0f, f, blob, null, 12, 0, Hud.NONE)
        val bare = s.pixels.copyOf()
        s.render(0f, f, blob, null, 12, 0, Hud(list = listOf3()))
        val l = s.hudLayout
        val panel = l.listPanel(3 * l.listRowHeight)
        // Outside the panel: darker than before. Inside: the light panel.
        val outside = 2 * s.width + 2
        assertTrue(red(s.pixels[outside]) < red(bare[outside]) || blue(s.pixels[outside]) < blue(bare[outside]))
        val inside = (panel.top + l.listHeaderHeight + 2) * s.width + panel.left + 3
        assertEquals(rgb(0xfffcf2), s.pixels[inside])
    }

    @Test fun `the tray says where it was drawn, and nothing while the list shows`() {
        val s = stage()
        val f = standing(s)
        s.render(0f, f, blob, null, 12, 0, clock.copy(tray = HudTray(listOf(img("A")))))
        val r = s.hudTrayRect
        assertNotNull(r)
        assertTrue(r.left >= s.hudLayout.left - 2 && r.width > 0)
        s.render(0f, f, blob, null, 12, 0, clock.copy(list = listOf3()))
        assertNull(s.hudTrayRect)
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

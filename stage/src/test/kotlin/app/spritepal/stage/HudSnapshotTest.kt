package app.spritepal.stage

import app.spritepal.pet.Activity
import app.spritepal.pet.PetFrame
import app.spritepal.pet.SpritePose
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.ceil
import kotlin.test.Test

/**
 * HUD contact sheets in `build/snapshots/hud/`, at the real rear screen's size (912 x 596 px,
 * lens column 296 px, Back band 63 px, bottom strip 97 px, corners 106 px, 48 dp = 132 px) so
 * sizes can be judged as they will look. The lens column is shaded as on the front preview.
 * Skips silently without the sprite folder (a stand-in creature is used for the blob cells).
 */
class HudSnapshotTest {
    private val outDir = System.getProperty("snapshotDir")?.let { File(it, "hud") }

    private val screenW = 912
    private val screenH = 596

    private fun stageFor(scale: Int): Stage {
        val s = Stage(ceil(screenW / scale.toFloat()).toInt(), ceil(screenH / scale.toFloat()).toInt(), TestSprites.drawer)
        s.setHudMetrics(HudMetrics.fromScreen(scale, 296, 63, 97, 106, 132))
        return s
    }

    /** One cell at screen resolution: world enlarged by [scale], cut to the screen, lens shaded. */
    private fun screen(s: Stage, scale: Int): IntArray {
        val out = IntArray(screenW * screenH)
        for (y in 0 until screenH) for (x in 0 until screenW) {
            var c = s.pixels[(y / scale) * s.width + x / scale]
            if (x < 296) c = OPAQUE or (((red(c) * 150) shr 8) shl 16) or (((green(c) * 150) shr 8) shl 8) or ((blue(c) * 150) shr 8)
            out[y * screenW + x] = c
        }
        return out
    }

    private class Sheet(val cols: Int, val rows: Int, val cw: Int, val ch: Int, val down: Int, val gap: Int = 8) {
        val w = cw / down
        val h = ch / down
        val img = BufferedImage(cols * (w + gap) + gap, rows * (h + gap) + gap, BufferedImage.TYPE_INT_RGB)
        init {
            val g = img.createGraphics(); g.color = java.awt.Color(0x303030); g.fillRect(0, 0, img.width, img.height); g.dispose()
        }
        fun put(col: Int, row: Int, px: IntArray) {
            val ox = gap + col * (w + gap)
            val oy = gap + row * (h + gap)
            for (y in 0 until h) for (x in 0 until w) img.setRGB(ox + x, oy + y, px[(y * down) * cw + x * down])
        }
        fun save(dir: File, name: String) { dir.mkdirs(); ImageIO.write(img, "png", File(dir, name)) }
    }

    private fun creature(id: String) = TestSprites.load(id) ?: TestSprites.blob()

    private fun standing(s: Stage, x: Float) = PetFrame(x, s.floorY.toFloat(), SpritePose(), false, Activity.IDLE)

    private fun settle(s: Stage, frame: PetFrame, sprite: SpritePixels, hour: Int, hud: Hud) {
        repeat(5) { s.render(0.4f, frame, sprite, null, hour, 41, hud) }
    }

    private val clock24 = Hud(clock = HudClock("12:41", "", "Sat 22 Nov"))

    /** Every biome at four hours, per world scale, with a tall creature standing under the clock. */
    @Test
    fun clockInEveryBiomeHourAndScale() {
        val dir = outDir ?: return
        val tall = creature("0249")
        val hours = listOf(6, 12, 18, 23)
        for (scale in 2..5) {
            val sheet = Sheet(hours.size, Biome.entries.size, screenW, screenH, down = 2)
            for ((r, biome) in Biome.entries.withIndex()) for ((c, hour) in hours.withIndex()) {
                val s = stageFor(scale)
                s.setStyle(StageStyle(biome = biome))
                // Right of the lens, under the time: the worst case for the clock.
                settle(s, standing(s, s.hudLayout.left + 30f), tall, hour, clock24)
                sheet.put(c, r, screen(s, scale))
            }
            sheet.save(dir, "clock_s$scale.png")
        }
    }

    private fun testIcon(color: Int, size: Int): PixelImage {
        // A chat-bubble silhouette, like a messaging app's small icon.
        val px = IntArray(size * size)
        for (y in 0 until size) for (x in 0 until size) {
            val nx = (x + 0.5f) / size * 2 - 1
            val ny = (y + 0.5f) / size * 2 - 1.2f
            val body = nx * nx / 0.9f + ny * ny / 0.55f <= 1f
            val tail = y >= size * 0.7f && x in (size * 0.18f).toInt()..(size * 0.4f).toInt() && x - size * 0.18f <= (size - y) * 1.2f
            if (body || tail) px[y * size + x] = color
        }
        return PixelImage(size, size, px)
    }

    private fun fullHud(s: Stage, playing: Boolean, pressed: HudButton? = null, twelveHour: Boolean = false): Hud {
        val l = s.hudLayout
        val label = PixelFont.render(PixelFont.fit("Anna", l.labelScale, l.labelMaxWidth), l.labelScale, HudPainter.BUBBLE_INK)!!
        val title = PixelFont.render("Bohemian Rhapsody", l.stripTextScale, HudPainter.STRIP_TEXT)!!
        val artist = PixelFont.render(" - Queen", l.stripTextScale, HudPainter.STRIP_TEXT_DIM)!!
        val text = HudPainter.beside(title, artist, 0)
        return Hud(
            clock = if (twelveHour) HudClock("9:41", "PM", "Wed 28 Sep") else clock24.clock,
            bubble = HudBubble(testIcon(rgb(0x25b04f), l.iconSize), label, side = 1),
            tray = HudTray(listOf(testIcon(rgb(0x25b04f), l.trayIconSize), testIcon(rgb(0xd93025), l.trayIconSize), testIcon(rgb(0x2a7de1), l.trayIconSize)), more = 0),
            strip = HudStrip(text, scroll = 0, playing = playing, pressed = pressed, enabled = setOf(HudButton.PLAY_PAUSE, HudButton.NEXT, HudButton.PREVIOUS)),
        )
    }

    /** Clock, bubble, tray and strip together, per scale, in a few biomes by day and night. */
    @Test
    fun everythingTogether() {
        val dir = outDir ?: return
        val pet = creature("0025")
        val cases = listOf(Biome.MEADOW to 12, Biome.SNOW to 12, Biome.BEACH to 18, Biome.CAVE to 23, Biome.DESERT to 9, Biome.FOREST to 21)
        for (scale in 2..5) {
            val sheet = Sheet(2, 3, screenW, screenH, down = 2)
            for ((i, case) in cases.withIndex()) {
                val (biome, hour) = case
                val s = stageFor(scale)
                s.setStyle(StageStyle(biome = biome))
                settle(s, standing(s, s.width * 0.55f), pet, hour, fullHud(s, playing = i % 2 == 0, pressed = if (i == 3) HudButton.NEXT else null, twelveHour = i == 1))
                sheet.put(i % 2, i / 2, screen(s, scale))
            }
            sheet.save(dir, "all_s$scale.png")
        }
    }

    /** One full-size frame per scale, for judging sizes and the touch areas (outlined). */
    @Test
    fun fullFramesWithTouchAreas() {
        val dir = outDir ?: return
        val pet = creature("0006")
        for (scale in 2..5) {
            val s = stageFor(scale)
            s.setStyle(StageStyle(biome = Biome.MEADOW))
            settle(s, standing(s, s.width * 0.5f), pet, 12, fullHud(s, playing = true))
            val px = screen(s, scale)
            // Touch areas in magenta outlines, the system's reserved strips in red.
            fun box(l: Int, t: Int, r: Int, b: Int, c: Int) {
                for (x in l until r) for (y in listOf(t, b - 1)) if (x in 0 until screenW && y in 0 until screenH) px[y * screenW + x] = c
                for (y in t until b) for (x in listOf(l, r - 1)) if (x in 0 until screenW && y in 0 until screenH) px[y * screenW + x] = c
            }
            for (bt in HudButton.entries) {
                val h = s.hudLayout.buttonHit(bt)
                box(h.left * scale + 1, h.top * scale + 1, h.right * scale - 1, minOf(screenH, h.bottom * scale) - 1, rgb(0xff00ff))
            }
            s.hudTrayRect?.let { tr ->
                val h = s.hudLayout.touchTarget(tr)
                box(h.left * scale + 1, h.top * scale + 1, h.right * scale - 1, h.bottom * scale - 1, rgb(0xff00ff))
            }
            box(0, screenH - 97, screenW, screenH, rgb(0xff0000))
            box(screenW - 63, 0, screenW, screenH, rgb(0xff0000))
            val sheet = Sheet(1, 1, screenW, screenH, down = 1, gap = 0)
            sheet.put(0, 0, px)
            sheet.save(dir, "frame_s$scale.png")
        }
    }
}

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
 * Clock contact sheets in `build/snapshots/hud/`, at the real rear screen's size (912 x 596 px,
 * lens column 296 px, corners 106 px) so sizes can be judged as they will look. The lens column is shaded as on the front preview.
 * Skips silently without the sprite folder (a stand-in creature is used for the blob cells).
 */
class HudSnapshotTest {
    private val outDir = System.getProperty("snapshotDir")?.let { File(it, "hud") }

    private val screenW = 912
    private val screenH = 596

    private fun stageFor(scale: Int): Stage {
        val s = Stage(ceil(screenW / scale.toFloat()).toInt(), ceil(screenH / scale.toFloat()).toInt(), TestSprites.drawer)
        s.setHudMetrics(HudMetrics.fromScreen(scale, 296, 106))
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
}

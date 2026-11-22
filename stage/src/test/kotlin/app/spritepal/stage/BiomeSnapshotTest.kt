package app.spritepal.stage

import app.spritepal.pet.Activity
import app.spritepal.pet.PetFrame
import app.spritepal.pet.SpritePose
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test

/**
 * Contact sheets of every biome for eyeballing, written to `build/snapshots/biomes`. Skips
 * silently when the sprite folder is missing. Each biome is shown with creatures whose colours
 * match it (the common case, and the hardest for readability) plus a contrasting one.
 */
class BiomeSnapshotTest {
    private val outDir = System.getProperty("snapshotDir")?.let { File(it, "biomes") }

    /** Per biome: two matching creatures, then a contrasting one. */
    private val cast = mapOf(
        Biome.MEADOW to listOf("0025", "0001", "0143"),
        Biome.FOREST to listOf("0001", "0002", "0249"),
        Biome.BEACH to listOf("0007", "0131", "0006"),
        Biome.VOLCANO to listOf("0004", "0006", "0143"),
        Biome.DESERT to listOf("0027", "0050", "0094"),
        Biome.SNOW to listOf("0144", "0087", "0006"),
        Biome.CAVE to listOf("0094", "0092", "0025"),
        Biome.MOUNTAIN to listOf("0074", "0095", "0039"),
        Biome.CLOUDS to listOf("0012", "0333", "0149"),
        Biome.BLOSSOM to listOf("0035", "0039", "0007"),
        Biome.TYPE_BUG to listOf("0010", "0012", "0149"),
        Biome.TYPE_DARK to listOf("0197", "0215", "0133"),
        Biome.TYPE_DRAGON to listOf("0147", "0149", "0010"),
        Biome.TYPE_ELECTRIC to listOf("0025", "0081", "0027"),
        Biome.TYPE_FAIRY to listOf("0035", "0039", "0094"),
        Biome.TYPE_FIGHTING to listOf("0066", "0056", "0007"),
        Biome.TYPE_FIRE to listOf("0004", "0037", "0144"),
        Biome.TYPE_FLYING to listOf("0641-incarnate", "0333", "0050"),
        Biome.TYPE_GHOST to listOf("0092", "0094", "0025"),
        Biome.TYPE_GRASS to listOf("0001", "0152", "0004"),
        Biome.TYPE_GROUND to listOf("0027", "0050", "0144"),
        Biome.TYPE_ICE to listOf("0087", "0144", "0004"),
        Biome.TYPE_NORMAL to listOf("0133", "0143", "0249"),
        Biome.TYPE_POISON to listOf("0023", "0088", "0016"),
        Biome.TYPE_PSYCHIC to listOf("0063", "0150", "0197"),
        Biome.TYPE_ROCK to listOf("0074", "0095", "0035"),
        Biome.TYPE_STEEL to listOf("0208", "0379", "0004"),
        Biome.TYPE_WATER to listOf("0007", "0131", "0025"),
    )

    private fun Int.ceilDiv(divisor: Int) = (this + divisor - 1) / divisor

    private val hours = listOf(6, 12, 18, 23)

    private class Sheet(val cols: Int, val rows: Int, val cw: Int, val ch: Int, val z: Int, val g: Int = 4) {
        val img = BufferedImage(cols * (cw * z + g) + g, rows * (ch * z + g) + g, BufferedImage.TYPE_INT_RGB)
        init {
            val gr = img.createGraphics(); gr.color = java.awt.Color(0x303030); gr.fillRect(0, 0, img.width, img.height); gr.dispose()
        }
        fun put(col: Int, row: Int, px: IntArray, pw: Int = cw, ph: Int = ch) {
            val ox = g + col * (cw * z + g)
            val oy = g + row * (ch * z + g)
            for (y in 0 until ph * z) for (x in 0 until pw * z) img.setRGB(ox + x, oy + y, px[(y / z) * pw + x / z])
        }
        fun save(dir: File, name: String) { dir.mkdirs(); ImageIO.write(img, "png", File(dir, name)) }
    }

    private fun frameFor(s: Stage, x: Float, @Suppress("UNUSED_PARAMETER") sp: SpritePixels): PetFrame =
        PetFrame(x, s.floorY.toFloat(), SpritePose(), false, Activity.IDLE)

    private fun shoot(biome: Biome, w: Int, h: Int, sp: SpritePixels?, hour: Int, x: Float = w * 0.42f, settle: Float = 1f): IntArray {
        val s = Stage(w, h, TestSprites.drawer)
        s.setStyle(StageStyle(biome = biome))
        val dt = 1 / 30f
        var t = 0f
        while (t < settle) {
            if (sp != null) s.render(dt, frameFor(s, x, sp), sp, null, hour, 0) else s.renderScenery(dt, hour, 0)
            t += dt
        }
        return s.pixels.copyOf()
    }

    /** Every biome at four hours with its cast, at the phone's real world size. */
    @Test
    fun biomesPerHour() {
        val dir = outDir ?: return
        if (TestSprites.spriteDir == null) return
        val w = 302
        val h = 191
        for (biome in Biome.entries) {
            val sprites = cast.getValue(biome).mapNotNull { TestSprites.load(it) }
            if (sprites.isEmpty()) continue
            val sheet = Sheet(sprites.size, hours.size, w, h, 1)
            for ((r, hour) in hours.withIndex()) for ((c, sp) in sprites.withIndex()) {
                sheet.put(c, r, shoot(biome, w, h, sp, hour))
            }
            sheet.save(dir, "biome_${biome.id}.png")
        }
    }

    /** One close-up per biome at noon (3x), the size it is seen at on the phone. */
    @Test
    fun closeUps() {
        val dir = outDir ?: return
        if (TestSprites.spriteDir == null) return
        val w = 302
        val h = 191
        for (biome in Biome.entries) for (hour in listOf(12, 23)) {
            val sp = TestSprites.load(cast.getValue(biome).first()) ?: continue
            val sheet = Sheet(1, 1, w, h, 3, 0)
            sheet.put(0, 0, shoot(biome, w, h, sp, hour))
            sheet.save(dir, "close_${biome.id}_h$hour.png")
        }
    }

    /** All biomes side by side at noon and at night, for comparing them. */
    @Test
    fun overview() {
        val dir = outDir ?: return
        val w = 181
        val h = 119
        for (hour in listOf(12, 21)) {
            val sheet = Sheet(5, Biome.entries.size.ceilDiv(5), w, h, 2)
            for ((i, biome) in Biome.entries.withIndex()) {
                val sp = TestSprites.load(cast.getValue(biome).first())
                sheet.put(i % 5, i / 5, shoot(biome, w, h, sp, hour))
            }
            sheet.save(dir, "overview_h$hour.png")
        }
    }

    /** Smallest and largest usual world sizes, plus the 64x48 minimum, for every biome. */
    @Test
    fun sizes() {
        val dir = outDir ?: return
        val sp = TestSprites.load("0025") ?: TestSprites.blob()
        val big = Sheet(2, Biome.entries.size.ceilDiv(2), 456, 298, 1)
        val smallRows = Biome.entries.size.ceilDiv(5)
        val small = Sheet(5, smallRows * 2, 181, 119, 1)
        for ((i, biome) in Biome.entries.withIndex()) {
            big.put(i % 2, i / 2, shoot(biome, 456, 298, sp, if (i % 3 == 0) 22 else 13))
            small.put(i % 5, i / 5, shoot(biome, 181, 119, sp, 9))
            small.put(i % 5, smallRows + i / 5, shoot(biome, 64, 48, null, 20), 64, 48)
        }
        big.save(dir, "size_large.png")
        small.save(dir, "size_small.png")
    }

    /** Each biome's ambient motion: frames 0.75 s apart (night for the after-dark effects). */
    @Test
    fun ambient() {
        val dir = outDir ?: return
        val w = 181
        val h = 119
        val frames = 4
        for (biome in Biome.entries) {
            val hour = if (Scenes.of(biome).ambient == AmbientKind.FIREFLIES) 22 else 10
            val s = Stage(w, h, TestSprites.drawer)
            s.setStyle(StageStyle(biome = biome))
            val sheet = Sheet(frames, 1, w, h, 2)
            s.renderScenery(0f, hour, 0)
            for (f in 0 until frames) {
                sheet.put(f, 0, s.pixels.copyOf())
                s.renderScenery(0.75f, hour, 0)
            }
            sheet.save(dir, "ambient_${biome.id}.png")
        }
    }
}

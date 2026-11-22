package app.spritepal.stage

import app.spritepal.pet.SpriteInfo
import java.awt.Color
import java.awt.Font
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BiomeClassifierTest {
    private val outDir = System.getProperty("snapshotDir")?.let { File(it, "biomes") }

    private fun info(floaty: Boolean = false) = SpriteInfo(32, 32, 4, 4, 28, 30, 16f, 16, floaty)

    /** A 32x32 creature: a filled ellipse of [body] with a dark outline and a lighter belly. */
    private fun creature(body: Int, belly: Int = body): IntArray {
        val px = IntArray(32 * 32)
        for (y in 0 until 32) for (x in 0 until 32) {
            val e = ((x - 15.5f) / 12f).let { it * it } + ((y - 17f) / 13f).let { it * it }
            px[y * 32 + x] = when {
                e > 1.1f -> 0
                e > 0.85f -> rgb(0x101010)
                y > 20 && e < 0.4f -> rgb(belly)
                else -> rgb(body)
            }
        }
        return px
    }

    @Test
    fun emptyAndDegenerateImagesGetMeadow() {
        assertEquals(Biome.MEADOW, Biomes.forSprite(IntArray(0), info()))
        assertEquals(Biome.MEADOW, Biomes.forSprite(IntArray(96 * 96), info()))
        assertEquals(Biome.MEADOW, Biomes.forSprite(IntArray(10) { rgb(0x000000) }, info()))
        assertEquals(Biome.MEADOW, Biomes.forSprite(intArrayOf(rgb(0xff0000)), info()))
    }

    @Test
    fun obviousColoursGoToTheirPlaces() {
        assertEquals(Biome.VOLCANO, Biomes.forSprite(creature(0xf07828, 0xf8d878), info()))
        assertEquals(Biome.BEACH, Biomes.forSprite(creature(0x3890e0, 0xf0e0b0), info()))
        assertEquals(Biome.FOREST, Biomes.forSprite(creature(0x2f7a3a), info()))
        assertEquals(Biome.MEADOW, Biomes.forSprite(creature(0xf8d030, 0xf8e890), info()))
        assertEquals(Biome.CAVE, Biomes.forSprite(creature(0x6a4890), info()))
        assertEquals(Biome.BLOSSOM, Biomes.forSprite(creature(0xf4a8c8, 0xfce0ec), info()))
        assertEquals(Biome.MOUNTAIN, Biomes.forSprite(creature(0x8a8a88, 0xa8a8a4), info()))
        assertEquals(Biome.SNOW, Biomes.forSprite(creature(0xe8f0fa, 0xc0d8f0), info()))
        assertEquals(Biome.CLOUDS, Biomes.forSprite(creature(0xe8f0fa, 0x98c8f0), info(floaty = true)))
        assertEquals(Biome.DESERT, Biomes.forSprite(creature(0xc8a060, 0xe0c890), info()))
    }

    @Test
    fun isDeterministic() {
        val img = creature(0x3890e0, 0xf0e0b0)
        val a = Biomes.forSprite(img, info())
        repeat(5) { assertEquals(a, Biomes.forSprite(img.copyOf(), info())) }
    }

    /**
     * Classifies every plain numbered sprite in the sprite folder, writes the distribution, a
     * feature table and contact sheets (each sprite on a swatch of its biome), and checks the
     * spread is sensible. Skips when the folder is missing.
     */
    @Test
    fun spreadOverTheSpriteFolder() {
        val dir = TestSprites.spriteDir ?: return
        val files = dir.listFiles { f -> f.name.matches(Regex("\\d{4}\\.png")) }?.sortedBy { it.name } ?: return
        if (files.size < 50) return
        val result = LinkedHashMap<String, Biome>()
        val csv = StringBuilder("id,biome,floaty,body,colorful,white,grey,meanLight,cool,top,topShare,topLight,topSat,shares(r o y l g c b p k),light,sat\n")
        val sprites = HashMap<String, SpritePixels>()
        for (f in files) {
            val id = f.name.removeSuffix(".png")
            val sp = TestSprites.load(id) ?: continue
            sprites[id] = sp
            val b = Biomes.forSprite(sp.argb, sp.info)
            result[id] = b
            val p = SpriteColors.profile(sp.argb)
            val t = p.top()
            csv.append("$id,${b.id},${sp.info.floaty},${p.body},%.2f,%.2f,%.2f,%.2f,%.2f,$t,%.2f,%.2f,%.2f\n".format(java.util.Locale.ROOT,
                p.colorful, p.white, p.grey, p.meanLight, p.coolNeutrals, p.share[t], p.light[t], p.sat[t],
            ).trimEnd() + "," + listOf(p.share, p.light, p.sat).joinToString(",") { a -> a.joinToString(" ") { "%.2f".format(java.util.Locale.ROOT, it) } } + "\n")
        }
        assertTrue(result.values.all { it in colorBiomes })
        val counts = colorBiomes.associateWith { b -> result.values.count { it == b } }
        val n = result.size
        val report = StringBuilder("classified $n sprites\n")
        for ((b, c) in counts) report.append("%-9s %4d  %5.1f%%\n".format(java.util.Locale.ROOT, b.id, c, 100f * c / n))
        report.append("\n")
        for (b in colorBiomes) report.append("${b.id}: ${result.filterValues { it == b }.keys.joinToString(" ")}\n")
        outDir?.let { d ->
            d.mkdirs()
            File(d, "classification.txt").writeText(report.toString())
            File(d, "classification.csv").writeText(csv.toString())
            contactSheets(d, result, sprites)
        }
        for ((b, c) in counts) {
            val share = c.toFloat() / n
            assertTrue(share <= 0.25f, "${b.id} has ${"%.1f".format(share * 100)}% of sprites\n$report")
            assertTrue(share >= 0.03f, "${b.id} has only ${"%.1f".format(share * 100)}% of sprites\n$report")
        }
    }

    private val colorBiomes = Biome.entries.filter { it.creatureType == null }

    private fun contactSheets(dir: File, result: Map<String, Biome>, sprites: Map<String, SpritePixels>) {
        val cw = 64
        val ch = 60
        // A small noon swatch of each biome to sit the sprites on.
        val swatch = colorBiomes.associateWith { b ->
            val s = Stage(cw, ch, SpriteDrawer { _, _, _, _, _, _, _, _ -> })
            s.setStyle(StageStyle(biome = b))
            s.renderScenery(0f, 12, 0)
            s.pixels.copyOf()
        }
        fun sheet(ids: List<String>, name: String, cols: Int) {
            if (ids.isEmpty()) return
            val rows = (ids.size + cols - 1) / cols
            val img = BufferedImage(cols * cw, rows * ch, BufferedImage.TYPE_INT_RGB)
            val g = img.createGraphics()
            g.font = Font(Font.MONOSPACED, Font.PLAIN, 9)
            for ((i, id) in ids.withIndex()) {
                val ox = (i % cols) * cw
                val oy = (i / cols) * ch
                val bg = swatch.getValue(result.getValue(id))
                for (y in 0 until ch) for (x in 0 until cw) img.setRGB(ox + x, oy + y, bg[y * cw + x])
                val sp = sprites.getValue(id)
                // Sprite at half size, feet near the bottom of the cell.
                val info = sp.info
                for (y in 0 until info.height / 2) for (x in 0 until info.width / 2) {
                    val c = sp.argb[(y * 2) * info.width + x * 2]
                    if (c ushr 24 == 0) continue
                    val tx = ox + x + (cw - info.width / 2) / 2
                    val ty = oy + y + ch - 4 - info.bottom / 2
                    if (tx in ox until ox + cw && ty in oy until oy + ch) img.setRGB(tx, ty, c)
                }
                g.color = Color(0, 0, 0, 160); g.fillRect(ox, oy, 26, 10)
                g.color = Color.WHITE; g.drawString(id, ox + 1, oy + 8)
            }
            g.dispose()
            ImageIO.write(img, "png", File(dir, name))
        }
        val first = result.keys.filter { it.toInt() <= 160 }
        sheet(first, "classified_first.png", 16)
        for (b in colorBiomes) sheet(result.filterValues { it == b }.keys.toList(), "classified_${b.id}.png", 16)
    }
}

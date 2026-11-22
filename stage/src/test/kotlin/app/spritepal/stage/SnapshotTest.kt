package app.spritepal.stage

import app.spritepal.pet.Activity
import app.spritepal.pet.FxKind
import app.spritepal.pet.FxSpawn
import app.spritepal.pet.PetFrame
import app.spritepal.pet.SpritePose
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test

/**
 * Renders contact sheets to `build/snapshots` for eyeballing. Skips silently when the sprite
 * folder is missing. Each cell is a full stage enlarged 3x with nearest-neighbour.
 */
class SnapshotTest {
    private val outDir = System.getProperty("snapshotDir")?.let(::File)
    private val zoom = 3

    private class Pose(val name: String, val make: (Stage) -> PetFrame)

    private val poses = listOf(
        Pose("standing") { s -> PetFrame(s.width * 0.42f, s.floorY.toFloat(), SpritePose(), false, Activity.IDLE) },
        Pose("hop") { s -> PetFrame(s.width * 0.55f, s.floorY - 20f, SpritePose(0.9f, 1.12f), false, Activity.AIRBORNE) },
        Pose("squash") { s -> PetFrame(s.width * 0.5f, s.floorY.toFloat(), SpritePose(1.2f, 0.8f, flip = true), false, Activity.LANDING) },
        Pose("held") { s -> PetFrame(s.width * 0.35f, s.floorY - 40f, SpritePose(0.95f, 1.08f, leanPx = 3), false, Activity.HELD) },
        Pose("sleeping") { s -> PetFrame(s.width * 0.5f, s.floorY.toFloat(), SpritePose(breath = -1), false, Activity.SLEEPING) },
        Pose("back") { s -> PetFrame(s.width * 0.6f, s.floorY.toFloat(), SpritePose(), true, Activity.TURNED_AWAY) },
    )

    private val ids = listOf("0025", "0001", "0143", "0249", "0201", "0602")

    private fun newStage(w: Int, h: Int): Stage = Stage(w, h, TestSprites.drawer)

    /** Renders [frames] frames so sleeping dim and particles settle, then returns the pixels. */
    private fun shoot(
        s: Stage, frame: PetFrame, front: SpritePixels, back: SpritePixels?, hour: Int, minute: Int,
        settleSec: Float = 2f, fx: List<FxSpawn> = emptyList(), fxAge: Float = 0f,
    ): IntArray {
        var t = 0f
        val dt = 1 / 30f
        while (t < settleSec - fxAge) { s.render(dt, frame, front, back, hour, minute); t += dt }
        s.spawn(fx)
        var a = 0f
        while (a < fxAge) { s.render(dt, frame, front, back, hour, minute); a += dt }
        s.render(0f, frame, front, back, hour, minute)
        return s.pixels.copyOf()
    }

    private class Sheet(val cols: Int, val rows: Int, val cw: Int, val ch: Int, zoom: Int, gap: Int = 6) {
        val z = zoom
        val g = gap
        val img = BufferedImage(cols * (cw * zoom + gap) + gap, rows * (ch * zoom + gap) + gap, BufferedImage.TYPE_INT_RGB)
        init {
            val gr = img.createGraphics(); gr.color = java.awt.Color(0x303030); gr.fillRect(0, 0, img.width, img.height); gr.dispose()
        }
        fun put(col: Int, row: Int, px: IntArray) {
            val ox = g + col * (cw * z + g)
            val oy = g + row * (ch * z + g)
            for (y in 0 until ch * z) for (x in 0 until cw * z) img.setRGB(ox + x, oy + y, px[(y / z) * cw + x / z])
        }
        fun save(dir: File, name: String) { dir.mkdirs(); ImageIO.write(img, "png", File(dir, name)) }
    }

    @Test
    fun scenesPerHour() {
        val dir = outDir ?: return
        if (TestSprites.spriteDir == null) return
        val creatures = ids.mapNotNull { id -> TestSprites.load(id)?.let { it to TestSprites.load(id, back = true) } }
        if (creatures.isEmpty()) return
        val w = 301
        val h = 190
        for (hour in listOf(6, 12, 18, 23)) {
            val sheet = Sheet(2, 3, w, h, zoom)
            for (i in 0 until 6) {
                val (front, back) = creatures[i % creatures.size]
                val s = newStage(w, h)
                sheet.put(i % 2, i / 2, shoot(s, poses[i].make(s), front, back, hour, 0))
            }
            sheet.save(dir, "scene_h%02d.png".format(hour))
        }
    }

    @Test
    fun singleFrames() {
        val dir = outDir ?: return
        val front = TestSprites.load("0025") ?: return
        val back = TestSprites.load("0025", back = true)
        // Actual rear-screen size: 904x572 at scale 3 -> 302x191 world.
        for ((hour, minute) in listOf(6 to 0, 12 to 0, 18 to 0, 23 to 0, 20 to 30, 7 to 15)) {
            val s = newStage(302, 191)
            s.spawn(listOf(FxSpawn(FxKind.HEART, s.width * 0.42f, s.floorY - 50f)))
            val sheet = Sheet(1, 1, 302, 191, zoom, gap = 0)
            sheet.put(0, 0, shoot(s, poses[0].make(s), front, back, hour, minute, fx = listOf(FxSpawn(FxKind.NOTE, s.width * 0.5f, s.floorY - 55f)), fxAge = 0.5f))
            sheet.save(dir, "frame_%02d%02d.png".format(hour, minute))
        }
    }

    @Test
    fun blackStyle() {
        val dir = outDir ?: return
        val creatures = ids.mapNotNull { id -> TestSprites.load(id)?.let { it to TestSprites.load(id, back = true) } }
        if (creatures.isEmpty()) return
        val w = 301
        val h = 190
        val sheet = Sheet(2, 3, w, h, zoom)
        for (i in 0 until 6) {
            val (front, back) = creatures[i % creatures.size]
            val s = newStage(w, h)
            s.setStyle(StageStyle(black = true))
            sheet.put(i % 2, i / 2, shoot(s, poses[i].make(s), front, back, 12, 0, fx = listOf(FxSpawn(FxKind.HEART, s.width * 0.5f, s.floorY - 60f)), fxAge = 0.4f))
        }
        sheet.save(dir, "black.png")
    }

    @Test
    fun particles() {
        val dir = outDir ?: return
        val front = TestSprites.load("0025") ?: TestSprites.blob()
        val w = 96
        val h = 100
        val ages = listOf(0.15f, 0.5f, 0.9f, 1.4f)
        for ((name, hour) in listOf("particles_day.png" to 12, "particles_night.png" to 23)) {
            val sheet = Sheet(FxKind.entries.size, ages.size, w, h, zoom)
            for ((c, kind) in FxKind.entries.withIndex()) for ((r, age) in ages.withIndex()) {
                val s = newStage(w, h)
                val frame = PetFrame(w * 0.5f, s.floorY.toFloat(), SpritePose(), false, Activity.IDLE)
                val y = if (kind == FxKind.DUST) s.floorY.toFloat() else s.floorY - 48f
                val px = shoot(s, frame, front, null, hour, 0, settleSec = 0.5f + age, fx = listOf(FxSpawn(kind, w * 0.5f, y), FxSpawn(kind, w * 0.5f, y)), fxAge = age)
                sheet.put(c, r, px)
            }
            sheet.save(dir, name)
        }
    }

    /** Every particle stamp at 8x on day sky, night sky and black, for checking the pixel art. */
    @Test
    fun stamps() {
        val dir = outDir ?: return
        val all = listOf(
            Stamps.HEART_BIG, Stamps.HEART_SMALL, Stamps.Z_SMALL, Stamps.Z_MID, Stamps.Z_BIG,
            Stamps.STAR_BIG, Stamps.STAR_SMALL, Stamps.SPARK_BIG, Stamps.SPARK_MID, Stamps.SPARK_DOT,
            Stamps.DUST_SMALL, Stamps.DUST_MID, Stamps.DUST_BIG, Stamps.ANGER_BIG, Stamps.ANGER_SMALL,
        ) + Stamps.NOTES
        val cell = 12
        val w = all.size * cell
        val bgs = intArrayOf(rgb(0x67a3e4), rgb(0x10173a), BLACK, rgb(0x62b04c))
        val sheet = Sheet(1, bgs.size, w, cell, 8)
        for ((r, bg) in bgs.withIndex()) {
            val px = IntArray(w * cell) { bg }
            for ((i, st) in all.withIndex()) st.draw(px, w, cell, i * cell + cell / 2, cell / 2)
            sheet.put(0, r, px)
        }
        sheet.save(dir, "stamps.png")
    }

    @Test
    fun smallWorlds() {
        val dir = outDir ?: return
        val front = TestSprites.load("0143") ?: return
        val tiny = TestSprites.load("0025") ?: return
        val sheet = Sheet(4, 2, 181, 115, zoom)
        val hours = listOf(6, 12, 18, 23)
        for ((i, hour) in hours.withIndex()) {
            val s = newStage(181, 115)
            sheet.put(i, 0, shoot(s, poses[0].make(s), front, null, hour, 0))
            val m = newStage(64, 48)
            val px = shoot(m, PetFrame(32f, m.floorY.toFloat(), SpritePose(0.5f, 0.5f), false, Activity.IDLE), tiny, null, hour, 0)
            val cell = IntArray(181 * 115) { 0xFF303030.toInt() }
            for (y in 0 until 48) for (x in 0 until 64) cell[y * 181 + x] = px[y * 64 + x]
            sheet.put(i, 1, cell)
        }
        sheet.save(dir, "small.png")
    }

    @Test
    fun dayCycle() {
        val dir = outDir ?: return
        val front = TestSprites.load("0025") ?: TestSprites.blob()
        val w = 160
        val h = 100
        val sheet = Sheet(6, 4, w, h, 2)
        for (hour in 0 until 24) {
            val s = newStage(w, h)
            sheet.put(hour % 6, hour / 6, shoot(s, PetFrame(w * 0.5f, s.floorY.toFloat(), SpritePose(), false, Activity.IDLE), front, null, hour, 0, settleSec = 0.1f))
        }
        sheet.save(dir, "day_cycle.png")
        File(dir, "warp.txt").writeText(if (TestSprites.realDraw) "real SpriteWarp\n" else "stand-in drawer\n")
    }
}

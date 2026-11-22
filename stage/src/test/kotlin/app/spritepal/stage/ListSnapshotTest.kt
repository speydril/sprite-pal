package app.spritepal.stage

import app.spritepal.pet.Activity
import app.spritepal.pet.PetFrame
import app.spritepal.pet.SpritePose
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.ceil
import kotlin.math.max
import kotlin.test.Test

/**
 * Contact sheets of the notification list in `build/snapshots/list/`, at the rear screen's size
 * (912 x 596 px, lens 296, Back band 63, bottom strip 97, corners 106, 48 dp = 132 px), world
 * scales 2..5: 1, 3 (one row mid-swipe, one that cannot be cleared) and 8 notifications (at the
 * top and scrolled to the end), with Latin, Cyrillic, CJK and emoji senders and app names. Rows
 * are built as the creature page's presenter builds them; text the pixel font lacks is drawn by
 * [awtText], the JVM's stand-in for AndroidHudArt (the same idea: no anti-aliasing at world
 * size, then binary transparency; the emulator shows the real thing). The lens column is shaded,
 * the system's strips are red lines.
 */
class ListSnapshotTest {
    private val outDir = System.getProperty("snapshotDir")?.let { File(it, "list") }
    private val screenW = 912
    private val screenH = 596

    private class Note(val title: String, val app: String, val age: String, val color: Int, val clearable: Boolean = true)

    private val notes = listOf(
        Note("Anna", "Messages", "now", rgb(0x25b04f)),
        Note("Маша Иванова", "Telegram", "5 min", rgb(0x2a7de1)),
        Note("李小龙", "微信", "42 min", rgb(0xd93025)),
        Note("🎉 Party 🍕", "WhatsApp", "2 h", rgb(0x8e44d0)),
        Note("Ben from accounting with a very long name", "Mail", "5 h", rgb(0x00897b)),
        Note("Dentist at 15:30", "Calendar", "1 d", rgb(0xc77700), clearable = false),
        Note("Mum", "Messages", "2 d", rgb(0x25b04f)),
        Note("Олег", "Signal", "4 d", rgb(0x3a76f0)),
    )

    /** As AndroidHudArt: the pixel font where it covers the text, else the platform's font unsmoothed. */
    private fun awtText(text: String, scale: Int, color: Int, maxWidth: Int): PixelImage? {
        if (text.isBlank()) return null
        if (PixelFont.covers(text)) return PixelFont.render(PixelFont.fit(text, scale, maxWidth), scale, color)
        val font = Font(Font.DIALOG, Font.BOLD, 1).deriveFont(max(11f, PixelFont.CAP * scale / 0.72f))
        val probe = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics().apply { this.font = font }
        val fm = probe.fontMetrics
        var shown = text
        while (shown.isNotEmpty() && fm.stringWidth(if (shown == text) shown else "$shown…") > maxWidth) shown = shown.dropLast(1)
        if (shown != text) shown = "${shown.trimEnd()}…"
        val w = fm.stringWidth(shown).coerceAtLeast(1)
        val h = (fm.ascent + fm.descent).coerceAtLeast(1)
        probe.dispose()
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF)
        g.font = font
        g.color = java.awt.Color(color, true)
        g.drawString(shown, 0, fm.ascent)
        g.dispose()
        val px = IntArray(w * h) { i -> img.getRGB(i % w, i / w).let { c -> if (c ushr 24 >= 128) c or OPAQUE else 0 } }
        return if (px.any { it != 0 }) PixelImage(w, h, px) else null
    }

    /** A chat-bubble or envelope silhouette in [color], like a small notification icon. */
    private fun icon(i: Int, color: Int, size: Int): PixelImage = PixelImage(size, size, IntArray(size * size) { p ->
        val x = (p % size + 0.5f) / size
        val y = (p / size + 0.5f) / size
        val on = if (i % 3 == 2) {
            val edge = x in 0.1f..0.9f && y in 0.22f..0.78f
            val inner = x in 0.18f..0.82f && y in 0.3f..0.7f && kotlin.math.abs(y - 0.3f - kotlin.math.abs(x - 0.5f) * -0.8f - 0.4f) > 0.08f
            edge && !inner
        } else {
            val nx = x * 2 - 1
            val ny = y * 2 - 1.2f
            nx * nx / 0.9f + ny * ny / 0.55f <= 1f || (y >= 0.7f && x in 0.18f..0.4f && x - 0.18f <= (1 - y) * 1.2f)
        }
        if (on) color else 0
    })

    /** What the presenter does: age, app name in what is left beside it, then the title. */
    private fun row(i: Int, l: HudLayout, slide: Int = 0): HudListRow {
        val n = notes[i]
        val age = awtText(n.age, l.listSmallScale, HudColors.LIST_QUIET, l.listTextWidth / 3)
        val app = awtText(n.app, l.listSmallScale, HudColors.LIST_QUIET, l.listTextWidth - (age?.width ?: 0) - l.listPad)
        val title = awtText(n.title, l.listTitleScale, HudColors.INK, l.listTextWidth - if (n.clearable) 0 else l.listPinRoom)
        return HudListRow(icon(i, n.color, l.listIconSize), app, title, age, n.clearable, slide = slide)
    }

    private class Case(val count: Int, val scrolled: Boolean = false, val swipe: Boolean = false, val biome: Biome = Biome.MEADOW, val hour: Int = 12)

    private val cases = listOf(
        Case(1),
        Case(3, swipe = true, biome = Biome.BEACH, hour = 18),
        Case(8, biome = Biome.FOREST, hour = 22),
        Case(8, scrolled = true, biome = Biome.SNOW, hour = 9),
    )

    private fun cell(scale: Int, case: Case): IntArray {
        val s = Stage(ceil(screenW / scale.toFloat()).toInt(), ceil(screenH / scale.toFloat()).toInt(), TestSprites.drawer)
        s.setStyle(StageStyle(biome = case.biome))
        s.setHudMetrics(HudMetrics.fromScreen(scale, 296, 63, 97, 106, 132))
        val l = s.hudLayout
        val rows = (0 until case.count).map { row(it, l, slide = if (case.swipe && it == 1) l.listViewport(l.listBounds).width / 4 else 0) }
        val list = HudList(rows, scroll = if (case.scrolled) l.listMaxScroll(case.count * l.listRowHeight) else 0)
        val hud = Hud(clock = HudClock("12:41", "", "Sat 22 Nov"), list = list)
        val sprite = TestSprites.load("0025") ?: TestSprites.blob()
        val frame = PetFrame(s.width * 0.62f, s.floorY.toFloat(), SpritePose(), false, Activity.IDLE)
        repeat(4) { s.render(0.4f, frame, sprite, null, case.hour, 41, hud) }
        val out = IntArray(screenW * screenH)
        for (y in 0 until screenH) for (x in 0 until screenW) {
            var c = s.pixels[(y / scale) * s.width + x / scale]
            if (x < 296) c = OPAQUE or (((red(c) * 150) shr 8) shl 16) or (((green(c) * 150) shr 8) shl 8) or ((blue(c) * 150) shr 8)
            if (y == screenH - 97 || x == screenW - 63) c = rgb(0xff0000)
            out[y * screenW + x] = c
        }
        return out
    }

    @Test
    fun listsAtEveryScale() {
        val dir = outDir ?: return
        dir.mkdirs()
        val gap = 8
        val down = 2
        val cw = screenW / down
        val ch = screenH / down
        for (scale in 2..5) {
            val sheet = BufferedImage(2 * (cw + gap) + gap, 2 * (ch + gap) + gap, BufferedImage.TYPE_INT_RGB)
            for ((i, case) in cases.withIndex()) {
                val px = cell(scale, case)
                val ox = gap + (i % 2) * (cw + gap)
                val oy = gap + (i / 2) * (ch + gap)
                for (y in 0 until ch) for (x in 0 until cw) sheet.setRGB(ox + x, oy + y, px[(y * down) * screenW + x * down])
                if (scale == 3) {
                    val full = BufferedImage(screenW, screenH, BufferedImage.TYPE_INT_RGB)
                    full.setRGB(0, 0, screenW, screenH, px, 0, screenW)
                    ImageIO.write(full, "png", File(dir, "frame_s3_${i + 1}.png"))
                }
            }
            ImageIO.write(sheet, "png", File(dir, "list_s$scale.png"))
        }
    }
}

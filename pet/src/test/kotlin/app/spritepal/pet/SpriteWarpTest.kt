package app.spritepal.pet

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SpriteWarpTest {
    // A 12x20 image with an opaque 6x12 body at x 3..8, y 5..16 and one transparent hole.
    // Every opaque pixel has a unique colour so moved pixels can be traced exactly.
    private val w = 12
    private val h = 20
    private val hole = 5 to 10
    private val src = IntArray(w * h).also { px ->
        for (y in 5 until 17) for (x in 3 until 9) {
            if (x to y != hole) px[y * w + x] = colour(x, y)
        }
    }
    private val info = SpriteWarp.analyze(src, w, h)

    private val outW = 40
    private val outH = 40
    private val footX = 20
    private val footY = 30
    private val anchor = 6 // footX 5.5 -> boundary at 6

    private fun colour(x: Int, y: Int) = (0xFF shl 24) or (y shl 8) or x

    private fun render(pose: SpritePose, fx: Int = footX, fy: Int = footY, ow: Int = outW, oh: Int = outH): IntArray {
        val out = IntArray(ow * oh) { SENTINEL }
        SpriteWarp.draw(src, info, pose, out, ow, oh, fx, fy)
        return out
    }

    private fun drawnRows(out: IntArray): List<Int> = (0 until outH).filter { y -> (0 until outW).any { out[y * outW + it] != SENTINEL } }

    private fun row(out: IntArray, y: Int) = IntArray(outW) { out[y * outW + it] }

    @Test
    fun `analyze measures box, feet, seam and floatiness`() {
        assertEquals(SpriteInfo(w, h, 3, 5, 9, 17, footX = 5.5f, breathRow = 8, floaty = false), info)
    }

    @Test
    fun `breath row is the most self-similar row in the body band`() {
        val px = src.copyOf()
        for (x in 0 until w) px[12 * w + x] = px[11 * w + x] // rows 11 and 12 identical
        assertEquals(11, SpriteWarp.analyze(px, w, h).breathRow)
    }

    @Test
    fun `art high in its frame is floaty`() {
        val tall = IntArray(w * 40)
        for (y in 5 until 17) for (x in 3 until 9) tall[y * w + x] = colour(x, y)
        val a = SpriteWarp.analyze(tall, w, 40)
        assertTrue(a.floaty)
        assertEquals(17, a.bottom)
    }

    @Test
    fun `empty image analyzes to a zero box and draws nothing`() {
        val empty = SpriteWarp.analyze(IntArray(w * h), w, h)
        assertEquals(0, empty.boxWidth)
        assertEquals(0, empty.boxHeight)
        val out = IntArray(100) { SENTINEL }
        SpriteWarp.draw(IntArray(w * h), empty, SpritePose(), out, 10, 10, 5, 5)
        assertTrue(out.all { it == SENTINEL })
        assertEquals(0, SpriteWarp.analyze(IntArray(0), 0, 0).boxWidth)
    }

    @Test
    fun `identity pose reproduces the source pixel for pixel at the anchor offset`() {
        val out = render(SpritePose())
        val dx = footX - anchor
        val dy = footY - info.bottom
        for (y in 0 until outH) for (x in 0 until outW) {
            val sx = x - dx
            val sy = y - dy
            val expected = if (sx in 0 until w && sy in 0 until h && src[sy * w + sx] != 0) src[sy * w + sx] else SENTINEL
            assertEquals(expected, out[y * outW + x], "pixel $x,$y")
        }
    }

    @Test
    fun `transparent source pixels never overwrite out`() {
        val out = render(SpritePose(scaleX = 1.3f, scaleY = 0.9f, leanPx = 2, breath = 1))
        val plain = render(SpritePose())
        // The hole stays sentinel in the plain render ...
        assertEquals(SENTINEL, plain[(hole.second - info.bottom + footY) * outW + hole.first - anchor + footX])
        // ... and no render writes a zero (fully transparent) value anywhere.
        assertFalse(out.any { it == 0 })
        assertFalse(plain.any { it == 0 })
    }

    @Test
    fun `breathing in adds exactly one row above the seam and leaves rows below untouched`() {
        val plain = render(SpritePose())
        val inhale = render(SpritePose(breath = 1))
        assertEquals(drawnRows(plain).size + 1, drawnRows(inhale).size)
        assertEquals(footY - 1, drawnRows(inhale).last())
        val seamOut = info.breathRow - info.bottom + footY
        for (y in seamOut until footY) assertTrue(row(plain, y).contentEquals(row(inhale, y)), "row $y")
        // The seam row appears twice, everything above it one row higher.
        assertTrue(row(inhale, seamOut - 1).contentEquals(row(plain, seamOut)))
        for (y in drawnRows(plain).first() until seamOut) assertTrue(row(inhale, y - 1).contentEquals(row(plain, y)))
    }

    @Test
    fun `breathing out removes exactly the seam row and leaves rows below untouched`() {
        val plain = render(SpritePose())
        val exhale = render(SpritePose(breath = -1))
        assertEquals(drawnRows(plain).size - 1, drawnRows(exhale).size)
        val seamOut = info.breathRow - info.bottom + footY
        for (y in seamOut + 1 until footY) assertTrue(row(plain, y).contentEquals(row(exhale, y)), "row $y")
        for (y in drawnRows(plain).first() until seamOut) assertTrue(row(exhale, y + 1).contentEquals(row(plain, y)))
    }

    @Test
    fun `flip mirrors about the foot anchor`() {
        val plain = render(SpritePose())
        val flipped = render(SpritePose(flip = true))
        for (y in 0 until outH) for (k in -footX until outW - footX) {
            val mirror = footX - 1 - k
            if (mirror !in 0 until outW) continue
            assertEquals(plain[y * outW + mirror], flipped[y * outW + footX + k], "row $y offset $k")
        }
    }

    @Test
    fun `lean shifts the top row by leanPx and the feet row by nothing, in screen space`() {
        for (flip in listOf(false, true)) for (lean in listOf(3, -2)) {
            val base = render(SpritePose(flip = flip))
            val leaned = render(SpritePose(flip = flip, leanPx = lean))
            val top = drawnRows(base).first()
            assertEquals(top, drawnRows(leaned).first())
            assertTrue(row(leaned, footY - 1).contentEquals(row(base, footY - 1)), "feet flip=$flip lean=$lean")
            for (x in 0 until outW) {
                val from = x - lean
                val expected = if (from in 0 until outW) base[top * outW + from] else SENTINEL
                assertEquals(expected, leaned[top * outW + x], "top x=$x flip=$flip lean=$lean")
            }
        }
    }

    @Test
    fun `scaling keeps the feet on the row above footY`() {
        for (pose in listOf(
            SpritePose(scaleX = 1.15f, scaleY = 0.8f),
            SpritePose(scaleX = 0.96f, scaleY = 1.06f),
            SpritePose(scaleX = 2f, scaleY = 1.5f, flip = true),
            SpritePose(scaleY = 0.5f, leanPx = 2, breath = -1),
        )) {
            val out = render(pose)
            assertEquals(footY - 1, drawnRows(out).last(), "$pose")
        }
        val squash = render(SpritePose(scaleY = 0.8f))
        assertTrue(row(squash, footY - 1).contentEquals(row(render(SpritePose()), footY - 1)))
        assertEquals(10, drawnRows(squash).size) // 12 rows * 0.8 rounded to pixel centres
    }

    @Test
    fun `drawing clipped at every edge never throws and stays inside out`() {
        val poses = listOf(
            SpritePose(),
            SpritePose(scaleX = 3f, scaleY = 3f, leanPx = 5, breath = 1, flip = true),
            SpritePose(scaleX = 0f, scaleY = -1f),
            SpritePose(scaleX = Float.NaN, scaleY = Float.POSITIVE_INFINITY, leanPx = -40, breath = 9),
        )
        for (pose in poses) for (fx in -30..50 step 3) for (fy in -30..60 step 3) {
            val small = IntArray(8 * 6) { SENTINEL }
            SpriteWarp.draw(src, info, pose, small, 8, 6, fx, fy)
        }
        // Mostly-off-screen draw writes only the visible part.
        val out = render(SpritePose(), fx = 2, fy = 4)
        val full = render(SpritePose())
        val written = out.count { it != SENTINEL }
        assertTrue(written in 1 until full.count { it != SENTINEL })
        // Undersized buffers are ignored rather than overrun.
        SpriteWarp.draw(src, info, SpritePose(), IntArray(3), 40, 40, 20, 30)
    }

    private companion object {
        const val SENTINEL = 0x12345678
    }
}

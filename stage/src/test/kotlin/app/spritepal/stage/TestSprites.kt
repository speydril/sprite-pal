package app.spritepal.stage

import app.spritepal.pet.SpriteInfo
import app.spritepal.pet.SpritePose
import app.spritepal.pet.SpriteWarp
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Test-side sprite support. Uses the real [SpriteWarp] once the pet module implements it, and a
 * simple stand-in (nearest-neighbour scale about the feet, lean, flip; no breathing) until then.
 */
object TestSprites {

    val realAnalyze: Boolean by lazy {
        try {
            SpriteWarp.analyze(IntArray(16) { if (it == 5) -1 else 0 }, 4, 4); true
        } catch (_: NotImplementedError) {
            false
        }
    }

    val realDraw: Boolean by lazy {
        try {
            val info = analyze(IntArray(16) { if (it == 5) -1 else 0 }, 4, 4)
            SpriteWarp.draw(IntArray(16) { if (it == 5) -1 else 0 }, info, SpritePose(), IntArray(16), 4, 4, 2, 3)
            true
        } catch (_: NotImplementedError) {
            false
        }
    }

    val drawer: SpriteDrawer get() = if (realDraw) SpriteDrawer(SpriteWarp::draw) else StandInDrawer

    fun analyze(argb: IntArray, w: Int, h: Int): SpriteInfo =
        if (realAnalyze) SpriteWarp.analyze(argb, w, h) else standInAnalyze(argb, w, h)

    fun standInAnalyze(argb: IntArray, w: Int, h: Int): SpriteInfo {
        var l = w; var t = h; var r = 0; var b = 0
        for (y in 0 until h) for (x in 0 until w) if (argb[y * w + x] ushr 24 != 0) {
            if (x < l) l = x; if (x >= r) r = x + 1
            if (y < t) t = y; if (y >= b) b = y + 1
        }
        if (r == 0) return SpriteInfo(w, h, 0, 0, 1, 1, 0.5f, 0, false)
        var sum = 0f; var n = 0
        for (y in maxOf(t, b - 3) until b) for (x in 0 until w) if (argb[y * w + x] ushr 24 != 0) { sum += x; n++ }
        return SpriteInfo(w, h, l, t, r, b, sum / n + 0.5f, (t + b) / 2, b < h - 16)
    }

    /** Unwarped-ish blit with the same anchoring contract as [SpriteWarp.draw]. Allocation-free. */
    object StandInDrawer : SpriteDrawer {
        override fun draw(
            src: IntArray, info: SpriteInfo, pose: SpritePose, out: IntArray,
            outWidth: Int, outHeight: Int, footX: Int, footY: Int,
        ) {
            val sx = pose.scaleX
            val sy = pose.scaleY
            val ax = info.footX
            val ay = info.bottom.toFloat()
            val top = footY + floor((info.top - ay) * sy).toInt() - 1
            val halfW = ((info.right - info.left) * sx).roundToInt() + 2 + kotlin.math.abs(pose.leanPx)
            val hgt = (footY - top).coerceAtLeast(1)
            for (y in top until footY) {
                if (y < 0 || y >= outHeight) continue
                val v = (y + 0.5f - footY) / sy + ay
                val sy0 = floor(v).toInt()
                if (sy0 < info.top || sy0 >= info.bottom) continue
                val leanShift = (pose.leanPx * (footY - 1 - y).toFloat() / hgt).roundToInt()
                for (x in footX - halfW..footX + halfW) {
                    if (x < 0 || x >= outWidth) continue
                    var u = (x + 0.5f - footX - leanShift) / sx
                    if (pose.flip) u = -u
                    val sx0 = floor(u + ax).toInt()
                    if (sx0 < 0 || sx0 >= info.width) continue
                    val c = src[sy0 * info.width + sx0]
                    if (c ushr 24 != 0) out[y * outWidth + x] = c
                }
            }
        }
    }

    val spriteDir: File? = System.getProperty("spriteDir")?.let(::File)?.takeIf { it.isDirectory }

    fun load(id: String, back: Boolean = false): SpritePixels? {
        val dir = spriteDir ?: return null
        val f = File(if (back) File(dir, "back") else dir, "$id.png")
        if (!f.isFile) return null
        val img = ImageIO.read(f) ?: return null
        val w = img.width
        val h = img.height
        val px = IntArray(w * h)
        img.getRGB(0, 0, w, h, px, 0, w)
        for (i in px.indices) if (px[i] ushr 24 != 0xFF) px[i] = if (px[i] ushr 24 >= 128) px[i] or OPAQUE else 0
        return SpritePixels(px, analyze(px, w, h))
    }

    /** A plain synthetic creature for tests that do not need art: a 20x24 blob with eyes. */
    fun blob(): SpritePixels {
        val w = 32
        val h = 32
        val px = IntArray(w * h)
        for (y in 6 until 30) for (x in 6 until 26) {
            val dx = x - 15.5f
            val dy = y - 18f
            if (dx * dx / 100f + dy * dy / 144f <= 1f) px[y * w + x] = rgb(0xf0c040)
        }
        px[14 * w + 12] = rgb(0x000000); px[14 * w + 19] = rgb(0x000000)
        return SpritePixels(px, standInAnalyze(px, w, h))
    }
}

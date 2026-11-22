package app.spritepal.stage

import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The static part of a biome's scene: banded sky, sun or moon, the [SceneSpec]'s layers and
 * the ground strip. Painted into a cached buffer only when the minute, drift or size changes;
 * stars ([drawStars]) and the ambient effect ([ambience]) are drawn per frame on top.
 *
 * Layer geometry is carved once at construction (it depends only on the stage size); a repaint
 * only resolves each layer's inks for the current sky and copies codes to colours.
 */
internal class Scenery(private val w: Int, private val h: Int, val floorY: Int, private val spec: SceneSpec) {

    private val skyH = floorY
    private val maps: Array<LayerMap>
    private val colors: Array<IntArray>
    private val blendAmount: Array<FloatArray>

    /** Height of the tallest solid scenery above the floor (where the sun rises, stars stop). */
    private val maxHill: Int

    // Stars: fixed positions per stage size.
    private val starCount: Int
    private val starX: IntArray
    private val starY: IntArray
    private val starBig: BooleanArray
    private val starRank: FloatArray
    private val starTwinkle: IntArray

    // Where the moon was painted, so stars are not drawn over it; where the sun or moon is.
    private var moonL = 0
    private var moonT = 0
    private var moonR = 0
    private var moonB = 0
    private var celX = 0
    private var celY = 0
    private var celColor = 0

    private var starAmount = 0f

    /** How many stars the last [drawStars] call drew. */
    var starsDrawn = 0
        private set

    val ambience: Ambience

    // Scratch for the interpolated palette (no allocation while painting).
    private val bands = IntArray(5)
    private val bounds = IntArray(4)

    init {
        val n = spec.layers.size
        maps = Array(n) { i ->
            LayerMap(w, h, floorY, DRIFT_PAD).also { m ->
                spec.layers[i].shaper.carve(m)
                m.seal()
            }
        }
        colors = Array(n) { IntArray(spec.layers[it].inks.size) }
        blendAmount = Array(n) { i -> FloatArray(spec.layers[i].inks.size) { c -> spec.layers[i].inks[c]?.amount ?: 0f } }

        var mh = 0
        for (i in 0 until n) {
            if (!spec.layers[i].skyline) continue
            val top = solidTop(i)
            if (top < skyH) mh = max(mh, skyH - top)
        }
        maxHill = mh

        val starTop = 1
        val starBottom = max(starTop + 1, skyH - maxHill - 4)
        starCount = if (spec.openSky) ((w * (starBottom - starTop)) / 300).coerceIn(6, 160) else 0
        starX = IntArray(starCount)
        starY = IntArray(starCount)
        starBig = BooleanArray(starCount)
        starRank = FloatArray(starCount)
        starTwinkle = IntArray(starCount)
        for (i in 0 until starCount) {
            starX[i] = (hashFrac(i, 11) * w).toInt()
            // Denser toward the top of the sky.
            val v = hashFrac(i, 23)
            starY[i] = starTop + (v * v * (starBottom - starTop)).toInt()
            starBig[i] = hashFrac(i, 37) < 0.12f
            starRank[i] = hashFrac(i, 41)
            starTwinkle[i] = (starRank[i] * 21f).toInt()
        }

        var anchorCount = 0
        for (m in maps) anchorCount += m.anchors.size
        val anchors = IntArray(anchorCount)
        var k = 0
        for (m in maps) for (a in m.anchors) anchors[k++] = a
        ambience = Ambience(spec.ambient, w, h, floorY, anchors)
    }

    /** First row of layer [i] holding a code that is not a translucent blend. */
    private fun solidTop(i: Int): Int {
        val m = maps[i]
        val inks = spec.layers[i].inks
        for (y in m.top..m.bottom) for (mx in 0 until m.stride) {
            val c = m.codeAt(mx, y)
            if (c != 0 && c < inks.size && inks[c]?.blends != true) return y
        }
        return h
    }

    fun paintBlack(out: IntArray) {
        out.fill(BLACK)
        starAmount = 0f
    }

    fun paint(out: IntArray, minuteOfDay: Int, dx: Int, dy: Int) {
        val look = spec.sky.at(minuteOfDay)
        starAmount = if (spec.openSky) look.stars else 0f
        for (i in 0 until 5) bands[i] = look.bands[i]

        paintSky(out, dx, dy)
        moonR = 0; moonB = 0; moonL = 0; moonT = 0
        celColor = 0
        if (spec.openSky) paintSunOrMoon(out, minuteOfDay)
        for (i in maps.indices) paintLayer(out, i, dx, look)
        // Glitter only when the sun or moon is low, as on real water.
        if (spec.glitterLayer >= 0 && celColor != 0 && celY > skyH * 0.42f) paintGlitter(out, dx)
        ambience.prepare(look)
    }

    // ------------------------------------------------------------------------------- sky

    private fun paintSky(out: IntArray, dx: Int, dy: Int) {
        // Bands get thinner toward the horizon, like distance compressing them.
        val cum = BAND_EDGES
        for (k in 0 until 4) {
            val b = (skyH * cum[k]).roundToInt() + dy
            bounds[k] = if (k == 0) b else max(b, bounds[k - 1] + 2)
        }
        for (y in 0 until skyH) {
            var band = 0
            while (band < 4 && y >= bounds[band]) band++
            // Four-row ordered-dither seam centred on each boundary.
            var zone = -1
            var frac = 0f
            for (k in 0 until 4) {
                val start = bounds[k] - 2
                if (y >= start && y < start + 4) {
                    zone = k
                    frac = (y - start + 0.5f) / 4f
                    break
                }
            }
            val row = y * w
            if (zone < 0) {
                out.fill(bands[band], row, row + w)
            } else {
                val a = bands[zone]
                val b = bands[zone + 1]
                for (x in 0 until w) out[row + x] = if (dither(x - dx, y, frac)) b else a
            }
        }
        // Below the floor, in case a ground leaves a gap: the horizon colour.
        if (skyH < h) out.fill(bands[4], skyH * w, h * w)
    }

    private fun paintSunOrMoon(out: IntArray, minute: Int) {
        val horizon = skyH - min(maxHill, (skyH * 0.16f).toInt()) / 2
        val r = if (skyH >= 60) 4 else 2
        if (minute in SUNRISE..SUNSET) {
            val t = (minute - SUNRISE).toFloat() / (SUNSET - SUNRISE)
            val cx = (w * (0.12f + 0.76f * t)).roundToInt()
            val cy = (horizon - sin(t * PI).toFloat() * skyH * 0.62f).roundToInt()
            // Warmer and larger near the horizon.
            val low = 1f - sin(t * PI).toFloat()
            val rim = lerpColor(rgb(0xffe27a), rgb(0xff9a52), low)
            val core = lerpColor(rgb(0xfff8d8), rgb(0xffd08a), low)
            disc(out, cx, cy, r, rim, core)
            celX = cx; celY = cy; celColor = rim
        } else {
            // Night runs from SUNSET to SUNRISE across midnight.
            val nightLen = 1440 - SUNSET + SUNRISE
            val into = if (minute > SUNSET) minute - SUNSET else minute + 1440 - SUNSET
            val t = into.toFloat() / nightLen
            val cx = (w * (0.15f + 0.70f * t)).roundToInt()
            val cy = (horizon - sin(t * PI).toFloat() * skyH * 0.55f).roundToInt()
            moon(out, cx, cy, r)
            celX = cx; celY = cy; celColor = rgb(0xbdb594)
        }
    }

    private fun disc(out: IntArray, cx: Int, cy: Int, r: Int, rim: Int, core: Int) {
        val rr = r * r + r
        val inner = (r - 1) * (r - 1) + (r - 1)
        for (y in cy - r..cy + r) {
            if (y < 0 || y >= skyH) continue
            for (x in cx - r..cx + r) {
                if (x < 0 || x >= w) continue
                val d = (x - cx) * (x - cx) + (y - cy) * (y - cy)
                if (d <= rr) out[y * w + x] = if (d <= inner) core else rim
            }
        }
    }

    private fun moon(out: IntArray, cx: Int, cy: Int, r: Int) {
        val rr = r * r + r
        val lit = rgb(0xf2edd2)
        val shade = rgb(0xbdb594)
        val crater = rgb(0xd6cfae)
        moonL = cx - r - 1; moonR = cx + r + 2; moonT = cy - r - 1; moonB = cy + r + 2
        for (y in cy - r..cy + r) {
            if (y < 0 || y >= skyH) continue
            for (x in cx - r..cx + r) {
                if (x < 0 || x >= w) continue
                val d = (x - cx) * (x - cx) + (y - cy) * (y - cy)
                if (d > rr) continue
                // A fat crescent: the part also inside a disc shifted right-up stays sky.
                val sx = x - (cx + r * 3 / 4 + 1)
                val sy = y - (cy - 1)
                if (sx * sx + sy * sy <= rr - r) continue
                val edge = d > (r - 1) * (r - 1) + (r - 1)
                out[y * w + x] = when {
                    edge && x <= cx -> shade
                    (x - cx + 1) * 3 == (y - cy) * 2 -> crater
                    else -> lit
                }
            }
        }
    }

    // ------------------------------------------------------------------------------- layers

    private fun resolveInks(i: Int, look: SkyLook) {
        val layer = spec.layers[i]
        val inks = layer.inks
        val out = colors[i]
        val horizon = bands[4]
        for (c in 1 until inks.size) {
            val ink = inks[c] ?: continue
            out[c] = when (ink.kind) {
                Ink.LIT -> {
                    val t = tint(rgb(ink.hex), look.ambR, look.ambG, look.ambB)
                    if (layer.haze > 0f) lerpColor(t, horizon, layer.haze) else t
                }
                Ink.GLOW, Ink.HALO -> rgb(ink.hex)
                Ink.MIX -> tint(rgb(ink.hex), look.ambR, look.ambG, look.ambB)
                else -> {
                    val target = if (ink.hex == Ink.HORIZON) horizon else rgb(ink.hex)
                    lerpColor(out[ink.from], target, ink.amount)
                }
            }
        }
    }

    private fun paintLayer(out: IntArray, i: Int, dx: Int, look: SkyLook) {
        val m = maps[i]
        if (m.bottom < m.top) return
        resolveInks(i, look)
        val col = colors[i]
        val amt = blendAmount[i]
        val inks = spec.layers[i].inks
        val n = inks.size
        val y0 = max(0, m.top)
        val y1 = min(h - 1, m.bottom)
        val shift = DRIFT_PAD - dx
        for (y in y0..y1) {
            val row = y * w
            for (x in 0 until w) {
                val c = m.codeAt(x + shift, y)
                if (c <= 0 || c >= n) continue
                val ink = inks[c] ?: continue
                out[row + x] = if (ink.blends) lerpColor(out[row + x], col[c], amt[c]) else col[c]
            }
        }
    }

    /** A path of broken highlights under the sun or moon on the glittering layer. */
    private fun paintGlitter(out: IntArray, dx: Int) {
        val m = maps[spec.glitterLayer]
        if (m.bottom < m.top) return
        val codes = spec.glitterCodes
        val shift = DRIFT_PAD - dx
        val top = m.top + 1
        val depth = max(1, skyH - top)
        for (y in top until min(skyH - 1, h)) {
            val u = (y - top).toFloat() / depth
            val spread = 2 + (u * 10f).toInt()
            for (x in max(0, celX - spread)..min(w - 1, celX + spread)) {
                val c = m.codeAt(x + shift, y)
                var hit = false
                for (k in codes) if (k == c) hit = true
                if (!hit) continue
                // Dashes two pixels wide, thinning out toward the edge of the path.
                val edge = kotlin.math.abs(x - celX).toFloat() / (spread + 1)
                if (hashFrac((x - shift) shr 1, y * 7 + 3) < 0.5f + edge * 0.45f) continue
                out[y * w + x] = lerpColor(out[y * w + x], celColor, 0.55f)
            }
        }
    }

    /** Whether any layer covers world pixel ([x], [y]) at drift [dx]. */
    private fun covered(x: Int, y: Int, dx: Int): Boolean {
        val mx = x + DRIFT_PAD - dx
        for (m in maps) {
            if (y < m.top || y > m.bottom) continue
            if (m.codeAt(mx, y) != 0) return true
        }
        return false
    }

    // ------------------------------------------------------------------------------- stars

    /**
     * Draws twinkling stars for the sky last painted. [tick] counts ambient ticks; stars change
     * only on even ticks, each picking a new brightness about every 1.5 s, out of step.
     */
    fun drawStars(out: IntArray, tick: Long, dx: Int, dy: Int) {
        starsDrawn = 0
        if (starAmount <= 0.01f) return
        val dim = rgb(0x6f78a8)
        val mid = rgb(0xb8c2ea)
        val bright = rgb(0xffffff)
        val phase = tick shr 1
        for (i in 0 until starCount) {
            if (starRank[i] >= starAmount) continue
            val x = starX[i] + dx
            val y = starY[i] + dy
            if (x < 1 || x >= w - 1 || y < 1 || y >= skyH - maxHill - 2) continue
            if (x >= moonL && x < moonR && y >= moonT && y < moonB) continue
            // Only on dark sky: at dawn and dusk the bright bands near the horizon stay clean.
            val under = out[y * w + x]
            if (red(under) + green(under) + blue(under) > 300) continue
            if (covered(x, y, dx)) continue
            val tw = ((phase + starTwinkle[i]) / 3).toInt()
            val level = hash(i, tw) and 7
            val c = when {
                level == 0 -> dim
                level < 6 -> mid
                else -> bright
            }
            out[y * w + x] = c
            starsDrawn++
            if (starBig[i] && level >= 4) {
                val arm = if (level >= 6) mid else dim
                out[y * w + x - 1] = arm
                out[y * w + x + 1] = arm
                out[(y - 1) * w + x] = arm
                out[(y + 1) * w + x] = arm
            }
        }
    }

    companion object {
        const val DRIFT_PAD = 8
        private const val SUNRISE = 5 * 60 + 40
        private const val SUNSET = 18 * 60 + 20
        private val BAND_EDGES = floatArrayOf(0.30f, 0.54f, 0.73f, 0.87f)
    }
}

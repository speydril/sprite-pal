package app.spritepal.stage

import kotlin.math.max
import kotlin.math.min

/** The one subtle moving thing a biome may have. */
internal enum class AmbientKind { NONE, FIREFLIES, SURF, EMBERS, SNOWFALL, GLINTS, BIRD, DRIFT_CLOUDS, PETALS }

/**
 * Draws a biome's ambient motion over the cached background, behind the creature.
 *
 * Everything here is a pure function of an integer tick ([TICK_HZ] per second) and the scenery
 * drift: no state is integrated from frame to frame. So a frame looks the same however the time
 * up to it was split into render calls, and [changesAt] can say exactly on which ticks the
 * picture can change. Motion is deliberately slow and steppy, like low-frame-rate pixel art:
 * cheap, calm, and it lets the host skip most frames.
 *
 * Element parameters are hashed once at construction; [draw] allocates nothing.
 */
internal class Ambience(
    val kind: AmbientKind,
    private val w: Int,
    private val h: Int,
    private val floorY: Int,
    anchors: IntArray,
) {
    private val skyH = floorY
    private val anchor = anchors
    private val n: Int = when (kind) {
        AmbientKind.NONE -> 0
        AmbientKind.FIREFLIES -> (w * skyH / 2600).coerceIn(4, 16)
        AmbientKind.SURF -> (w / 22).coerceIn(3, 20)
        AmbientKind.EMBERS -> if (anchors.size >= 2) 7 else 0
        AmbientKind.SNOWFALL -> (w * skyH / 900).coerceIn(10, 110)
        AmbientKind.GLINTS -> anchors.size / 2
        AmbientKind.BIRD -> 1
        AmbientKind.DRIFT_CLOUDS -> (w / 100).coerceIn(2, 5)
        AmbientKind.PETALS -> (w * skyH / 2400).coerceIn(6, 30)
    }
    private val ex = IntArray(n)
    private val ey = IntArray(n)
    private val ep = IntArray(n)
    private val ev = IntArray(n)
    private val es = IntArray(n)

    /** Whether the effect shows under the current sky (fireflies only after dark, etc.). */
    var active = false
        private set

    private var c0 = 0
    private var c1 = 0
    private var c2 = 0

    // Sea rows for the surf.
    private val seaTop = if (kind == AmbientKind.SURF && anchors.size >= 2) anchors[0] else skyH - 4

    init {
        for (i in 0 until n) {
            ep[i] = hash(i, 101) and 1023
            when (kind) {
                AmbientKind.FIREFLIES -> {
                    ex[i] = (hashFrac(i, 1) * w).toInt()
                    ey[i] = floorY - 4 - (hashFrac(i, 2) * skyH * 0.42f).toInt()
                }
                AmbientKind.EMBERS -> {
                    ev[i] = 14 + (hash(i, 3) and 15)
                }
                AmbientKind.SNOWFALL -> {
                    ex[i] = (hashFrac(i, 4) * w).toInt()
                    ey[i] = (hashFrac(i, 5) * (skyH + 4)).toInt()
                    val near = hashFrac(i, 6) < 0.18f
                    es[i] = if (near) 1 else 0
                    ev[i] = if (near) 7 + (hash(i, 7) and 1) else 3 + (hash(i, 7) and 3) // px per 4 ticks
                }
                AmbientKind.BIRD -> {
                    ey[i] = (skyH * (0.16f + 0.12f * hashFrac(i, 8))).toInt()
                }
                AmbientKind.DRIFT_CLOUDS -> {
                    ey[i] = (skyH * (0.12f + 0.4f * hashFrac(i, 9))).toInt()
                    es[i] = 14 + (hash(i, 10) and 15) // width
                    ev[i] = 2 + (hash(i, 11) and 1) // phases per pixel
                    ex[i] = (hashFrac(i, 12) * (w + 2 * es[i])).toInt()
                }
                AmbientKind.PETALS -> {
                    ex[i] = (hashFrac(i, 13) * w).toInt()
                    ey[i] = (hashFrac(i, 14) * (skyH + 4)).toInt()
                    ev[i] = 2 + (hash(i, 15) % 3).let { if (it < 0) -it else it } // fall px/s
                    es[i] = 1 + (hash(i, 16) and 1) // drift
                }
                else -> {}
            }
        }
    }

    /** Called when the background is repainted: picks colours for this sky. */
    fun prepare(look: SkyLook) {
        fun t(hex: Int) = tint(rgb(hex), look.ambR, look.ambG, look.ambB)
        active = n > 0
        when (kind) {
            AmbientKind.FIREFLIES -> {
                active = look.stars >= 0.3f
                c0 = rgb(0xf2fa98); c1 = rgb(0xc4d86a); c2 = rgb(0x9cc050)
            }
            AmbientKind.SURF -> { c0 = t(0xe6f2f2); c1 = t(0xf6fcff) }
            AmbientKind.EMBERS -> { c0 = rgb(0xffd27a); c1 = rgb(0xff8a34); c2 = rgb(0xb0402a) }
            AmbientKind.SNOWFALL -> { c0 = t(0xd2dcea); c1 = t(0xf8faff) }
            AmbientKind.GLINTS -> { c0 = rgb(0xffffff); c1 = rgb(0xa8f4e6) }
            AmbientKind.BIRD -> {
                active = look.stars < 0.5f
                c0 = t(0x3c3c4a)
            }
            AmbientKind.DRIFT_CLOUDS -> {
                c0 = lerpColor(t(0xf2f6fc), look.bands[4], 0.25f)
                c1 = lerpColor(t(0xc6d2e8), look.bands[4], 0.25f)
                c2 = lerpColor(t(0xffffff), look.bands[4], 0.15f)
            }
            AmbientKind.PETALS -> { c0 = t(0xf4bccf); c1 = t(0xfde4ec) }
            AmbientKind.NONE -> {}
        }
    }

    /** Whether the picture can differ between tick - 1 and [tick]. */
    fun changesAt(tick: Long): Boolean {
        if (!active) return false
        return when (kind) {
            AmbientKind.NONE -> false
            AmbientKind.EMBERS, AmbientKind.SNOWFALL, AmbientKind.PETALS -> true
            AmbientKind.BIRD -> (tick and 1L) == 0L && (birdVisible(tick shr 1) || birdVisible((tick shr 1) - 1))
            else -> (tick and 1L) == 0L
        }
    }

    fun draw(out: IntArray, tick: Long, dx: Int) {
        if (!active) return
        when (kind) {
            AmbientKind.NONE -> {}
            AmbientKind.FIREFLIES -> fireflies(out, tick shr 1, dx)
            AmbientKind.SURF -> surf(out, tick shr 1, dx)
            AmbientKind.EMBERS -> embers(out, tick, dx)
            AmbientKind.SNOWFALL -> snow(out, tick, dx)
            AmbientKind.GLINTS -> glints(out, tick shr 1, dx)
            AmbientKind.BIRD -> bird(out, tick shr 1, dx)
            AmbientKind.DRIFT_CLOUDS -> clouds(out, tick shr 1)
            AmbientKind.PETALS -> petals(out, tick, dx)
        }
    }

    // ------------------------------------------------------------------------- effects

    private fun put(out: IntArray, x: Int, y: Int, c: Int) {
        if (x < 0 || x >= w || y < 0 || y >= h) return
        out[y * w + x] = c
    }

    private fun blend(out: IntArray, x: Int, y: Int, c: Int, a: Float) {
        if (x < 0 || x >= w || y < 0 || y >= h) return
        val i = y * w + x
        out[i] = lerpColor(out[i], c, a)
    }

    private fun fireflies(out: IntArray, s: Long, dx: Int) {
        for (i in 0 until n) {
            val p = s + ep[i]
            val b = Math.floorMod(p, 11L).toInt()
            if (b >= 6) continue
            val x = ex[i] + tri(p + ep[i] * 5L, 46, 4) + dx
            val y = ey[i] + tri(p + ep[i] * 3L, 30, 2)
            if (y >= floorY - 1) continue
            if (b in 2..3) {
                blend(out, x - 1, y, c2, 0.4f); blend(out, x + 1, y, c2, 0.4f)
                blend(out, x, y - 1, c2, 0.4f); blend(out, x, y + 1, c2, 0.4f)
                put(out, x, y, c0)
            } else {
                put(out, x, y, c1)
            }
        }
    }

    private fun surf(out: IntArray, s: Long, dx: Int) {
        val seaH = skyH - seaTop
        if (seaH >= 6) {
            for (i in 0 until n) {
                val q = s + ep[i]
                val ph = Math.floorMod(q, 7L).toInt()
                if (ph >= 4) continue
                val cyc = Math.floorDiv(q, 7L).toInt()
                val x = Math.floorMod(hash(i, cyc), w)
                val y = seaTop + 2 + Math.floorMod(hash(i, cyc + 7777), seaH - 4)
                val len = if (ph == 1 || ph == 2) 3 else 2
                for (k in 0 until len) put(out, x + k, y, c1)
            }
        }
        // Foam washing a little way up the sand and back.
        val level = WASH[Math.floorMod(s, WASH.size.toLong()).toInt()]
        val cyc = Math.floorDiv(s, WASH.size.toLong()).toInt()
        for (k in 0 until level) {
            val y = floorY + k
            val edge = k == level - 1
            for (x in 0 until w) {
                if (edge && hash((x - dx) shr 1, cyc * 13 + k) and 3 == 0) continue
                put(out, x, y, if (edge) c0 else c1)
            }
        }
    }

    private fun embers(out: IntArray, tick: Long, dx: Int) {
        val cx = anchor[0] + dx
        val cy = anchor[1]
        for (i in 0 until n) {
            val life = ev[i]
            val t = tick + ep[i]
            val age = Math.floorMod(t, life.toLong()).toInt()
            val cyc = Math.floorDiv(t, life.toLong()).toInt()
            val dir = Math.floorMod(hash(i, cyc + 3), 3) - 1
            val x = cx + Math.floorMod(hash(i, cyc), 11) - 5 + (age * dir) / 4 + tri(age.toLong() + i, 10, 1)
            val y = cy - 1 - age
            val c = when {
                age < life / 3 -> c0
                age < life * 2 / 3 -> c1
                else -> c2
            }
            if (age >= life - 3 && (age and 1) == 1) continue
            put(out, x, y, c)
        }
    }

    private fun snow(out: IntArray, tick: Long, dx: Int) {
        val span = (skyH + 4).toLong()
        for (i in 0 until n) {
            val y = Math.floorMod(ey[i] + tick * ev[i] / 4, span).toInt()
            if (y >= floorY) continue
            val x = Math.floorMod(ex[i] + tri(tick + ep[i], 40, 2) + dx, w)
            if (es[i] == 1) {
                put(out, x, y, c1); put(out, x + 1, y, c1)
                put(out, x, y + 1, c1); put(out, x + 1, y + 1, c0)
            } else {
                put(out, x, y, c0)
            }
        }
    }

    private fun glints(out: IntArray, s: Long, dx: Int) {
        for (j in 0 until n) {
            val ph = Math.floorMod(s + (hash(j, 211) and 15), 13L).toInt()
            if (ph > 1) continue
            val x = anchor[2 * j] + dx
            val y = anchor[2 * j + 1]
            put(out, x, y, c0)
            if (ph == 0) {
                put(out, x - 1, y, c1); put(out, x + 1, y, c1)
                put(out, x, y - 1, c1); put(out, x, y + 1, c1)
            }
        }
    }

    private val birdPeriod = w + 40 + 140

    private fun birdX(s: Long): Int = Math.floorMod(s + ep[0], birdPeriod.toLong()).toInt() - 20

    private fun birdVisible(s: Long): Boolean = birdX(s) < w + 4

    private fun bird(out: IntArray, s: Long, dx: Int) {
        if (!birdVisible(s)) return
        val x = birdX(s) + dx
        val y = ey[0] + tri(s, 64, 3)
        val flap = Math.floorMod(s / 3, 4L) == 0L
        val c = c0
        if (flap) {
            put(out, x - 2, y - 1, c); put(out, x - 1, y, c); put(out, x, y + 1, c)
            put(out, x + 1, y, c); put(out, x + 2, y - 1, c)
        } else {
            put(out, x - 2, y, c); put(out, x - 1, y, c); put(out, x, y + 1, c)
            put(out, x + 1, y, c); put(out, x + 2, y, c)
        }
    }

    private fun clouds(out: IntArray, s: Long) {
        for (i in 0 until n) {
            val cw = es[i]
            val span = (w + 2 * cw).toLong()
            val left = Math.floorMod(ex[i] + s / ev[i], span).toInt() - cw
            val r = max(2, cw / 4)
            val base = ey[i]
            for (yy in base - r - r / 2..base) {
                if (yy < 0 || yy >= skyH) continue
                for (xx in left..left + cw) {
                    if (xx < 0 || xx >= w) continue
                    val u = xx - left
                    // Three overlapping puffs, the middle one higher, flat bottom.
                    val inside = puff(u, yy - base, cw / 4, r) || puff(u, yy - base + r / 2, cw / 2, r + 1) ||
                        puff(u, yy - base, cw * 3 / 4, r)
                    if (!inside) continue
                    val top = !(puff(u, yy - 1 - base, cw / 4, r) || puff(u, yy - 1 - base + r / 2, cw / 2, r + 1) ||
                        puff(u, yy - 1 - base, cw * 3 / 4, r))
                    out[yy * w + xx] = when {
                        yy == base -> c1
                        top -> c2
                        else -> c0
                    }
                }
            }
        }
    }

    private fun puff(u: Int, v: Int, cx: Int, r: Int): Boolean {
        if (v > 0) return false
        val dx = u - cx
        return dx * dx + v * v <= r * r + r
    }

    private fun petals(out: IntArray, tick: Long, dx: Int) {
        val span = (skyH + 4).toLong()
        for (i in 0 until n) {
            val y = Math.floorMod(ey[i] + tick * ev[i] / 4, span).toInt()
            if (y >= floorY - 1) continue
            val x = Math.floorMod(ex[i] + tick * es[i] / 8 + tri(tick + ep[i], 24, 2) + dx, w.toLong()).toInt()
            when (Math.floorMod((tick + ep[i]) / 3, 4L).toInt()) {
                0 -> { put(out, x, y, c0); put(out, x + 1, y, c1) }
                2 -> { put(out, x, y, c1); put(out, x, y + 1, c0) }
                else -> put(out, x, y, c0)
            }
        }
    }

    companion object {
        /** Ambient updates per second. */
        const val TICK_HZ = 4.0

        /** Foam rows on the sand over one wash cycle, in half-second steps. */
        private val WASH = intArrayOf(0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 3, 2, 2, 1, 1, 1, 0, 0, 0, 0, 0, 0)

        /** Integer triangle wave in -amp..amp over [period] steps. */
        fun tri(v: Long, period: Int, amp: Int): Int {
            if (amp == 0 || period < 2) return 0
            val p = Math.floorMod(v, period.toLong()).toInt()
            val half = period / 2
            val d = min(p, period - p).coerceAtMost(half)
            return (d * 2 * amp + half / 2) / half - amp
        }
    }
}

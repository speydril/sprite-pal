package app.spritepal.stage

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Geometry generators. Each returns a [Shaper] that writes role codes into a [LayerMap]; the
 * codes are given colours by the layer's inks. Conventions used by most shapes:
 *   1 lit face, 2 shaded face, 3 rim (lit top edge), 4 cap (snow, foam), 5 cap in shade or
 *   deep fill, 6 accent (flowers, strata, trunks), 7 glow, 8 bright glow, 9 halo, 10 smoke.
 * Sizes are in world pixels (sprite pixels) unless named as a fraction of the sky height, so
 * wider screens show more scenery rather than bigger scenery. All randomness is hashed from
 * position and seed, so a scene is identical every time it is built.
 */
internal object Shapes {

    /** Sky height (pixels) that fractional sizes of fixed-size things (trees) are taken of, at most. */
    const val REF_SKY = 170

    // ------------------------------------------------------------------------- helpers

    private fun hf(i: Int, salt: Int) = hashFrac(i, salt)

    /** Smooth 1-D value noise in 0..1 with features about [period] pixels apart. */
    private fun noise(x: Int, period: Int, seed: Int): Float {
        val p = max(1, period)
        val c = Math.floorDiv(x, p)
        val t = (x - c * p).toFloat() / p
        val s = t * t * (3f - 2f * t)
        val a = hashFrac(c, seed)
        val b = hashFrac(c + 1, seed)
        return a + (b - a) * s
    }

    /** Smooth 2-D value noise in 0..1 with features about [period] pixels apart. */
    private fun noise2(x: Int, y: Int, period: Int, seed: Int): Float {
        val p = max(1, period)
        val cx = Math.floorDiv(x, p)
        val cy = Math.floorDiv(y, p)
        var tx = (x - cx * p).toFloat() / p
        var ty = (y - cy * p).toFloat() / p
        tx = tx * tx * (3f - 2f * tx)
        ty = ty * ty * (3f - 2f * ty)
        val a = hashFrac(cx, cy * 977 + seed)
        val b = hashFrac(cx + 1, cy * 977 + seed)
        val c = hashFrac(cx, (cy + 1) * 977 + seed)
        val d = hashFrac(cx + 1, (cy + 1) * 977 + seed)
        val top = a + (b - a) * tx
        val bot = c + (d - c) * tx
        return top + (bot - top) * ty
    }

    private fun baseline(m: LayerMap, lift: Float) = m.skyH - (m.skyH * lift).roundToInt()

    // ------------------------------------------------------------------------- hills

    /**
     * Smooth hills: height = skyH * (base + a1 sin(x f1 + p1) + a2 sin(x f2 + p2)), at least one
     * pixel. Top row is the rim (3), the rest lit (1). [lift] raises the baseline.
     */
    fun rolling(
        base: Float, a1: Float, f1: Float, p1: Float, a2: Float, f2: Float, p2: Float, lift: Float = 0f,
    ) = Shaper { m ->
        val skyH = m.skyH
        val by = baseline(m, lift)
        for (x in m.xFrom until m.xTo) {
            val xf = x.toFloat()
            val hh = max(1, (skyH * (base + a1 * sin(xf * f1 + p1) + a2 * sin(xf * f2 + p2))).roundToInt())
            val top = by - hh
            for (y in max(0, top) until by) m.set(x, y, if (y == top) 3 else 1)
        }
    }

    /**
     * Sand dunes: asymmetric waves with a lit windward side and a shaded slip face.
     * Heights as fractions of the sky; [wave] is the dune spacing in pixels.
     */
    fun dunes(base: Float, amp: Float, wave: Float, amp2: Float, wave2: Float, seed: Int, lift: Float = 0f) = Shaper { m ->
        val skyH = m.skyH
        val by = baseline(m, lift)
        val n = m.xTo - m.xFrom + 4
        val hs = FloatArray(n)
        val ph = hf(seed, 3) * 6.28f
        val ph2 = hf(seed, 4) * 6.28f
        for (k in 0 until n) {
            val x = (m.xFrom - 2 + k).toFloat()
            val t = x / wave * 2f * PI.toFloat() + ph
            val d = sin(t) + 0.33f * sin(2f * t)
            hs[k] = skyH * (base + amp * d + amp2 * sin(x / wave2 * 6.28f + ph2))
        }
        // Crest to the left and trough to the right of every column.
        val crest = IntArray(n)
        val trough = IntArray(n)
        var c = 0
        for (k in 0 until n) {
            if (k > 0 && k < n - 1 && hs[k] >= hs[k - 1] && hs[k] >= hs[k + 1]) c = k
            crest[k] = c
        }
        var t = n - 1
        for (k in n - 1 downTo 0) {
            if (k > 0 && k < n - 1 && hs[k] <= hs[k - 1] && hs[k] <= hs[k + 1]) t = k
            trough[k] = t
        }
        for (x in m.xFrom until m.xTo) {
            val k = x - m.xFrom + 2
            val hh = max(1, hs[k].roundToInt())
            val top = by - hh
            // The slip face is shaded in a wedge: deep under the crest, thinning to the trough.
            var depth = 0f
            if (hs[k + 1] < hs[k - 1] && trough[k] > crest[k]) {
                val p = (k - crest[k]).toFloat() / (trough[k] - crest[k])
                depth = (1f - p) * (hs[crest[k]] - hs[trough[k]]) * 1.1f + 1f
            }
            for (y in max(0, top) until by) {
                val shade = y - top < depth
                m.set(x, y, if (y == top) (if (shade) 2 else 3) else if (shade) 2 else 1)
            }
        }
    }

    // ------------------------------------------------------------------------- mountains

    /**
     * Jagged peaks: overlapping triangles with a diagonal ridge splitting each into a lit left
     * face (1) and a shaded right face (2), lit rim (3), optional snow caps (4 lit, 5 shaded)
     * covering the top [cap] fraction of the taller peaks. Heights are fractions of the sky.
     * [from]..[to] (fractions of the width) limit where peaks stand.
     */
    fun peaks(
        minH: Float, maxH: Float, spacing: Float, slopeMin: Float, slopeMax: Float,
        rough: Float, cap: Float, seed: Int, lift: Float = 0f, from: Float = -1f, to: Float = 2f,
    ) = Shaper { m ->
        val skyH = m.skyH
        val by = baseline(m, lift)
        val px = ArrayList<Float>()
        val ph = ArrayList<Float>()
        val ps = ArrayList<Float>()
        val pk = ArrayList<Float>()
        val lo = max(m.xFrom - 60f, m.w * from)
        val hi = min(m.xTo + 60f, m.w * to)
        var x = lo
        var i = 0
        while (x < hi) {
            px.add(x + (hf(i, seed) - 0.5f) * spacing * 0.5f)
            ph.add(skyH * (minH + (maxH - minH) * hf(i, seed + 1)))
            ps.add(slopeMin + (slopeMax - slopeMin) * hf(i, seed + 2))
            pk.add(0.18f + 0.3f * hf(i, seed + 3))
            x += spacing * (0.65f + 0.7f * hf(i, seed + 4))
            i++
        }
        if (px.isEmpty()) return@Shaper
        val capMin = skyH * maxH * 0.55f
        // Smaller peaks stand in front of bigger ones: a pixel belongs to the nearest peak whose
        // triangle contains it, so faces meet along slopes, not along vertical seams.
        val front = px.indices.sortedBy { ph[it] }
        val cand = IntArray(px.size)
        for (cx in m.xFrom until m.xTo) {
            var best = -1
            var bh = 0f
            var nc = 0
            for (p in front) {
                val v = ph[p] - abs(cx - px[p]) * ps[p]
                if (v > 0f) cand[nc++] = p
                if (v > bh) { bh = v; best = p }
            }
            if (best < 0) continue
            val r = (noise(cx, 4, seed + 9) - 0.5f) * rough + (noise(cx, 11, seed + 10) - 0.5f) * rough
            val hh = (bh + r).roundToInt()
            if (hh < 1) continue
            val top = by - hh
            val jag = (noise(cx, 2, seed + 11) * 3.5f).toInt() - 1 + (hash(cx, seed + 12) and 1)
            for (y in max(0, top) until by) {
                var o = best
                var edge = false
                for (k in 0 until nc) {
                    val p = cand[k]
                    val surface = by - ph[p] + abs(cx - px[p]) * ps[p]
                    if (y >= surface) {
                        o = p
                        edge = y < surface + 1f && p != best
                        break
                    }
                }
                val apexY = by - ph[o]
                val d = y - apexY
                val shade = cx - px[o] > d * pk[o] + 0.5f
                val capDepth = if (cap > 0f && ph[o] >= capMin) ph[o] * cap + jag else -1f
                val capped = d < capDepth
                val code = when {
                    capped -> if (shade) 5 else 4
                    y == top || edge -> if (shade) 2 else 3
                    shade -> 2
                    else -> 1
                }
                m.set(cx, y, code)
            }
        }
    }

    /**
     * A volcano: concave cone at [cx] (fraction of width) of height [hFrac] of the sky, with a
     * crater of half-width [crater]. Lava in the crater (8, 7) and two cooling rivulets (7),
     * a red halo in the sky above (9) and a leaning smoke plume (10). Lit left face 1, shaded
     * right 2, rim 3. Anchors the crater for embers.
     */
    fun volcano(cx: Float, hFrac: Float, slope: Float, crater: Int, seed: Int) = Shaper { m ->
        val skyH = m.skyH
        val by = skyH
        val X = (m.w * cx).roundToInt()
        val H = max(6f, skyH * hFrac)
        val apexY = (by - H).roundToInt()
        val reach = H / slope
        for (x in m.xFrom until m.xTo) {
            val ax = abs(x - X)
            val hh: Float = if (ax <= crater) {
                if (ax < crater - 1) H - 2f else H
            } else {
                val d = (ax - crater).toFloat()
                val t = min(1f, d / (reach * 1.6f))
                val v = H - d * slope * (1f - 0.45f * t)
                v + (noise(x, 3, seed) - 0.5f) * 2.4f * min(1f, d / 10f)
            }
            val ih = hh.roundToInt()
            if (ih < 1) continue
            val top = by - ih
            for (y in max(0, top) until by) {
                val d = y - apexY
                val shade = x - X > crater * 0.4f + d * 0.28f
                val code = when {
                    ax < crater - 1 && y == top -> 8
                    ax < crater - 1 && y == top + 1 -> 7
                    y == top -> if (shade) 2 else 3
                    shade -> 2
                    else -> 1
                }
                m.set(x, y, code)
            }
        }
        // Rivulets of cooling lava down both faces, the left one longer.
        for (side in intArrayOf(-1, 1)) {
            val len = (H * if (side < 0) 0.55f else 0.35f).toInt()
            var wig = 0
            for (d in 0 until len) {
                if (hash(d / 3, seed + side * 7) and 3 == 0) wig += if (hash(d, seed + 5) and 1 == 0) 1 else -1
                wig = wig.coerceIn(-1, 1)
                val x = X + side * (crater - 1 + (d / slope * 0.5f).roundToInt()) + wig
                val y = apexY + 1 + d
                if (m.get(x, y) == 0) continue
                val u = d.toFloat() / len
                if (u > 0.55f && !dither(x, y, 1.6f - u * 1.4f)) continue
                m.set(x, y, 7)
            }
        }
        // Glow in the sky over the crater, densest just above it.
        val rx = crater + 16f
        val ry = 13f
        for (y in max(0, apexY - ry.toInt() - 1)..apexY + 1) for (x in X - rx.toInt() - 1..X + rx.toInt() + 1) {
            if (m.get(x, y) != 0) continue
            val ex = (x - X) / rx
            val ey = (y - apexY - 1) / ry
            val e = ex * ex + ey * ey
            if (e >= 1f) continue
            if (e < 0.35f || dither(x, y, (1f - e) / 0.65f)) m.set(x, y, 9)
        }
        // Smoke drifting up and to the right.
        val ls = (apexY * 0.85f).toInt()
        for (t in 0 until ls) {
            val sx = X + t * 0.5f + sin(t * 0.09f + seed) * 2.5f
            val sy = apexY - 3 - t
            val r = 1.6f + t * 0.1f
            val dens = 0.85f * (1f - t.toFloat() / ls)
            for (y in (sy - r).toInt()..(sy + r).toInt()) for (x in (sx - r).toInt()..(sx + r).toInt()) {
                val ddx = x - sx
                val ddy = y - sy
                if (ddx * ddx + ddy * ddy > r * r) continue
                val c = m.get(x, y)
                if ((c == 0 || c == 9) && dither(x, y, dens)) m.set(x, y, 10)
            }
        }
        m.anchor(X, apexY)
    }

    /**
     * Flat-topped buttes with steep cliffs and a talus skirt; strata lines (6), shaded right
     * flank (2), lit rim (3). Heights are fractions of the sky, widths in pixels.
     */
    fun mesas(
        minH: Float, maxH: Float, spacing: Float, topMin: Float, topMax: Float, seed: Int,
        lift: Float = 0f,
    ) = Shaper { m ->
        val skyH = m.skyH
        val by = baseline(m, lift)
        val mx = ArrayList<Float>()
        val mh = ArrayList<Float>()
        val mw = ArrayList<Float>()
        var x = m.xFrom - 50f
        var i = 0
        while (x < m.xTo + 50f) {
            if (hf(i, seed + 7) < 0.8f) {
                mx.add(x)
                mh.add(skyH * (minH + (maxH - minH) * hf(i, seed + 1)))
                mw.add(topMin + (topMax - topMin) * hf(i, seed + 2))
            }
            x += spacing * (0.7f + 0.6f * hf(i, seed + 3))
            i++
        }
        fun profile(p: Int, cx: Int): Float {
            val ax = abs(cx - mx[p]) - mw[p] / 2f
            if (ax <= 0f) return mh[p]
            val cliff = mh[p] * 0.45f
            val c = ax * 3f
            if (c < cliff) return mh[p] - c
            return mh[p] - cliff - (ax - cliff / 3f) * 0.65f
        }
        for (cx in m.xFrom until m.xTo) {
            var best = -1
            var bh = 0f
            for (p in mx.indices) {
                val v = profile(p, cx)
                if (v > bh) { bh = v; best = p }
            }
            if (best < 0) continue
            val hh = (bh + (noise(cx, 3, seed) - 0.5f) * 1.2f).roundToInt()
            if (hh < 1) continue
            val top = by - hh
            val right = cx - mx[best] > mw[best] / 2f - 1f
            val apex = by - mh[best]
            for (y in max(0, top) until by) {
                val d = (y - apex).roundToInt()
                val stripe = d > 2 && Math.floorMod(d + (hash(best, seed) and 3), 6) == 0
                m.set(cx, y, when {
                    y == top -> if (right) 2 else 3
                    stripe -> 6
                    right -> 2
                    else -> 1
                })
            }
        }
    }

    // ------------------------------------------------------------------------- vegetation

    /**
     * Round crowns (trees, blossom, cloud banks). Each crown is a pixel disc with a lit
     * top-left crescent (3), a shaded bottom-right crescent (2), body (1) and optional accent
     * dots (6, e.g. flowers). With [fill] non-zero everything below the crowns down to the
     * baseline gets that code (a dense wall); with [trunk] each crown stands on a 2-pixel trunk
     * (5). With [lobes] each crown is a clump of three discs (a tree's canopy rather than a
     * ball). Radii in pixels; lifts (crown bottom above the baseline) as fractions of the sky,
     * but of at most [REF_SKY] pixels: trees keep their proportions on tall screens instead of
     * growing stilts. Higher crowns are drawn first so nearer, lower ones overlap them.
     */
    fun crowns(
        rMin: Float, rMax: Float, spacing: Float, liftMin: Float, liftMax: Float,
        fill: Int, trunk: Boolean, accent: Float, seed: Int, lift: Float = 0f, lobes: Boolean = false,
    ) = Shaper { m ->
        val skyH = min(m.skyH, REF_SKY)
        val by = baseline(m, lift)
        val cxs = ArrayList<Int>()
        val cys = ArrayList<Int>()
        val rs = ArrayList<Float>()
        var x = m.xFrom - rMax
        var i = 0
        while (x < m.xTo + rMax) {
            val r = rMin + (rMax - rMin) * hf(i, seed + 1)
            val cx = (x + (hf(i, seed + 2) - 0.5f) * spacing * 0.5f).roundToInt()
            val l = skyH * (liftMin + (liftMax - liftMin) * hf(i, seed + 3))
            cxs.add(cx)
            cys.add((by - l - r).roundToInt())
            rs.add(r)
            x += spacing * (0.75f + 0.5f * hf(i, seed + 4))
            i++
        }
        val order = cys.indices.sortedBy { cys[it] * 4096 + (hash(it, seed) and 4095) }
        for (k in order) {
            val cx = cxs[k]
            val cy = cys[k]
            val r = rs[k]
            if (trunk) {
                val tw = if (r >= 9f) 3 else 2
                for (y in (cy + r * 0.4f).toInt() until by) for (t in 0 until tw) m.set(cx - tw / 2 + t, y, 5)
            }
            if (lobes) {
                // Two lower side lobes first, then the crown on top of them.
                val side = 1 - 2 * (hash(k, seed + 21) and 1)
                disc(m, cx - side * (r * 0.62f).roundToInt(), cy + (r * 0.38f).roundToInt(), r * 0.68f, fill, by, accent, seed)
                disc(m, cx + side * (r * 0.66f).roundToInt(), cy + (r * 0.30f).roundToInt(), r * 0.74f, fill, by, accent, seed)
            }
            disc(m, cx, cy, r, fill, by, accent, seed)
        }
    }

    /** One crown disc with lit and shaded crescents; see [crowns]. */
    private fun disc(m: LayerMap, cx: Int, cy: Int, r: Float, fill: Int, by: Int, accent: Float, seed: Int) {
        val ri = r.toInt() + 1
        val rr = r * r + r * 0.6f
        if (fill != 0) {
            for (xx in cx - ri..cx + ri) {
                val ddx = (xx - cx).toFloat()
                val span = rr - ddx * ddx
                if (span < 0f) continue
                val yb = cy + sqrt(span).toInt()
                for (y in yb until by) m.under(xx, y, fill)
            }
        }
        for (yy in cy - ri..cy + ri) for (xx in cx - ri..cx + ri) {
            val ddx = (xx - cx).toFloat()
            val ddy = (yy - cy).toFloat()
            if (ddx * ddx + ddy * ddy > rr) continue
            val lx = ddx - 1.6f
            val ly = ddy - 1.6f
            val sx = ddx + 2.4f
            val sy = ddy + 2.4f
            val code = when {
                lx * lx + ly * ly > rr -> 3
                sx * sx + sy * sy > rr -> 2
                accent > 0f && hashFrac(xx * 977 + yy, seed + 13) < accent -> 6
                else -> 1
            }
            m.set(xx, yy, code)
        }
    }

    /**
     * Pines: tiered sawtooth silhouettes, lit left half (1), shaded right half (2), trunk (6);
     * with [snow], snow lies on each tier's overhang and the tip (4 lit, 5 shaded). Heights in
     * pixels, scaled down on short skies.
     */
    fun pines(hMin: Float, hMax: Float, spacing: Float, snow: Boolean, seed: Int, lift: Float = 0f) = Shaper { m ->
        val by = baseline(m, lift)
        val scale = min(1f, m.skyH / 120f)
        val xs = ArrayList<Int>()
        val hs = ArrayList<Int>()
        var x = m.xFrom - 12f
        var i = 0
        while (x < m.xTo + 12f) {
            xs.add((x + (hf(i, seed) - 0.5f) * spacing * 0.6f).roundToInt())
            hs.add(max(6, ((hMin + (hMax - hMin) * hf(i, seed + 1)) * scale).roundToInt()))
            x += spacing * (0.6f + 0.8f * hf(i, seed + 2))
            i++
        }
        val order = hs.indices.sortedBy { hs[it] * 4096 + (hash(it, seed + 3) and 4095) }
        for (k in order) {
            val px = xs[k]
            val ph = hs[k]
            val trunkH = max(1, ph / 10)
            val bodyH = ph - trunkH
            val tier = max(3, (bodyH / 4.2f).toInt())
            fun half(d: Int): Float {
                val t = d / tier
                val f = d % tier
                return 0.3f + t * tier * 0.26f + f * 0.55f
            }
            val apex = by - ph
            for (d in 0 until bodyH) {
                val hw = half(d)
                val f = d % tier
                val nextHw = if (d + 1 < bodyH) half(((d / tier) + 1) * tier) else 0f
                val y = apex + d
                for (xx in (px - hw).roundToInt()..(px + hw).roundToInt()) {
                    val shade = xx > px
                    val over = abs(xx - px) > nextHw - 0.5f && f >= tier - 2
                    val capped = snow && (d <= 1 || over)
                    m.set(xx, y, when {
                        capped -> if (shade) 5 else 4
                        shade -> 2
                        else -> 1
                    })
                }
            }
            for (y in by - trunkH until by) m.set(px, y, 6)
        }
    }

    /**
     * Saguaro-style cacti standing on the baseline: body (1), shaded right column (2), lit left
     * column (3). Sparse: about one per [spacing] pixels.
     */
    fun cacti(spacing: Float, hMin: Float, hMax: Float, seed: Int) = Shaper { m ->
        val by = m.skyH
        val scale = min(1f, m.skyH / 120f)
        var x = m.xFrom + spacing * 0.3f
        var i = 0
        while (x < m.xTo) {
            val cx = (x + (hf(i, seed) - 0.5f) * spacing * 0.6f).roundToInt()
            val ch = max(5, ((hMin + (hMax - hMin) * hf(i, seed + 1)) * scale).roundToInt())
            fun stem(x0: Int, y0: Int, y1: Int) {
                for (y in y0 until y1) {
                    m.set(x0 - 1, y, 3); m.set(x0, y, 1); m.set(x0 + 1, y, 2)
                }
                m.set(x0, y0 - 1, 1)
            }
            stem(cx, by - ch, by)
            if (ch >= 8) {
                // Arms: out sideways, then up.
                for (side in intArrayOf(-1, 1)) {
                    if (hash(i, seed + 5 + side) and 3 == 0) continue
                    val ay = by - (ch * (0.35f + 0.2f * hf(i, seed + 6 + side))).toInt()
                    val ax = cx + side * 3
                    for (k in 1..2) { m.set(cx + side * (k + 1), ay, 1); m.set(cx + side * (k + 1), ay + 1, 2) }
                    stem(ax, ay - (ch * 0.3f).toInt(), ay + 1)
                }
            }
            x += spacing * (0.7f + 0.6f * hf(i, seed + 2))
            i++
        }
    }

    // ------------------------------------------------------------------------- water

    /**
     * The sea from a horizon [heightFrac] of the sky above the floor down to the floor: a light
     * horizon line (3), deep (1), mid (2) and shallow (6) bands with dithered seams, sparse
     * soft sparkle dashes (7) and a foam edge (4). Anchors the sea's top and bottom rows.
     */
    fun sea(heightFrac: Float, seed: Int) = Shaper { m ->
        val skyH = m.skyH
        val sh = max(3, (skyH * heightFrac).roundToInt())
        val top = skyH - sh
        for (y in top until skyH) {
            val r = y - top
            val u = r.toFloat() / sh
            for (x in m.xFrom until m.xTo) {
                val code = when {
                    r == 0 -> 3
                    y == skyH - 1 -> if (hash(x / 2, seed) and 3 == 0) 6 else 4
                    u < 0.30f -> 1
                    u < 0.42f -> if (dither(x, y, (u - 0.30f) / 0.12f)) 2 else 1
                    u < 0.66f -> 2
                    u < 0.80f -> if (dither(x, y, (u - 0.66f) / 0.14f)) 6 else 2
                    else -> 6
                }
                m.set(x, y, code)
            }
            // Sparkle dashes, longer and a little denser toward the shore.
            if (r >= 2 && y < skyH - 2) {
                val len = 2 + (u * 3f).toInt()
                var x = m.xFrom
                while (x < m.xTo) {
                    if (hashFrac(x * 31 + y, seed + 1) < 0.002f + u * 0.004f) {
                        for (k in 0 until len) m.set(x + k, y, 7)
                        x += len + 2
                    } else x++
                }
            }
        }
        m.anchor(top, skyH)
    }

    // ------------------------------------------------------------------------- caves

    /**
     * Cave ceiling: a rough band [bandFrac] of the sky deep with stalactites hanging from it.
     * Body 1, shaded right side 2, lit lower edge and left side 3.
     */
    fun ceiling(bandFrac: Float, spikeMin: Float, spikeMax: Float, spacing: Float, seed: Int) = Shaper { m ->
        val skyH = m.skyH
        val band = skyH * bandFrac
        for (x in m.xFrom until m.xTo) {
            val b = (band + (noise(x, 9, seed) - 0.5f) * 5f + (noise(x, 3, seed + 1) - 0.5f) * 2f).roundToInt()
            for (y in 0 until b) m.set(x, y, if (y == b - 1) 3 else 1)
        }
        var x = m.xFrom.toFloat()
        var i = 0
        while (x < m.xTo) {
            val cx = (x + (hf(i, seed + 2) - 0.5f) * spacing * 0.5f).roundToInt()
            val len = skyH * (spikeMin + (spikeMax - spikeMin) * hf(i, seed + 3) * hf(i, seed + 4))
            val bw = 1.2f + len * 0.16f
            val y0 = (band - 2f).toInt()
            for (d in 0 until len.toInt()) {
                val hw = bw * (1f - d / len)
                for (xx in (cx - hw).roundToInt()..(cx + hw).roundToInt()) {
                    m.set(xx, y0 + d, when {
                        xx > cx -> 2
                        xx == (cx - hw).roundToInt() -> 3
                        else -> 1
                    })
                }
            }
            x += spacing * (0.5f + hf(i, seed + 5))
            i++
        }
    }

    /**
     * Rock columns joining ceiling and floor at the given fractions of the width, flaring at
     * both ends: body 1, shaded right part 2, lit left edge 3.
     */
    fun pillars(at: FloatArray, width: Float, seed: Int) = Shaper { m ->
        val skyH = m.skyH
        for ((i, f) in at.withIndex()) {
            val cx = m.w * f
            val wid = width * (0.8f + 0.4f * hf(i, seed))
            for (y in 0 until skyH) {
                val t = y.toFloat() / skyH
                val top = max(0f, 1f - t / 0.28f)
                val bot = max(0f, 1f - (1f - t) / 0.2f)
                val hw = wid / 2f * (1f + 1.8f * top * top + 1.3f * bot * bot) +
                    (noise(y, 6, seed + i) - 0.5f) * 2.5f
                val l = (cx - hw).roundToInt()
                val r = (cx + hw).roundToInt()
                for (x in l..r) m.set(x, y, when {
                    x == l -> 3
                    x >= cx + hw * 0.3f -> 2
                    else -> 1
                })
            }
        }
    }

    /** Stalagmites: narrow spikes rising from the baseline; 1 body, 2 shaded right, 3 lit left edge. */
    fun spires(hMin: Float, hMax: Float, spacing: Float, seed: Int, lift: Float = 0f) = Shaper { m ->
        val skyH = m.skyH
        val by = baseline(m, lift)
        var x = m.xFrom.toFloat()
        var i = 0
        while (x < m.xTo) {
            val cx = (x + (hf(i, seed) - 0.5f) * spacing * 0.6f).roundToInt()
            val len = skyH * (hMin + (hMax - hMin) * hf(i, seed + 1))
            val bw = 1.5f + len * 0.2f
            for (d in 0 until len.toInt()) {
                val hw = bw * (d + 1) / len
                val y = by - len.toInt() + d
                for (xx in (cx - hw).roundToInt()..(cx + hw).roundToInt()) {
                    m.set(xx, y, when {
                        xx > cx -> 2
                        xx == (cx - hw).roundToInt() -> 3
                        else -> 1
                    })
                }
            }
            x += spacing * (0.6f + 0.8f * hf(i, seed + 2))
            i++
        }
    }

    /**
     * Texture for a rock wall: faint wavy strata (1) and sparse lighter flecks (2), between
     * [fromFrac] and [toFrac] of the sky height.
     */
    fun strata(fromFrac: Float, toFrac: Float, gap: Int, seed: Int) = Shaper { m ->
        val y0 = (m.skyH * fromFrac).toInt()
        val y1 = (m.skyH * toFrac).toInt()
        var base = y0 + gap / 2
        var line = 0
        while (base < y1) {
            val ph = hf(line, seed) * 6.28f
            val amp = 1.5f + 2f * hf(line, seed + 1)
            for (x in m.xFrom until m.xTo) {
                if (noise(x, 9, seed + line * 3) < 0.55f) continue
                val y = base + (sin(x * 0.045f + ph) * amp + sin(x * 0.13f + ph * 2f) * 0.8f).roundToInt()
                m.set(x, y, 1)
            }
            base += gap + (hash(line, seed + 2) and 3)
            line++
        }
        for (y in y0 until y1) for (x in m.xFrom until m.xTo) {
            if (m.get(x, y) == 0 && hashFrac(x * 131 + y, seed + 3) < 0.012f) m.set(x, y, 2)
        }
    }

    /**
     * Large soft blotches for a rock wall: darker patches (1) and lighter ones (2) from
     * two-octave value noise, edges dithered, between [fromFrac] and [toFrac] of the sky.
     */
    fun mottle(fromFrac: Float, toFrac: Float, period: Int, seed: Int) = Shaper { m ->
        val y0 = (m.skyH * fromFrac).toInt()
        val y1 = (m.skyH * toFrac).toInt()
        for (y in y0 until y1) for (x in m.xFrom until m.xTo) {
            val v = noise2(x, y, period, seed) * 0.65f + noise2(x, y, period / 2, seed + 1) * 0.35f
            when {
                v > 0.6f -> if (v > 0.64f || dither(x, y, (v - 0.6f) / 0.04f)) m.set(x, y, 1)
                v < 0.38f -> if (v < 0.34f || dither(x, y, (0.38f - v) / 0.04f)) m.set(x, y, 2)
            }
        }
    }

    /**
     * Clusters of glowing crystals: shards with a bright left facet (8) and body (7), a soft
     * two-step halo (9 inner, 10 outer) on the scenery around them. On the floor line or hanging under the ceiling
     * band ([hangFrac] > 0). Anchors every shard tip for glints.
     */
    fun crystals(spacing: Float, sizeMin: Int, sizeMax: Int, seed: Int, hangFrac: Float = 0f) = Shaper { m ->
        val skyH = m.skyH
        val scale = if (skyH < 80) 0.6f else 1f
        val down = hangFrac > 0f
        var x = m.xFrom + spacing * hf(seed, 9)
        var i = 0
        while (x < m.xTo) {
            val cx = x.roundToInt()
            val baseY = if (down) (skyH * hangFrac).roundToInt() else skyH
            val n = 2 + (hash(i, seed) and 1) + (hash(i, seed + 1) and 1)
            val big = ((sizeMin + (sizeMax - sizeMin) * hf(i, seed + 2)) * scale).roundToInt().coerceAtLeast(3)
            // Halo first, so shards draw over it.
            val hr = big + 4f
            for (yy in (baseY - hr).toInt()..(baseY + hr).toInt()) for (xx in (cx - hr).toInt()..(cx + hr).toInt()) {
                val ddx = xx - cx
                val ddy = (yy - (if (down) baseY + big / 2 else baseY - big / 2)).toFloat()
                val e = (ddx * ddx + ddy * ddy) / (hr * hr)
                if (e < 1f) m.under(xx, yy, if (e < 0.4f) 9 else 10)
            }
            for (s in 0 until n) {
                val off = (s - n / 2) * 2 + (hash(s, seed + i) and 1)
                val lean = (hash(s * 7 + i, seed + 3) % 3)
                val sh = if (s == n / 2) big else max(3, big * (5 + (hash(s, i + seed) and 3)) / 10)
                var tipX = cx
                var tipY = baseY
                for (d in 0 until sh) {
                    val xc = cx + off + (lean * d) / (sh + 2)
                    val y = if (down) baseY + d else baseY - 1 - d
                    val hw = if (d >= sh - 1) 0 else 1
                    for (xx in xc - hw..xc + hw) m.set(xx, y, if (xx == xc - hw) 8 else 7)
                    tipX = xc; tipY = y
                }
                m.anchor(tipX, tipY)
            }
            x += spacing * (0.7f + 0.6f * hf(i, seed + 4))
            i++
        }
    }

    // ------------------------------------------------------------------------- ground

    /** How the edge of the ground is decorated just above the floor line. */
    enum class Tufts { NONE, GRASS, FLOWERS, FOREST, SNOW, PEBBLES, CLOUD, SHELLS, ASH }

    /**
     * The ground strip from the floor line down: [lip] rows first (each `[codeA, codeB,
     * percent]`, B where the ordered dither says so), then a brick-offset texture [tile] whose
     * '.' is [body] (or [deep] in the last five rows, with a dithered seam) and other characters
     * map through [tileCodes]. [tufts] decorate the two rows above the floor.
     */
    fun ground(
        lip: Array<IntArray>, tile: Array<String>, tileCodes: Map<Char, Int>,
        body: Int, deep: Int, tufts: Tufts, seed: Int = 0,
    ) = Shaper { m ->
        val floorY = m.floorY
        val groundH = m.h - floorY
        val tw = tile[0].length
        val th = tile.size
        val nl = lip.size
        val codeOf = IntArray(128)
        for ((ch, c) in tileCodes) codeOf[ch.code] = c
        for (y in floorY until m.h) {
            val gy = y - floorY
            for (x in m.xFrom until m.xTo) {
                val c = if (gy < nl) {
                    val l = lip[gy]
                    if (l[2] > 0 && dither(x, y, l[2] / 100f)) l[1] else l[0]
                } else {
                    val tileRow = (gy - nl) / th
                    val ty = (gy - nl) % th
                    val col = Math.floorMod(x + (tileRow and 1) * (tw / 2) + tileRow * 5, tw)
                    val isDeep = gy >= groundH - 5
                    val base = if (isDeep) {
                        if (gy == groundH - 5 && !dither(x, y, 0.5f)) body else deep
                    } else body
                    val ch = tile[ty][col]
                    if (ch == '.') base else codeOf[ch.code].takeIf { it != 0 } ?: base
                }
                m.set(x, y, c)
            }
        }
        if (floorY >= 3) tuft(m, tufts, seed)
    }

    private fun tuft(m: LayerMap, kind: Tufts, seed: Int) {
        val f = m.floorY
        when (kind) {
            Tufts.NONE -> {}
            Tufts.GRASS, Tufts.FLOWERS, Tufts.FOREST -> {
                for (x in m.xFrom until m.xTo) {
                    val hsh = hash(x, 7 + seed) and 31
                    if (hsh < 3) {
                        m.set(x, f - 1, 1)
                        if (hsh == 0) m.set(x, f - 2, 1)
                    } else if (hsh < 5) {
                        m.set(x, f - 1, 2); m.set(x + 1, f - 1, 2); m.set(x, f - 2, 2)
                    } else if (kind == Tufts.FLOWERS && hsh < 8) {
                        // Flower on a short stem; two colours.
                        m.set(x, f - 1, 2)
                        m.set(x, f - 2, if (hsh == 7) 9 else 8)
                    } else if (kind == Tufts.FOREST && hsh == 5 && hash(x, seed + 99) and 3 == 0) {
                        // A tiny mushroom.
                        m.set(x, f - 1, 9)
                        m.set(x - 1, f - 2, 8); m.set(x, f - 2, 8); m.set(x + 1, f - 2, 8)
                    }
                }
            }
            Tufts.SNOW -> {
                var x = m.xFrom
                while (x < m.xTo) {
                    val r = hash(x, seed + 3) and 31
                    if (r < 2) {
                        val len = 3 + (hash(x, seed + 4) and 3)
                        for (k in 0 until len) m.set(x + k, f - 1, 1)
                        if (len >= 5) for (k in 1 until len - 1) m.set(x + k, f - 2, 1)
                        x += len + 2
                    } else x++
                }
            }
            Tufts.PEBBLES, Tufts.ASH -> {
                for (x in m.xFrom until m.xTo) {
                    val r = hash(x, seed + 5) and 63
                    if (r < 2) {
                        m.set(x, f - 1, 6); m.set(x + 1, f - 1, 7)
                        if (r == 0) { m.set(x + 2, f - 1, 7); m.set(x + 1, f - 2, 6) }
                    } else if (kind == Tufts.ASH && r == 3 && hash(x, seed + 6) and 7 == 0) {
                        m.set(x, f - 1, 9)
                    }
                }
            }
            Tufts.SHELLS -> {
                for (x in m.xFrom until m.xTo) {
                    val r = hash(x, seed + 8) and 127
                    if (r < 2) { m.set(x, f, 8); m.set(x + 1, f, 8) }
                    else if (r == 2) m.set(x, f, 9)
                }
            }
            Tufts.CLOUD -> {
                // Puffy bumps along the top of the cloud floor.
                var x = m.xFrom
                var i = 0
                while (x < m.xTo) {
                    val r = 2 + (hash(i, seed + 9) % 3).let { if (it < 0) -it else it }
                    val cx = x + r
                    for (xx in cx - r..cx + r) {
                        val ddx = (xx - cx).toFloat()
                        val hgt = sqrt(max(0f, r * r + r * 0.5f - ddx * ddx)).toInt()
                        for (k in 1..hgt) m.set(xx, f - k, if (k == hgt) 1 else 2)
                    }
                    x += 2 * r + 1 + (hash(i, seed + 10) and 7)
                    i++
                }
            }
        }
    }
}

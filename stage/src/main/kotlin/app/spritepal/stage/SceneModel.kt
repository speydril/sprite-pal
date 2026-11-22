package app.spritepal.stage

/*
 * The data a biome is made of. A scene is a sky cycle plus a stack of layers (back to front,
 * the ground last) plus at most one ambient effect. Each layer is a geometry generator (a
 * [Shaper], run once per stage size) that writes small role codes into a [LayerMap], and a list
 * of [Ink]s that say what colour each code becomes under the current sky. Painting is one shared
 * pipeline in [Scenery]; a biome never needs code of its own beyond picking shapers and inks.
 */

/** Colours of the sky at one moment of the day. */
internal class SkyLook(
    /** Five flat bands, top of the sky to the horizon. */
    val bands: IntArray,
    /** Light falling on the ground and scenery, per channel. */
    val ambR: Float,
    val ambG: Float,
    val ambB: Float,
    /** 0 = no stars, 1 = all stars. */
    val stars: Float,
)

/** A biome's four moods; everything between them is interpolated in eighths. */
internal class SkyCycle(val night: SkyLook, val dawn: SkyLook, val day: SkyLook, val dusk: SkyLook) {
    private val keys = arrayOf(night, night, dawn, day, day, dusk, night, night)

    /**
     * Sky colours at [minute] of the day. Allocates during transitions, but it is only called
     * when the cached background is repainted.
     */
    fun at(minute: Int): SkyLook {
        val m = Math.floorMod(minute, 1440)
        var k = 0
        while (k < KEY_MIN.size - 2 && m >= KEY_MIN[k + 1]) k++
        val a = keys[k]
        val b = keys[k + 1]
        val raw = (m - KEY_MIN[k]).toFloat() / (KEY_MIN[k + 1] - KEY_MIN[k])
        val t = (raw * 8f).toInt() / 8f
        if (a === b || t <= 0f) return a
        return SkyLook(
            IntArray(5) { lerpColor(a.bands[it], b.bands[it], t) },
            a.ambR + (b.ambR - a.ambR) * t,
            a.ambG + (b.ambG - a.ambG) * t,
            a.ambB + (b.ambB - a.ambB) * t,
            a.stars + (b.stars - a.stars) * t,
        )
    }

    companion object {
        /** Keyframes in minutes of the day: night, dawn, day, dusk, night. */
        private val KEY_MIN = intArrayOf(0, 300, 360, 450, 1005, 1080, 1170, 1440)
    }
}

internal fun sky(bands: IntArray, r: Float, g: Float, b: Float, stars: Float) =
    SkyLook(IntArray(5) { rgb(bands[it]) }, r, g, b, stars)

/**
 * What a role code turns into. [kind] decides how [hex] is used:
 * LIT is tinted by the ambient light then hazed toward the horizon; GLOW is drawn as is (it
 * gives off its own light); MIX blends whatever is underneath toward [hex] tinted by the
 * ambient light (smoke, rock texture), HALO the same but untinted (light from a glowing thing);
 * DERIVE takes the resolved colour of code [from] and blends it toward [hex] (or the horizon
 * colour when [hex] is [HORIZON]) by [amount].
 */
internal class Ink private constructor(val kind: Int, val hex: Int, val amount: Float, val from: Int) {
    val blends get() = kind == MIX || kind == HALO

    companion object {
        const val LIT = 0
        const val GLOW = 1
        const val MIX = 2
        const val DERIVE = 3
        const val HALO = 4
        const val HORIZON = -1

        fun lit(hex: Int) = Ink(LIT, hex, 0f, 0)
        fun glow(hex: Int) = Ink(GLOW, hex, 0f, 0)
        fun mix(hex: Int, amount: Float) = Ink(MIX, hex, amount, 0)
        fun halo(hex: Int, amount: Float) = Ink(HALO, hex, amount, 0)
        fun derive(from: Int, toward: Int, amount: Float) = Ink(DERIVE, toward, amount, from)
    }
}

/**
 * One layer: [shaper] makes the geometry, [inks] colour it (index = role code, entry 0 unused),
 * [haze] is how much LIT inks fade toward the horizon colour (distance).
 * [skyline]: counts toward the height of the scenery (where the sun rises and stars stop).
 */
internal class LayerSpec(
    val shaper: Shaper,
    val inks: Array<Ink?>,
    val haze: Float = 0f,
    val skyline: Boolean = true,
)

/** Everything that makes one biome. */
internal class SceneSpec(
    val sky: SkyCycle,
    /** Sun, moon and stars are visible (false underground). */
    val openSky: Boolean,
    /** Back to front; the ground is one of them (normally the last). */
    val layers: List<LayerSpec>,
    val ambient: AmbientKind = AmbientKind.NONE,
    /** Sun and moon leave a glitter path on layer pixels whose ink index is in this set. */
    val glitterCodes: IntArray = IntArray(0),
    /** Index into [layers] of the layer that glitters, or -1. */
    val glitterLayer: Int = -1,
)

/** Geometry generator for a layer; runs once per stage size. */
internal fun interface Shaper {
    fun carve(m: LayerMap)
}

/**
 * Role codes for one layer, over the whole world height and the width plus a margin on both
 * sides so the scenery can drift a few pixels without running out. Scene x runs from -[pad]
 * to [w] + [pad]; y is the world row. Also collects anchor points (crater, crystals, shore) for
 * the ambient effect.
 */
internal class LayerMap(val w: Int, val h: Int, val floorY: Int, val pad: Int) {
    val stride = w + 2 * pad
    private var full: ByteArray? = ByteArray(stride * h)

    /** First and last row with anything in them, after [seal]. */
    var top = 0
        private set
    var bottom = -1
        private set
    private var rows = ByteArray(0)

    val skyH get() = floorY
    val xFrom get() = -pad
    val xTo get() = w + pad

    private val anchorList = ArrayList<Int>()
    var anchors = IntArray(0)
        private set

    fun set(x: Int, y: Int, code: Int) {
        val f = full ?: return
        val mx = x + pad
        if (mx < 0 || mx >= stride || y < 0 || y >= h) return
        f[y * stride + mx] = code.toByte()
    }

    /** Sets only if nothing is there yet. */
    fun under(x: Int, y: Int, code: Int) {
        if (get(x, y) == 0) set(x, y, code)
    }

    fun get(x: Int, y: Int): Int {
        val mx = x + pad
        if (mx < 0 || mx >= stride || y < 0 || y >= h) return 0
        val f = full
        if (f != null) return f[y * stride + mx].toInt()
        if (y < top || y > bottom) return 0
        return rows[(y - top) * stride + mx].toInt()
    }

    /** Fills rows [y0] until [y1] of column [x]. */
    fun column(x: Int, y0: Int, y1: Int, code: Int) {
        for (y in maxOf(0, y0) until minOf(h, y1)) set(x, y, code)
    }

    fun anchor(x: Int, y: Int) {
        anchorList.add(x); anchorList.add(y)
    }

    /** Crops to the used rows; no more writes after this. */
    fun seal() {
        val f = full ?: return
        var t = h
        var b = -1
        for (y in 0 until h) {
            val o = y * stride
            for (i in o until o + stride) if (f[i].toInt() != 0) {
                if (y < t) t = y
                b = y
                break
            }
        }
        if (b < 0) {
            top = 0; bottom = -1
        } else {
            top = t; bottom = b
            rows = f.copyOfRange(t * stride, (b + 1) * stride)
        }
        full = null
        anchors = anchorList.toIntArray()
    }

    /** Raw access for painting: code at (map column [mx], row [y]) with [y] in top..bottom. */
    fun codeAt(mx: Int, y: Int): Int = rows[(y - top) * stride + mx].toInt()
}

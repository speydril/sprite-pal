package app.spritepal.stage

import app.spritepal.pet.SpriteInfo
import kotlin.math.max
import kotlin.math.min

/**
 * Colour profile of a sprite and the biome that suits it. Outline-dark pixels are ignored;
 * near-white and grey pixels are counted separately; every other pixel adds to a hue group,
 * weighted by its saturation (vivid colours say more about a creature than muted ones), along
 * with that group's lightness and saturation. Deterministic and allocation-light; never throws.
 */
internal object SpriteColors {

    /** Hue groups, by hue in degrees. */
    const val RED = 0 // 345..12
    const val ORANGE = 1 // 12..40
    const val YELLOW = 2 // 40..66
    const val LIME = 3 // 66..95
    const val GREEN = 4 // 95..168
    const val CYAN = 5 // 168..195
    const val BLUE = 6 // 195..238
    const val PURPLE = 7 // 238..290
    const val PINK = 8 // 290..345
    const val GROUPS = 9

    class Profile(
        /** Pixels considered (opaque and not outline-dark). */
        val body: Int,
        /** Share of [body] that is colourful (not white, not grey). */
        val colorful: Float,
        /** Share of [body] that is near-white. */
        val white: Float,
        /** Share of [body] that is grey (low saturation, not white). */
        val grey: Float,
        /** Saturation-weighted share of colour per hue group (sums to 1 when colourful > 0). */
        val share: FloatArray,
        /** Weighted mean lightness (0..1) of each group's pixels. */
        val light: FloatArray,
        /** Weighted mean saturation (0..1) of each group's pixels. */
        val sat: FloatArray,
        /** Mean lightness of all body pixels. */
        val meanLight: Float,
        /** Blue-ness of the white and grey pixels (b - r, -1..1): icy vs warm whites. */
        val coolNeutrals: Float,
    ) {
        fun top(): Int {
            var b = 0
            for (g in 1 until GROUPS) if (share[g] > share[b]) b = g
            return b
        }
    }

    fun profile(argb: IntArray): Profile {
        val w = FloatArray(GROUPS)
        val lSum = FloatArray(GROUPS)
        val sSum = FloatArray(GROUPS)
        var body = 0
        var colorful = 0
        var white = 0
        var grey = 0
        var lightAll = 0f
        var cool = 0f
        for (c in argb) {
            if (c ushr 24 < 128) continue
            val r = red(c) / 255f
            val g = green(c) / 255f
            val b = blue(c) / 255f
            val mx = max(r, max(g, b))
            val mn = min(r, min(g, b))
            if (mx < 0.2f) continue // outline and deep shadow
            body++
            val l = (mx + mn) / 2f
            lightAll += l
            val d = mx - mn
            val s = if (d <= 0f) 0f else d / (1f - kotlin.math.abs(2f * l - 1f)).coerceAtLeast(1e-4f)
            if (l > 0.86f && s < 0.5f || l > 0.93f) {
                white++
                cool += b - r
                continue
            }
            if (s < 0.16f || d < 0.09f) {
                grey++
                cool += b - r
                continue
            }
            colorful++
            var h = when (mx) {
                r -> 60f * (((g - b) / d) % 6f)
                g -> 60f * ((b - r) / d + 2f)
                else -> 60f * ((r - g) / d + 4f)
            }
            if (h < 0f) h += 360f
            val grp = when {
                h >= 345f || h < 12f -> RED
                h < 40f -> ORANGE
                h < 66f -> YELLOW
                h < 95f -> LIME
                h < 168f -> GREEN
                h < 195f -> CYAN
                h < 238f -> BLUE
                h < 290f -> PURPLE
                else -> PINK
            }
            // Area counts, vivid mid-light pixels a little more; washed-out or dark ones less.
            val wt = (0.3f + 0.7f * s) * (1f - kotlin.math.abs(l - 0.55f))
            w[grp] += wt
            lSum[grp] += wt * l
            sSum[grp] += wt * s
        }
        var total = 0f
        for (x in w) total += x
        val share = FloatArray(GROUPS) { if (total > 0f) w[it] / total else 0f }
        val light = FloatArray(GROUPS) { if (w[it] > 0f) lSum[it] / w[it] else 0f }
        val sat = FloatArray(GROUPS) { if (w[it] > 0f) sSum[it] / w[it] else 0f }
        val n = max(1, body).toFloat()
        val neutrals = white + grey
        return Profile(
            body, colorful / n, white / n, grey / n, share, light, sat, lightAll / n,
            if (neutrals > 0) cool / neutrals else 0f,
        )
    }

    fun classify(argb: IntArray, info: SpriteInfo): Biome {
        val p = profile(argb)
        if (p.body < 8) return Biome.MEADOW
        return classify(p, info.floaty)
    }

    fun classify(p: Profile, floaty: Boolean): Biome {
        val sh = p.share

        // Mostly white or grey: snow, sky or rock, unless a strong colour dominates.
        val pale = p.white > 0.3f || p.meanLight > 0.68f
        if (p.colorful < 0.3f) {
            if (pale) {
                if (floaty) return Biome.CLOUDS
                if (p.coolNeutrals > 0.02f || sh[CYAN] + sh[BLUE] > 0.4f || p.colorful < 0.18f) return Biome.SNOW
            }
            if (p.colorful < 0.18f) return Biome.MOUNTAIN
        }

        // Light, very white creatures drawn hovering: puffs and gliders, at home in the sky.
        if (floaty && p.white >= 0.35f && p.meanLight > 0.6f) return Biome.CLOUDS

        var top = p.top()
        // Greens are spread over the lime, green and (for teal) cyan groups; together they
        // outweigh a single flower or marking of another colour.
        val greens = sh[LIME] + sh[GREEN]
        if (top == CYAN && greens >= 0.2f) top = GREEN
        if (top != LIME && top != GREEN && top != CYAN && greens > sh[top] + 0.1f) {
            top = if (sh[LIME] > sh[GREEN]) LIME else GREEN
        }
        val l = p.light[top]
        val s = p.sat[top]
        // Lots of white with a cool colour: snow, or the sky for hoverers whose whites are not
        // icy. White wings on purple creatures belong in the sky. Warm and green creatures
        // with white bellies are decided by their colour below.
        if (p.white > 0.3f && l > 0.42f) {
            when (top) {
                PURPLE -> return Biome.CLOUDS
                BLUE, CYAN -> return if (floaty && p.coolNeutrals < 0.06f) Biome.CLOUDS else Biome.SNOW
            }
        }
        // Mostly grey with a faint tint: steel and stone.
        if (p.grey >= 0.3f && s < 0.4f) return if (pale && p.white > 0.25f) Biome.SNOW else Biome.MOUNTAIN
        // A dominant colour this dull reads as grey or stone (or moss, for greens).
        if (s < 0.26f && top != PURPLE && top != PINK) {
            if (top == GREEN || top == LIME) return Biome.FOREST
            return if (pale && (floaty || p.white > 0.25f)) Biome.CLOUDS else Biome.MOUNTAIN
        }
        return when (top) {
            RED, ORANGE, YELLOW -> warm(p, top, l, s)
            LIME -> if (l > 0.55f && s > 0.45f) Biome.MEADOW else Biome.FOREST
            GREEN -> when {
                l < 0.5f || s < 0.35f -> Biome.FOREST
                sh[YELLOW] + sh[LIME] > 0.25f || l > 0.62f -> Biome.MEADOW
                else -> Biome.FOREST
            }
            CYAN, BLUE -> when {
                top == CYAN && sh[GREEN] > 0.3f -> Biome.FOREST
                floaty && (l > 0.6f || p.white > 0.15f) -> Biome.CLOUDS
                p.white > 0.25f && l > 0.6f -> if (floaty) Biome.CLOUDS else Biome.SNOW
                l > 0.7f && s < 0.55f -> Biome.SNOW
                top == BLUE && l < 0.36f -> Biome.CAVE
                else -> Biome.BEACH
            }
            PURPLE -> when {
                l > 0.72f && floaty -> Biome.CLOUDS
                l > 0.7f && s > 0.4f -> Biome.BLOSSOM
                else -> Biome.CAVE
            }
            else -> if (l > 0.55f && s > 0.4f) Biome.BLOSSOM else Biome.CAVE
        }
    }

    /**
     * Reds, oranges and yellows: fire only when the colour is vivid (sprite browns are
     * saturated too, but clearly less so than flames), pink when light, otherwise sand and
     * earth, with bright clean yellows in the meadow.
     */
    private fun warm(p: Profile, top: Int, l: Float, s: Float): Biome {
        val sh = p.share
        val fiery = sh[RED] + sh[ORANGE]
        val fireSat = max(p.sat[RED], p.sat[ORANGE])
        // White-bellied or white-winged warm creatures are not flames.
        if (p.white > 0.3f) return Biome.MEADOW
        return when (top) {
            RED -> when {
                l > 0.66f -> Biome.BLOSSOM
                l < 0.34f && s < 0.55f -> Biome.CAVE
                s >= 0.6f -> Biome.VOLCANO
                else -> Biome.DESERT
            }
            ORANGE -> when {
                l > 0.74f && s > 0.6f -> Biome.BLOSSOM
                // Sprite browns are saturated too, but clearly less than flames.
                s >= 0.7f && l >= 0.4f -> Biome.VOLCANO
                s < 0.4f -> Biome.MOUNTAIN
                else -> Biome.DESERT
            }
            else -> when {
                fiery >= 0.4f && fireSat >= 0.75f && p.light[ORANGE] < 0.72f -> Biome.VOLCANO
                s > 0.62f && l > 0.5f && fiery < 0.3f -> Biome.MEADOW
                s < 0.32f -> Biome.MOUNTAIN
                else -> Biome.DESERT
            }
        }
    }
}

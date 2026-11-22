package app.spritepal.stage

/* Small ARGB helpers. Every colour the stage writes is fully opaque. */

internal const val OPAQUE = 0xFF000000.toInt()
internal const val BLACK = OPAQUE

internal fun rgb(hex: Int): Int = OPAQUE or (hex and 0xFFFFFF)

internal fun red(c: Int) = (c ushr 16) and 0xFF
internal fun green(c: Int) = (c ushr 8) and 0xFF
internal fun blue(c: Int) = c and 0xFF

internal fun pack(r: Int, g: Int, b: Int): Int =
    OPAQUE or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

internal fun lerpColor(a: Int, b: Int, t: Float): Int {
    val u = t.coerceIn(0f, 1f)
    return pack(
        (red(a) + (red(b) - red(a)) * u + 0.5f).toInt(),
        (green(a) + (green(b) - green(a)) * u + 0.5f).toInt(),
        (blue(a) + (blue(b) - blue(a)) * u + 0.5f).toInt(),
    )
}

/** Multiplies each channel by its own factor (tinting by ambient light). */
internal fun tint(c: Int, r: Float, g: Float, b: Float): Int =
    pack((red(c) * r + 0.5f).toInt(), (green(c) * g + 0.5f).toInt(), (blue(c) * b + 0.5f).toInt())

/** 4x4 ordered-dither matrix, values 0..15. */
private val BAYER4 = intArrayOf(
    0, 8, 2, 10,
    12, 4, 14, 6,
    3, 11, 1, 9,
    15, 7, 13, 5,
)

/** True when the pixel at (x, y) should take the "second" colour for a mix of [frac] (0..1). */
internal fun dither(x: Int, y: Int, frac: Float): Boolean =
    BAYER4[((y and 3) shl 2) or (x and 3)] + 0.5f < frac * 16f

/** Cheap deterministic hash, used for star placement and texture scatter. */
internal fun hash(a: Int, b: Int = 0): Int {
    var h = a * -0x61c88647 + b * 0x27d4eb2d
    h = h xor (h ushr 15)
    h *= 0x2c1b3c6d
    h = h xor (h ushr 12)
    h *= 0x297a2d39
    return h xor (h ushr 15)
}

/** [hash] mapped to 0..1. */
internal fun hashFrac(a: Int, b: Int = 0): Float = (hash(a, b) ushr 8) / 16777216f

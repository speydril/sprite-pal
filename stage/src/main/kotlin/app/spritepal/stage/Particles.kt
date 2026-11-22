package app.spritepal.stage

import app.spritepal.pet.FxKind
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Fixed-size particle pool. Struct-of-arrays so nothing is allocated after construction.
 * Particles never blend: they fade by switching to a smaller stamp and then blinking.
 */
internal class Particles(val capacity: Int = MAX_PARTICLES) {
    private val kind = IntArray(capacity)
    private val alive = BooleanArray(capacity)
    private val x0 = FloatArray(capacity)
    private val y0 = FloatArray(capacity)
    private val x = FloatArray(capacity)
    private val y = FloatArray(capacity)
    private val vx = FloatArray(capacity)
    private val vy = FloatArray(capacity)
    private val age = FloatArray(capacity)
    private val life = FloatArray(capacity)
    private val phase = FloatArray(capacity)
    private val variant = IntArray(capacity)

    /**
     * Spawned since the last update: the first update leaves it where it was born, so a
     * particle looks the same however much time the frame it appears in covers (a host that
     * skips frames passes long steps).
     */
    private val fresh = BooleanArray(capacity)

    private var rng = 0x2545F491
    private var starCounter = 0
    private var noteCounter = 0

    val liveCount: Int
        get() {
            var n = 0
            for (i in 0 until capacity) if (alive[i]) n++
            return n
        }

    /** Whether any particle is alive; allocation-free. */
    fun anyAlive(): Boolean {
        for (i in 0 until capacity) if (alive[i]) return true
        return false
    }

    fun clear() {
        alive.fill(false)
    }

    private fun nextFloat(): Float {
        var r = rng
        r = r xor (r shl 13)
        r = r xor (r ushr 17)
        r = r xor (r shl 5)
        rng = r
        return (r ushr 8) / 16777216f
    }

    /** A free slot, or the one closest to the end of its life when the pool is full. */
    private fun slot(): Int {
        var best = 0
        var bestDone = -1f
        for (i in 0 until capacity) {
            if (!alive[i]) return i
            val done = age[i] / life[i]
            if (done > bestDone) {
                bestDone = done
                best = i
            }
        }
        return best
    }

    private fun add(k: FxKind, px: Float, py: Float, lifeSec: Float, svx: Float = 0f, svy: Float = 0f, ph: Float = 0f, v: Int = 0) {
        val i = slot()
        alive[i] = true
        fresh[i] = true
        kind[i] = k.ordinal
        x0[i] = px; y0[i] = py
        x[i] = px; y[i] = py
        vx[i] = svx; vy[i] = svy
        age[i] = 0f
        life[i] = lifeSec
        phase[i] = ph
        variant[i] = v
    }

    fun spawn(k: FxKind, px: Float, py: Float) {
        when (k) {
            FxKind.HEART -> add(k, px, py, 1.8f, ph = nextFloat() * TAU)
            FxKind.ZZZ -> add(k, px, py, 2.6f, ph = nextFloat() * TAU)
            FxKind.STAR -> {
                // Consecutive stars spread around the orbit instead of stacking.
                add(k, px, py, 1.6f, ph = (starCounter++ * 2.2f) + nextFloat() * 0.4f)
            }
            FxKind.SPARK -> {
                val base = nextFloat() * TAU
                for (j in 0 until 4) {
                    val a = base + j * (TAU / 4f) + (nextFloat() - 0.5f) * 0.6f
                    val speed = 55f + nextFloat() * 25f
                    add(k, px, py, 0.5f + nextFloat() * 0.1f, cos(a) * speed, sin(a) * speed * 0.8f)
                }
            }
            FxKind.DUST -> {
                for (dir in -1..1 step 2) {
                    val speed = 26f + nextFloat() * 10f
                    add(k, px + dir * 3f, py, 0.75f, dir * speed, -4f, v = if (dir < 0) 1 else 0)
                }
            }
            FxKind.ANGER -> add(k, px + (nextFloat() - 0.5f) * 4f, py, 1.0f)
            FxKind.NOTE -> add(k, px, py, 2.2f, ph = nextFloat() * TAU, v = noteCounter++ and 3)
            FxKind.EXCLAIM -> add(k, px, py, 1.3f)
        }
    }

    fun update(dt: Float) {
        for (i in 0 until capacity) {
            if (!alive[i]) continue
            if (fresh[i]) {
                fresh[i] = false
                continue
            }
            age[i] += dt
            if (age[i] >= life[i]) {
                alive[i] = false
                continue
            }
            val t = age[i]
            when (kind[i]) {
                K_HEART -> {
                    x[i] = x0[i] + sin(t * 3.4f + phase[i]) * 2.4f
                    y[i] = y0[i] - 15f * t
                }
                K_ZZZ -> {
                    x[i] = x0[i] + 7f * t + sin(t * 2.4f + phase[i]) * 1.4f
                    y[i] = y0[i] - 9f * t
                }
                K_STAR -> {
                    val a = phase[i] + t * 5f
                    x[i] = x0[i] + cos(a) * 12f
                    y[i] = y0[i] + sin(a) * 3.5f
                }
                K_SPARK, K_DUST -> {
                    val drag = exp(-(if (kind[i] == K_SPARK) 4.5f else 4f) * dt)
                    vx[i] *= drag
                    vy[i] *= drag
                    x[i] += vx[i] * dt
                    y[i] += vy[i] * dt
                }
                K_ANGER -> {}
                K_NOTE -> {
                    x[i] = x0[i] + sin(t * 4f + phase[i]) * 3f
                    y[i] = y0[i] - 10f * t
                }
                // Pops up a few pixels, then holds still (a still particle redraws nothing new).
                K_EXCLAIM -> y[i] = y0[i] - min(t, 0.12f) * 40f
            }
        }
    }

    fun draw(out: IntArray, w: Int, h: Int) {
        for (i in 0 until capacity) {
            if (!alive[i]) continue
            val t = age[i]
            val u = t / life[i]
            val px = x[i].roundToInt()
            val py = y[i].roundToInt()
            // Fast blink (6 Hz) in the last stretch of a particle's life.
            val blinkOff = ((t * 12f).toInt() and 1) == 1
            when (kind[i]) {
                K_HEART -> {
                    if (u > 0.85f && blinkOff) continue
                    (if (u < 0.7f) Stamps.HEART_BIG else Stamps.HEART_SMALL).draw(out, w, h, px, py)
                }
                K_ZZZ -> {
                    if (u > 0.88f && blinkOff) continue
                    val st = when {
                        u < 0.3f -> Stamps.Z_SMALL
                        u < 0.6f -> Stamps.Z_MID
                        else -> Stamps.Z_BIG
                    }
                    st.draw(out, w, h, px, py)
                }
                K_STAR -> {
                    if (u > 0.85f && blinkOff) continue
                    // Big while passing in front (lower half of the orbit), small behind.
                    val front = sin(phase[i] + t * 5f) > 0f
                    (if (front) Stamps.STAR_BIG else Stamps.STAR_SMALL).draw(out, w, h, px, py)
                }
                K_SPARK -> {
                    val st = when {
                        u < 0.35f -> Stamps.SPARK_BIG
                        u < 0.7f -> Stamps.SPARK_MID
                        else -> Stamps.SPARK_DOT
                    }
                    st.draw(out, w, h, px, py)
                }
                K_DUST -> {
                    val st = when {
                        u < 0.15f -> Stamps.DUST_SMALL
                        u < 0.45f -> Stamps.DUST_BIG
                        u < 0.75f -> Stamps.DUST_MID
                        else -> Stamps.DUST_SMALL
                    }
                    // Anchored on its bottom row so the puff sits on the floor.
                    st.draw(out, w, h, px, py - st.height / 2, mirror = variant[i] == 1)
                }
                K_ANGER -> {
                    val st = when {
                        u < 0.08f -> Stamps.ANGER_SMALL
                        u > 0.85f -> if (blinkOff) null else Stamps.ANGER_SMALL
                        // Throbs like a vein.
                        ((t * 5f).toInt() and 1) == 0 -> Stamps.ANGER_BIG
                        else -> Stamps.ANGER_SMALL
                    }
                    st?.draw(out, w, h, px, py)
                }
                K_NOTE -> {
                    if (u > 0.85f && blinkOff) continue
                    Stamps.NOTES[variant[i]].draw(out, w, h, px, py)
                }
                K_EXCLAIM -> {
                    if (u > 0.8f && blinkOff) continue
                    (if (t < 0.06f) Stamps.EXCLAIM_SMALL else Stamps.EXCLAIM_BIG).draw(out, w, h, px, py)
                }
            }
        }
    }

    /** Bounding box of every live particle as drawn, for tests: [left, top, right, bottom). */
    internal fun forEachLive(block: (kind: Int, x: Int, y: Int) -> Unit) {
        for (i in 0 until capacity) if (alive[i]) block(kind[i], x[i].roundToInt(), y[i].roundToInt())
    }

    companion object {
        const val MAX_PARTICLES = 48
        private const val TAU = 6.2831855f
        private val K_HEART = FxKind.HEART.ordinal
        private val K_ZZZ = FxKind.ZZZ.ordinal
        private val K_STAR = FxKind.STAR.ordinal
        private val K_SPARK = FxKind.SPARK.ordinal
        private val K_DUST = FxKind.DUST.ordinal
        private val K_ANGER = FxKind.ANGER.ordinal
        private val K_NOTE = FxKind.NOTE.ordinal
        private val K_EXCLAIM = FxKind.EXCLAIM.ordinal
    }
}

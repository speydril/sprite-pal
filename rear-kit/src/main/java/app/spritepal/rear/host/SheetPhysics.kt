package app.spritepal.rear.host

import app.spritepal.rear.SheetEdge
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/*
 * The motion of sheets and the peek card. Pure (no Android types), so every rule is tested on the
 * JVM: a damped spring, a velocity estimate from touch samples, the finger-to-progress mapping of
 * a drag (with a rubber band past fully open) and where a released sheet settles.
 */

/**
 * A damped spring moving [position] toward [target], stepped with whatever frame time comes.
 * [stiffness] in 1/s² (how quick), [dampingRatio] 1 = no overshoot, below 1 a little.
 */
internal class Spring(var stiffness: Float = STIFFNESS, var dampingRatio: Float = 1f) {
    var position = 0f
    var velocity = 0f
    var target = 0f

    /** At its target and still. */
    val atRest: Boolean get() = abs(position - target) < REST_DISTANCE && abs(velocity) < REST_VELOCITY

    /** Starts from [from] moving at [velocity] (units per second) toward [to]. */
    fun start(from: Float, to: Float, velocity: Float) {
        position = from
        target = to
        this.velocity = velocity
    }

    /** Advances [dtSec] (clamped to a sane frame) and returns true once at rest (then snapped). */
    fun step(dtSec: Float): Boolean {
        var left = dtSec.coerceIn(0f, MAX_FRAME_SEC)
        val omega = sqrt(stiffness)
        val damping = 2f * dampingRatio * omega
        while (left > 0f) {
            val h = min(left, SUBSTEP_SEC)
            val accel = -stiffness * (position - target) - damping * velocity
            velocity += accel * h // semi-implicit Euler: stable at these steps
            position += velocity * h
            left -= h
        }
        if (atRest) {
            position = target
            velocity = 0f
            return true
        }
        return false
    }

    companion object {
        const val STIFFNESS = 420f
        const val REST_DISTANCE = 0.0015f
        const val REST_VELOCITY = 0.02f
        private const val SUBSTEP_SEC = 0.004f
        private const val MAX_FRAME_SEC = 0.064f
    }
}

/** Velocity of the finger along one axis from its recent samples (least squares over [WINDOW_MS]). */
internal class VelocityEstimator {
    private val t = LongArray(CAPACITY)
    private val v = FloatArray(CAPACITY)
    private var count = 0
    private var head = 0

    fun clear() {
        count = 0
        head = 0
    }

    fun add(timeMs: Long, value: Float) {
        t[head] = timeMs
        v[head] = value
        head = (head + 1) % CAPACITY
        if (count < CAPACITY) count++
    }

    /**
     * Units per second over the last [WINDOW_MS] before the newest sample; 0 with fewer than two.
     * When only the newest falls in that window (the app stalled a moment and the finger's
     * samples came late), the step from the one before counts, if it is under [MAX_GAP_MS].
     */
    fun perSecond(): Float {
        if (count < 2) return 0f
        val newest = t[(head - 1 + CAPACITY) % CAPACITY]
        val previous = t[(head - 2 + CAPACITY) % CAPACITY]
        if (newest - previous > WINDOW_MS) {
            val gap = newest - previous
            if (gap > MAX_GAP_MS) return 0f
            return (v[(head - 1 + CAPACITY) % CAPACITY] - v[(head - 2 + CAPACITY) % CAPACITY]) * 1000f / gap
        }
        var n = 0
        var st = 0.0
        var sv = 0.0
        var stt = 0.0
        var stv = 0.0
        for (i in 0 until count) {
            val k = (head - 1 - i + CAPACITY) % CAPACITY
            val age = newest - t[k]
            if (age > WINDOW_MS) break
            val x = -age / 1000.0
            n++
            st += x
            sv += v[k]
            stt += x * x
            stv += x * v[k]
        }
        if (n < 2) return 0f
        val den = n * stt - st * st
        if (den <= 1e-9) return 0f
        return ((n * stv - st * sv) / den).toFloat()
    }

    private companion object {
        const val CAPACITY = 20
        const val WINDOW_MS = 100L
        const val MAX_GAP_MS = 250L
    }
}

/**
 * Maps the finger to a sheet's progress (0 closed, 1 open) while it is dragged: one pixel of
 * finger is one pixel of sheet over its [travelPx], counted from [anchorY] where it was at
 * [startProgress]. Past fully open it gives way less and less ([rubberPx] at most), so a pull
 * too far feels held back rather than stopping dead.
 */
internal class SheetDrag(
    private val edge: SheetEdge,
    travelPx: Float,
    private val startProgress: Float,
    private val anchorY: Float,
    private val rubberPx: Float,
) {
    private val travel = max(1f, travelPx)

    /** The progress with the finger at [y]; above 1 within the rubber band. */
    fun progressAt(y: Float): Float {
        val sign = if (edge == SheetEdge.TOP) 1f else -1f
        val raw = startProgress + sign * (y - anchorY) / travel
        if (raw <= 1f) return raw.coerceAtLeast(0f)
        val over = (raw - 1f) * travel
        return 1f + rubberPx * (1f - exp(-over / max(1f, rubberPx))) / travel
    }

    /** [velocityY] (px/s on screen) as progress per second, positive toward open. */
    fun progressVelocity(velocityY: Float): Float = (if (edge == SheetEdge.TOP) velocityY else -velocityY) / travel
}

/** Where a released sheet comes to rest. */
internal object SheetSettle {
    /** A release faster than this (in display px per second) goes its way whatever the position. */
    const val FLING_DP_PER_SEC = 450f
    /** A slower release goes where it would coast to in this long. */
    const val PROJECTION_SEC = 0.12f

    /**
     * True when the sheet should open: flung toward open, or not flung away and projected past
     * half way. [velocity] is progress per second toward open; [travelPx] the full travel.
     */
    fun opens(progress: Float, velocity: Float, travelPx: Float, density: Float): Boolean {
        val fling = FLING_DP_PER_SEC * density / max(1f, travelPx)
        return when {
            velocity >= fling -> true
            velocity <= -fling -> false
            else -> progress + velocity * PROJECTION_SEC >= 0.5f
        }
    }
}

/**
 * When the peek card goes away: [durationMs] after it shows; a new arrival starts the time again;
 * a finger on it holds it; after the finger lifts it stays at least [AFTER_TOUCH_MS] more.
 */
internal class PeekTimer {
    private var expiresAt: Long? = null
    private var remainingWhenHeld = 0L
    var held = false
        private set

    /** It shows, or shows again, from [nowMs]. */
    fun start(nowMs: Long, durationMs: Long) {
        if (held) remainingWhenHeld = durationMs else expiresAt = nowMs + durationMs
    }

    fun hold(nowMs: Long) {
        if (held) return
        held = true
        remainingWhenHeld = max(0L, (expiresAt ?: nowMs) - nowMs)
        expiresAt = null
    }

    fun release(nowMs: Long) {
        if (!held) return
        held = false
        expiresAt = nowMs + max(remainingWhenHeld, AFTER_TOUCH_MS)
    }

    fun clear() {
        expiresAt = null
        held = false
    }

    /** When it should go, or null while held or not showing. */
    fun dueAt(): Long? = expiresAt

    companion object {
        const val AFTER_TOUCH_MS = 1_500L
    }
}

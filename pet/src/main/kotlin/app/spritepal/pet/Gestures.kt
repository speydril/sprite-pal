package app.spritepal.pet

import kotlin.math.hypot

/** Every gesture threshold in one place. Times in ms, distances in world px. */
object GestureTuning {
    /** A tap must end before this long after the down. */
    const val TAP_MAX_MS = 250L
    /** A press on the pet held this long (within [SLOP_PX]) becomes a grab. */
    const val HOLD_MS = 250L
    /** Travel from the down point below which the finger counts as still. */
    const val SLOP_PX = 6f
    /** Minimum time between two stroke events. */
    const val STROKE_INTERVAL_MS = 80L
    /** Release velocity is measured over roughly this much of the most recent movement. */
    const val VELOCITY_WINDOW_MS = 100L
}

/**
 * One-finger gesture state machine. A press starts PENDING and resolves to exactly one of:
 * a tap (on up), a grab (hold on the pet), a stroke (moving over the pet early) or nothing.
 */
internal class TouchGestureReader : GestureReader {
    private enum class Mode { NONE, PENDING, STROKING, GRABBED, IGNORED }

    private var mode = Mode.NONE
    private var downTime = 0L
    private var downX = 0f
    private var downY = 0f
    private var downOnPet = false
    private var maxTravel = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var lastStrokeTime = Long.MIN_VALUE
    private val samples = MotionSamples()

    override fun onDown(timeMs: Long, x: Float, y: Float, petBox: Box): List<PetEvent> {
        if (mode != Mode.NONE) return emptyList() // a second finger: ignored
        mode = Mode.PENDING
        downTime = timeMs
        downX = x
        downY = y
        downOnPet = petBox.contains(x, y)
        maxTravel = 0f
        lastX = x
        lastY = y
        lastStrokeTime = Long.MIN_VALUE
        samples.clear()
        samples.add(timeMs, x, y)
        return emptyList()
    }

    override fun onMove(timeMs: Long, x: Float, y: Float, petBox: Box): List<PetEvent> {
        if (mode == Mode.NONE) return emptyList()
        val out = ArrayList<PetEvent>(2)
        // A hold that ripened before this move counts even if onFrame was not called in time.
        holdToGrab(timeMs)?.let(out::add)
        track(timeMs, x, y)
        if (mode == Mode.PENDING && maxTravel >= GestureTuning.SLOP_PX) {
            mode = if (downOnPet) Mode.STROKING else Mode.IGNORED
        }
        when (mode) {
            Mode.GRABBED -> out += PetEvent.Carry(x, y)
            Mode.STROKING -> if (petBox.contains(x, y) &&
                (lastStrokeTime == Long.MIN_VALUE || timeMs - lastStrokeTime >= GestureTuning.STROKE_INTERVAL_MS)
            ) {
                lastStrokeTime = timeMs
                out += PetEvent.Stroke(x, y)
            }
            else -> Unit
        }
        return out
    }

    override fun onUp(timeMs: Long, x: Float, y: Float): List<PetEvent> {
        if (mode == Mode.NONE) return emptyList()
        val out = ArrayList<PetEvent>(2)
        holdToGrab(timeMs)?.let(out::add)
        track(timeMs, x, y)
        when (mode) {
            Mode.GRABBED -> {
                samples.measureVelocity(GestureTuning.VELOCITY_WINDOW_MS)
                out += PetEvent.Release(samples.vx, samples.vy)
            }
            Mode.PENDING -> if (timeMs - downTime < GestureTuning.TAP_MAX_MS && maxTravel < GestureTuning.SLOP_PX) {
                out += PetEvent.Tap(downX, downY, downOnPet)
            }
            else -> Unit
        }
        mode = Mode.NONE
        return out
    }

    override fun onCancel(): List<PetEvent> {
        val wasGrabbed = mode == Mode.GRABBED
        mode = Mode.NONE
        return if (wasGrabbed) listOf(PetEvent.Release(0f, 0f)) else emptyList()
    }

    override fun onFrame(timeMs: Long): List<PetEvent> = holdToGrab(timeMs)?.let { listOf(it) } ?: emptyList()

    private fun holdToGrab(timeMs: Long): PetEvent? {
        if (mode != Mode.PENDING || !downOnPet) return null
        if (maxTravel >= GestureTuning.SLOP_PX || timeMs - downTime < GestureTuning.HOLD_MS) return null
        mode = Mode.GRABBED
        return PetEvent.Grab(lastX, lastY)
    }

    private fun track(timeMs: Long, x: Float, y: Float) {
        lastX = x
        lastY = y
        val d = hypot(x - downX, y - downY)
        if (d > maxTravel) maxTravel = d
        samples.add(timeMs, x, y)
    }
}

/** Fixed-size ring of recent finger positions, for the release velocity. Allocation-free. */
private class MotionSamples {
    private val t = LongArray(CAPACITY)
    private val xs = FloatArray(CAPACITY)
    private val ys = FloatArray(CAPACITY)
    private var count = 0
    private var head = 0 // index of the next write

    fun clear() {
        count = 0
        head = 0
    }

    fun add(timeMs: Long, x: Float, y: Float) {
        t[head] = timeMs
        xs[head] = x
        ys[head] = y
        head = (head + 1) % CAPACITY
        if (count < CAPACITY) count++
    }

    /**
     * Sets [vx]/[vy] to the velocity in px/s between the newest sample and the oldest one at most [windowMs] older.
     * Zero if the finger had not moved inside the window (for example it stopped, then lifted).
     */
    var vx = 0f
        private set
    var vy = 0f
        private set

    fun measureVelocity(windowMs: Long) {
        vx = 0f
        vy = 0f
        if (count == 0) return
        val newest = (head - 1 + CAPACITY) % CAPACITY
        var oldest = newest
        for (k in 1 until count) {
            val i = (newest - k + CAPACITY) % CAPACITY
            if (t[newest] - t[i] > windowMs) break
            oldest = i
        }
        val dt = t[newest] - t[oldest]
        if (dt <= 0L) return
        val s = 1000f / dt
        vx = (xs[newest] - xs[oldest]) * s
        vy = (ys[newest] - ys[oldest]) * s
    }

    private companion object {
        const val CAPACITY = 32
    }
}

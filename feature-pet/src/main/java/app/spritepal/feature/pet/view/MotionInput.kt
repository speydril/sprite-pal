package app.spritepal.feature.pet.view

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Detects a deliberate shake from raw accelerometer samples (m/s^2, gravity included):
 * [SPIKES] separate jolts of | |a| - g | > [THRESHOLD] within [WINDOW_MS], then a [COOLDOWN_MS]
 * pause. A jolt is counted once when the excess first rises above the threshold, so one long
 * jerk spanning several samples does not count as several. Pure.
 */
class ShakeDetector {
    private val spikeTimes = LongArray(SPIKES)
    private var spikeCount = 0
    private var above = false
    private var cooldownUntil = Long.MIN_VALUE

    /** Feed one sample; true when this sample completes a shake. */
    fun onSample(timeMs: Long, ax: Float, ay: Float, az: Float): Boolean {
        val excess = abs(sqrt(ax * ax + ay * ay + az * az) - GRAVITY)
        val isAbove = excess > THRESHOLD
        val rising = isAbove && !above
        above = isAbove
        if (timeMs < cooldownUntil || !rising) return false

        // Keep only spikes still inside the window, then add this one.
        var kept = 0
        for (i in 0 until spikeCount) {
            if (timeMs - spikeTimes[i] <= WINDOW_MS) spikeTimes[kept++] = spikeTimes[i]
        }
        spikeCount = kept
        spikeTimes[spikeCount++] = timeMs
        if (spikeCount >= SPIKES) {
            spikeCount = 0
            cooldownUntil = timeMs + COOLDOWN_MS
            return true
        }
        return false
    }

    fun reset() {
        spikeCount = 0
        above = false
        cooldownUntil = Long.MIN_VALUE
    }

    companion object {
        const val GRAVITY = 9.81f
        const val THRESHOLD = 12f
        const val WINDOW_MS = 600L
        const val SPIKES = 3
        const val COOLDOWN_MS = 2000L
    }
}

/**
 * Turns gravity readings (phone-front axes, m/s^2) into the pet's [tiltX] and [faceDown].
 *
 * Front preview: tilt = -ax/g, never face down. Rear screen: it is seen from behind, so the x
 * axis is mirrored (tilt = +ax/g), and "face down" means the phone lies on its back (az > 8.5),
 * which puts the rear screen against the table. Tilt is smoothed a little (by time when the
 * readings carry timestamps). Pure.
 */
class TiltFilter(var rearFacing: Boolean = false) {
    var tiltX = 0f
        private set
    var faceDown = false
        private set
    private var primed = false
    private var lastNanos = 0L

    /**
     * Feed one reading. With [timeNanos] (the sensor event's timestamp) the smoothing is by
     * elapsed time, so it feels the same at any sensor rate; without it, per sample.
     */
    fun onGravity(ax: Float, @Suppress("UNUSED_PARAMETER") ay: Float, az: Float, timeNanos: Long = 0L) {
        val target = targetTilt(ax, rearFacing)
        val timed = lastNanos != 0L && timeNanos != 0L
        tiltX = if (primed) tiltX + (target - tiltX) * smoothing(timeNanos - lastNanos, timed) else target
        primed = true
        lastNanos = timeNanos
        faceDown = isFaceDown(az, rearFacing)
    }

    fun reset() {
        tiltX = 0f
        faceDown = false
        primed = false
        lastNanos = 0L
    }

    companion object {
        /** Share of the gap to the new reading closed per sample when no timestamps are given. */
        const val SMOOTHING = 0.3f
        /** Time constant of the smoothing: closes 30% of the gap per 1/15 s, as SMOOTHING did at 15 Hz. */
        const val SMOOTHING_TAU_SEC = 0.187f

        /** Share of the gap closed after [elapsedNanos]; [SMOOTHING] when that is unknown. */
        fun smoothing(elapsedNanos: Long, known: Boolean): Float {
            if (!known || elapsedNanos <= 0L) return SMOOTHING
            return (1.0 - exp(-(elapsedNanos / 1e9) / SMOOTHING_TAU_SEC)).toFloat()
        }

        const val FACE_DOWN_Z = 8.5f

        fun targetTilt(ax: Float, rear: Boolean): Float =
            ((if (rear) ax else -ax) / ShakeDetector.GRAVITY).coerceIn(-1f, 1f)

        fun isFaceDown(az: Float, rear: Boolean): Boolean = rear && az > FACE_DOWN_Z
    }
}

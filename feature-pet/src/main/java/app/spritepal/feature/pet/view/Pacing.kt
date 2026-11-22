package app.spritepal.feature.pet.view

import android.view.Display
import app.spritepal.pet.Activity
import app.spritepal.pet.PetFrame
import kotlin.math.max
import kotlin.math.min

/*
 * Pure decision logic for PetView's frame loop, kept out of the view so it can be unit-tested.
 *
 * The loop has two layers:
 *  - the simulation is stepped at a paced rate ([PaceGovernor]: 30 fps while something moves or
 *    a finger is down, 10 fps while the creature only stands, sits, breathes or sleeps);
 *  - a stepped frame is only drawn when it would differ from the one on screen ([FrameSkipper]
 *    and Stage.wouldChange); the time of skipped frames is handed to the next drawn one.
 * Between steps the loop sleeps until the next one is due ([FramePacer.delayMillis]) instead of
 * waking on every vsync (120 per second on the rear panel).
 */

/** Frame timing arithmetic. All times in the System.nanoTime base, like Choreographer's. */
object FramePacer {
    const val ACTIVE_FPS = 30
    const val RESTING_FPS = 10
    /** Callers of PetSim.step clamp to this (see its contract). */
    const val MAX_DT_SEC = 0.1f
    /** Step slightly early rather than miss a whole vsync because of jitter. */
    const val SLACK_NANOS = 4_000_000L

    val ACTIVE_INTERVAL_NANOS = 1_000_000_000L / ACTIVE_FPS
    val RESTING_INTERVAL_NANOS = 1_000_000_000L / RESTING_FPS

    fun isDue(sinceLastNanos: Long, intervalNanos: Long): Boolean = sinceLastNanos >= intervalNanos - SLACK_NANOS

    fun dtSec(sinceLastNanos: Long): Float = (sinceLastNanos / 1e9f).coerceIn(0f, MAX_DT_SEC)

    /**
     * How long to wait before asking for the vsync callback that should run the next step, given
     * the frame time of the last step. Choreographer runs a delayed callback on the first vsync
     * after the delay, so aiming [SLACK_NANOS] early lands on the vsync at the interval.
     */
    fun delayMillis(lastStepNanos: Long, intervalNanos: Long, nowNanos: Long): Long =
        max(0L, (lastStepNanos + intervalNanos - SLACK_NANOS - nowNanos) / 1_000_000L)
}

/**
 * Chooses the simulation rate. Full rate while anything is going on, and for [holdSec] after it
 * stopped (so particles finish smoothly and a follow-up act starts at full rate); the resting
 * rate once the creature has stood still in a calm activity for that long.
 *
 * "Going on" means: a finger is down, an event was [kick]ed in (touch, shake, charger), the feet
 * moved, the activity is not a calm one, or the simulation spawned particles.
 */
class PaceGovernor(private val holdSec: Float = HOLD_SEC) {
    private var activeFor = holdSec
    private var lastX = Float.NaN
    private var lastY = Float.NaN

    val active: Boolean get() = activeFor > 0f

    val intervalNanos: Long
        get() = if (active) FramePacer.ACTIVE_INTERVAL_NANOS else FramePacer.RESTING_INTERVAL_NANOS

    /** Something happened that wants full rate right now. */
    fun kick() {
        activeFor = holdSec
    }

    /** After each simulation step. [frame] is null when there is no creature to watch. */
    fun onStep(dtSec: Float, frame: PetFrame?, fxSpawned: Boolean, fingerDown: Boolean) {
        // A sleeper's Zzz is spawned every couple of seconds for as long as it sleeps. Counting
        // that as "something is going on" kept the loop at full rate all night: measured on the
        // phone as 30 drawn frames a second and 10% of a core for a sleeping creature.
        // Likewise a note hummed to music while standing about. Particles spawned in a calm
        // activity are ambient: drawn as they drift, but no reason to step at full rate.
        val calm = frame != null && frame.activity in CALM
        var busy = fingerDown || (fxSpawned && !calm)
        if (frame != null) {
            if (frame.footX != lastX || frame.footY != lastY || frame.activity !in CALM) busy = true
            lastX = frame.footX
            lastY = frame.footY
        }
        activeFor = if (busy) holdSec else max(0f, activeFor - dtSec)
    }

    companion object {
        const val HOLD_SEC = 2f

        /** Activities whose only motion is breathing (a row every 0.6 s or slower). */
        val CALM = setOf(Activity.IDLE, Activity.LOOKING, Activity.SITTING, Activity.TURNED_AWAY, Activity.SLEEPING)
    }
}

/**
 * Remembers whether the next stepped frame must be drawn whatever the stage says (something
 * outside the simulation changed: size, style, sprite, touch), and how much stage time the
 * skipped frames add up to.
 */
class FrameSkipper {
    var forced = true
        private set
    private var carriedSec = 0f

    fun force() {
        forced = true
    }

    /** The dt to give the stage if this step is drawn: this step plus all skipped ones. */
    fun renderDt(stepDtSec: Float): Float = min(carriedSec + stepDtSec, MAX_CARRY_SEC)

    /**
     * Whether a frame that WOULD change may wait: while the creature sleeps and nothing else is
     * going on, the only motion is a drifting Zzz, and drawing that [SLEEP_DRAWS_PER_SEC] times
     * a second ([DIMMED_SLEEP_DRAWS_PER_SEC] on a dimmed screen) instead of ten is what keeps an
     * always-on screen cheap: asleep is the state the creature spends most of its day in.
     */
    fun mayDefer(stepDtSec: Float, asleep: Boolean, resting: Boolean, dimmed: Boolean): Boolean {
        if (forced || !asleep || !resting) return false
        val minGap = 1f / if (dimmed) DIMMED_SLEEP_DRAWS_PER_SEC else SLEEP_DRAWS_PER_SEC
        return carriedSec + stepDtSec < minGap - GAP_SLACK_SEC
    }

    fun onRendered() {
        forced = false
        carriedSec = 0f
    }

    fun onSkipped(stepDtSec: Float) {
        carriedSec = min(carriedSec + stepDtSec, MAX_CARRY_SEC)
    }

    companion object {
        /** Stage clamps its dt to 1 s; carrying more would be thrown away anyway. */
        const val MAX_CARRY_SEC = 1f
        const val SLEEP_DRAWS_PER_SEC = 3f
        const val DIMMED_SLEEP_DRAWS_PER_SEC = 1.5f
        /** Steps arrive every 100 ms give or take; do not miss a slot by a millisecond. */
        const val GAP_SLACK_SEC = 0.04f
    }
}

/** Which motion sensors PetView listens to. */
object SensorPolicy {
    /**
     * Sensors run while the view runs, except while the pet sleeps on a dimmed screen: then
     * nobody is looking, a shake would only wake it, and the first touch (which undims) turns
     * them back on. The face-down reading is kept as it was, so a pet asleep because the phone
     * lies on its screen stays asleep rather than waking and dozing off again.
     */
    fun wanted(running: Boolean, asleep: Boolean, dimmed: Boolean): Boolean = running && !(asleep && dimmed)

    /** Gravity drives tilt only, which changes slowly: 5 Hz (SENSOR_DELAY_NORMAL) is plenty. */
    const val GRAVITY_PERIOD_US = 200_000

    /** The shake detector needs separate samples between jolts: ~15 Hz (SENSOR_DELAY_UI). */
    const val ACCEL_PERIOD_US = 66_667

    /** Accelerometer samples may be batched this long; shake detection uses their timestamps. */
    const val ACCEL_MAX_LATENCY_US = 100_000
}

/**
 * Whether a display in [state] is worth drawing on. Only a display that is off is not: doze
 * and the suspend states still show (or may resume showing) what was drawn last.
 */
fun displayShowsContent(state: Int?): Boolean = state != Display.STATE_OFF

/**
 * Whether the wall clock should be read again: never read yet ([lastMs] = Long.MIN_VALUE), or
 * [everyMs] since it was. (A plain `now - last` overflows on the first call; it did, and the
 * clock was never read: the sky stayed at noon and the night never came.)
 */
fun clockDue(nowMs: Long, lastMs: Long, everyMs: Long): Boolean = lastMs == Long.MIN_VALUE || nowMs - lastMs >= everyMs

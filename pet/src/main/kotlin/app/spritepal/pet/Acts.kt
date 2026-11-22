package app.spritepal.pet

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin

/**
 * One thing the pet is doing. Each tick it writes position and pose into [Pet] and says whether
 * it is finished. [PetSimImpl] decides what replaces it.
 */
internal abstract class Act(val activity: Activity) {
    protected var elapsed = 0f
        private set
    private var started = false

    /** Self-chosen and unimportant: sleep, tilt and burn-in care may replace it. */
    open val calm: Boolean get() = false

    /** Taps, strokes and the charger may replace it with a reaction. */
    open val reactive: Boolean get() = calm

    fun tick(p: Pet, env: Env, dt: Float): Boolean {
        if (!started) {
            started = true
            start(p)
        }
        elapsed += dt
        return update(p, env, dt)
    }

    protected open fun start(p: Pet) {}

    /** Returns true when finished. */
    protected abstract fun update(p: Pet, env: Env, dt: Float): Boolean

    /** What follows when this finishes; null lets the scheduler choose. */
    open fun next(p: Pet): Act? = null
}

/** Pose of a hop at progress [q] in 0..1: crouch, flight, landing squash. Returns horizontal progress. */
internal fun hopShape(p: Pet, q: Float, height: Float): Float {
    val crouchEnd = PetTuning.HOP_CROUCH_FRACTION
    val landStart = 1f - PetTuning.HOP_LAND_FRACTION
    return when {
        q < crouchEnd -> {
            squash(p, sin(PI.toFloat() * q / crouchEnd))
            p.y = p.floor
            0f
        }
        q < landStart -> {
            val a = (q - crouchEnd) / (landStart - crouchEnd)
            p.y = p.floor - height * sin(PI.toFloat() * a)
            p.scaleX = PetTuning.HOP_STRETCH_X
            p.scaleY = PetTuning.HOP_STRETCH_Y
            a
        }
        else -> {
            squash(p, sin(PI.toFloat() * ((q - landStart) / (1f - landStart)).coerceAtMost(1f)))
            p.y = p.floor
            1f
        }
    }
}

private fun squash(p: Pet, k: Float) {
    p.scaleX = 1f + (PetTuning.HOP_SQUASH_X - 1f) * k
    p.scaleY = 1f - (1f - PetTuning.HOP_SQUASH_Y) * k
}

// ------------------------------------------------------------------ autonomous

internal class IdleAct(private val duration: Float) : Act(Activity.IDLE) {
    override val calm get() = true
    override fun update(p: Pet, env: Env, dt: Float): Boolean {
        p.y = p.floor
        p.breathe(dt, PetTuning.IDLE_BREATH_SEC)
        return elapsed >= duration
    }
}

internal class LookAct(private val duration: Float) : Act(Activity.LOOKING) {
    override val calm get() = true
    override fun start(p: Pet) {
        p.facingRight = !p.facingRight
    }

    override fun update(p: Pet, env: Env, dt: Float): Boolean {
        p.y = p.floor
        p.breathe(dt, PetTuning.IDLE_BREATH_SEC)
        return elapsed >= duration
    }
}

internal class SitAct(private val duration: Float) : Act(Activity.SITTING) {
    override val calm get() = true
    override fun update(p: Pet, env: Env, dt: Float): Boolean {
        p.y = p.floor
        p.scaleY = PetTuning.SIT_SCALE_Y
        p.breathe(dt, PetTuning.SIT_BREATH_SEC)
        return elapsed >= duration
    }
}

internal class TurnAwayAct(private val duration: Float) : Act(Activity.TURNED_AWAY) {
    override val calm get() = true
    override fun update(p: Pet, env: Env, dt: Float): Boolean {
        p.y = p.floor
        p.showBack = p.back != null
        p.breathe(dt, PetTuning.IDLE_BREATH_SEC)
        return elapsed >= duration || p.back == null
    }
}

/** Goes to [target] by small hops, or glides with a bob if the creature is floaty. */
internal class WalkAct(private var target: Float) : Act(Activity.WALKING) {
    override val calm get() = true

    private var dir = 0f
    private var hopT = 0f
    private var hopFrom = 0f
    private var hopTo = 0f
    private var hopHeight = 0f
    private var resting = false
    private var bobPhase = 0f
    private var glideEnd = Float.NaN

    override fun start(p: Pet) {
        target = p.clampX(target)
        dir = sign(target - p.x)
        p.face(dir)
        if (!p.front.floaty) planHop(p)
    }

    override fun update(p: Pet, env: Env, dt: Float): Boolean {
        if (dir == 0f) {
            p.y = p.floor
            return true
        }
        p.face(dir)
        return if (p.front.floaty) glide(p, dt) else hop(p, dt)
    }

    private fun planHop(p: Pet) {
        val step = min(p.rng.range(PetTuning.HOP_STEP_MIN_PX, PetTuning.HOP_STEP_MAX_PX), abs(target - p.x))
        hopFrom = p.x
        hopTo = p.x + dir * step
        hopHeight = p.rng.range(PetTuning.HOP_HEIGHT_MIN_PX, PetTuning.HOP_HEIGHT_MAX_PX)
        hopT = 0f
        resting = false
    }

    private fun hop(p: Pet, dt: Float): Boolean {
        if (resting) {
            p.y = p.floor
            hopT += dt
            if (hopT < PetTuning.HOP_REST_SEC) return false
            if (abs(target - p.x) < 0.01f) return true
            planHop(p)
            return false
        }
        hopT += dt
        val q = min(hopT / PetTuning.HOP_SEC, 1f)
        p.x = hopFrom + (hopTo - hopFrom) * hopShape(p, q, hopHeight)
        if (q >= 1f) {
            p.x = hopTo
            resting = true
            hopT = 0f
        }
        return false
    }

    /** Glides at constant speed; after arriving it finishes the current bob so it settles softly. */
    private fun glide(p: Pet, dt: Float): Boolean {
        bobPhase += dt / PetTuning.GLIDE_BOB_SEC
        if (glideEnd.isNaN()) {
            val stepPx = PetTuning.GLIDE_SPEED * dt
            if (abs(target - p.x) <= stepPx) {
                p.x = target
                glideEnd = ceil(bobPhase)
            } else {
                p.x += dir * stepPx
            }
        }
        if (!glideEnd.isNaN() && bobPhase >= glideEnd) {
            p.y = p.floor
            return true
        }
        p.y = p.floor - PetTuning.GLIDE_BOB_PX * (1f - cos(2f * PI.toFloat() * bobPhase)) / 2f
        return false
    }
}

/** Asleep: squashed, slow breathing, ZZZs, and a small shuffle now and then (OLED care). */
internal class SleepAct : Act(Activity.SLEEPING) {
    private var nextZzz = PetTuning.ZZZ_FIRST_SEC
    private var nextShuffle = PetTuning.SHUFFLE_EVERY_SEC
    private var shuffleFrom = 0f
    private var shuffleTo = 0f
    private var shuffleT = -1f
    /** Time into a stir, or negative when not stirring. */
    private var stirT = -1f

    /** Something disturbed it without waking it: it turns over in its sleep. */
    fun stir() {
        if (stirT < 0f) stirT = 0f
    }

    override fun update(p: Pet, env: Env, dt: Float): Boolean {
        p.y = p.floor
        p.scaleY = PetTuning.SLEEP_SCALE_Y
        p.breathe(dt, PetTuning.SLEEP_BREATH_SEC)
        if (stirT >= 0f) {
            val before = stirT
            stirT += dt
            val half = PetTuning.STIR_SEC / 2f
            // Turns over halfway through, squashed a little more for the moment.
            if (before < half && stirT >= half) p.facingRight = !p.facingRight
            if (stirT < PetTuning.STIR_SEC) p.scaleY = PetTuning.STIR_SCALE_Y else stirT = -1f
        }
        if (elapsed >= nextZzz) {
            nextZzz += PetTuning.ZZZ_EVERY_SEC
            p.emitAtHead(FxKind.ZZZ, p.facing * p.boxW * 0.3f, 2f)
        }
        if (elapsed >= nextShuffle) {
            nextShuffle += PetTuning.SHUFFLE_EVERY_SEC
            val d = p.rng.range(PetTuning.SHUFFLE_MIN_PX, PetTuning.SHUFFLE_MAX_PX)
            val towardRight = if (p.x + d > p.maxX) false else if (p.x - d < p.minX) true else p.rng.chance(0.5f)
            shuffleFrom = p.x
            shuffleTo = p.clampX(if (towardRight) p.x + d else p.x - d)
            shuffleT = 0f
        }
        if (shuffleT >= 0f) {
            shuffleT += dt
            val q = min(shuffleT / PetTuning.SHUFFLE_SEC, 1f)
            p.x = shuffleFrom + (shuffleTo - shuffleFrom) * q
            if (q >= 1f) shuffleT = -1f
        }
        return false
    }
}

/** Grounded slide toward the low side while the phone is tilted. */
internal class SlideAct : Act(Activity.IDLE) {
    override val reactive get() = true
    override fun update(p: Pet, env: Env, dt: Float): Boolean {
        p.y = p.floor
        val tilt = env.tiltX
        val mag = abs(tilt)
        if (mag <= PetTuning.TILT_THRESHOLD || tilt.isNaN()) return true
        val strength = ((mag - PetTuning.TILT_THRESHOLD) / (1f - PetTuning.TILT_THRESHOLD)).coerceIn(0f, 1f)
        val speed = PetTuning.TILT_MIN_SPEED + (PetTuning.TILT_MAX_SPEED - PetTuning.TILT_MIN_SPEED) * strength
        val s = sign(tilt)
        p.x = p.clampX(p.x + s * speed * dt)
        p.lean = s.toInt() * if (mag > PetTuning.TILT_STRONG) 2 else 1
        p.breathe(dt, PetTuning.IDLE_BREATH_SEC)
        return false
    }
}

// ------------------------------------------------------------------ reactions

/** [count] hops on the spot; [onTakeoff] runs at the start of each hop (for particles). */
internal class HopAct(
    activity: Activity,
    private val count: Int,
    private val hopSec: Float,
    private val height: Float,
    private val isReactive: Boolean,
    private val onTakeoff: (Pet, Int) -> Unit = { _, _ -> },
) : Act(activity) {
    private var lastHop = -1
    override val reactive get() = isReactive

    override fun update(p: Pet, env: Env, dt: Float): Boolean {
        val i = (elapsed / hopSec).toInt()
        if (i >= count) {
            p.y = p.floor
            return true
        }
        if (i != lastHop) {
            lastHop = i
            onTakeoff(p, i)
        }
        hopShape(p, (elapsed - i * hopSec) / hopSec, height)
        return false
    }

    companion object {
        fun happy() = HopAct(Activity.HAPPY, 1, PetTuning.HAPPY_HOP_SEC, PetTuning.HAPPY_HOP_HEIGHT_PX, true) { p, _ ->
            p.emitAtHead(FxKind.HEART, 0f, -3f)
        }

        fun wake() = HopAct(Activity.IDLE, 1, PetTuning.WAKE_HOP_SEC, PetTuning.WAKE_HOP_HEIGHT_PX, true)

        /** One small hop, looking the way it was called from (the caller turns it first). */
        fun notice() = HopAct(Activity.LOOKING, 1, PetTuning.NOTICE_HOP_SEC, PetTuning.NOTICE_HOP_HEIGHT_PX, true)

        /** Perks up at something new (the caller turns it first): one hop and an exclamation mark. */
        fun alert() = HopAct(Activity.LOOKING, 1, PetTuning.ALERT_HOP_SEC, PetTuning.ALERT_HOP_HEIGHT_PX, true) { p, _ ->
            // On the far side of the head: it faces the bubble, which sits on its near side.
            p.emitAtHead(FxKind.EXCLAIM, -p.facing * p.boxW * 0.22f, -3f)
        }

        fun excited() = HopAct(
            Activity.EXCITED, PetTuning.EXCITED_HOPS, PetTuning.EXCITED_HOP_SEC, PetTuning.EXCITED_HOP_HEIGHT_PX, false,
        ) { p, i ->
            val side = if (i % 2 == 0) 1f else -1f
            p.emitAtHead(FxKind.SPARK, side * p.boxW * 0.4f, p.boxH * 0.2f)
            p.emitAtHead(FxKind.SPARK, -side * p.boxW * 0.3f, -2f)
        }
    }
}

/** Being stroked: sways, hearts while it continues, the odd note. Ends shortly after the last stroke. */
internal class StrokeAct : Act(Activity.HAPPY) {
    override val reactive get() = true
    private var sinceStroke = 0f
    private var nextHeart = 0f

    fun poke() {
        sinceStroke = 0f
    }

    override fun update(p: Pet, env: Env, dt: Float): Boolean {
        sinceStroke += dt
        p.y = p.floor
        p.breathe(dt, PetTuning.IDLE_BREATH_SEC)
        p.lean = (sin(2f * PI.toFloat() * PetTuning.STROKE_SWAY_HZ * elapsed) * PetTuning.STROKE_SWAY_PX).roundToInt()
        if (elapsed >= nextHeart) {
            nextHeart += PetTuning.STROKE_HEART_SEC
            p.emitAtHead(FxKind.HEART, p.facing * p.boxW * 0.2f, -3f)
            if (p.rng.chance(PetTuning.STROKE_NOTE_CHANCE)) p.emitAtHead(FxKind.NOTE, -p.facing * p.boxW * 0.3f)
        }
        return sinceStroke >= PetTuning.STROKE_LINGER_SEC
    }
}

/** Pestered: a fast side-to-side shake with an anger mark, then it turns its back for a while. */
internal class AnnoyedAct : Act(Activity.ANNOYED) {
    override fun start(p: Pet) {
        p.emitAtHead(FxKind.ANGER, p.facing * p.boxW * 0.3f)
    }

    override fun update(p: Pet, env: Env, dt: Float): Boolean {
        p.y = p.floor
        val flick = (elapsed / PetTuning.ANNOY_FLICK_SEC).toInt()
        p.lean = if (flick % 2 == 0) PetTuning.ANNOY_LEAN_PX else -PetTuning.ANNOY_LEAN_PX
        return elapsed >= PetTuning.ANNOY_SEC
    }

    override fun next(p: Pet): Act? = if (p.back != null) TurnAwayAct(PetTuning.ANNOY_TURN_AWAY_SEC) else null
}

/** Dangling from the finger, gripped at the upper middle, lean trailing the motion. */
internal class HeldAct(private var fingerX: Float, private var fingerY: Float) : Act(Activity.HELD) {
    private var smoothedVx = 0f

    fun carry(x: Float, y: Float) {
        fingerX = x
        fingerY = y
    }

    override fun update(p: Pet, env: Env, dt: Float): Boolean {
        val prevX = p.x
        p.scaleY = PetTuning.HELD_SCALE_Y
        p.x = p.clampX(fingerX)
        p.y = p.clampY(fingerY + p.boxH * PetTuning.HELD_SCALE_Y * (1f - PetTuning.HELD_GRIP_FROM_TOP))
        if (dt > 1e-4f && elapsed > dt) {
            val k = 1f - exp(-PetTuning.HELD_SPEED_SMOOTHING_HZ * dt)
            smoothedVx += ((p.x - prevX) / dt - smoothedVx) * k
        }
        p.lean = (smoothedVx * PetTuning.HELD_LEAN_PER_SPEED).roundToInt()
            .coerceIn(-PetTuning.HELD_LEAN_MAX_PX, PetTuning.HELD_LEAN_MAX_PX)
        return false
    }
}

/** Thrown: gravity and bounces inside the area until it settles on the floor. */
internal class AirborneAct(vx: Float, vy: Float) : Act(Activity.AIRBORNE) {
    private val body = Ballistics(vx, vy)

    override fun update(p: Pet, env: Env, dt: Float): Boolean =
        body.advance(p, dt) || elapsed >= PetTuning.MAX_FLIGHT_SEC

    override fun next(p: Pet): Act {
        p.y = p.floor
        return LandingAct(hard = body.hardestImpact >= PetTuning.HARD_IMPACT_SPEED)
    }
}

/** Point-mass flight with restitution. Velocities in px/s; y grows down. */
internal class Ballistics(vx: Float, vy: Float) {
    var vx = vx
        private set
    var vy = vy
        private set
    var hardestImpact = 0f
        private set

    init {
        val speed = hypot(vx, vy)
        if (speed.isNaN()) {
            this.vx = 0f
            this.vy = 0f
        } else if (speed > PetTuning.THROW_MAX_SPEED) {
            val k = PetTuning.THROW_MAX_SPEED / speed
            this.vx = vx * k
            this.vy = vy * k
        }
    }

    /** Moves the pet by [dt]; true once it rests on the floor. */
    fun advance(p: Pet, dt: Float): Boolean {
        vy += PetTuning.GRAVITY * dt
        p.x += vx * dt
        p.y += vy * dt
        if (p.x < p.minX || p.x > p.maxX) {
            p.x = p.clampX(p.x)
            impact(abs(vx))
            vx = -vx * PetTuning.WALL_RESTITUTION
        }
        if (p.y < p.minY && vy < 0f) {
            p.y = p.minY
            impact(-vy)
            vy = -vy * PetTuning.WALL_RESTITUTION
        }
        if (p.y >= p.floor && vy >= 0f) {
            p.y = p.floor
            impact(vy)
            vy = -vy * PetTuning.FLOOR_RESTITUTION
            vx *= PetTuning.FLOOR_FRICTION
            if (abs(vy) < PetTuning.REST_SPEED) {
                vx = 0f
                vy = 0f
                return true
            }
        }
        p.lean = (vx / 150f).roundToInt().coerceIn(-1, 1)
        return false
    }

    private fun impact(speed: Float) {
        if (speed > hardestImpact) hardestImpact = speed
    }
}

/** Touchdown squash easing back to normal, with dust. A hard flight continues into dizziness. */
internal class LandingAct(private val hard: Boolean) : Act(Activity.LANDING) {
    override fun start(p: Pet) {
        p.emitAtFeet(FxKind.DUST, -p.boxW * 0.35f)
        p.emitAtFeet(FxKind.DUST, p.boxW * 0.35f)
    }

    override fun update(p: Pet, env: Env, dt: Float): Boolean {
        p.y = p.floor
        val q = min(elapsed / PetTuning.LAND_SEC, 1f)
        val e = (1f - q) * (1f - q)
        p.scaleX = 1f + (PetTuning.LAND_SCALE_X - 1f) * e
        p.scaleY = 1f - (1f - PetTuning.LAND_SCALE_Y) * e
        return q >= 1f
    }

    override fun next(p: Pet): Act? = if (hard) DizzyAct(PetTuning.DIZZY_SEC) else null
}

/** Wobbling with stars circling the head. */
internal class DizzyAct(private val duration: Float) : Act(Activity.DIZZY) {
    private var nextStar = 0f
    private var stars = 0

    override fun update(p: Pet, env: Env, dt: Float): Boolean {
        p.y = p.floor
        p.lean = (sin(2f * PI.toFloat() * PetTuning.DIZZY_WOBBLE_HZ * elapsed) * 1.5f).roundToInt()
        if (elapsed >= nextStar) {
            nextStar += PetTuning.STAR_EVERY_SEC
            val side = if (stars++ % 2 == 0) 1f else -1f
            p.emitAtHead(FxKind.STAR, side * p.boxW * 0.3f, -2f)
        }
        return elapsed >= duration
    }
}

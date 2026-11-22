package app.spritepal.pet

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The pet's brain. It owns the current [Act] and decides what replaces it:
 *  - user events ([handle]) start reactions,
 *  - sleep, tilt and burn-in rules ([tick]) may replace calm activities,
 *  - a finished act hands over to its [Act.next] or to the [Scheduler].
 *
 * Deterministic: all randomness comes from one generator seeded at construction, and time only
 * advances through [step].
 */
internal class PetSimImpl(seed: Long) : PetSim {
    private val rng = Random32(seed)
    private val scheduler = Scheduler()
    private val taps = TapCounter(PetTuning.ANNOY_TAPS, PetTuning.ANNOY_WINDOW_SEC)
    private val watch = MotionWatch(PetTuning.BURN_IN_STILL_SEC, PetTuning.BURN_IN_SPAN_PX)

    private var pet: Pet? = null
    private var act: Act = IdleAct(0f)
    private var shownActivity = Activity.IDLE

    /** Simulated seconds since construction. */
    private var now = 0f
    /** Seconds since the last event, counted while awake. */
    private var idleSec = 0f
    /** After being woken by an event, night and boredom cannot put it to sleep for this long. */
    private var graceSec = 0f
    /** When the last alert got a reaction; alerts within the cooldown get none. */
    private var lastAlertAt = Float.NEGATIVE_INFINITY
    /** The surroundings of the last step, for events that depend on them (night, face down). */
    private var lastEnv = Env()
    /** Seconds until the next hummed note while music plays. */
    private var noteIn = PetTuning.MUSIC_NOTE_MIN_SEC / 2f

    override fun reset(area: PlayArea, front: SpriteInfo, back: SpriteInfo?) {
        val old = pet
        val p = Pet(rng, area, front, back)
        if (old != null) {
            p.x = p.clampX(old.x)
            p.facingRight = old.facingRight
        } else {
            p.x = rng.range(p.minX, p.maxX)
        }
        pet = p
        act = if (act is SleepAct) SleepAct() else scheduler.idle(p)
        shownActivity = act.activity
        watch.clear()
    }

    override fun handle(event: PetEvent) {
        val p = pet ?: return
        if (event is PetEvent.Alert) {
            alert(p, event.x)
            return
        }
        idleSec = 0f
        val asleep = act is SleepAct
        when (event) {
            is PetEvent.Tap -> when {
                asleep -> wake()
                event.onPet -> {
                    val pestered = taps.tap(now)
                    if (pestered && act.reactive) begin(AnnoyedAct())
                    else if (act.reactive) begin(HopAct.happy())
                }
                act.reactive -> {
                    p.face(event.x - p.x)
                    begin(WalkAct(event.x))
                }
            }
            is PetEvent.Stroke -> when {
                asleep -> wake()
                act is StrokeAct -> (act as StrokeAct).poke()
                act.reactive -> begin(StrokeAct())
            }
            is PetEvent.Grab -> {
                if (asleep) graceSec = PetTuning.WAKE_GRACE_SEC
                if (act !is HeldAct) begin(HeldAct(event.x, event.y))
            }
            is PetEvent.Carry -> (act as? HeldAct)?.carry(event.x, event.y)
            is PetEvent.Release -> if (act is HeldAct) begin(AirborneAct(event.vx, event.vy))
            PetEvent.Shake -> {
                if (asleep) graceSec = PetTuning.WAKE_GRACE_SEC
                if (act !is HeldAct && act !is AirborneAct) begin(DizzyAct(PetTuning.SHAKE_DIZZY_SEC))
            }
            is PetEvent.Notice -> {
                if (asleep) graceSec = PetTuning.WAKE_GRACE_SEC
                if (asleep || act.reactive) {
                    p.face(event.x - p.x)
                    begin(HopAct.notice())
                }
            }
            PetEvent.PlugIn -> {
                if (asleep) graceSec = PetTuning.WAKE_GRACE_SEC
                if (asleep || act.reactive) begin(HopAct.excited())
            }
            is PetEvent.Alert -> Unit // handled above
        }
    }

    /** See [PetEvent.Alert]. Not user activity: the idle clock keeps running. */
    private fun alert(p: Pet, x: Float) {
        if (now - lastAlertAt < PetTuning.ALERT_COOLDOWN_SEC) return
        val current = act
        when {
            current is SleepAct && (lastEnv.faceDown || isNight(lastEnv.hour)) -> current.stir()
            current is SleepAct -> {
                graceSec = PetTuning.ALERT_WAKE_GRACE_SEC
                p.face(x - p.x)
                begin(HopAct.alert())
            }
            current.reactive -> {
                p.face(x - p.x)
                begin(HopAct.alert())
            }
            // Busy (held, flying, dizzy...): it has other things on its mind.
            else -> return
        }
        lastAlertAt = now
    }

    override fun step(dtSec: Float, env: Env): PetFrame {
        val p = pet ?: return PetFrame(0f, 0f, SpritePose(), showBack = false, activity = Activity.IDLE)
        var remaining = if (dtSec.isNaN()) 0f else dtSec.coerceIn(0f, PetTuning.MAX_STEP_SEC)
        while (remaining > 0f) {
            val dt = min(remaining, PetTuning.SUBSTEP_SEC)
            tick(p, dt, env)
            remaining -= dt
        }
        return PetFrame(
            footX = p.x,
            footY = p.y,
            pose = SpritePose(p.scaleX, p.scaleY, p.lean, p.breath, flip = p.facingRight),
            showBack = p.showBack && p.back != null,
            activity = shownActivity,
        )
    }

    override fun drainFx(): List<FxSpawn> {
        val p = pet ?: return emptyList()
        if (p.fx.isEmpty()) return emptyList()
        val out = p.fx.toList()
        p.fx.clear()
        return out
    }

    override fun hitBox(): Box = pet?.hitBox(HIT_PAD_PX) ?: Box(0f, 0f, 0f, 0f)

    private fun tick(p: Pet, dt: Float, env: Env) {
        now += dt
        lastEnv = env
        applyRules(p, dt, env)
        p.neutralPose()
        val current = act
        shownActivity = current.activity
        if (current.tick(p, env, dt)) begin(current.next(p) ?: scheduler.next(p, current))
        else if (env.music) groove(p, current, dt)
        p.keepInside()
    }

    /**
     * Music playing: while standing about (not walking, sleeping or reacting) it sways a pixel
     * either way and hums a note now and then. Still a calm activity, so the host's frame
     * pacing stays at its resting rate.
     */
    private fun groove(p: Pet, current: Act, dt: Float) {
        if (!current.calm || current is WalkAct || current is SleepAct) return
        val phase = (now / PetTuning.MUSIC_SWAY_SEC) % 1f
        p.lean = when ((phase * 4f).toInt()) {
            1 -> 1
            3 -> -1
            else -> 0
        }
        noteIn -= dt
        if (noteIn <= 0f) {
            noteIn = p.rng.range(PetTuning.MUSIC_NOTE_MIN_SEC, PetTuning.MUSIC_NOTE_MAX_SEC)
            p.emitAtHead(FxKind.NOTE, -p.facing * p.boxW * 0.3f)
        }
    }

    /** Sleep, tilt and burn-in care: the reasons a calm activity gets replaced. */
    private fun applyRules(p: Pet, dt: Float, env: Env) {
        val asleep = act is SleepAct
        if (!asleep) {
            if (act !is HeldAct) idleSec += dt
            graceSec = max(0f, graceSec - dt)
        }
        val wantSleep = env.faceDown ||
            (graceSec <= 0f && (isNight(env.hour) || idleSec >= PetTuning.IDLE_SLEEP_SEC))
        when {
            asleep && !wantSleep -> begin(HopAct.wake())
            asleep -> return
            wantSleep && act.calm -> {
                begin(SleepAct())
                watch.clear()
                return
            }
            act.calm && abs(env.tiltX) > PetTuning.TILT_THRESHOLD -> begin(SlideAct())
        }
        watch.update(dt, p.x)
        if (act.calm && act !is WalkAct && watch.isStale(p.x)) {
            begin(scheduler.burnInWalk(p))
            watch.clear()
        }
    }

    private fun wake() {
        graceSec = PetTuning.WAKE_GRACE_SEC
        begin(HopAct.wake())
    }

    private fun begin(next: Act) {
        act = next
    }

    private companion object {
        /** hitBox() is this much more generous than the sprite's box on every side. */
        const val HIT_PAD_PX = 3f

        fun isNight(hour: Int) = hour >= PetTuning.NIGHT_START_HOUR || hour <= PetTuning.NIGHT_END_HOUR
    }
}

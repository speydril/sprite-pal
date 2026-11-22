package app.spritepal.pet

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * The pet's mutable body: where it is, which way it faces, this frame's pose and the particles
 * it asked for. Activities ([Act]) write to it; [PetSimImpl] reads it into a [PetFrame].
 */
internal class Pet(val rng: Random32, val area: PlayArea, val front: SpriteInfo, val back: SpriteInfo?) {
    /** Feet centre, world px. */
    var x = 0f
    var y = area.floor
    var facingRight = false

    // This frame's pose; reset to neutral before each activity update.
    var scaleX = 1f
    var scaleY = 1f
    var lean = 0
    var breath = 0
    var showBack = false

    val breathing = BreathClock()
    val fx = ArrayList<FxSpawn>()

    /** Anchor as a continuous x inside the sprite (see [Warp.draw]). */
    private val anchor = floor(front.footX + 0.5f)
    private val halfWidth = max(anchor - front.left, front.right - anchor)

    /** Feet x range that keeps the box inside the area in either facing; centred if too wide. */
    val minX: Float
    val maxX: Float
    /** Highest the feet may go (smallest y) without the box crossing the ceiling. */
    val minY: Float = min(area.ceiling + front.boxHeight, area.floor)

    init {
        val lo = area.left + halfWidth
        val hi = area.right - halfWidth
        if (lo <= hi) {
            minX = lo
            maxX = hi
        } else {
            minX = (area.left + area.right) / 2f
            maxX = minX
        }
        x = (minX + maxX) / 2f
    }

    val floor get() = area.floor
    val boxW get() = front.boxWidth.toFloat()
    val boxH get() = front.boxHeight.toFloat()
    val facing get() = if (facingRight) 1f else -1f
    val headY get() = y - boxH * scaleY

    fun clampX(v: Float) = v.coerceIn(minX, maxX)
    fun clampY(v: Float) = v.coerceIn(minY, area.floor)

    fun keepInside() {
        x = clampX(x)
        y = clampY(y)
    }

    fun neutralPose() {
        scaleX = 1f
        scaleY = 1f
        lean = 0
        breath = 0
        showBack = false
    }

    fun breathe(dt: Float, periodSec: Float) {
        breath = breathing.advance(dt, periodSec)
    }

    fun face(dx: Float) {
        if (dx > 0f) facingRight = true else if (dx < 0f) facingRight = false
    }

    /** Spawns a particle at an offset from the top-centre of the head. */
    fun emitAtHead(kind: FxKind, dx: Float, dy: Float = 0f) {
        fx += FxSpawn(kind, x + dx, headY + dy)
    }

    /** Spawns a particle at an offset from the feet. */
    fun emitAtFeet(kind: FxKind, dx: Float) {
        fx += FxSpawn(kind, x + dx, y)
    }

    /** Sprite box at the current position, mirrored with the facing, before [pad] is added. */
    fun hitBox(pad: Float): Box {
        val info = if (showBack && back != null) back else front
        val a = floor(info.footX + 0.5f)
        val leftExt = a - info.left
        val rightExt = info.right - a
        val l = if (facingRight) x - rightExt else x - leftExt
        val r = if (facingRight) x + leftExt else x + rightExt
        val top = y - info.boxHeight * max(scaleY, 1f) - 1f
        return Box(l - pad, top - pad, r + pad, y + pad)
    }
}

/** Thin wrapper so all randomness flows through one seeded generator. */
internal class Random32(seed: Long) {
    private val r = kotlin.random.Random(seed)
    fun float(): Float = r.nextFloat()
    fun range(lo: Float, hi: Float): Float = lo + (hi - lo) * r.nextFloat()
    fun int(until: Int): Int = r.nextInt(until)
    fun chance(p: Float): Boolean = r.nextFloat() < p
}

/** Breathing as a phase in [0, 1); quarters map to breath 0, +1, 0, -1. */
internal class BreathClock {
    private var phase = 0f

    fun advance(dt: Float, periodSec: Float): Int {
        phase += dt / periodSec
        phase -= floor(phase)
        return when ((phase * 4f).toInt()) {
            1 -> 1
            3 -> -1
            else -> 0
        }
    }
}

/**
 * Burn-in watchdog: remembers the feet x once per second for the last [windowSec] seconds and
 * reports when all of it fits in a span smaller than [spanPx].
 */
internal class MotionWatch(private val windowSec: Float, private val spanPx: Float) {
    private val slots = windowSec.toInt().coerceAtLeast(1)
    private val xs = FloatArray(slots)
    private var count = 0
    private var head = 0
    private var sinceSample = 0f

    fun clear() {
        count = 0
        head = 0
        sinceSample = 0f
    }

    fun update(dt: Float, x: Float) {
        sinceSample += dt
        while (sinceSample >= 1f) {
            sinceSample -= 1f
            xs[head] = x
            head = (head + 1) % slots
            if (count < slots) count++
        }
    }

    fun isStale(currentX: Float): Boolean {
        if (count < slots) return false
        var lo = currentX
        var hi = currentX
        for (i in 0 until count) {
            lo = min(lo, xs[i])
            hi = max(hi, xs[i])
        }
        return hi - lo < spanPx
    }
}

/** Recent taps on the pet, to notice pestering. */
internal class TapCounter(private val needed: Int, private val windowSec: Float) {
    private val times = FloatArray(needed)
    private var count = 0
    private var head = 0

    /** Records a tap at [now]; true when this makes [needed] taps within the window. */
    fun tap(now: Float): Boolean {
        times[head] = now
        head = (head + 1) % needed
        if (count < needed) count++
        if (count < needed) return false
        val oldest = times[head] // the ring is full, so head is the oldest entry
        if (now - oldest > windowSec) return false
        count = 0
        return true
    }
}

/** Picks what to do next when the pet is left to itself. */
internal class Scheduler {
    fun next(p: Pet, finished: Act): Act {
        if (finished !is IdleAct) return idle(p)
        val turnWeight = if (p.back != null) PetTuning.WEIGHT_TURN_AWAY else 0
        val total = PetTuning.WEIGHT_WALK + PetTuning.WEIGHT_LOOK + PetTuning.WEIGHT_SIT + turnWeight + PetTuning.WEIGHT_IDLE
        var roll = p.rng.int(total)
        roll -= PetTuning.WEIGHT_WALK
        if (roll < 0) return WalkAct(randomTarget(p))
        roll -= PetTuning.WEIGHT_LOOK
        if (roll < 0) return LookAct(p.rng.range(PetTuning.LOOK_MIN_SEC, PetTuning.LOOK_MAX_SEC))
        roll -= PetTuning.WEIGHT_SIT
        if (roll < 0) return SitAct(p.rng.range(PetTuning.SIT_MIN_SEC, PetTuning.SIT_MAX_SEC))
        roll -= turnWeight
        if (roll < 0) return TurnAwayAct(p.rng.range(PetTuning.TURN_AWAY_MIN_SEC, PetTuning.TURN_AWAY_MAX_SEC))
        return idle(p)
    }

    fun idle(p: Pet): Act = IdleAct(p.rng.range(PetTuning.IDLE_MIN_SEC, PetTuning.IDLE_MAX_SEC))

    /** Somewhere at least [PetTuning.WALK_MIN_PX] away if possible. */
    private fun randomTarget(p: Pet): Float {
        var target = p.x
        repeat(4) {
            target = p.rng.range(p.minX, p.maxX)
            if (abs(target - p.x) >= PetTuning.WALK_MIN_PX) return target
        }
        return target
    }

    /** A walk long enough to move a still pet off its pixels: toward the roomier side. */
    fun burnInWalk(p: Pet): Act {
        val dist = p.rng.range(PetTuning.BURN_IN_WALK_MIN_PX, PetTuning.BURN_IN_WALK_MIN_PX * 1.6f)
        val roomRight = p.maxX - p.x
        val roomLeft = p.x - p.minX
        val target = if (roomRight >= roomLeft) p.x + min(dist, roomRight) else p.x - min(dist, roomLeft)
        return WalkAct(target)
    }
}

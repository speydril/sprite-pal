package app.spritepal.stage

import app.spritepal.pet.Activity
import app.spritepal.pet.FxSpawn
import app.spritepal.pet.PetFrame
import app.spritepal.pet.SpriteInfo
import app.spritepal.pet.SpritePose
import app.spritepal.pet.SpriteWarp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** One sprite image as raw pixels plus its measurements. */
class SpritePixels(val argb: IntArray, val info: SpriteInfo)

/** Look of the scene; changes rarely. */
data class StageStyle(
    /** Plain black instead of sky and ground. */
    val black: Boolean = false,
    /** Which scene to draw when not [black]. */
    val biome: Biome = Biome.MEADOW,
)

/** Draws a (deformed) sprite; same contract as [SpriteWarp.draw]. A seam so tests can stub it. */
fun interface SpriteDrawer {
    fun draw(
        src: IntArray,
        info: SpriteInfo,
        pose: SpritePose,
        out: IntArray,
        outWidth: Int,
        outHeight: Int,
        footX: Int,
        footY: Int,
    )
}

/**
 * Draws complete frames of the pet's world into [pixels] (ARGB, row-major, [width] x [height]
 * world pixels). The host enlarges that with nearest-neighbour.
 *
 * Layers, back to front: cached scenery for the style's [Biome] (sky bands, sun/moon, scenery
 * layers, ground), twinkling stars, the biome's ambient motion, the creature's shadow, the
 * creature, particles, the [Hud] (clock, notification tray, now-playing strip, bubble: in front,
 * so a big creature never hides the time; the notification list over all of it, with the rest
 * dimmed a step); then a stepped night-light dim while asleep, which dims the HUD with
 * everything else. Nothing is allocated
 * per frame while the HUD stays the same.
 *
 * Everything that moves on its own (stars, ambient motion) is a pure function of a slow tick
 * ([Ambience.TICK_HZ] per second), so frames between ticks are identical and [wouldChange]
 * lets the host skip them.
 */
class Stage internal constructor(
    val width: Int,
    val height: Int,
    private val drawer: SpriteDrawer,
) {
    constructor(width: Int, height: Int) : this(width, height, SpriteDrawer(SpriteWarp::draw))

    init {
        require(width > 0 && height > 0) { "stage must have a size, got ${width}x$height" }
    }

    val pixels = IntArray(width * height)

    /** World y the pet's feet rest on (the top of the ground strip). */
    val floorY: Int = height - groundHeight(height)

    private val background = IntArray(width * height)
    private var scenery = Scenery(width, height, floorY, Scenes.of(Biome.MEADOW))
    private var sceneryBiome = Biome.MEADOW
    internal val particles = Particles()

    private var style = StageStyle()

    /** Seconds since start; a double so ticks stay exact over weeks of uptime. */
    private var clock = 0.0
    private var tick = 0L

    // What the last rendered frame showed, for [wouldChange].
    private var shown = false
    private var shownCreature = false
    private var shownFootX = 0
    private var shownFootY = 0
    private var shownPose = SpritePose()
    private var shownBack = false
    private var shownMinute = -1
    private var shownHud = Hud.NONE

    // HUD: layout for the current screen, and the painter with its cached composites.
    private var hudMetrics = HudMetrics()
    /**
     * Where the notification tray was last drawn, world pixels (burn-in drift included); null
     * when it was not. The host makes it a touch target with [HudLayout.touchTarget].
     */
    val hudTrayRect: HudRect? get() = hud.trayRect

    /** Where HUD parts go on this stage; the host uses it for touch targets and to size what it renders. */
    var hudLayout = HudLayout(width, height, floorY, hudMetrics)
        private set
    private val hud = HudPainter(width, height)
    // This frame's burn-in drift, applied to the HUD as to the scenery.
    private var driftDx = 0
    private var driftDy = 0

    // Cache key of [background]; -1 forces a repaint.
    private var bgMinute = -1
    private var bgDx = 0
    private var bgDy = 0
    private var bgBlack = false

    // Stepped dimming while the pet sleeps.
    private var dimLevel = 0
    private var dimTimer = 0f
    private var dimTarget = 0
    private val dimR = IntArray(DIM_LEVELS * 256)
    private val dimG = IntArray(DIM_LEVELS * 256)
    private val dimB = IntArray(DIM_LEVELS * 256)

    init {
        for (l in 0 until DIM_LEVELS) for (v in 0 until 256) {
            dimR[l * 256 + v] = (v * (1f - 0.085f * l)).roundToInt()
            dimG[l * 256 + v] = (v * (1f - 0.075f * l)).roundToInt()
            dimB[l * 256 + v] = (v * (1f - 0.045f * l)).roundToInt()
        }
    }

    fun setStyle(style: StageStyle) {
        if (style == this.style) return
        this.style = style
        if (style.biome != sceneryBiome) {
            // Rare and user-driven, so building the new scenery's geometry here is fine.
            scenery = Scenery(width, height, floorY, Scenes.of(style.biome))
            sceneryBiome = style.biome
        }
        bgMinute = -1
        shown = false
    }

    /** The screen the HUD lays itself out for (lens column, system strips, scale). */
    fun setHudMetrics(metrics: HudMetrics) {
        if (metrics == hudMetrics) return
        hudMetrics = metrics
        hudLayout = HudLayout(width, height, floorY, metrics)
        shown = false
    }

    /**
     * Forget the last frame, so the next [wouldChange] is true. Call after anything
     * [wouldChange] cannot see, such as switching to different sprite images.
     */
    fun invalidate() {
        shown = false
    }

    /**
     * Whether rendering [frame] after [dtSec] more seconds would change any pixel compared with
     * the last frame drawn by [render]. False only when the result would be identical: same
     * drawn position (whole pixels), pose and side, an equal [hud], no particles alive, no
     * dimming step due, no star twinkle or ambient motion due within [dtSec], and the same minute. While this is
     * false a host may skip [render] (and its own redraw) to save battery, passing the skipped
     * time on in the next call's dt; skipping is then invisible. Assumes the same sprite images
     * as the last frame (see [invalidate]). Allocation-free.
     */
    fun wouldChange(dtSec: Float, frame: PetFrame, hour: Int, minute: Int, hud: Hud = Hud.NONE): Boolean {
        if (!shown || !shownCreature) return true
        if (hud != shownHud) return true
        if (particles.anyAlive()) return true
        if (minuteOfDay(hour, minute) != shownMinute) return true
        if (frame.footX.roundToInt() != shownFootX || frame.footY.roundToInt() != shownFootY) return true
        if (frame.showBack != shownBack || frame.pose != shownPose) return true
        val dt = sanitize(dtSec)
        val target = if (frame.activity == Activity.SLEEPING) DIM_LEVELS - 1 else 0
        // Falling asleep or waking is rendered at once, so the dimming clock starts on time.
        if (target != dimTarget) return true
        if (target != dimLevel && dimTimer + dt >= DIM_STEP_SEC) return true
        if (style.black) return false
        val next = tickAt(clock + dt)
        if (next == tick) return false
        val stars = scenery.starsDrawn > 0
        val ambience = scenery.ambience
        if (!stars && !ambience.active) return false
        if (next - tick > 64) return true
        var t = tick + 1
        while (t <= next) {
            if ((stars && (t and 1L) == 0L) || ambience.changesAt(t)) return true
            t++
        }
        return false
    }

    /** Add particles requested by the simulation. */
    fun spawn(fx: List<FxSpawn>) {
        for (i in fx.indices) {
            val f = fx[i]
            particles.spawn(f.kind, f.x, f.y)
        }
    }

    /**
     * Advance particles and scenery by [dtSec] and draw one frame.
     * [front]/[back]: the creature's images; [back] may be null, then [front] is always used.
     * [hour] 0..23 and [minute] 0..59 drive the sky. [hud] is what the HUD shows.
     */
    fun render(
        dtSec: Float,
        frame: PetFrame,
        front: SpritePixels,
        back: SpritePixels?,
        hour: Int,
        minute: Int,
        hud: Hud = Hud.NONE,
    ) {
        val dt = sanitize(dtSec)
        drawScenery(dt, hour, minute)
        val sprite = if (frame.showBack && back != null) back else front
        val fx = frame.footX.roundToInt()
        val fy = frame.footY.roundToInt()
        drawShadow(fx, fy, frame.pose, sprite.info)
        drawer.draw(sprite.argb, sprite.info, frame.pose, pixels, width, height, fx, fy)
        // Bubbles sit by the head of the creature standing, so a hop does not shake them.
        finish(dt, frame.activity == Activity.SLEEPING, hud, hour, fx, floorY - front.info.boxHeight, front.info.boxWidth)
        shownHud = hud
        shown = true
        shownCreature = true
        shownFootX = fx
        shownFootY = fy
        shownPose = frame.pose
        shownBack = frame.showBack
    }

    /**
     * Like [render] but without a creature: scenery and particles only. For while the sprite is
     * still loading, or when it cannot be drawn.
     */
    fun renderScenery(dtSec: Float, hour: Int, minute: Int, hud: Hud = Hud.NONE) {
        val dt = sanitize(dtSec)
        drawScenery(dt, hour, minute)
        finish(dt, asleep = false, hud, hour, width / 2, floorY - height / 3, 0)
        shownHud = hud
        shown = true
        shownCreature = false
    }

    /**
     * Time step for the clock and dimming. Hosts that skip frames pass long steps, so this
     * allows up to an hour; particles clamp their own step (see [finish]).
     */
    private fun sanitize(dtSec: Float) = if (dtSec.isNaN()) 0f else dtSec.coerceIn(0f, MAX_DT_SEC)

    private fun minuteOfDay(hour: Int, minute: Int) = hour.coerceIn(0, 23) * 60 + minute.coerceIn(0, 59)

    private fun tickAt(c: Double): Long = Math.floor(c * Ambience.TICK_HZ).toLong()

    private fun drawScenery(dt: Float, hour: Int, minute: Int) {
        clock += dt
        tick = tickAt(clock)
        val minuteOfDay = minuteOfDay(hour, minute)
        shownMinute = minuteOfDay

        // Background: repainted only when its inputs change.
        val dx = driftX(minuteOfDay)
        val dy = driftY(minuteOfDay)
        driftDx = dx
        driftDy = dy
        if (style.black) {
            if (bgMinute == -1 || !bgBlack) {
                scenery.paintBlack(background)
                bgBlack = true
                bgMinute = 0
            }
        } else if (bgBlack || minuteOfDay != bgMinute || dx != bgDx || dy != bgDy) {
            scenery.paint(background, minuteOfDay, dx, dy)
            bgBlack = false
            bgMinute = minuteOfDay
            bgDx = dx
            bgDy = dy
        }
        System.arraycopy(background, 0, pixels, 0, pixels.size)
        if (!style.black) {
            scenery.drawStars(pixels, tick, dx, dy)
            scenery.ambience.draw(pixels, tick, dx)
        }
    }

    private fun finish(dt: Float, asleep: Boolean, hud: Hud, hour: Int, footX: Int, headTop: Int, boxW: Int) {
        // Particles never take long steps (they are alive only while frames are not skipped).
        particles.update(min(dt, MAX_PARTICLE_DT_SEC))
        particles.draw(pixels, width, height)
        this.hud.drawClock(pixels, hud.clock, hudLayout, hour, driftDx, driftDy)
        this.hud.drawOverlays(pixels, hud, hudLayout, footX, headTop, boxW, driftDx, driftDy)
        hud.list?.let { this.hud.drawList(pixels, it, hudLayout) }
        stepDim(dt, asleep)
        if (dimLevel > 0) applyDim()
    }

    // ----------------------------------------------------------------------------- shadow

    private fun drawShadow(footX: Int, footY: Int, pose: SpritePose, info: SpriteInfo) {
        val rise = max(0f, (floorY - footY).toFloat())
        val shrink = 1f - min(rise, SHADOW_FADE_PX) / SHADOW_FADE_PX * 0.6f
        val halfW = (info.boxWidth * 0.36f * abs(pose.scaleX) * shrink).coerceIn(2f, 34f)
        val halfH = (halfW * 0.2f).coerceIn(1f, 3f)
        val cx = footX
        val black = style.black
        val ri = halfH.toInt() + 1
        // Mostly on the ground in front of the feet, only the top edge peeking up behind them.
        val cy = floorY + ri / 2
        for (oy in -ri..ri) {
            val y = cy + oy
            if (y < 0 || y >= height) continue
            val ny = (oy + 0.5f * signum(oy)) / (halfH + 0.5f)
            val span2 = 1f - ny * ny
            if (span2 <= 0f) continue
            val span = halfW * sqrt(span2)
            val xi = span.toInt() + 1
            for (ox in -xi..xi) {
                val x = cx + ox
                if (x < 0 || x >= width) continue
                val d = abs(ox) / span
                if (d > 1f) continue
                // Solid core, checkerboard rim: soft-looking with binary pixels only.
                val rim = d > 0.72f || abs(oy) == ri
                if (rim && ((x + y) and 1) == 1) continue
                val i = y * width + x
                pixels[i] = if (black) {
                    if (rim) SHADOW_BLACK_RIM else SHADOW_BLACK_CORE
                } else {
                    shade(pixels[i])
                }
            }
        }
    }

    private fun signum(v: Int) = if (v > 0) 1 else if (v < 0) -1 else 0

    /** Darker, slightly cooler version of a background pixel. */
    private fun shade(c: Int): Int =
        OPAQUE or (((red(c) * 150) shr 8) shl 16) or (((green(c) * 155) shr 8) shl 8) or ((blue(c) * 175) shr 8)

    // ----------------------------------------------------------------------------- dimming

    private fun stepDim(dt: Float, asleep: Boolean) {
        val target = if (asleep) DIM_LEVELS - 1 else 0
        if (target != dimTarget) {
            // The change happens now: time from before it does not count toward dimming.
            dimTarget = target
            dimTimer = 0f
            return
        }
        if (dimLevel == target) {
            dimTimer = 0f
            return
        }
        dimTimer += dt
        while (dimTimer >= DIM_STEP_SEC && dimLevel != target) {
            dimTimer -= DIM_STEP_SEC
            dimLevel += if (target > dimLevel) 1 else -1
        }
    }

    private fun applyDim() {
        val base = dimLevel * 256
        val p = pixels
        for (i in p.indices) {
            val c = p[i]
            p[i] = OPAQUE or (dimR[base + red(c)] shl 16) or (dimG[base + green(c)] shl 8) or dimB[base + blue(c)]
        }
    }

    companion object {
        /** Height of the ground strip for a stage [height]. */
        fun groundHeight(height: Int): Int = min(22, max(10, height / 3))

        private const val SHADOW_FADE_PX = 48f
        private val SHADOW_BLACK_CORE = rgb(0x34343a)
        private val SHADOW_BLACK_RIM = rgb(0x1f1f23)

        private const val DIM_LEVELS = 5
        private const val DIM_STEP_SEC = 0.35f

        private const val MAX_DT_SEC = 3600f
        private const val MAX_PARTICLE_DT_SEC = 0.25f

        /**
         * Burn-in care: the scenery wanders a few pixels as the day goes on, one pixel at a time
         * every few minutes (triangle waves, so it never jumps back).
         */
        internal fun driftX(minuteOfDay: Int): Int = triangle(minuteOfDay, 48, 2)
        internal fun driftY(minuteOfDay: Int): Int = triangle(minuteOfDay + 7, 36, 1)

        /**
         * Integer triangle wave in -amp..amp with the given period in minutes, steps of 1.
         * Periods divide 1440 so midnight does not jump.
         */
        private fun triangle(m: Int, period: Int, amp: Int): Int {
            val p = Math.floorMod(m, period).toFloat() / period // 0..1
            val tri = if (p < 0.5f) p * 4f - 1f else 3f - p * 4f // -1..1..-1
            return (tri * amp).roundToInt()
        }
    }
}

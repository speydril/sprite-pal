package app.spritepal.pet

/*
 * The shared vocabulary between the pet simulation (this module), the renderer and the host
 * activities. Everything is in WORLD PIXELS: the low-resolution canvas the scene is drawn on
 * before it is enlarged with nearest-neighbour to the real screen. One world pixel is one sprite
 * pixel. x grows right, y grows down.
 */

/** Axis-aligned box, right/bottom exclusive. */
data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun contains(x: Float, y: Float) = x >= left && x < right && y >= top && y < bottom
}

/** Where the pet may be. [floor] is the y its feet rest on. */
data class PlayArea(val left: Float, val right: Float, val ceiling: Float, val floor: Float)

/**
 * Facts about one sprite image, computed once by [SpriteWarp.analyze].
 * left/top/right/bottom: bounding box of opaque pixels (right/bottom exclusive).
 * footX: centre of the opaque pixels in the lowest three rows; the sprite's anchor.
 * breathRow: the row that is duplicated (inhale) or dropped (exhale) when breathing.
 * floaty: the art sits high in its frame, i.e. the creature is drawn hovering.
 */
data class SpriteInfo(
    val width: Int,
    val height: Int,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val footX: Float,
    val breathRow: Int,
    val floaty: Boolean,
) {
    val boxWidth get() = right - left
    val boxHeight get() = bottom - top
}

/**
 * How to deform the sprite this frame. All of it lands on whole sprite pixels.
 * scaleX/scaleY: about the feet. 1 = untouched.
 * leanPx: sideways shift of the top row in whole pixels (positive = right), falling to 0 at the feet.
 * breath: +1 one row taller, -1 one row shorter, 0 neutral. Applied at [SpriteInfo.breathRow].
 * flip: mirror horizontally (the art faces left by default).
 */
data class SpritePose(
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val leanPx: Int = 0,
    val breath: Int = 0,
    val flip: Boolean = false,
)

enum class Activity {
    IDLE, LOOKING, WALKING, TURNED_AWAY, SITTING, SLEEPING,
    HAPPY, ANNOYED, HELD, AIRBORNE, LANDING, DIZZY, EXCITED,
}

/** Everything the renderer needs to draw the pet this frame. */
data class PetFrame(
    /** Feet centre in world pixels. footY equals the play area's floor when standing. */
    val footX: Float,
    val footY: Float,
    val pose: SpritePose,
    /** Draw the back-view sprite instead of the front one. */
    val showBack: Boolean,
    val activity: Activity,
)

enum class FxKind { HEART, ZZZ, STAR, SPARK, DUST, ANGER, NOTE, EXCLAIM }

/** A particle the simulation asks the renderer to spawn at a world position. */
data class FxSpawn(val kind: FxKind, val x: Float, val y: Float)

/** Slow-changing surroundings, sampled by the host every frame. */
data class Env(
    /** Sideways tilt of the screen, -1..1; positive means the right edge is lower. */
    val tiltX: Float = 0f,
    /** Local hour, 0..23. */
    val hour: Int = 12,
    /** Phone lying with the rear screen facing down. */
    val faceDown: Boolean = false,
    /** Music is playing on the phone: a calm, awake pet sways to it and hums a note now and then. */
    val music: Boolean = false,
)

/** Things done to the pet. Coordinates are world pixels. */
sealed interface PetEvent {
    /** A quick touch. [onPet] says whether it hit the pet. */
    data class Tap(val x: Float, val y: Float, val onPet: Boolean) : PetEvent
    /** A finger rubbing over the pet; sent repeatedly while it continues. */
    data class Stroke(val x: Float, val y: Float) : PetEvent
    /** Picked up after a press-and-hold on the pet. */
    data class Grab(val x: Float, val y: Float) : PetEvent
    /** Finger moved while holding the pet. */
    data class Carry(val x: Float, val y: Float) : PetEvent
    /** Let go; velocity in world pixels per second. */
    data class Release(val vx: Float, val vy: Float) : PetEvent
    /** The phone was shaken. */
    data object Shake : PetEvent
    /** A charger was connected. */
    data object PlugIn : PetEvent
    /**
     * Something at world x [x] wants a moment's attention (a swipe across the screen that set
     * something off): the pet looks that way with a small hop.
     */
    data class Notice(val x: Float) : PetEvent
    /**
     * Something new turned up at world x [x] (a notification bubble). An awake pet perks up:
     * turns that way, hops once, an exclamation mark. A pet asleep for the night (or lying face
     * down) only stirs; one napping by day wakes for a moment. Calm by design: alerts closer
     * together than [PetTuning.ALERT_COOLDOWN_SEC] are ignored, and none of this counts as the
     * user being there (it does not keep the pet from dozing off).
     */
    data class Alert(val x: Float) : PetEvent
}

/** The pet's behaviour. Deterministic for a given seed and sequence of calls. */
interface PetSim {
    /** Change of sprite (new creature or new screen size). Keeps the pet inside the area. */
    fun reset(area: PlayArea, front: SpriteInfo, back: SpriteInfo?)
    fun handle(event: PetEvent)
    /** Advance by [dtSec] seconds (callers clamp to at most 0.1) and return what to draw. */
    fun step(dtSec: Float, env: Env): PetFrame
    /** Particles requested since the last call. */
    fun drainFx(): List<FxSpawn>
    /** Where a touch counts as "on the pet" right now. */
    fun hitBox(): Box
}

/** Turns raw touches into [PetEvent]s. One finger at a time; extra fingers are ignored. */
interface GestureReader {
    fun onDown(timeMs: Long, x: Float, y: Float, petBox: Box): List<PetEvent>
    fun onMove(timeMs: Long, x: Float, y: Float, petBox: Box): List<PetEvent>
    fun onUp(timeMs: Long, x: Float, y: Float): List<PetEvent>
    fun onCancel(): List<PetEvent>
    /**
     * Call every frame: a press-and-hold becomes a [PetEvent.Grab] by time alone, with no
     * finger movement to trigger it.
     */
    fun onFrame(timeMs: Long): List<PetEvent>
}

package app.spritepal.pet

/** Every behaviour tunable of the pet simulation. Seconds, world px, px/s, px/s². */
object PetTuning {
    // Time stepping
    /** Longest stretch one step() call advances; anything beyond is dropped. */
    const val MAX_STEP_SEC = 0.25f
    /** Internal fixed-ish sub-step so physics and timers behave the same at any frame rate. */
    const val SUBSTEP_SEC = 1f / 60f

    // Breathing (one cycle walks through breath 0, +1, 0, -1)
    const val IDLE_BREATH_SEC = 2.4f
    const val SIT_BREATH_SEC = 3.0f
    const val SLEEP_BREATH_SEC = 4.0f

    // Autonomous schedule
    const val IDLE_MIN_SEC = 2f
    const val IDLE_MAX_SEC = 6f
    const val LOOK_MIN_SEC = 1f
    const val LOOK_MAX_SEC = 3f
    const val TURN_AWAY_MIN_SEC = 3f
    const val TURN_AWAY_MAX_SEC = 6f
    const val SIT_MIN_SEC = 4f
    const val SIT_MAX_SEC = 8f
    const val SIT_SCALE_Y = 0.94f
    const val WEIGHT_WALK = 35
    const val WEIGHT_LOOK = 20
    const val WEIGHT_SIT = 15
    const val WEIGHT_TURN_AWAY = 12
    const val WEIGHT_IDLE = 18
    /** A random walk goes at least this far when the area allows it. */
    const val WALK_MIN_PX = 12f

    // Hopping walk
    const val HOP_SEC = 0.35f
    const val HOP_STEP_MIN_PX = 6f
    const val HOP_STEP_MAX_PX = 10f
    const val HOP_HEIGHT_MIN_PX = 3f
    const val HOP_HEIGHT_MAX_PX = 5f
    const val HOP_REST_SEC = 0.08f
    /** Fractions of a hop spent crouching before takeoff and squashing after landing. */
    const val HOP_CROUCH_FRACTION = 0.2f
    const val HOP_LAND_FRACTION = 0.15f
    const val HOP_SQUASH_X = 1.06f
    const val HOP_SQUASH_Y = 0.9f
    const val HOP_STRETCH_X = 0.96f
    const val HOP_STRETCH_Y = 1.06f

    // Gliding walk (floaty creatures)
    const val GLIDE_SPEED = 18f
    const val GLIDE_BOB_PX = 2f
    const val GLIDE_BOB_SEC = 1.6f

    // Sleep
    /** Night is hour >= NIGHT_START_HOUR or hour <= NIGHT_END_HOUR. */
    const val NIGHT_START_HOUR = 23
    const val NIGHT_END_HOUR = 6
    const val IDLE_SLEEP_SEC = 180f
    const val WAKE_GRACE_SEC = 120f
    const val SLEEP_SCALE_Y = 0.9f
    const val ZZZ_FIRST_SEC = 1f
    const val ZZZ_EVERY_SEC = 2.5f
    const val SHUFFLE_EVERY_SEC = 90f
    const val SHUFFLE_MIN_PX = 2f
    const val SHUFFLE_MAX_PX = 4f
    const val SHUFFLE_SEC = 1.5f
    const val WAKE_HOP_SEC = 0.3f
    const val WAKE_HOP_HEIGHT_PX = 3f

    // OLED burn-in care (awake only)
    /** If the feet stayed within this span for BURN_IN_STILL_SEC, walk somewhere else. */
    const val BURN_IN_SPAN_PX = 8f
    const val BURN_IN_STILL_SEC = 35f
    const val BURN_IN_WALK_MIN_PX = 24f

    // Tap reactions
    const val HAPPY_HOP_SEC = 0.35f
    const val HAPPY_HOP_HEIGHT_PX = 5f
    /** A swipe that set something off (PetEvent.Notice): one quick hop, looking that way. */
    const val NOTICE_HOP_SEC = 0.3f
    const val NOTICE_HOP_HEIGHT_PX = 4f

    // Alerts (PetEvent.Alert: a notification)
    /** Alerts closer together than this get no reaction: ten notifications are one perk-up. */
    const val ALERT_COOLDOWN_SEC = 8f
    const val ALERT_HOP_SEC = 0.3f
    const val ALERT_HOP_HEIGHT_PX = 4f
    /** A daytime nap broken by an alert: this long awake before it may doze off again. */
    const val ALERT_WAKE_GRACE_SEC = 20f
    /** A sleeper stirring (turning over) at an alert. */
    const val STIR_SEC = 0.6f
    const val STIR_SCALE_Y = 0.86f

    // Music (Env.music)
    /** One full sway left and right: upright, leaning one way with a dip, upright, the other way. */
    const val MUSIC_SWAY_SEC = 1.6f
    const val MUSIC_SWAY_PX = 2
    /** It hums in phrases: this many notes... */
    const val MUSIC_PHRASE_MIN_NOTES = 3
    const val MUSIC_PHRASE_MAX_NOTES = 5
    /** ...one on every beat of the sway... */
    const val MUSIC_NOTE_GAP_SEC = MUSIC_SWAY_SEC / 4f
    /** ...then a breath before the next phrase. */
    const val MUSIC_REST_MIN_SEC = 1.6f
    const val MUSIC_REST_MAX_SEC = 3.2f
    /** How far above the head each note of a phrase starts, px: the tune's ups and downs. */
    val MUSIC_TUNE_PX = intArrayOf(0, 5, 2, 7, 4)
    const val ANNOY_TAPS = 4
    const val ANNOY_WINDOW_SEC = 2f
    const val ANNOY_SEC = 0.8f
    const val ANNOY_FLICK_SEC = 0.07f
    const val ANNOY_LEAN_PX = 2
    const val ANNOY_TURN_AWAY_SEC = 3f

    // Stroking
    const val STROKE_LINGER_SEC = 0.6f
    const val STROKE_HEART_SEC = 0.5f
    const val STROKE_NOTE_CHANCE = 0.3f
    const val STROKE_SWAY_HZ = 1.2f
    const val STROKE_SWAY_PX = 2f

    // Held
    const val HELD_SCALE_Y = 1.06f
    /** The finger sits this far down the sprite, as a fraction of its height. */
    const val HELD_GRIP_FROM_TOP = 0.4f
    /** Lean in px per px/s of horizontal finger speed (smoothed), capped at HELD_LEAN_MAX_PX. */
    const val HELD_LEAN_PER_SPEED = 1f / 60f
    const val HELD_LEAN_MAX_PX = 3
    const val HELD_SPEED_SMOOTHING_HZ = 10f

    // Thrown
    const val THROW_MAX_SPEED = 700f
    const val GRAVITY = 900f
    const val WALL_RESTITUTION = 0.5f
    const val FLOOR_RESTITUTION = 0.35f
    const val FLOOR_FRICTION = 0.7f
    /** Bounces slower than this end the flight. */
    const val REST_SPEED = 60f
    /** An impact at least this fast leaves the pet dizzy. */
    const val HARD_IMPACT_SPEED = 450f
    /** Safety net: a flight never lasts longer than this. */
    const val MAX_FLIGHT_SEC = 10f
    const val LAND_SEC = 0.3f
    const val LAND_SCALE_X = 1.15f
    const val LAND_SCALE_Y = 0.8f

    // Dizzy
    const val DIZZY_SEC = 2f
    const val SHAKE_DIZZY_SEC = 2.5f
    const val STAR_EVERY_SEC = 0.4f
    const val DIZZY_WOBBLE_HZ = 2.5f

    // Plugged in
    const val EXCITED_HOPS = 3
    const val EXCITED_HOP_SEC = 0.28f
    const val EXCITED_HOP_HEIGHT_PX = 4f

    // Tilt
    const val TILT_THRESHOLD = 0.25f
    const val TILT_MIN_SPEED = 10f
    const val TILT_MAX_SPEED = 60f
    /** Above this tilt the lean grows from 1 to 2 px. */
    const val TILT_STRONG = 0.6f
}

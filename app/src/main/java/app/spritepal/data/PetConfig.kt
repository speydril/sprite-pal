package app.spritepal.data

import org.json.JSONObject

/**
 * What the user chose. Stored and sent between processes as JSON (settings storage, the rear
 * activity's launch extra and the live-update broadcast), so every field needs a default,
 * unknown fields are ignored and out-of-range values are clamped on read.
 */
data class PetConfig(
    /** File name without extension, e.g. "0025" or "0386-attack". */
    val spriteId: String = DEFAULT_SPRITE,
    val shiny: Boolean = false,
    val female: Boolean = false,
    /** Screen pixels per world pixel, in [SCALES]: 2 = small creature with lots of room, 5 = biggest. */
    val worldScale: Int = 3,
    /**
     * The scene behind the creature: [BACKGROUND_AUTO] picks one that suits the creature's
     * colours, [BACKGROUND_BLACK] is plain black, anything else is a `Biome.id` ("forest", ...).
     * An id this build does not know is treated as auto.
     */
    val background: String = BACKGROUND_AUTO,
    /** Dim the rear screen after this many minutes without a touch, 0..120. 0 = never. */
    val dimAfterMinutes: Int = 5,
    /**
     * Light the rear screen again when locking the phone turns it off along with the front.
     * A rear screen that was already dark at the lock is left dark.
     */
    val stayOnWhenLocked: Boolean = true,
) {
    /** The scene is plain black ([background] is [BACKGROUND_BLACK]). */
    val blackBackground: Boolean get() = background == BACKGROUND_BLACK

    fun toJson(): String = JSONObject()
        .put("spriteId", spriteId)
        .put("shiny", shiny)
        .put("female", female)
        .put("worldScale", worldScale)
        .put("background", background)
        .put("dimAfterMinutes", dimAfterMinutes)
        .put("stayOnWhenLocked", stayOnWhenLocked)
        .toString()

    companion object {
        const val DEFAULT_SPRITE = "0025"
        const val BACKGROUND_AUTO = "auto"
        const val BACKGROUND_BLACK = "black"
        val SCALES = 2..5

        fun fromJson(json: String?): PetConfig {
            if (json.isNullOrBlank()) return PetConfig()
            return try {
                val o = JSONObject(json)
                val d = PetConfig()
                PetConfig(
                    spriteId = o.optString("spriteId", d.spriteId).ifBlank { d.spriteId },
                    shiny = o.optBoolean("shiny", d.shiny),
                    female = o.optBoolean("female", d.female),
                    worldScale = o.optInt("worldScale", d.worldScale).coerceIn(SCALES),
                    // "blackBackground" is the setting's old boolean form.
                    background = o.optString("background", "").ifBlank {
                        if (o.optBoolean("blackBackground", false)) BACKGROUND_BLACK else d.background
                    },
                    dimAfterMinutes = o.optInt("dimAfterMinutes", d.dimAfterMinutes).coerceIn(0, 120),
                    stayOnWhenLocked = o.optBoolean("stayOnWhenLocked", d.stayOnWhenLocked),
                )
            } catch (_: Exception) {
                PetConfig()
            }
        }
    }
}

package app.spritepal.feature.pet

import org.json.JSONObject

/**
 * The creature and its scene. This is [PetPage]'s entry in the rear settings document, so it is
 * stored and sent between processes as JSON: every field has a default, unknown fields are
 * ignored (the older documents still carry panel settings here) and out-of-range values are
 * clamped on read.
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
) {
    fun toJson(): String = JSONObject()
        .put("spriteId", spriteId)
        .put("shiny", shiny)
        .put("female", female)
        .put("worldScale", worldScale)
        .put("background", background)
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
                )
            } catch (_: Exception) {
                PetConfig()
            }
        }
    }
}

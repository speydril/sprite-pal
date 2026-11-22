package app.spritepal.rear

import org.json.JSONObject

/** A gesture the rear display shell recognises by itself, outside what pages claim. */
enum class ShellGesture(
    /** Its key in the stored settings. Never change it. */
    val key: String,
) {
    SWIPE_LEFT("swipeLeft"),
    SWIPE_RIGHT("swipeRight"),
}

/**
 * Settings of the rear panel itself, whatever page it shows. Part of [RearConfig]; stored and
 * sent between processes as JSON, so every field has a default, unknown fields are ignored and
 * out-of-range values are clamped on read.
 */
data class PanelConfig(
    /** The [RearPage.id] to show; blank or unknown = the first registered page. */
    val pageId: String = "",
    /** Dim the rear screen after this many minutes without a touch, 0..[MAX_DIM_MINUTES]. 0 = never. */
    val dimAfterMinutes: Int = 5,
    /**
     * Light the rear screen again when locking the phone turns it off along with the front.
     * A rear screen that was already dark at the lock is left dark.
     */
    val stayOnWhenLocked: Boolean = true,
    /** The [RearAction.id] each gesture runs. A gesture that is absent does nothing. */
    val gestures: Map<ShellGesture, String> = emptyMap(),
) {
    /** The action id bound to [gesture], or null for none. */
    fun actionFor(gesture: ShellGesture): String? = gestures[gesture]?.takeIf { it.isNotBlank() }

    /** A copy with [gesture] bound to [actionId], or unbound when that is null or blank. */
    fun withGesture(gesture: ShellGesture, actionId: String?): PanelConfig =
        copy(gestures = if (actionId.isNullOrBlank()) gestures - gesture else gestures + (gesture to actionId))

    fun toJson(): String = toJsonObject().toString()

    internal fun toJsonObject(): JSONObject = JSONObject()
        .put(KEY_PAGE, pageId)
        .put(KEY_DIM, dimAfterMinutes)
        .put(KEY_STAY_ON, stayOnWhenLocked)
        .put(KEY_GESTURES, JSONObject().apply { gestures.forEach { (g, id) -> put(g.key, id) } })

    companion object {
        const val MAX_DIM_MINUTES = 120

        internal const val KEY_PAGE = "page"
        internal const val KEY_DIM = "dimAfterMinutes"
        internal const val KEY_STAY_ON = "stayOnWhenLocked"
        internal const val KEY_GESTURES = "gestures"

        /** The keys this class owns at the top level of a [RearConfig] document. */
        internal val KEYS = setOf(KEY_PAGE, KEY_DIM, KEY_STAY_ON, KEY_GESTURES)

        fun fromJson(json: String?): PanelConfig {
            if (json.isNullOrBlank()) return PanelConfig()
            return try {
                fromJsonObject(JSONObject(json))
            } catch (_: Exception) {
                PanelConfig()
            }
        }

        /**
         * Reads the panel keys of [o]. The dim and lock keys are where the old single settings
         * document kept them, so that document reads the same way.
         */
        internal fun fromJsonObject(o: JSONObject): PanelConfig {
            val d = PanelConfig()
            val g = o.optJSONObject(KEY_GESTURES)
            val gestures = if (g == null) emptyMap() else ShellGesture.entries
                .mapNotNull { gesture -> g.optString(gesture.key, "").takeIf { it.isNotBlank() }?.let { gesture to it } }
                .toMap()
            return PanelConfig(
                pageId = o.optString(KEY_PAGE, d.pageId),
                dimAfterMinutes = o.optInt(KEY_DIM, d.dimAfterMinutes).coerceIn(0, MAX_DIM_MINUTES),
                stayOnWhenLocked = o.optBoolean(KEY_STAY_ON, d.stayOnWhenLocked),
                gestures = gestures,
            )
        }
    }
}

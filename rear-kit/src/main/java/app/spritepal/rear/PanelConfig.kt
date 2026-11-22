package app.spritepal.rear

import org.json.JSONObject

/**
 * A gesture the rear display shell recognises by itself, outside what pages claim.
 *
 * A swipe first moves along the deck of pages (see [RearPage]): the page follows the finger, so
 * [SWIPE_LEFT] brings in the page to the right and [SWIPE_RIGHT] the one to the left. Only where
 * no page lies that way does the swipe run the action bound to it here.
 */
enum class ShellGesture(
    /** Its key in the stored settings. Never change it. */
    val key: String,
    /**
     * The [RearAction.id] this gesture runs for a user who never chose anything for it, if that
     * action is registered and available; null for nothing.
     */
    val defaultActionId: String? = null,
) {
    /** The finger moves left. Nothing by default: from the home page it brings in the next page. */
    SWIPE_LEFT("swipeLeft"),
    // The finger moves right, bringing in what is "to the left": where Xiaomi's own rear screen
    // keeps its camera. On the phone the owner's habitual camera swipe arrived as this one.
    SWIPE_RIGHT("swipeRight", defaultActionId = "camera"),
}

/**
 * Settings of the rear panel itself, whatever page it shows. Part of [RearConfig]; stored and
 * sent between processes as JSON, so every field has a default, unknown fields are ignored and
 * out-of-range values are clamped on read.
 */
data class PanelConfig(
    /** The [RearPage.id] of the home page; blank or unknown = the first registered page. */
    val pageId: String = "",
    /** Dim the rear screen after this many minutes without a touch, 0..[MAX_DIM_MINUTES]. 0 = never. */
    val dimAfterMinutes: Int = 5,
    /**
     * Light the rear screen again when locking the phone turns it off along with the front.
     * A rear screen that was already dark at the lock is left dark.
     */
    val stayOnWhenLocked: Boolean = true,
    /**
     * What the user chose for each gesture: a [RearAction.id], or "" for an explicit "nothing".
     * A gesture that is absent was never chosen and gets its [ShellGesture.defaultActionId].
     */
    val gestures: Map<ShellGesture, String> = emptyMap(),
    /** What the panel shows besides the page's own content (clock, notifications, music). */
    val info: PanelInfo = PanelInfo(),
) {
    /**
     * The action id [gesture] runs, or null for none: the user's choice (even one that is not
     * available here; the caller checks before running it), or for a gesture never chosen its
     * default when [isAvailable] says that can run here.
     */
    fun actionFor(gesture: ShellGesture, isAvailable: (actionId: String) -> Boolean): String? {
        val chosen = gestures[gesture] ?: return gesture.defaultActionId?.takeIf(isAvailable)
        return chosen.ifBlank { null }
    }

    /** A copy with the user's choice of [actionId] for [gesture]; null or blank = "nothing", kept as such. */
    fun withGesture(gesture: ShellGesture, actionId: String?): PanelConfig =
        copy(gestures = gestures + (gesture to actionId.orEmpty().trim()))

    fun toJson(): String = toJsonObject().toString()

    internal fun toJsonObject(): JSONObject = JSONObject()
        .put(KEY_PAGE, pageId)
        .put(KEY_DIM, dimAfterMinutes)
        .put(KEY_STAY_ON, stayOnWhenLocked)
        .put(KEY_GESTURES, JSONObject().apply { gestures.forEach { (g, id) -> put(g.key, id) } })
        .put(KEY_INFO, info.toJsonObject())

    companion object {
        const val MAX_DIM_MINUTES = 120

        internal const val KEY_PAGE = "page"
        internal const val KEY_DIM = "dimAfterMinutes"
        internal const val KEY_STAY_ON = "stayOnWhenLocked"
        internal const val KEY_GESTURES = "gestures"
        internal const val KEY_INFO = "info"

        /** The keys this class owns at the top level of a [RearConfig] document. */
        internal val KEYS = setOf(KEY_PAGE, KEY_DIM, KEY_STAY_ON, KEY_GESTURES, KEY_INFO)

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
            // An absent key is a gesture never chosen; "" an explicit "nothing" (older builds wrote
            // nothing at all for that, so their documents read as never chosen). Unknown keys and
            // values that are not strings are dropped.
            val g = o.optJSONObject(KEY_GESTURES)
            val gestures = if (g == null) emptyMap() else ShellGesture.entries
                .mapNotNull { gesture -> (g.opt(gesture.key) as? String)?.let { gesture to it.trim() } }
                .toMap()
            return PanelConfig(
                pageId = o.optString(KEY_PAGE, d.pageId),
                dimAfterMinutes = o.optInt(KEY_DIM, d.dimAfterMinutes).coerceIn(0, MAX_DIM_MINUTES),
                stayOnWhenLocked = o.optBoolean(KEY_STAY_ON, d.stayOnWhenLocked),
                gestures = gestures,
                info = PanelInfo.fromJsonObject(o.optJSONObject(KEY_INFO)),
            )
        }
    }
}

/**
 * Which live facts ([RearSignals]) the panel shows, whatever the page. Each is on unless the user
 * turned it off. Notifications and music also need notification access
 * ([SetupStatus.notificationAccess]); without it they simply show nothing. What is off is not
 * gathered at all.
 */
data class PanelInfo(
    val clock: Boolean = true,
    val notifications: Boolean = true,
    val music: Boolean = true,
) {
    internal fun toJsonObject(): JSONObject = JSONObject()
        .put(KEY_CLOCK, clock)
        .put(KEY_NOTIFICATIONS, notifications)
        .put(KEY_MUSIC, music)

    internal companion object {
        private const val KEY_CLOCK = "clock"
        private const val KEY_NOTIFICATIONS = "notifications"
        private const val KEY_MUSIC = "music"

        fun fromJsonObject(o: JSONObject?): PanelInfo {
            val d = PanelInfo()
            if (o == null) return d
            return PanelInfo(
                clock = o.optBoolean(KEY_CLOCK, d.clock),
                notifications = o.optBoolean(KEY_NOTIFICATIONS, d.notifications),
                music = o.optBoolean(KEY_MUSIC, d.music),
            )
        }
    }
}

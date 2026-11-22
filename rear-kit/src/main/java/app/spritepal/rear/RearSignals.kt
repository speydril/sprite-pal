package app.spritepal.rear

import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

/**
 * Live facts about the phone that a page may show: the clock format, the notifications worth a
 * glance and what is playing. Gathered in the main process (see `signals/`), sent to the `:rear`
 * process as one compact JSON snapshot whenever something changes, and handed to the page with
 * [RearPageInstance.onSignals].
 *
 * What the user switched off in [PanelInfo] is already left out here: a page shows what it gets.
 * Nothing flows while the panel is off.
 *
 * Privacy: the rear display faces other people, so a notification carries which app it is from
 * and its title (for a chat, the sender), never its text.
 */
data class RearSignals(
    /** Show a clock, in this format; null = the user does not want one. */
    val clock: RearClock? = null,
    /** Current notifications worth showing, most recent alert first, at most [MAX_NOTIFICATIONS]. */
    val notifications: List<RearNotification> = emptyList(),
    /** The media session that is playing or last played; null when there is none (or music is off). */
    val media: RearMedia? = null,
) {
    fun toJson(): String {
        val o = JSONObject()
        clock?.let { o.put(K_CLOCK, JSONObject().put(K_24H, it.use24Hour)) }
        if (notifications.isNotEmpty()) o.put(K_NOTIFICATIONS, JSONArray().apply { notifications.forEach { put(it.toJsonObject()) } })
        media?.let { o.put(K_MEDIA, it.toJsonObject()) }
        return o.toString()
    }

    companion object {
        /** More than this would not fit on any page anyway; the oldest are dropped. */
        const val MAX_NOTIFICATIONS = 12

        val NONE = RearSignals()

        private const val K_CLOCK = "clock"
        private const val K_24H = "h24"
        private const val K_NOTIFICATIONS = "notifications"
        private const val K_MEDIA = "media"

        /** Never throws: anything unreadable is left out. */
        fun fromJson(json: String?): RearSignals {
            if (json.isNullOrBlank()) return NONE
            return try {
                val o = JSONObject(json)
                val clock = o.optJSONObject(K_CLOCK)?.let { RearClock(it.optBoolean(K_24H, true)) }
                val list = o.optJSONArray(K_NOTIFICATIONS)
                val notifications = if (list == null) emptyList() else (0 until list.length())
                    .mapNotNull { i -> list.optJSONObject(i)?.let(RearNotification::fromJsonObject) }
                    .take(MAX_NOTIFICATIONS)
                val media = o.optJSONObject(K_MEDIA)?.let(RearMedia::fromJsonObject)
                RearSignals(clock, notifications, media)
            } catch (_: Exception) {
                NONE
            }
        }
    }
}

/** The phone's clock preference. The page reads the time itself. */
data class RearClock(val use24Hour: Boolean = true)

/**
 * One notification, reduced to what may be shown on a screen strangers can see. [key] is the
 * system's key (stable across updates of the same notification).
 */
data class RearNotification(
    val key: String,
    val packageName: String,
    /** The app's name as the launcher shows it. */
    val appLabel: String,
    /** The notification's title (for chats, the sender or conversation); may be empty. Never its text. */
    val title: String,
    /** When it was last posted or updated, epoch ms. */
    val postTime: Long,
    /**
     * When it last asked for attention, epoch ms: its first post, or an update that alerts
     * again (a new chat message). Updates that only refresh it silently keep the old value.
     */
    val alertTime: Long,
    /** The app's accent colour for this notification (ARGB), or 0 for none. */
    val color: Int = 0,
    /** The notification's small icon as an alpha mask; null when it could not be drawn. */
    val icon: RearIcon? = null,
    /**
     * The system lets it be dismissed (StatusBarNotification.isClearable): a page may offer that
     * ([NotificationActions.DISMISS]); for one that is not, it should not. Snapshots from before
     * this field only carried clearable ones.
     */
    val clearable: Boolean = true,
) {
    internal fun toJsonObject(): JSONObject = JSONObject()
        .put("key", key)
        .put("pkg", packageName)
        .put("app", appLabel)
        .put("title", title)
        .put("post", postTime)
        .put("alert", alertTime)
        .put("color", color)
        .put("clear", clearable)
        .apply { icon?.let { put("icon", it.encode()) } }

    internal companion object {
        fun fromJsonObject(o: JSONObject): RearNotification? {
            val key = o.optString("key").ifBlank { return null }
            val post = o.optLong("post", 0L)
            return RearNotification(
                key = key,
                packageName = o.optString("pkg"),
                appLabel = o.optString("app"),
                title = o.optString("title"),
                postTime = post,
                alertTime = o.optLong("alert", post),
                color = o.optInt("color", 0),
                icon = RearIcon.decode(o.optString("icon")),
                clearable = o.optBoolean("clear", true),
            )
        }
    }
}

/**
 * A square alpha mask, [size] x [size], row-major, one byte (0..255) per pixel. Small on purpose:
 * it crosses the process boundary in every snapshot. Compared by content.
 */
class RearIcon(val size: Int, private val alpha: ByteArray) {
    init {
        require(size in 1..MAX_SIZE && alpha.size == size * size) { "bad icon: size $size, ${alpha.size} bytes" }
    }

    /** Alpha of pixel ([x], [y]), 0..255. */
    fun alphaAt(x: Int, y: Int): Int = alpha[y * size + x].toInt() and 0xFF

    internal fun encode(): String = "$size:" + Base64.getEncoder().encodeToString(alpha)

    override fun equals(other: Any?) = other is RearIcon && other.size == size && other.alpha.contentEquals(alpha)
    override fun hashCode() = size * 31 + alpha.contentHashCode()
    override fun toString() = "RearIcon(${size}x$size)"

    companion object {
        /** The size the main process renders icons at. */
        const val SIZE = 24
        const val MAX_SIZE = 64

        /** From alpha values 0..255, row-major. */
        fun of(size: Int, alpha: IntArray): RearIcon =
            RearIcon(size, ByteArray(alpha.size) { alpha[it].coerceIn(0, 255).toByte() })

        internal fun decode(s: String?): RearIcon? {
            if (s.isNullOrBlank()) return null
            return try {
                val colon = s.indexOf(':')
                val size = s.substring(0, colon).toInt()
                RearIcon(size, Base64.getDecoder().decode(s.substring(colon + 1)))
            } catch (_: Exception) {
                null
            }
        }
    }
}

/** What a media session is playing and which controls it takes. */
data class RearMedia(
    val packageName: String,
    val appLabel: String,
    val title: String,
    val artist: String,
    /** Playing (or buffering toward playing) rather than paused or stopped. */
    val playing: Boolean,
    val canPlayPause: Boolean,
    val canNext: Boolean,
    val canPrevious: Boolean,
) {
    internal fun toJsonObject(): JSONObject = JSONObject()
        .put("pkg", packageName)
        .put("app", appLabel)
        .put("title", title)
        .put("artist", artist)
        .put("playing", playing)
        .put("pp", canPlayPause)
        .put("next", canNext)
        .put("prev", canPrevious)

    internal companion object {
        fun fromJsonObject(o: JSONObject) = RearMedia(
            packageName = o.optString("pkg"),
            appLabel = o.optString("app"),
            title = o.optString("title"),
            artist = o.optString("artist"),
            playing = o.optBoolean("playing", false),
            canPlayPause = o.optBoolean("pp", true),
            canNext = o.optBoolean("next", false),
            canPrevious = o.optBoolean("prev", false),
        )
    }
}

/**
 * The ids of the kit's notification actions, for [RearHost.requestAction]. Not offered for swipes,
 * need no shell.
 */
object NotificationActions {
    /**
     * Dismiss one notification on the phone, as swiping it away there would. The argument is its
     * [RearNotification.key]; only a key in the last snapshot sent, of a notification that is
     * [RearNotification.clearable], is acted on.
     */
    const val DISMISS = "notifications.dismiss"
}

/** The ids of the kit's media control actions, for [RearHost.requestAction]. */
object MediaActions {
    const val PLAY_PAUSE = "media.playpause"
    const val NEXT = "media.next"
    const val PREVIOUS = "media.previous"
}

package app.spritepal.rear

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.Inflater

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
    /**
     * The user wants notifications on the rear display (Settings); false: [notifications] is empty
     * because they are switched off, not because there are none, and nothing should offer them.
     */
    val notificationsEnabled: Boolean = true,
) {
    fun toJson(): String {
        val o = JSONObject()
        clock?.let { o.put(K_CLOCK, JSONObject().put(K_24H, it.use24Hour)) }
        if (notifications.isNotEmpty()) o.put(K_NOTIFICATIONS, JSONArray().apply { notifications.forEach { put(it.toJsonObject()) } })
        media?.let { o.put(K_MEDIA, it.toJsonObject()) }
        if (!notificationsEnabled) o.put(K_NOTIFICATIONS_OFF, true)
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
        private const val K_NOTIFICATIONS_OFF = "notificationsOff"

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
                RearSignals(clock, notifications, media, notificationsEnabled = !o.optBoolean(K_NOTIFICATIONS_OFF, false))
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
 * A square alpha mask, [size] x [size], row-major, one byte (0..255) per pixel. It crosses the
 * process boundary in every snapshot, deflated (silhouettes compress well). Compared by content.
 */
class RearIcon(val size: Int, private val alpha: ByteArray) {
    init {
        require(size in 1..MAX_SIZE && alpha.size == size * size) { "bad icon: size $size, ${alpha.size} bytes" }
    }

    /** Alpha of pixel ([x], [y]), 0..255. */
    fun alphaAt(x: Int, y: Int): Int = alpha[y * size + x].toInt() and 0xFF

    /** A copy of the mask, row-major, for building a picture from it. */
    fun alphaBytes(): ByteArray = alpha.copyOf()

    internal fun encode(): String {
        val deflater = Deflater(Deflater.BEST_COMPRESSION)
        deflater.setInput(alpha)
        deflater.finish()
        val buf = ByteArray(alpha.size + 64)
        val n = deflater.deflate(buf)
        deflater.end()
        return "$size:z:" + Base64.getEncoder().encodeToString(buf.copyOf(n))
    }

    override fun equals(other: Any?) = other is RearIcon && other.size == size && other.alpha.contentEquals(alpha)
    override fun hashCode() = size * 31 + alpha.contentHashCode()
    override fun toString() = "RearIcon(${size}x$size)"

    companion object {
        /** The size the main process renders icons at: sharp at the size a card shows them. */
        const val SIZE = 48
        const val MAX_SIZE = 64

        /** From alpha values 0..255, row-major. */
        fun of(size: Int, alpha: IntArray): RearIcon =
            RearIcon(size, ByteArray(alpha.size) { alpha[it].coerceIn(0, 255).toByte() })

        /** Reads "size:z:deflated-base64" and, from older snapshots, "size:raw-base64". */
        internal fun decode(s: String?): RearIcon? {
            if (s.isNullOrBlank()) return null
            return try {
                val colon = s.indexOf(':')
                val size = s.substring(0, colon).toInt()
                val rest = s.substring(colon + 1)
                if (rest.startsWith("z:")) {
                    val packed = Base64.getDecoder().decode(rest.substring(2))
                    val out = ByteArray(size * size)
                    val inflater = Inflater()
                    inflater.setInput(packed)
                    val n = inflater.inflate(out)
                    val clean = inflater.finished()
                    inflater.end()
                    if (n != out.size || !clean) null else RearIcon(size, out)
                } else {
                    RearIcon(size, Base64.getDecoder().decode(rest))
                }
            } catch (_: Exception) {
                null
            }
        }
    }
}

/**
 * What a media session is playing, which controls it takes and where playback is.
 *
 * Position is reported the way the player reports it: [positionMs] as of [positionUpdatedAt]
 * (SystemClock.elapsedRealtime, the same clock in every process), advancing at [speed] while
 * playing. A page shows the current position with [positionAt] and needs no update per second
 * from the main process: snapshots only change when the player says something new.
 */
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
    /** Track length in ms; 0 when the player does not say (a live stream). */
    val durationMs: Long = 0L,
    /** Position in ms as of [positionUpdatedAt]; -1 when the player does not say. */
    val positionMs: Long = -1L,
    /** How fast the position advances (1 = normal); 0 while paused or buffering. */
    val speed: Float = 0f,
    /** SystemClock.elapsedRealtime when [positionMs] was true. */
    val positionUpdatedAt: Long = 0L,
    /** The player takes [MediaActions.SEEK]. */
    val canSeek: Boolean = false,
    /** The cover art, as a small image file the main process wrote; null when there is none. */
    val artwork: RearArtwork? = null,
) {
    /** Whether a position is known at all. */
    val hasPosition: Boolean get() = positionMs >= 0L

    /**
     * Where playback is at [nowElapsedMs] (SystemClock.elapsedRealtime): the reported position
     * moved on at [speed] since it was reported, kept within the track. -1 when unknown.
     */
    fun positionAt(nowElapsedMs: Long): Long {
        if (positionMs < 0L) return -1L
        val moved = if (speed > 0f && nowElapsedMs > positionUpdatedAt) ((nowElapsedMs - positionUpdatedAt) * speed.toDouble()).toLong() else 0L
        val at = positionMs + moved
        return if (durationMs > 0L) at.coerceIn(0L, durationMs) else at.coerceAtLeast(0L)
    }

    internal fun toJsonObject(): JSONObject = JSONObject()
        .put("pkg", packageName)
        .put("app", appLabel)
        .put("title", title)
        .put("artist", artist)
        .put("playing", playing)
        .put("pp", canPlayPause)
        .put("next", canNext)
        .put("prev", canPrevious)
        .put("dur", durationMs)
        .put("pos", positionMs)
        .put("spd", speed.toDouble())
        .put("upd", positionUpdatedAt)
        .put("seek", canSeek)
        .apply { artwork?.let { put("art", JSONObject().put("path", it.path).put("ver", it.version)) } }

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
            durationMs = o.optLong("dur", 0L).coerceAtLeast(0L),
            positionMs = o.optLong("pos", -1L).coerceAtLeast(-1L),
            speed = o.optDouble("spd", 0.0).toFloat().takeIf { it.isFinite() && it >= 0f } ?: 0f,
            positionUpdatedAt = o.optLong("upd", 0L),
            canSeek = o.optBoolean("seek", false),
            artwork = o.optJSONObject("art")?.let { a ->
                val path = a.optString("path")
                val ver = a.optString("ver")
                if (path.isBlank() || ver.isBlank()) null else RearArtwork(path, ver)
            },
        )
    }
}

/**
 * Cover art handed across the process boundary as a file: a snapshot is JSON and cannot carry a
 * picture, so the main process writes a small downscaled image into this app's cache and sends
 * its [path]; [version] changes whenever the picture does. The `:rear` process is the same app
 * and reads it with [open].
 */
data class RearArtwork(val path: String, val version: String) {
    /**
     * The file, if it is one the kit wrote (inside this app's artwork folder) and still there;
     * null otherwise. Anything else named in a snapshot is ignored, whatever sent it.
     */
    fun open(cacheDir: File): File? {
        val dir = artworkDir(cacheDir).canonicalFile
        val f = runCatching { File(path).canonicalFile }.getOrNull() ?: return null
        return f.takeIf { it.parentFile == dir && it.isFile }
    }

    companion object {
        /** Where the main process keeps the current cover; nothing else is ever kept there. */
        fun artworkDir(cacheDir: File): File = File(cacheDir, "rear-artwork")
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

    /**
     * Dismiss every clearable notification of the last snapshot sent (what the rear display
     * lists), as "Clear" on the phone would. Takes no argument. Notifications that arrived after
     * that snapshot, and those that cannot be cleared, stay.
     */
    const val DISMISS_ALL = "notifications.dismissall"
}

/** The ids of the kit's media control actions, for [RearHost.requestAction]. */
object MediaActions {
    const val PLAY_PAUSE = "media.playpause"
    const val NEXT = "media.next"
    const val PREVIOUS = "media.previous"

    /**
     * Jump to a position. The argument is the position in whole milliseconds, as decimal digits
     * ("83000"); anything else is refused. Only for a session that [RearMedia.canSeek].
     */
    const val SEEK = "media.seek"
}

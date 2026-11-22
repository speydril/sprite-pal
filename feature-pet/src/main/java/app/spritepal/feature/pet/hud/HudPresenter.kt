package app.spritepal.feature.pet.hud

import app.spritepal.rear.RearMedia
import app.spritepal.rear.RearNotification
import app.spritepal.rear.RearSignals
import app.spritepal.stage.Hud
import app.spritepal.stage.HudBubble
import app.spritepal.stage.HudButton
import app.spritepal.stage.HudColors
import app.spritepal.stage.HudLayout
import app.spritepal.stage.HudList
import app.spritepal.stage.HudListRow
import app.spritepal.stage.HudStrip
import app.spritepal.stage.HudTray
import app.spritepal.stage.PixelFont
import app.spritepal.stage.PixelImage
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.roundToInt

/** Draws text for the HUD. The Android host handles any script; [PixelFontArt] only Latin. */
fun interface HudArt {
    /**
     * [text] on one line, [scale] font units tall (about [PixelFont.ROWS] x [scale] world
     * pixels), in [color], at most [maxWidth] wide (cut with an ellipsis). Null for nothing.
     */
    fun text(text: String, scale: Int, color: Int, maxWidth: Int): PixelImage?
}

/** Text in the hand-made pixel font only; characters it lacks are left out. */
object PixelFontArt : HudArt {
    override fun text(text: String, scale: Int, color: Int, maxWidth: Int): PixelImage? =
        PixelFont.render(PixelFont.fit(text, scale, maxWidth), scale, color)
}

/**
 * Decides what the HUD shows, from the latest [RearSignals] and the time: the clock; a bubble
 * for a notification that just alerted, for [BUBBLE_MS], after which it rests as an icon in the
 * tray until dismissed on the phone; the now-playing strip while music plays and for
 * [PAUSE_LINGER_MS] after it pauses, with a once-through marquee and press feedback; the
 * notification [list] that opens from the tray (while it shows, nothing bubbles and the tray
 * steps aside). Pure: time comes in as arguments, text is drawn through [art], so it is
 * unit-tested on the JVM. The result is a [Hud] value; an equal one means nothing to redraw.
 */
class HudPresenter(private val art: HudArt) {

    /** The notification list: its touches go straight to it (see [NotificationList]). */
    val list = NotificationList()

    private var signals = RearSignals.NONE
    private var layout: HudLayout? = null

    // ---- notifications
    private var seeded = false
    /**
     * Key -> the alert time already acknowledged (bubbled, or present when the page started).
     * Kept after a notification leaves the list (the last [SEEN_KEYS]), so one that comes back
     * unchanged (notifications switched off and on, access regranted) does not bubble again;
     * one really posted again has a newer alert time and does.
     */
    private val seen = object : LinkedHashMap<String, Long>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?) = size > SEEN_KEYS
    }
    private var bubbleKey: String? = null
    private var bubbleUntil = 0L
    private var bubbleSide = 1

    // ---- media
    private var wasPlaying = false
    private var pausedAt = Long.MIN_VALUE
    private var trackKey = ""
    private var stripWasVisible = false
    private var marqueeStart = 0L
    /** What the user just asked for with play/pause, shown until the player confirms it. */
    private var pendingPlaying: Boolean? = null
    private var pendingUntil = 0L
    private var pressed: HudButton? = null
    private var pressedAt = 0L
    private var flash: HudButton? = null
    private var flashUntil = 0L

    // ---- caches (bounded by what the signals hold)
    private val icons = HashMap<Any, PixelImage?>()
    private val labels = HashMap<Any, PixelImage?>()
    private var stripKey: Any? = null
    private var stripFull: PixelImage? = null
    private var stripCut: PixelImage? = null

    /** Music is playing, as the player reports it: the pet sways to it. */
    val musicPlaying: Boolean get() = signals.media?.playing == true

    fun setLayout(l: HudLayout) {
        if (l === layout) return
        layout = l
        list.setLayout(l)
        icons.clear()
        labels.clear()
        stripKey = null
    }

    /**
     * New signals at [nowMs]. Returns true when a notification just alerted (the pet may perk
     * up); [side] is where its bubble goes (+1 right of the head, -1 left). Notifications present
     * when the page first hears of them never bubble, nor do ones arriving while the list shows
     * (they appear at its top).
     */
    fun setSignals(s: RearSignals, nowMs: Long, side: Int): Boolean {
        signals = s
        val items = s.notifications
        list.setItems(items, nowMs)
        var alert = false
        if (!seeded) {
            items.forEach { seen[it.key] = it.alertTime }
            seeded = true
        } else {
            val fresh = items.filter { it.alertTime > (seen[it.key] ?: Long.MIN_VALUE) }
            items.forEach { seen[it.key] = max(seen[it.key] ?: Long.MIN_VALUE, it.alertTime) }
            fresh.maxByOrNull { it.alertTime }?.let { newest ->
                if (!list.visible(nowMs)) {
                    bubbleKey = newest.key
                    bubbleUntil = nowMs + BUBBLE_MS
                    bubbleSide = if (side < 0) -1 else 1
                }
                alert = true
            }
        }
        val keys = items.mapTo(HashSet()) { it.key }
        if (bubbleKey !in keys) bubbleKey = null
        if (icons.size > 64) icons.clear()
        if (labels.size > 64) labels.clear()

        val m = s.media
        val playing = m?.playing == true
        if (wasPlaying && !playing) pausedAt = nowMs
        if (playing || m == null) pausedAt = if (playing) Long.MIN_VALUE else pausedAt
        wasPlaying = playing
        if (pendingPlaying != null && (m == null || m.playing == pendingPlaying)) pendingPlaying = null
        return alert
    }

    /** Whether the strip shows at [nowMs]. */
    fun stripVisible(nowMs: Long): Boolean {
        val m = signals.media ?: return false
        return m.playing || pendingPlaying == true || (pausedAt != Long.MIN_VALUE && nowMs - pausedAt < PAUSE_LINGER_MS)
    }

    // ---- buttons

    /** A finger went down on [b]. */
    fun press(b: HudButton, nowMs: Long) {
        pressed = b
        pressedAt = nowMs
    }

    /** The finger left the button without pressing it. */
    fun cancelPress() {
        pressed = null
    }

    /**
     * The finger came up on the button pressed. Returns that button when it is one the player
     * takes (the caller then requests the action), null otherwise. Play/pause flips the symbol
     * at once and keeps it until the player confirms (or [PENDING_MS] passes).
     */
    fun release(nowMs: Long): HudButton? {
        val b = pressed ?: return null
        pressed = null
        flash = b
        flashUntil = max(nowMs, pressedAt + MIN_PRESS_MS)
        val m = signals.media ?: return null
        if (b !in enabled(m)) return null
        if (b == HudButton.PLAY_PAUSE) {
            pendingPlaying = !displayedPlaying(m, nowMs)
            pendingUntil = nowMs + PENDING_MS
        }
        return b
    }

    private fun displayedPlaying(m: RearMedia, nowMs: Long): Boolean =
        pendingPlaying?.takeIf { nowMs < pendingUntil } ?: m.playing

    private fun enabled(m: RearMedia): Set<HudButton> = buildSet {
        if (m.canPrevious) add(HudButton.PREVIOUS)
        if (m.canPlayPause) add(HudButton.PLAY_PAUSE)
        if (m.canNext) add(HudButton.NEXT)
    }

    // ---- the frame

    /**
     * What the HUD shows at [nowMs], local time [hour]:[minute] on [date]; [wallMs] is the wall
     * clock (epoch ms), for the list's "5 min".
     */
    fun hud(nowMs: Long, hour: Int, minute: Int, date: LocalDate, wallMs: Long = 0L): Hud {
        val clock = signals.clock?.let { ClockText.clock(hour, minute, date, it.use24Hour) }
        val l = layout ?: return Hud(clock = clock)
        // Swiped away in the list: gone from the tray too, while the phone catches up.
        val items = signals.notifications.filter { !list.isHidden(it.key) }

        val listFrame = list.frame(nowMs)
        if (listFrame != null || (bubbleKey != null && nowMs >= bubbleUntil)) bubbleKey = null
        val bubbleItem = bubbleKey?.let { k -> items.firstOrNull { it.key == k } }
        val bubble = bubbleItem?.let { n ->
            label(n, l)?.let { HudBubble(icon(n, l.iconSize), it, bubbleSide) }
        }
        val resting = items.filter { it !== bubbleItem }
        val tray = if (resting.isEmpty() || listFrame != null) null else {
            val shown = resting.take(l.trayMax).mapNotNull { icon(it, l.trayIconSize) ?: dot(l.trayIconSize, it.color) }
            HudTray(shown, more = resting.size - minOf(resting.size, l.trayMax))
        }
        val hudList = listFrame?.let { f ->
            HudList(
                rows = f.rows.map { listRow(it, l, wallMs) },
                count = f.count,
                scroll = f.scroll,
                reveal = f.reveal,
                closePressed = f.closePressed,
            )
        }
        // The list covers where the clock is (and the date would peek out beside it).
        return Hud(clock = if (hudList == null) clock else null, bubble = bubble, tray = tray, strip = strip(nowMs, l), list = hudList)
    }

    /** A list row: icon, app name and age, the sender; never the message. */
    private fun listRow(r: NotificationList.Row, l: HudLayout, wallMs: Long): HudListRow {
        val n = r.notification
        val age = cachedText(AgeText.of(n.alertTime, wallMs), l.listSmallScale, HudColors.LIST_QUIET, l.listTextWidth / 3)
        val app = cachedText(n.appLabel, l.listSmallScale, HudColors.LIST_QUIET, l.listTextWidth - (age?.width ?: 0) - l.listPad)
        val title = cachedText(n.title, l.listTitleScale, HudColors.INK, l.listTextWidth - if (n.clearable) 0 else l.listPinRoom)
        return HudListRow(
            icon = icon(n, l.listIconSize) ?: dot(l.listIconSize, n.color),
            app = app,
            title = title,
            age = age,
            clearable = n.clearable,
            slide = r.slide,
            shrink = r.shrink,
        )
    }

    private fun cachedText(text: String, scale: Int, color: Int, maxWidth: Int): PixelImage? {
        if (text.isBlank()) return null
        return labels.getOrPut(listOf(text, scale, color, maxWidth)) { art.text(text, scale, color, maxWidth) }
    }

    private fun strip(nowMs: Long, l: HudLayout): HudStrip? {
        val m = signals.media
        val visible = stripVisible(nowMs)
        if (!visible || m == null) {
            stripWasVisible = false
            return null
        }
        val key = "${m.packageName}|${m.title}|${m.artist}"
        if (key != trackKey || !stripWasVisible) {
            trackKey = key
            marqueeStart = nowMs
        }
        stripWasVisible = true
        if (pendingPlaying != null && nowMs >= pendingUntil) pendingPlaying = null
        val cacheKey = listOf(key, l.stripTextScale, l.stripTextWidth)
        if (cacheKey != stripKey) {
            stripKey = cacheKey
            val k = l.stripTextScale
            val title = art.text(m.title, k, HudColors.STRIP_TITLE, Int.MAX_VALUE)
            val artist = if (m.artist.isBlank()) null else art.text(" - ${m.artist}", k, HudColors.STRIP_ARTIST, Int.MAX_VALUE)
            stripFull = when {
                title != null && artist != null -> PixelImage.beside(title, artist, 0)
                else -> title ?: artist
            }
            stripCut = stripFull?.let { ellipsized(it, l.stripTextWidth, PixelFont.render("…", k, HudColors.STRIP_ARTIST)) }
        }
        val full = stripFull
        val overflow = (full?.width ?: 0) - l.stripTextWidth
        val speed = max(3, (MARQUEE_SCREEN_PX_PER_SEC / l.metrics.worldScale).roundToInt())
        val offset = if (overflow > 0) Marquee.offset(nowMs - marqueeStart, overflow, speed) else null
        val text = if (offset != null) full else if (overflow > 0) stripCut else full
        val shownPress = pressed ?: flash?.takeIf { nowMs < flashUntil }
        return HudStrip(
            text = text,
            scroll = offset ?: 0,
            playing = displayedPlaying(m, nowMs),
            pressed = shownPress,
            enabled = enabled(m),
        )
    }

    private fun label(n: RearNotification, l: HudLayout): PixelImage? {
        val text = n.title.ifBlank { n.appLabel }
        return labels.getOrPut(listOf(text, l.labelScale, l.labelMaxWidth)) {
            art.text(text, l.labelScale, HudColors.INK, l.labelMaxWidth)
        }
    }

    private fun icon(n: RearNotification, size: Int): PixelImage? {
        val icon = n.icon ?: return null
        val color = IconArt.colorOn(n.color, HudColors.INK)
        return icons.getOrPut(Triple(icon, size, color)) { IconArt.image(icon, size, color) }
    }

    /** A plain round dot for a notification without a drawable icon. */
    private fun dot(size: Int, accent: Int): PixelImage {
        val color = IconArt.colorOn(accent, HudColors.INK)
        return icons.getOrPut(Triple("dot", size, color)) {
            val r = size / 2f
            PixelImage(size, size, IntArray(size * size) { i ->
                val dx = i % size + 0.5f - r
                val dy = i / size + 0.5f - r
                if (dx * dx + dy * dy <= r * r * 0.5f) color else 0
            })
        }!!
    }

    companion object {
        const val BUBBLE_MS = 5_000L
        private const val SEEN_KEYS = 128
        const val PAUSE_LINGER_MS = 90_000L
        /** A tap shows the button pushed in at least this long. */
        const val MIN_PRESS_MS = 160L
        const val PENDING_MS = 2_500L
        const val MARQUEE_SCREEN_PX_PER_SEC = 36f
    }
}

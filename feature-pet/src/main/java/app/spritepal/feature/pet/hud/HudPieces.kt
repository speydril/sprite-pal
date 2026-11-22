package app.spritepal.feature.pet.hud

import app.spritepal.rear.RearIcon
import app.spritepal.stage.HudClock
import app.spritepal.stage.PixelImage
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.max

/*
 * Small pure pieces of the HUD: clock text, icon conversion, the marquee. No Android types, so
 * they are unit-tested on the JVM.
 */

/** The clock as the HUD shows it. English abbreviations: the pixel font has Latin letters only. */
object ClockText {
    private val DAYS = arrayOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    private val MONTHS = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    /** "09:41" / "21:41" in 24-hour form; "9:41" + "PM" in 12-hour form. */
    fun clock(hour: Int, minute: Int, date: LocalDate, use24Hour: Boolean): HudClock {
        val mm = minute.toString().padStart(2, '0')
        val time: String
        val suffix: String
        if (use24Hour) {
            time = "${hour.toString().padStart(2, '0')}:$mm"
            suffix = ""
        } else {
            val h12 = if (hour % 12 == 0) 12 else hour % 12
            time = "$h12:$mm"
            suffix = if (hour < 12) "AM" else "PM"
        }
        return HudClock(time, suffix, date(date))
    }

    /** "Sat 22 Nov". */
    fun date(d: LocalDate): String =
        "${DAYS[d.dayOfWeek.value - DayOfWeek.MONDAY.value]} ${d.dayOfMonth} ${MONTHS[d.monthValue - 1]}"
}

/** How long ago, as the notification list shows it: "now", "5 min", "2 h", "3 d". */
object AgeText {
    fun of(thenMs: Long, nowMs: Long): String {
        val min = (nowMs - thenMs) / 60_000L
        return when {
            min < 1 -> "now"
            min < 60 -> "$min min"
            min < 24 * 60 -> "${min / 60} h"
            else -> "${min / (24 * 60)} d"
        }
    }
}

/** A notification's alpha-mask icon as a coloured pixel image. */
object IconArt {
    /**
     * [icon] reduced to [size] x [size]: each target pixel averages the source pixels it covers
     * and is drawn in [color] when that is at least half opaque. Null when nothing is left.
     */
    fun image(icon: RearIcon, size: Int, color: Int): PixelImage? {
        val n = max(1, size)
        val src = icon.size
        val out = IntArray(n * n)
        var any = false
        for (ty in 0 until n) for (tx in 0 until n) {
            val x0 = tx * src / n
            val x1 = max(x0 + 1, (tx + 1) * src / n)
            val y0 = ty * src / n
            val y1 = max(y0 + 1, (ty + 1) * src / n)
            var sum = 0
            for (y in y0 until y1) for (x in x0 until x1) sum += icon.alphaAt(x, y)
            if (sum * 2 >= 255 * (x1 - x0) * (y1 - y0)) {
                out[ty * n + tx] = color or OPAQUE
                any = true
            }
        }
        return if (any) PixelImage(n, n, out) else null
    }

    /**
     * The colour to draw an app's icon in on the light bubble: its accent colour when it has one
     * that shows there, darkened when it is too pale, [ink] when it has none.
     */
    fun colorOn(accent: Int, ink: Int): Int {
        if (accent == 0 || accent ushr 24 == 0) return ink
        var r = (accent shr 16) and 0xFF
        var g = (accent shr 8) and 0xFF
        var b = accent and 0xFF
        while ((r * 299 + g * 587 + b * 114) / 1000 > 150) {
            r = r * 3 / 4; g = g * 3 / 4; b = b * 3 / 4
        }
        return OPAQUE or (r shl 16) or (g shl 8) or b
    }

    private const val OPAQUE = 0xFF000000.toInt()
}

/**
 * A once-through marquee for text wider than its window: rests at the start, scrolls to the end
 * at [speedPxPerSec], rests, then is done (and the caller shows the text cut with an ellipsis).
 * Moves in whole pixels, so each step is one redraw and the rests cost nothing.
 */
object Marquee {
    const val HOLD_START_MS = 2_000L
    const val HOLD_END_MS = 1_500L

    /** The scroll offset [elapsedMs] after the marquee started, or null once it is over. */
    fun offset(elapsedMs: Long, overflowPx: Int, speedPxPerSec: Int): Int? {
        if (overflowPx <= 0 || elapsedMs < 0) return if (overflowPx <= 0) null else 0
        if (elapsedMs < HOLD_START_MS) return 0
        val scrollMs = overflowPx * 1000L / max(1, speedPxPerSec)
        val t = elapsedMs - HOLD_START_MS
        if (t < scrollMs) return (t * speedPxPerSec / 1000L).toInt().coerceAtMost(overflowPx)
        if (t < scrollMs + HOLD_END_MS) return overflowPx
        return null
    }
}

/** [img] cut to at most [maxWidth] columns at a gap between letters, followed by [ellipsis]. */
fun ellipsized(img: PixelImage, maxWidth: Int, ellipsis: PixelImage?): PixelImage {
    if (img.width <= maxWidth) return img
    val room = maxWidth - (ellipsis?.width ?: 0) - 1
    var cut = room.coerceAtMost(img.width - 1)
    // Back up to an empty column so no letter is cut in half.
    while (cut > 1 && img.columnUsed(cut - 1)) cut--
    while (cut > 1 && !img.columnUsed(cut - 1)) cut--
    if (cut <= 1) cut = room.coerceAtLeast(1)
    val head = img.cropWidth(cut)
    return if (ellipsis == null) head else PixelImage.beside(head, ellipsis, 1)
}

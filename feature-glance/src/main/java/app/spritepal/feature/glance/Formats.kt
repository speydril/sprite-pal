package app.spritepal.feature.glance

/** How long ago, as a card shows it: "now", "5 min", "2 h", "3 d". */
internal object RelativeTime {
    fun of(thenMs: Long, nowMs: Long): String {
        val min = (nowMs - thenMs) / 60_000L
        return when {
            min < 1 -> "now"
            min < 60 -> "$min min"
            min < 24 * 60 -> "${min / 60} h"
            else -> "${min / (24 * 60)} d"
        }
    }

    /** When [of] next reads differently for [thenMs], after [nowMs]: the next minute boundary. */
    fun nextChangeAt(thenMs: Long, nowMs: Long): Long {
        val elapsed = (nowMs - thenMs).coerceAtLeast(0L)
        return thenMs + (elapsed / 60_000L + 1) * 60_000L
    }
}

/** A position or a length: "0:42", "3:27", "1:02:03". */
internal object TimeText {
    fun of(ms: Long): String {
        val total = (ms.coerceAtLeast(0L)) / 1000L
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        val ss = s.toString().padStart(2, '0')
        return if (h > 0) "$h:${m.toString().padStart(2, '0')}:$ss" else "$m:$ss"
    }
}

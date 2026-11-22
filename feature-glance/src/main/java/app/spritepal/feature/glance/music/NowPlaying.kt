package app.spritepal.feature.glance.music

import app.spritepal.rear.RearMedia
import kotlin.math.abs

/**
 * What the player shows, from the latest [RearMedia]: what play/pause shows right after a tap
 * (the tap's result, until the player confirms or [PENDING_MS] passes), and where the progress
 * is after a scrub (the chosen position, until the player reports one near it or [PENDING_MS]
 * passes). Pure: two clocks come in as arguments, uptime for timers and elapsedRealtime for
 * playback positions.
 */
internal class NowPlaying {
    var media: RearMedia? = null
        private set

    private var pendingPlaying: Boolean? = null
    private var pendingPlayingUntil = 0L

    private var pendingSeekMs = -1L
    private var pendingSeekAt = 0L

    fun update(m: RearMedia?, elapsedMs: Long) {
        media = m
        if (pendingPlaying != null && (m == null || m.playing == pendingPlaying)) pendingPlaying = null
        if (pendingSeekMs >= 0 && (m == null || (m.hasPosition && abs(m.positionAt(elapsedMs) - pendingSeekMs) < SEEK_MATCH_MS))) pendingSeekMs = -1L
    }

    /** Whether play/pause shows "playing" (so offers pause) at [uptimeMs]. */
    fun displayedPlaying(uptimeMs: Long): Boolean =
        pendingPlaying?.takeIf { uptimeMs < pendingPlayingUntil } ?: (media?.playing == true)

    /** Play/pause tapped at [uptimeMs]: shows the result at once. False when the player takes no play/pause. */
    fun tapPlayPause(uptimeMs: Long): Boolean {
        val m = media ?: return false
        if (!m.canPlayPause) return false
        pendingPlaying = !displayedPlaying(uptimeMs)
        pendingPlayingUntil = uptimeMs + PENDING_MS
        return true
    }

    /** Scrubbed to [positionMs] at [elapsedMs]: shown there at once. False when the player cannot seek. */
    fun seek(positionMs: Long, elapsedMs: Long): Boolean {
        val m = media ?: return false
        if (!m.canSeek || m.durationMs <= 0L) return false
        pendingSeekMs = positionMs.coerceIn(0L, m.durationMs)
        pendingSeekAt = elapsedMs
        return true
    }

    /** Where the progress shows at [elapsedMs] (SystemClock.elapsedRealtime); -1 when unknown. */
    fun position(elapsedMs: Long): Long {
        val m = media ?: return -1L
        if (pendingSeekMs >= 0 && elapsedMs - pendingSeekAt < PENDING_MS) {
            val moved = if (m.speed > 0f) ((elapsedMs - pendingSeekAt) * m.speed).toLong() else 0L
            return (pendingSeekMs + moved).coerceIn(0L, m.durationMs.coerceAtLeast(pendingSeekMs))
        }
        return m.positionAt(elapsedMs)
    }

    companion object {
        const val PENDING_MS = 2_500L
        const val SEEK_MATCH_MS = 2_000L
    }
}

/** When the progress next needs drawing again. Pure. */
internal object PlaybackClock {
    /**
     * Milliseconds until the shown second (the time text, and a bar step) changes, for playback
     * at [positionMs] moving at [speed]; null while it stands still.
     */
    fun nextTickMs(positionMs: Long, speed: Float): Long? {
        if (speed <= 0f || positionMs < 0) return null
        val toNextSecond = 1000L - positionMs % 1000L
        return (toNextSecond / speed).toLong().coerceIn(MIN_TICK_MS, 1000L)
    }

    /** Share of the track played, 0..1; 0 when the length is unknown. */
    fun fraction(positionMs: Long, durationMs: Long): Float =
        if (durationMs <= 0L || positionMs < 0L) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

    private const val MIN_TICK_MS = 50L
}

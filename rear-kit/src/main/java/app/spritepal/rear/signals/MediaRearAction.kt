package app.spritepal.rear.signals

import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import androidx.annotation.StringRes
import app.spritepal.rear.MediaActions
import app.spritepal.rear.R
import app.spritepal.rear.RearAction
import app.spritepal.rear.RearActionScope

/**
 * Built-in: a transport control for the media session the signals report ([SignalHub]). Runs in
 * the main process, where that session's MediaController lives; needs no shell and is not
 * offered for swipes (pages put these on their own buttons).
 */
internal class MediaRearAction private constructor(
    override val id: String,
    @StringRes override val labelRes: Int,
    private val send: (MediaController) -> Unit,
) : RearAction {
    override val needsShell: Boolean get() = false
    override val offeredForGestures: Boolean get() = false

    override suspend fun run(scope: RearActionScope): String {
        val controller = SignalHub.mediaController() ?: return "no media session"
        send(controller)
        return "sent to ${controller.packageName}"
    }

    companion object {
        val PLAY_PAUSE = MediaRearAction(MediaActions.PLAY_PAUSE, R.string.rear_action_play_pause) { c ->
            val controls = c.transportControls
            if (MediaWatcher.isPlaying(c.playbackState)) controls.pause() else controls.play()
        }
        val NEXT = MediaRearAction(MediaActions.NEXT, R.string.rear_action_next) { it.transportControls.skipToNext() }
        val PREVIOUS = MediaRearAction(MediaActions.PREVIOUS, R.string.rear_action_previous) { it.transportControls.skipToPrevious() }

        val ALL: List<RearAction> = listOf(PLAY_PAUSE, NEXT, PREVIOUS, MediaSeekAction)
    }
}

/**
 * Built-in: jump to a position ([MediaActions.SEEK]) in the session the signals report. The
 * argument is the position in ms ([MediaSeek.parse]); the session must take seeking.
 */
internal object MediaSeekAction : RearAction {
    override val id = MediaActions.SEEK
    override val labelRes = R.string.rear_action_seek
    override val needsShell: Boolean get() = false
    override val offeredForGestures: Boolean get() = false

    override suspend fun run(scope: RearActionScope): String = "skipped, no position given"

    override suspend fun run(scope: RearActionScope, argument: String?): String {
        val position = MediaSeek.parse(argument) ?: return if (argument == null) run(scope) else "refused, not a position"
        val controller = SignalHub.mediaController() ?: return "no media session"
        val actions = controller.playbackState?.actions ?: 0L
        if (actions and PlaybackState.ACTION_SEEK_TO == 0L) return "skipped, ${controller.packageName} does not seek"
        val duration = controller.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        controller.transportControls.seekTo(MediaSeek.clamp(position, duration))
        return "sent to ${controller.packageName}"
    }
}

/** The argument of [MediaActions.SEEK]. Pure. */
internal object MediaSeek {
    /** Decimal digits only, at most ten (over three months of audio): the position in ms. */
    fun parse(argument: String?): Long? {
        if (argument == null || argument.length !in 1..10 || !argument.all { it in '0'..'9' }) return null
        return argument.toLongOrNull()
    }

    /** Within the track when its length is known (> 0). */
    fun clamp(positionMs: Long, durationMs: Long): Long =
        if (durationMs > 0L) positionMs.coerceIn(0L, durationMs) else positionMs.coerceAtLeast(0L)
}

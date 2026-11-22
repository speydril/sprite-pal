package app.spritepal.rear.signals

import android.media.session.MediaController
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

        val ALL = listOf(PLAY_PAUSE, NEXT, PREVIOUS)
    }
}

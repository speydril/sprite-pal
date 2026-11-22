package app.spritepal.rear.signals

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import app.spritepal.rear.RearMedia

/**
 * Follows the phone's media sessions (main process, on [handler]'s thread). Permitted by the
 * notification-access grant of [listener]. Watches every active session, so a second app that
 * starts playing takes over; [snapshot] reports the one that is playing, else the most recent.
 * [onChange] runs (on [handler]) whenever what it would report may have changed.
 */
internal class MediaWatcher(
    private val context: Context,
    private val listener: ComponentName,
    private val handler: Handler,
    private val artwork: ArtworkStore,
    private val onChange: () -> Unit,
) {
    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val watched = LinkedHashMap<MediaController, MediaController.Callback>()
    private val labels = HashMap<String, String>()

    /** The session [snapshot] describes; read from any thread by the media actions. */
    @Volatile var current: MediaController? = null
        private set

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list -> watch(list.orEmpty()) }

    /** Throws SecurityException when notification access is not granted. */
    fun start() {
        manager.addOnActiveSessionsChangedListener(sessionsListener, listener, handler)
        watch(manager.getActiveSessions(listener))
    }

    fun stop() {
        runCatching { manager.removeOnActiveSessionsChangedListener(sessionsListener) }
        watched.forEach { (c, cb) -> runCatching { c.unregisterCallback(cb) } }
        watched.clear()
        current = null
        artwork.clear()
    }

    private fun watch(list: List<MediaController>) {
        watched.forEach { (c, cb) -> runCatching { c.unregisterCallback(cb) } }
        watched.clear()
        for (c in list) {
            val cb = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) = onChange()
                override fun onMetadataChanged(metadata: MediaMetadata?) = onChange()
                override fun onSessionDestroyed() = onChange()
            }
            runCatching { c.registerCallback(cb, handler) }.onSuccess { watched[c] = cb }
        }
        onChange()
    }

    /** What is playing (or last played), or null when no session has anything to show. */
    fun snapshot(): RearMedia? {
        val candidates = watched.keys.filter { title(it).isNotEmpty() }
        val chosen = candidates.firstOrNull { isPlaying(it.playbackState) } ?: candidates.firstOrNull()
        current = chosen
        if (chosen == null) {
            artwork.clear()
            return null
        }
        val state = chosen.playbackState
        val actions = state?.actions ?: 0L
        val md = chosen.metadata
        return RearMedia(
            packageName = chosen.packageName,
            appLabel = label(chosen.packageName),
            title = title(chosen),
            artist = listOf(MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
                .firstNotNullOfOrNull { k -> md?.getString(k)?.trim()?.takeIf { it.isNotEmpty() } }.orEmpty(),
            playing = isPlaying(state),
            // Players that advertise nothing still take play/pause.
            canPlayPause = actions == 0L || actions and (PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE) != 0L,
            canNext = actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L,
            canPrevious = actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L,
            durationMs = md?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0L } ?: 0L,
            positionMs = state?.position?.takeIf { it >= 0L } ?: -1L,
            // Only real playback moves the position on; buffering and paused stand still.
            speed = if (state?.state == PlaybackState.STATE_PLAYING) state.playbackSpeed.coerceAtLeast(0f) else 0f,
            positionUpdatedAt = state?.lastPositionUpdateTime ?: 0L,
            canSeek = actions and PlaybackState.ACTION_SEEK_TO != 0L,
            artwork = artwork.artworkFor(chosen.packageName, md),
        )
    }

    private fun title(c: MediaController): String {
        val md = c.metadata ?: return ""
        return (md.getString(MediaMetadata.METADATA_KEY_TITLE) ?: md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE))
            ?.trim().orEmpty()
    }

    private fun label(pkg: String): String = labels.getOrPut(pkg) { appLabel(context, pkg) }

    companion object {
        fun isPlaying(state: PlaybackState?): Boolean = when (state?.state) {
            PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING, PlaybackState.STATE_CONNECTING,
            PlaybackState.STATE_FAST_FORWARDING, PlaybackState.STATE_REWINDING,
            PlaybackState.STATE_SKIPPING_TO_NEXT, PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
            PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM -> true
            else -> false
        }
    }
}

/** The launcher name of [pkg], or a readable guess from the package name. */
internal fun appLabel(context: Context, pkg: String): String = runCatching {
    val pm = context.packageManager
    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
}.getOrNull()?.takeIf { it.isNotBlank() } ?: pkg.substringAfterLast('.').replaceFirstChar { it.uppercaseChar() }

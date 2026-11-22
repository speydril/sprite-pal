package app.spritepal.feature.glance.music

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import app.spritepal.feature.glance.compose.HostedComposeView
import app.spritepal.feature.glance.ui.GlanceSurface
import app.spritepal.feature.glance.ui.glanceEnv
import app.spritepal.rear.MediaActions
import app.spritepal.rear.RearGeometry
import app.spritepal.rear.RearHost
import app.spritepal.rear.RearMedia
import app.spritepal.rear.RearPageInstance
import app.spritepal.rear.RearSignals

/**
 * The player as a live page: what is playing and its controls, or that nothing is. It stays up
 * on a dimmed display while music plays, and gives way to the home page otherwise.
 */
internal class MusicPageInstance(private val host: RearHost) : RearPageInstance, MusicUi {
    private val model = NowPlaying()
    private val handler = Handler(Looper.getMainLooper())
    private val settle = Runnable { version++ }
    private var env by mutableStateOf(glanceEnv(host.context, null))
    private var bar: Rect? = null

    override var media: RearMedia? by mutableStateOf(null)
        private set
    override var version: Int by mutableIntStateOf(0)
        private set

    override val view: View = HostedComposeView(host.context) { GlanceSurface(env) { MusicScreen(this) } }

    override fun onGeometry(geometry: RearGeometry?) {
        env = glanceEnv(host.context, geometry)
    }

    override fun onSignals(signals: RearSignals) {
        val m = signals.media
        model.update(m, SystemClock.elapsedRealtime())
        if (m?.artwork?.version != media?.artwork?.version && m?.artwork == null) ArtworkCache.clear()
        media = m
        version++
    }

    override val holdsDeck: Boolean get() = media?.playing == true

    /** A drag along the progress bar scrubs: never a swipe to the next page. */
    override fun claimsTouchExclusively(x: Float, y: Float): Boolean =
        media?.canSeek == true && bar?.contains(androidx.compose.ui.geometry.Offset(x, y)) == true

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
    }

    // ---- MusicUi

    override fun displayedPlaying(): Boolean = model.displayedPlaying(SystemClock.uptimeMillis())

    override fun position(elapsedMs: Long): Long = model.position(elapsedMs)

    override fun playPause() {
        if (!model.tapPlayPause(SystemClock.uptimeMillis())) return
        host.requestAction(MediaActions.PLAY_PAUSE)
        bump()
    }

    override fun next() {
        if (media?.canNext == true) host.requestAction(MediaActions.NEXT)
    }

    override fun previous() {
        if (media?.canPrevious == true) host.requestAction(MediaActions.PREVIOUS)
    }

    override fun seek(positionMs: Long) {
        if (!model.seek(positionMs, SystemClock.elapsedRealtime())) return
        host.requestAction(MediaActions.SEEK, positionMs.coerceAtLeast(0L).toString())
        bump()
    }

    override fun onBarBounds(bounds: Rect?) {
        bar = bounds
    }

    /** Shows a tap's result now, and the truth again if the player never confirms it. */
    private fun bump() {
        version++
        handler.removeCallbacks(settle)
        handler.postDelayed(settle, NowPlaying.PENDING_MS + 50)
    }
}

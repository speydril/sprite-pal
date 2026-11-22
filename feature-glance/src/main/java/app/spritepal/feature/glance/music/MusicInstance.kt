package app.spritepal.feature.glance.music

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.spritepal.feature.glance.ui.glanceView
import app.spritepal.rear.MediaActions
import app.spritepal.rear.RearGeometry
import app.spritepal.rear.RearMedia
import app.spritepal.rear.RearSheetHost
import app.spritepal.rear.RearSheetInstance
import app.spritepal.rear.RearSignals

/**
 * The player as a live sheet, with the now-playing pill as its handle. Openable while a media
 * session exists; the pill shows while playing and for a while after a pause ([NowPlaying]).
 */
internal class MusicInstance(private val host: RearSheetHost) : RearSheetInstance, MusicUi {
    private val model = NowPlaying()
    private val handler = Handler(Looper.getMainLooper())
    private val recheck = Runnable { updateHandle() }
    private val settle = Runnable { version++ }
    private var geometry: RearGeometry? = null

    override var media: RearMedia? by mutableStateOf(null)
        private set
    override var version: Int by mutableIntStateOf(0)
        private set

    override val canOpen: Boolean get() = model.media != null

    override fun onGeometry(geometry: RearGeometry?) {
        this.geometry = geometry
    }

    override fun onSignals(signals: RearSignals) {
        val m = signals.media
        model.update(m, SystemClock.uptimeMillis(), SystemClock.elapsedRealtime())
        if (m?.artwork?.version != media?.artwork?.version && m?.artwork == null) ArtworkCache.clear()
        media = m
        version++
        updateHandle()
        if (m == null && host.isOpen) host.close()
    }

    private fun updateHandle() {
        val now = SystemClock.uptimeMillis()
        host.setHandleShown(model.pillShown(now))
        handler.removeCallbacks(recheck)
        model.pillRecheckAt()?.let { at -> if (at > now) handler.postDelayed(recheck, at - now + 1) }
    }

    override fun createView(context: Context): View = glanceView(context, geometry) { MusicPanel(this) }

    override fun createHandleView(context: Context): View = glanceView(context, geometry) { PillContent(this) }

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

    override fun open() = host.open()

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
    }

    /** Shows a tap's result now, and the truth again if the player never confirms it. */
    private fun bump() {
        version++
        handler.removeCallbacks(settle)
        handler.postDelayed(settle, NowPlaying.PENDING_MS + 50)
        updateHandle()
    }
}

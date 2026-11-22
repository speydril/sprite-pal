package app.spritepal.debug

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.SystemClock
import android.util.Log

/**
 * Debug builds only: stand-ins for a chat app and a music player, so the back screen's
 * notifications and music can be tried without either. Driven by [DebugRearReceiver].
 *
 * The notifications carry message text on purpose: it must never appear on the back screen.
 */
internal object DebugSignals {
    private const val TAG = "SpritePal/Debug"
    private const val CHANNEL = "debug_samples"

    /** [noClear]: flagged so the user cannot clear it (but not ongoing), like a pinned reminder. */
    private class Sender(val id: String, val name: String, val icon: Int, val color: Int, val noClear: Boolean = false)

    private val senders = listOf(
        Sender("anna", "Anna", android.R.drawable.stat_notify_chat, Color.rgb(0x25, 0xb0, 0x4f)),
        Sender("masha", "Маша Иванова", android.R.drawable.sym_action_chat, Color.rgb(0x2a, 0x7d, 0xe1)),
        Sender("li", "李小龙", android.R.drawable.sym_action_email, Color.rgb(0xd9, 0x30, 0x25)),
        Sender("party", "🎉 Party 🍕", android.R.drawable.stat_notify_more, Color.rgb(0x8e, 0x44, 0xd0)),
        Sender("ben", "Ben from accounting with a very long name", android.R.drawable.stat_notify_chat, Color.rgb(0x00, 0x96, 0x88)),
        Sender("pinned", "Dentist at 15:30", android.R.drawable.ic_lock_idle_alarm, Color.rgb(0xe0, 0x8a, 0x00), noClear = true),
    )

    fun senderIds() = senders.map { it.id }

    /** Posts a sample notification from [who] (an id from [senderIds]); each post alerts anew. */
    fun notify(context: Context, who: String): String {
        val s = senders.firstOrNull { it.id == who } ?: return "unknown sender $who; known: ${senderIds()}"
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Debug samples", NotificationManager.IMPORTANCE_DEFAULT))
        }
        val n = Notification.Builder(context, CHANNEL)
            .setSmallIcon(Icon.createWithResource("android", s.icon))
            .setContentTitle(s.name)
            .setContentText("SECRET message text that must never show on the back")
            .setColor(s.color)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .build()
        if (s.noClear) n.flags = n.flags or Notification.FLAG_NO_CLEAR
        nm.notify(TAG, idOf(s), n)
        return "posted ${s.name} (key ${keyOf(context, s)})"
    }

    /** The key the system gives it (for `--es cmd action --es id notifications.dismiss --es arg <key>`). */
    private fun keyOf(context: Context, s: Sender) = "0|${context.packageName}|${idOf(s)}|$TAG|${android.os.Process.myUid()}"

    fun cancel(context: Context, who: String?): String {
        val nm = context.getSystemService(NotificationManager::class.java)
        val list = if (who == null) senders else senders.filter { it.id == who }
        list.forEach { nm.cancel(TAG, idOf(it)) }
        return "cancelled ${list.map { it.id }}"
    }

    private fun idOf(s: Sender) = 9000 + senders.indexOf(s)

    // ------------------------------------------------------------------ media

    /** A stand-in track: [hue] colours its generated cover. */
    private class Track(val title: String, val artist: String, val durationMs: Long, val hue: Float)

    private var session: MediaSession? = null
    private var playing = false
    private var track = 0
    private var withArt = true
    private var seekable = true
    /** Where playback was at [positionAt] (elapsedRealtime). */
    private var position = 0L
    private var positionAt = 0L
    private var tracks = listOf(
        Track("Bohemian Rhapsody", "Queen", 354_000, 18f),
        Track("Smells Like Teen Spirit", "Nirvana", 301_000, 200f),
        Track("Ода к радости", "Бетховен", 245_000, 280f),
    )

    /**
     * A playing session. [title]/[artist] replace the first track; [art] false: no cover;
     * [seek] false: the session takes no seeking (the player shows a plain progress bar).
     */
    fun mediaStart(context: Context, title: String?, artist: String?, art: Boolean = true, seek: Boolean = true): String {
        if (title != null) tracks = listOf(Track(title, artist ?: "", 215_000, 140f)) + tracks.drop(1)
        withArt = art
        seekable = seek
        val s = session ?: MediaSession(context.applicationContext, "SpritePalDebug").also { ms ->
            ms.setCallback(object : MediaSession.Callback() {
                override fun onPlay() { log("session: play"); setPlaying(true) }
                override fun onPause() { log("session: pause"); setPlaying(false) }
                override fun onSkipToNext() { log("session: next"); skip(1) }
                override fun onSkipToPrevious() { log("session: previous"); skip(-1) }
                override fun onSeekTo(pos: Long) { log("session: seek $pos"); seekTo(pos) }
            })
            session = ms
        }
        s.isActive = true
        track = 0
        position = 0L
        positionAt = SystemClock.elapsedRealtime()
        publishMetadata()
        setPlaying(true)
        return "media session playing ${tracks[track].title}"
    }

    fun mediaToggle(): String {
        if (session == null) return "no session; send media-start first"
        setPlaying(!playing)
        return "media ${if (playing) "playing" else "paused"}"
    }

    fun mediaStop(): String {
        session?.run { isActive = false; release() }
        session = null
        playing = false
        return "media session released"
    }

    private fun now(): Long = if (playing) position + (SystemClock.elapsedRealtime() - positionAt) else position

    private fun skip(d: Int) {
        track = Math.floorMod(track + d, tracks.size)
        position = 0L
        positionAt = SystemClock.elapsedRealtime()
        publishMetadata()
        setPlaying(true)
    }

    private fun seekTo(pos: Long) {
        position = pos.coerceIn(0L, tracks[track].durationMs)
        positionAt = SystemClock.elapsedRealtime()
        publishState()
    }

    private fun publishMetadata() {
        val t = tracks[track]
        val b = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, t.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, t.artist)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, t.durationMs)
        if (withArt) b.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, cover(t))
        session?.setMetadata(b.build())
    }

    private fun setPlaying(on: Boolean) {
        position = now()
        positionAt = SystemClock.elapsedRealtime()
        playing = on
        publishState()
    }

    private fun publishState() {
        var actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS
        if (seekable) actions = actions or PlaybackState.ACTION_SEEK_TO
        session?.setPlaybackState(
            PlaybackState.Builder()
                .setState(if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, position, if (playing) 1f else 0f, positionAt)
                .setActions(actions)
                .build(),
        )
    }

    /** A made-up cover: a two-tone gradient with a record on it, coloured per track. */
    private fun cover(t: Track): Bitmap {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val a = Color.HSVToColor(floatArrayOf(t.hue, 0.75f, 0.95f))
        val b = Color.HSVToColor(floatArrayOf((t.hue + 50f) % 360f, 0.85f, 0.35f))
        c.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), a, b, Shader.TileMode.CLAMP) })
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.argb(200, 12, 12, 16)
        c.drawCircle(size * 0.62f, size * 0.58f, size * 0.34f, p)
        p.color = a
        c.drawCircle(size * 0.62f, size * 0.58f, size * 0.11f, p)
        p.color = Color.argb(230, 255, 255, 255)
        c.drawCircle(size * 0.62f, size * 0.58f, size * 0.025f, p)
        return bmp
    }

    private fun log(s: String) = Log.i(TAG, s)
}

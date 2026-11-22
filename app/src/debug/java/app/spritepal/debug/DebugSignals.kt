package app.spritepal.debug

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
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

    private var session: MediaSession? = null
    private var playing = false
    private var track = 0
    private var tracks = listOf("Bohemian Rhapsody" to "Queen", "Smells Like Teen Spirit" to "Nirvana", "Ода к радости" to "Бетховен")

    fun mediaStart(context: Context, title: String?, artist: String?): String {
        if (title != null) tracks = listOf(title to (artist ?: "")) + tracks.drop(1)
        val s = session ?: MediaSession(context.applicationContext, "SpritePalDebug").also { ms ->
            ms.setCallback(object : MediaSession.Callback() {
                override fun onPlay() { log("session: play"); setPlaying(true) }
                override fun onPause() { log("session: pause"); setPlaying(false) }
                override fun onSkipToNext() { log("session: next"); skip(1) }
                override fun onSkipToPrevious() { log("session: previous"); skip(-1) }
            })
            session = ms
        }
        s.isActive = true
        track = 0
        publishMetadata()
        setPlaying(true)
        return "media session playing ${tracks[track]}"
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

    private fun skip(d: Int) {
        track = Math.floorMod(track + d, tracks.size)
        publishMetadata()
        setPlaying(true)
    }

    private fun publishMetadata() {
        val (t, a) = tracks[track]
        session?.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, t)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, a)
                .build(),
        )
    }

    private fun setPlaying(on: Boolean) {
        playing = on
        session?.setPlaybackState(
            PlaybackState.Builder()
                .setState(if (on) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, 0L, 1f)
                .setActions(
                    PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS,
                )
                .build(),
        )
    }

    private fun log(s: String) = Log.i(TAG, s)
}

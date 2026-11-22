package app.spritepal.rear.signals

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.session.MediaController
import android.os.Handler
import android.os.HandlerThread
import android.service.notification.NotificationListenerService
import android.text.format.DateFormat
import android.util.Log
import app.spritepal.rear.PanelConfig
import app.spritepal.rear.PanelInfo
import app.spritepal.rear.RearActivity
import app.spritepal.rear.RearMedia
import app.spritepal.rear.RearNotification
import app.spritepal.rear.service.PanelNotification
import app.spritepal.rear.service.PanelState
import kotlinx.coroutines.CompletableDeferred

/**
 * Gathers [app.spritepal.rear.RearSignals] in the main process and sends them to the rear
 * display, the way the settings document travels: a package-scoped broadcast
 * ([RearActivity.ACTION_SIGNALS]) of one JSON snapshot whenever it changes, and the current one
 * again on request ([resend], when a page is created).
 *
 * It works only while the panel is on ([setActive], driven by PanelService): then it reads the
 * notifications the listener sees, follows media sessions and watches the clock format. While
 * the panel is off, listener callbacks (which the system delivers as long as access is granted)
 * return at once and nothing is sent. What [PanelInfo] switches off is not gathered either.
 *
 * Everything runs on one background thread; the public calls only post to it.
 */
internal object SignalHub {
    private const val TAG = "SpritePal/Signals"
    /** Notifications often come in bursts (a chat app posting a message and its summary). */
    private const val NOTIFICATION_SETTLE_MS = 200L
    private const val MEDIA_SETTLE_MS = 60L

    private val handler: Handler by lazy { Handler(HandlerThread("rear-signals").apply { start() }.looper) }

    // ---- state, on the handler thread only
    private var app: Context? = null
    private var active = false
    private var info = PanelInfo()
    private var listener: SignalListenerService? = null
    private var media: MediaWatcher? = null
    private var icons: IconMasks? = null
    private val alerts = AlertTracker()
    private val labels = HashMap<String, String>()
    private var notifications: List<RearNotification> = emptyList()
    private var mediaNow: RearMedia? = null
    private var lastSent: String? = null
    /** The notifications of the last snapshot sent: what the rear display may ask to dismiss. */
    private var sentNotifications: List<RearNotification> = emptyList()
    private var timeReceiverOn = false

    @Volatile private var mediaController: MediaController? = null

    private val rebuildNotifications = Runnable { rebuildNotifications(); send() }
    private val refreshMedia = Runnable {
        // A player's session can go away, or hand over something odd, between the callback and
        // this read: keep what was shown rather than take the signals thread down.
        runCatching { mediaNow = media?.snapshot(); mediaController = media?.current }
            .onFailure { Log.w(TAG, "media not readable: $it") }
        send()
    }

    /** The clock format or the language changed: the snapshot carries the format. */
    private val timeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            handler.post { send() }
        }
    }

    // ============================================================== calls from other threads

    /** The panel service started (true) or stopped (false). */
    fun setActive(context: Context, on: Boolean) {
        val ctx = context.applicationContext
        handler.post {
            app = ctx
            if (on == active) return@post
            active = on
            Log.i(TAG, if (on) "active" else "inactive")
            if (on) info = PanelState.savedPanel(ctx).info
            reconcile()
            if (on) send() else {
                lastSent = null
                sentNotifications = emptyList()
            }
        }
    }

    /** New settings were saved (whether or not the panel is on). */
    fun onConfig(context: Context, panel: PanelConfig) {
        val ctx = context.applicationContext
        handler.post {
            app = ctx
            if (panel.info == info) return@post
            info = panel.info
            if (!active) return@post
            reconcile()
            send()
        }
    }

    /** Send the current snapshot even if it was sent before (a page was just created). */
    fun resend(context: Context) {
        val ctx = context.applicationContext
        handler.post {
            app = ctx
            lastSent = null
            if (active) send()
        }
    }

    fun listenerConnected(service: SignalListenerService) {
        handler.post {
            listener = service
            if (app == null) app = service.applicationContext
            reconcile()
            if (active) send()
        }
    }

    fun listenerDisconnected(service: SignalListenerService) {
        handler.post {
            if (listener !== service) return@post
            listener = null
            reconcile()
            if (active) send()
        }
    }

    fun notificationsChanged() {
        handler.post {
            if (!active || !info.notifications || listener == null) return@post
            handler.removeCallbacks(rebuildNotifications)
            handler.postDelayed(rebuildNotifications, NOTIFICATION_SETTLE_MS)
        }
    }

    /**
     * Dismiss the notification [key] on the phone, if it is in the last snapshot sent and may be
     * cleared ([NotificationFilter.mayDismiss]). The listener's removal callback then sends a
     * snapshot without it. Any thread; returns a line for the log (never the notification's
     * contents).
     */
    suspend fun dismiss(key: String): String {
        val done = CompletableDeferred<String>()
        handler.post { done.complete(dismissNow(key)) }
        return done.await()
    }

    /**
     * Dismiss every clearable notification of the last snapshot sent
     * ([NotificationFilter.dismissibleKeys]). Any thread; returns a line for the log.
     */
    suspend fun dismissAll(): String {
        val done = CompletableDeferred<String>()
        handler.post { done.complete(dismissAllNow()) }
        return done.await()
    }

    /** The session the media actions control; null when there is none. Any thread. */
    fun mediaController(): MediaController? = mediaController

    /** One line for the diagnostics report. */
    fun describe(): String =
        "signals: active=$active listener=${listener != null} notifications=${notifications.size} media=${mediaNow?.let { "${it.packageName} playing=${it.playing}" } ?: "none"} info=$info"

    // ============================================================== on the handler thread

    /** Starts and stops the sources so exactly what is wanted runs. */
    private fun reconcile() {
        val ctx = app ?: return
        val l = listener
        val wantNotifications = active && info.notifications && l != null
        val wantMedia = active && info.music && l != null
        val wantClock = active && info.clock

        if (wantNotifications) {
            if (icons == null) icons = IconMasks(ctx)
            rebuildNotifications()
        } else {
            handler.removeCallbacks(rebuildNotifications)
            notifications = emptyList()
            alerts.clear()
            if (!active) icons = null
        }

        if (wantMedia && media == null) {
            val watcher = MediaWatcher(ctx, ComponentName(ctx, SignalListenerService::class.java), handler, ArtworkStore(ctx.cacheDir)) {
                handler.removeCallbacks(refreshMedia)
                handler.postDelayed(refreshMedia, MEDIA_SETTLE_MS)
            }
            try {
                watcher.start()
                media = watcher
                mediaNow = watcher.snapshot()
                mediaController = watcher.current
            } catch (e: SecurityException) {
                Log.w(TAG, "media sessions not readable: $e")
                watcher.stop()
            }
        } else if (!wantMedia && media != null) {
            media?.stop()
            media = null
            handler.removeCallbacks(refreshMedia)
        }
        if (!wantMedia) {
            mediaNow = null
            mediaController = null
        }

        if (wantClock != timeReceiverOn) {
            timeReceiverOn = wantClock
            if (wantClock) {
                ctx.registerReceiver(
                    timeReceiver,
                    IntentFilter().apply {
                        addAction(Intent.ACTION_TIME_CHANGED) // also sent when the 24-hour setting flips
                        addAction(Intent.ACTION_LOCALE_CHANGED)
                    },
                    null, handler,
                )
            } else {
                runCatching { ctx.unregisterReceiver(timeReceiver) }
            }
        }
    }

    private fun rebuildNotifications() {
        val ctx = app ?: return
        val l = listener ?: return
        val maskOf = icons ?: return
        val sbns = try {
            l.activeNotifications.orEmpty()
        } catch (e: Exception) {
            // Not bound (any more): the disconnect callback follows.
            Log.w(TAG, "could not read notifications: $e")
            return
        }
        val ranking = runCatching { l.currentRanking }.getOrNull()
        val own = ctx.packageName
        val list = ArrayList<RearNotification>(sbns.size)
        for (sbn in sbns) {
            val r = ranking?.let { map -> NotificationListenerService.Ranking().takeIf { map.getRanking(sbn.key, it) } }
            if (!NotificationFilter.worthShowing(SignalListenerService.facts(sbn, r), own, PanelNotification.CHANNEL)) continue
            val n = sbn.notification
            val onlyOnce = n.flags and android.app.Notification.FLAG_ONLY_ALERT_ONCE != 0
            val title = n.extras?.getCharSequence(android.app.Notification.EXTRA_TITLE)
                ?.takeIf { it.isNotBlank() }
                ?: n.extras?.getCharSequence(android.app.Notification.EXTRA_CONVERSATION_TITLE)
            list += RearNotification(
                key = sbn.key,
                packageName = sbn.packageName,
                appLabel = labels.getOrPut(sbn.packageName) { appLabel(ctx, sbn.packageName) },
                title = NotificationFilter.cleanTitle(title),
                postTime = sbn.postTime,
                alertTime = alerts.alertTime(sbn.key, sbn.postTime, onlyOnce),
                color = n.color,
                icon = maskOf.maskOf(n.smallIcon, "${sbn.key}@${sbn.postTime}"),
                clearable = sbn.isClearable,
            )
        }
        alerts.retain(list.mapTo(HashSet()) { it.key })
        notifications = list
    }

    private fun dismissNow(key: String): String {
        val l = listener ?: return "no notification access"
        if (!active) return "skipped, inactive"
        if (!NotificationFilter.mayDismiss(key, sentNotifications)) return "skipped, not shown or not clearable"
        return try {
            l.cancelNotification(key)
            "dismissed"
        } catch (e: Exception) {
            // Not bound (any more): the disconnect callback follows.
            "failed: ${e.javaClass.simpleName}"
        }
    }

    private fun dismissAllNow(): String {
        val l = listener ?: return "no notification access"
        if (!active) return "skipped, inactive"
        val keys = NotificationFilter.dismissibleKeys(sentNotifications)
        if (keys.isEmpty()) return "nothing to dismiss"
        return try {
            l.cancelNotifications(keys.toTypedArray())
            "dismissed ${keys.size}"
        } catch (e: Exception) {
            "failed: ${e.javaClass.simpleName}"
        }
    }

    private fun send() {
        val ctx = app ?: return
        if (!active) return
        val signals = SignalComposer.compose(info, DateFormat.is24HourFormat(ctx), notifications, mediaNow)
        val json = signals.toJson()
        sentNotifications = signals.notifications
        if (json == lastSent) return
        lastSent = json
        Log.d(TAG, "sent ${json.length} chars: ${signals.notifications.size} notifications, media=${signals.media != null}, clock=${signals.clock != null}")
        ctx.sendBroadcast(Intent(RearActivity.ACTION_SIGNALS).setPackage(ctx.packageName).putExtra(RearActivity.EXTRA_SIGNALS, json))
    }
}

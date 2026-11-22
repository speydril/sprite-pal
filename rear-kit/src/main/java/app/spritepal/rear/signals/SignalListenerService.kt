package app.spritepal.rear.signals

import android.app.Notification
import android.app.NotificationManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * The system binds this (main process) once the user grants notification access; the same grant
 * lets [MediaWatcher] see media sessions. It only tells [SignalHub] that something changed: the
 * hub reads the current notifications itself, and does nothing at all while the panel is off.
 */
internal class SignalListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        SignalHub.listenerConnected(this)
    }

    override fun onListenerDisconnected() {
        SignalHub.listenerDisconnected(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        SignalHub.notificationsChanged()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        SignalHub.notificationsChanged()
    }

    override fun onDestroy() {
        SignalHub.listenerDisconnected(this)
        super.onDestroy()
    }

    companion object {
        /** Reads the facts [NotificationFilter] decides on. Never touches the notification's text. */
        fun facts(sbn: StatusBarNotification, ranking: Ranking?): NotificationFacts {
            val n = sbn.notification
            val flags = n.flags
            return NotificationFacts(
                packageName = sbn.packageName,
                channelId = n.channelId,
                clearable = sbn.isClearable,
                ongoing = sbn.isOngoing || flags and Notification.FLAG_ONGOING_EVENT != 0,
                foregroundService = flags and Notification.FLAG_FOREGROUND_SERVICE != 0,
                groupSummary = flags and Notification.FLAG_GROUP_SUMMARY != 0,
                // Without a ranking the importance is unknown: assume it alerts.
                importance = ranking?.importance ?: NotificationManager.IMPORTANCE_DEFAULT,
                media = n.extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true ||
                    n.category == Notification.CATEGORY_TRANSPORT,
                // Hidden from the lock screen, by the app or by the user for this channel: not for
                // the back of the phone either.
                secret = n.visibility == Notification.VISIBILITY_SECRET ||
                    ranking?.lockscreenVisibilityOverride == Notification.VISIBILITY_SECRET,
                suspended = ranking?.isSuspended == true,
            )
        }
    }
}

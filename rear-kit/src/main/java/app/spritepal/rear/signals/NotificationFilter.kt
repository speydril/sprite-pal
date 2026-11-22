package app.spritepal.rear.signals

import app.spritepal.rear.PanelInfo
import app.spritepal.rear.RearClock
import app.spritepal.rear.RearMedia
import app.spritepal.rear.RearNotification
import app.spritepal.rear.RearSignals

/**
 * What [NotificationFilter] needs to know about one posted notification, read from the
 * StatusBarNotification and its ranking by [SignalListenerService]. Plain data, so the rules can
 * be unit-tested without Android.
 */
internal data class NotificationFacts(
    val packageName: String,
    val channelId: String?,
    /** The user can swipe it away (false for ongoing and no-clear notifications). Shown either way; carried along. */
    val clearable: Boolean,
    val ongoing: Boolean,
    val foregroundService: Boolean,
    val groupSummary: Boolean,
    /** The channel importance from the ranking (NotificationManager.IMPORTANCE_*). */
    val importance: Int,
    /** A media-style notification: the media session it belongs to is shown on its own. */
    val media: Boolean,
    /** Visibility SECRET: the user does not want it shown on a lock screen, so not here either. */
    val secret: Boolean,
    /** The app is suspended: the system hides its notifications. */
    val suspended: Boolean,
)

/** Which notifications are worth a glance on the rear display. */
internal object NotificationFilter {
    /** NotificationManager.IMPORTANCE_DEFAULT: the lowest importance that makes a sound. */
    const val IMPORTANCE_DEFAULT = 3

    /**
     * Skipped: ongoing or foreground-service notifications (a running timer, a download, this
     * panel's own status), group summaries (their children are shown), silent and minimised
     * ones (importance below default), media controls, secret ones, those of suspended apps,
     * and the kit's own status notification ([ownPackage] + [ownChannel]). Anything else is
     * shown, our own app's other notifications included, and so are alerting ones the user
     * cannot clear (a reminder flagged no-clear): they travel with clearable = false.
     */
    fun worthShowing(f: NotificationFacts, ownPackage: String, ownChannel: String): Boolean = when {
        f.packageName == ownPackage && f.channelId == ownChannel -> false
        f.ongoing || f.foregroundService -> false
        f.groupSummary -> false
        f.importance < IMPORTANCE_DEFAULT -> false
        f.media || f.secret || f.suspended -> false
        else -> true
    }

    /** Most recent alert first, then most recent post; capped at [RearSignals.MAX_NOTIFICATIONS]. */
    fun ordered(list: List<RearNotification>): List<RearNotification> =
        list.sortedWith(compareByDescending<RearNotification> { it.alertTime }.thenByDescending { it.postTime }.thenBy { it.key })
            .take(RearSignals.MAX_NOTIFICATIONS)

    /**
     * Whether a request to dismiss [key] may be carried out: only a notification in [shown] (the
     * last snapshot sent, so nothing the rear display was never told about) that the system lets
     * be cleared.
     */
    fun mayDismiss(key: String, shown: List<RearNotification>): Boolean =
        shown.any { it.key == key && it.clearable }

    /** What "dismiss all" cancels: the clearable ones of [shown] (the last snapshot sent), nothing else. */
    fun dismissibleKeys(shown: List<RearNotification>): List<String> =
        shown.filter { it.clearable }.map { it.key }

    /** Titles can be long (a whole subject line); nothing shows more than this. */
    const val MAX_TITLE = 60

    fun cleanTitle(raw: CharSequence?): String {
        val oneLine = raw?.toString().orEmpty().replace(Regex("\\s+"), " ").trim()
        if (oneLine.length <= MAX_TITLE) return oneLine
        // Do not cut a surrogate pair (an emoji) in half.
        var end = MAX_TITLE
        if (Character.isHighSurrogate(oneLine[end - 1])) end--
        return oneLine.substring(0, end).trimEnd() + "…"
    }
}

/**
 * Remembers when each notification last asked for attention. A new key alerts at its post time;
 * an update alerts again unless it is flagged "only alert once" (a progress bar or a quietly
 * refreshed summary), in which case it keeps its old alert time. Keys that are gone are forgotten.
 */
internal class AlertTracker {
    private class Seen(val postTime: Long, val alertTime: Long)

    private val seen = HashMap<String, Seen>()

    /** The alert time for [key], given its current [postTime] and whether it alerts only once. */
    fun alertTime(key: String, postTime: Long, onlyAlertOnce: Boolean): Long {
        val prev = seen[key]
        val alert = when {
            prev == null -> postTime
            postTime != prev.postTime && !onlyAlertOnce -> postTime
            else -> prev.alertTime
        }
        seen[key] = Seen(postTime, alert)
        return alert
    }

    /** Forget every key not in [current]. */
    fun retain(current: Set<String>) {
        seen.keys.retainAll(current)
    }

    fun clear() = seen.clear()
}

/** Puts a snapshot together from what was gathered, leaving out what the user switched off. */
internal object SignalComposer {
    fun compose(
        info: PanelInfo,
        use24Hour: Boolean,
        notifications: List<RearNotification>,
        media: RearMedia?,
    ): RearSignals = RearSignals(
        clock = if (info.clock) RearClock(use24Hour) else null,
        notifications = if (info.notifications) NotificationFilter.ordered(notifications) else emptyList(),
        media = if (info.music) media else null,
        notificationsEnabled = info.notifications,
    )
}

package app.spritepal.rear.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.annotation.StringRes
import app.spritepal.rear.R

/** What the ongoing notification says. Texts are kit strings an app may override. */
internal enum class PanelStatus(@param:StringRes val text: Int) {
    STARTING(R.string.rear_status_starting),
    ON(R.string.rear_status_on),
    NO_SHIZUKU(R.string.rear_status_no_shizuku),
    NO_PERMISSION(R.string.rear_status_no_permission),
    TROUBLE(R.string.rear_status_trouble),
    NO_DISPLAY(R.string.rear_status_no_display),
}

/**
 * The foreground notification of [PanelService]: what keeps the app alive while the panel is on.
 * Android requires one of every foreground service, but nobody needs to see this one (the panel
 * itself shows that it is on; a tile and the app switch it off), so the app does not ask for the
 * notification permission and Android keeps it out of the status bar and the shade. Its status
 * line and Stop button are what the system's list of active apps has to go on.
 */
internal class PanelNotification(private val service: Service) {
    @Volatile private var shown: PanelStatus? = null
    @Volatile private var closed = false

    /** Posts the current status again; needed on every start of a foreground service. */
    fun repost() = post(shown ?: PanelStatus.STARTING)

    fun show(status: PanelStatus) {
        // A tick that finishes after the service went away must not post it again.
        if (status == shown || closed) return
        post(status)
    }

    fun close() {
        closed = true
    }

    private fun post(status: PanelStatus) {
        shown = status
        val nm = service.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, service.getString(R.string.rear_channel_name), NotificationManager.IMPORTANCE_LOW),
            )
        }
        val stop = PendingIntent.getService(
            service, 1, Intent(service, PanelService::class.java).setAction(PanelService.ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val open = service.packageManager.getLaunchIntentForPackage(service.packageName)?.let {
            PendingIntent.getActivity(service, 2, it, PendingIntent.FLAG_IMMUTABLE)
        }
        val n = Notification.Builder(service, CHANNEL)
            .setSmallIcon(R.drawable.rear_ic_status)
            .setContentTitle(service.applicationInfo.loadLabel(service.packageManager))
            .setContentText(service.getString(status.text))
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, service.getString(R.string.rear_action_stop), stop).build())
            .build()
        try {
            service.startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } catch (e: Exception) {
            // e.g. ForegroundServiceStartNotAllowedException when started from the background.
            RearLog.record("startForeground failed: $e")
        }
    }

    internal companion object {
        const val CHANNEL = "panel"
        const val NOTIFICATION_ID = 17
    }
}

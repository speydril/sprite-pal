package app.spritepal.rear.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.spritepal.rear.RearController

/**
 * Brings the watchdog back after a reboot or an app update, only if the panel was on. Shizuku
 * itself does not survive a reboot, so the service will usually just wait (notification says
 * so) until the user restarts Shizuku; it never wakes the rear display on its own.
 */
internal class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> Unit
            else -> return
        }
        RearController.sync(context)
        if (!PanelState.isOn(context)) return
        RearLog.record("restarting after ${intent.action}")
        runCatching { PanelService.start(context, wake = false) }
            .onFailure { RearLog.record("could not start PanelService: $it") }
    }
}

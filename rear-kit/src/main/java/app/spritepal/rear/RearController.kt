package app.spritepal.rear

import android.app.Activity
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.PowerManager
import android.provider.Settings
import app.spritepal.rear.service.Diagnostics
import app.spritepal.rear.service.PanelService
import app.spritepal.rear.service.PanelState
import app.spritepal.rear.service.RearLog
import app.spritepal.rear.service.XiaomiRearScreen
import app.spritepal.rear.shell.ShizukuBridge
import app.spritepal.rear.signals.SignalHub
import app.spritepal.rear.signals.SignalListenerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The one entry point for a settings UI (main process only).
 *
 * [running] is the user's intent ("the panel is on"), persisted across reboots; whether the panel
 * is actually visible right now is in [diagnostics]. It is loaded from storage by the first call
 * that takes a Context: call [status] when the settings screen opens.
 */
object RearController {

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var appContext: Context? = null

    fun status(context: Context): SetupStatus {
        val ctx = sync(context)
        val dm = ctx.getSystemService(DisplayManager::class.java)
        val pm = ctx.getSystemService(PowerManager::class.java)
        val xiaomi = XiaomiRearScreen.state(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        return SetupStatus(
            shizukuInstalled = ShizukuBridge.isInstalled(ctx),
            shizukuRunning = ShizukuBridge.isRunning(),
            shizukuGranted = ShizukuBridge.isGranted(),
            xiaomiRearAppPresent = xiaomi == XiaomiRearAppState.ACTIVE,
            batteryUnrestricted = pm.isIgnoringBatteryOptimizations(ctx.packageName),
            rearDisplayPresent = dm.getDisplay(PanelState.displayId(ctx)) != null,
            xiaomiRearAppInstalled = xiaomi != XiaomiRearAppState.ABSENT,
            notificationAccess = runCatching { nm.isNotificationListenerAccessGranted(listenerComponent(ctx)) }.getOrDefault(false),
            xiaomiAsideWanted = XiaomiRearScreen.wanted(ctx),
        )
    }

    /**
     * Opens the system screen where the user grants notification access (needed only for
     * notifications and music on the panel): this app's own switch where the system has that
     * screen, otherwise the list of all apps with access. False when neither could be opened.
     */
    fun openNotificationAccessSettings(context: Context): Boolean {
        val ctx = sync(context)
        val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, listenerComponent(ctx).flattenToString())
        val list = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        return listOf(detail, list).any { intent ->
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
                true
            } catch (_: ActivityNotFoundException) {
                false
            } catch (_: SecurityException) {
                false
            }
        }
    }

    private fun listenerComponent(ctx: Context) = ComponentName(ctx, SignalListenerService::class.java)

    /**
     * Shows Shizuku's permission dialog when Shizuku is running (true: shown, or already
     * granted); otherwise opens the Shizuku app (if installed) so the user can start it, and
     * returns false.
     */
    fun requestShizukuPermission(context: Context): Boolean {
        sync(context)
        if (ShizukuBridge.requestPermission()) return true
        context.packageManager.getLaunchIntentForPackage(ShizukuBridge.SHIZUKU_PACKAGE)?.let {
            if (context !is Activity) it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(it) }
        }
        return false
    }

    /** Turn the panel on: persists the choice and lights the rear display (explicit user start). */
    fun start(context: Context, config: RearConfig) {
        val ctx = sync(context)
        PanelState.setOn(ctx, true, config)
        _running.value = true
        RearLog.record("start requested")
        PanelService.start(ctx, wake = true)
    }

    fun stop(context: Context) {
        val ctx = sync(context)
        PanelState.setOn(ctx, false)
        _running.value = false
        RearLog.record("stop requested")
        ctx.sendBroadcast(Intent(RearActivity.ACTION_STOP).setPackage(ctx.packageName))
        ctx.stopService(Intent(ctx, PanelService::class.java))
        // If the activity did not finish itself (process frozen, receiver not yet registered),
        // remove its task from the shell side.
        // This also undoes a watchdog relaunch that was already in flight when the stop came:
        // the shell side runs place/ensure/remove one at a time, so the remove queues behind it.
        scope.launch {
            delay(1500)
            if (PanelState.isOn(ctx)) return@launch
            // Checked again right before the call: binding may have taken a while, and a start
            // in the meantime must not lose its fresh panel.
            ShizukuBridge.call(ctx) { if (PanelState.isOn(ctx)) "remove: skipped, started again" else it.removePanel() }
                .onSuccess { RearLog.record(it) }
            // The panel is gone: the rear display is Xiaomi's own screen's again.
            if (!PanelState.isOn(ctx)) XiaomiRearScreen.settle(ctx, panelShowing = false, why = "the panel was stopped")
            if (!PanelState.isOn(ctx)) ShizukuBridge.unbind() // no need to keep the shell process around
        }
    }

    /** Live update while running; also remembered for the next start / relaunch / tile. */
    fun pushConfig(context: Context, config: RearConfig) {
        val ctx = sync(context)
        PanelState.saveConfig(ctx, config)
        SignalHub.onConfig(ctx, config.panel)
        if (PanelState.isOn(ctx)) {
            ctx.sendBroadcast(
                Intent(RearActivity.ACTION_CONFIG).setPackage(ctx.packageName)
                    .putExtra(RearActivity.EXTRA_CONFIG, config.toJson()),
            )
        }
    }

    /**
     * Run the registered [RearAction] [actionId] as a gesture would, minus the page's feedback.
     * Skipped (and logged) when it is unknown or unavailable, the panel is off or Shizuku is not
     * ready. [argument] travels as a page's would (see [RearHost.requestAction]).
     */
    fun runAction(context: Context, actionId: String, argument: String? = null) {
        val ctx = sync(context)
        RearLog.record("action $actionId requested from the main process")
        runCatching { PanelService.requestAction(ctx, actionId, argument) }
            .onFailure { RearLog.record("action $actionId: could not reach the panel service: $it") }
    }

    /** The last document handed to [start] or [pushConfig] (older saved forms migrated). */
    fun savedConfig(context: Context): RearConfig = PanelState.savedConfig(sync(context))

    /**
     * The user's choice whether the panel may move Xiaomi's own rear screen aside while it
     * shows (without that, Xiaomi's screen comes up over the panel whenever the phone locks).
     * It is only ever aside while the panel shows: stopping the panel, shutting the phone down
     * or the panel failing to show all give it back. Applied at once: with [wanted] and the
     * panel on it is moved aside now; without [wanted] it is given back now. The failure of
     * that (Shizuku not running) is returned; the choice is kept either way and applied as soon
     * as it can be.
     */
    suspend fun setXiaomiAside(context: Context, wanted: Boolean): Result<String> {
        val ctx = sync(context)
        PanelState.setXiaomiAsideChoice(ctx, wanted)
        XiaomiRearScreen.forgetFailure()
        return XiaomiRearScreen.settle(ctx, panelShowing = PanelState.isOn(ctx), why = "the owner's choice")
            ?: Result.success("nothing to change now")
    }

    /** Plain-text report for copy-to-clipboard. Never throws. */
    suspend fun diagnostics(context: Context): String = withContext(Dispatchers.Default) {
        Diagnostics.report(sync(context))
    }

    /** Debug builds only (no-op otherwise): use display [id] as the rear one; null = default. */
    fun setDebugDisplayId(context: Context, id: Int?) = PanelState.setDebugDisplayId(sync(context), id)

    /** Loads [running] and hooks Shizuku's "available" event, once per process. */
    internal fun sync(context: Context): Context {
        val ctx = context.applicationContext ?: context
        if (appContext == null) {
            appContext = ctx
            _running.value = PanelState.isOn(ctx)
            ShizukuBridge.onAvailable = {
                if (PanelState.isOn(ctx)) {
                    runCatching { PanelService.check(ctx) }
                } else {
                    // Stopped while Shizuku was away: Xiaomi's rear screen may still be aside.
                    scope.launch {
                        XiaomiRearScreen.settle(ctx, panelShowing = false, why = "Shizuku is back, the panel is off")
                            ?: return@launch
                        if (!PanelState.isOn(ctx)) ShizukuBridge.unbind() // the shell process was only needed for that
                    }
                }
            }
            ShizukuBridge.listen()
        }
        return ctx
    }
}

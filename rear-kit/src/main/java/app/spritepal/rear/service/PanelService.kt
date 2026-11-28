package app.spritepal.rear.service

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.view.Display
import app.spritepal.rear.RearController
import app.spritepal.rear.RearKit
import app.spritepal.rear.shell.ShizukuBridge
import app.spritepal.rear.signals.SignalHub
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The main-process side of the rear panel while it is on: a foreground service that runs the
 * [Watchdog] every [WatchdogPolicy.TICK_MS] (far less often while both screens are dark), relights the rear after a lock ([LockRelight]) and
 * runs actions the rear activity asks for ([ActionRunner]). This class is only the Android
 * plumbing around those: intents, receivers, the notification.
 */
internal class PanelService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loop: Job? = null
    private lateinit var notification: PanelNotification
    private lateinit var watchdog: Watchdog
    private lateinit var lockRelight: LockRelight
    private lateinit var actions: ActionRunner
    private val displays by lazy { getSystemService(DisplayManager::class.java) }
    private val power by lazy { getSystemService(PowerManager::class.java) }

    /** Cuts the wait between two ticks short (a screen came on: things may have moved). */
    private val tickNow = Channel<Unit>(Channel.CONFLATED)
    @Volatile private var waitingInTheDark = false

    private fun rearOn(): Boolean = displays.getDisplay(PanelState.displayId(this))?.state == Display.STATE_ON

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {}
        override fun onDisplayRemoved(displayId: Int) {}

        // Fires on every property change (brightness, refresh rate); LockRelight keeps only power edges.
        override fun onDisplayChanged(displayId: Int) {
            if (displayId != PanelState.displayId(this@PanelService)) return
            lockRelight.noteRearPower()
            // Lit again while the watchdog was on its slow, dark cadence: look now.
            if (waitingInTheDark && rearOn()) tickNow.trySend(Unit)
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> lockRelight.onFrontScreenOff()
                // Unlocking and waking can both move a show-when-locked task between displays.
                Intent.ACTION_SHUTDOWN -> giveBackBeforeShutdown(goAsync())
                Intent.ACTION_SCREEN_ON -> tickNow.trySend(Unit)
                Intent.ACTION_USER_PRESENT -> {
                    // After an unlock is when Shizuku gets restarted by hand: look for it eagerly.
                    ShizukuBridge.noteInterest()
                    tickNow.trySend(Unit)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        notification = PanelNotification(this)
        watchdog = Watchdog(this, notification::show)
        lockRelight = LockRelight(this, watchdog, scope)
        actions = ActionRunner(this, watchdog)
        lockRelight.noteRearPower()
        SignalHub.setActive(this, true)
        displays.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        registerReceiver(
            screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SHUTDOWN)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            },
        )
    }

    /**
     * The phone is shutting down or restarting. Shizuku does not survive that, and until it is
     * started again nothing could give Xiaomi's rear screen back: so it is given back now, while
     * the shell is still there. After the restart the phone has its normal rear screen until
     * Shizuku is running and the panel is up again.
     */
    private fun giveBackBeforeShutdown(pending: BroadcastReceiver.PendingResult) {
        loop?.cancel()
        watchdog.close()
        scope.launch {
            withTimeoutOrNull(SHUTDOWN_BUDGET_MS) {
                XiaomiRearScreen.settle(this@PanelService, panelShowing = false, why = "the phone is shutting down")
            }
            pending.finish()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        running = true
        notification.repost()
        when (intent?.action) {
            ACTION_STOP -> {
                RearController.stop(this) // persists "off" and stops this service
                return START_NOT_STICKY
            }
            ACTION_START -> if (intent.getBooleanExtra(EXTRA_WAKE, false)) watchdog.requestWake()
        }
        if (!PanelState.isOn(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        // A page asking for the current signals: no reason to look at the display for that.
        if (intent?.action == ACTION_REQUEST_SIGNALS) {
            SignalHub.resend(this)
            if (loop?.isActive == true) return START_STICKY
        }
        val actionId = intent?.takeIf { it.action == ACTION_RUN_ACTION }?.getStringExtra(EXTRA_ACTION_ID)
        val argument = intent?.takeIf { actionId != null }?.getStringExtra(EXTRA_ACTION_ARGUMENT)
        if (actionId != null) scope.launch {
            actions.run(actionId, argument)
            // Only an action that used the shell can have brought something up on the panel.
            if (RearKit.registry.action(actionId)?.needsShell == false) return@launch
            // Look sooner than the next regular tick: whatever the action brought up may be
            // opened and closed again within seconds, and a guest the watchdog never saw in
            // front is never cleaned up after (seen on the phone: three quick camera opens,
            // then "no guest showed up").
            repeat(AFTER_ACTION_CHECKS) {
                delay(AFTER_ACTION_CHECK_MS)
                watchdog.tick()
            }
        }
        if (loop?.isActive != true) {
            loop = scope.launch {
                while (isActive) {
                    watchdog.tick()
                    val wait = WatchdogPolicy.tickDelay(power.isInteractive, rearOn())
                    waitingInTheDark = wait > WatchdogPolicy.TICK_MS
                    withTimeoutOrNull(wait) { tickNow.receive() }
                    waitingInTheDark = false
                }
            }
        } else if (actionId == null && intent?.action != ACTION_REQUEST_SIGNALS) {
            scope.launch { watchdog.tick() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        SignalHub.setActive(this, false)
        watchdog.close()
        notification.close()
        runCatching { unregisterReceiver(screenReceiver) }
        runCatching { displays.unregisterDisplayListener(displayListener) }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "app.spritepal.action.PANEL_START"
        const val ACTION_CHECK = "app.spritepal.action.PANEL_CHECK"
        const val ACTION_STOP = "app.spritepal.action.PANEL_STOP"
        const val ACTION_RUN_ACTION = "app.spritepal.action.PANEL_RUN_ACTION"
        const val ACTION_REQUEST_SIGNALS = "app.spritepal.action.PANEL_REQUEST_SIGNALS"
        private const val EXTRA_WAKE = "wake"
        private const val EXTRA_ACTION_ID = "action"
        private const val EXTRA_ACTION_ARGUMENT = "argument"
        private const val AFTER_ACTION_CHECKS = 4
        private const val AFTER_ACTION_CHECK_MS = 1_200L
        /** What a shutdown leaves a receiver, with room to spare. */
        private const val SHUTDOWN_BUDGET_MS = 4_000L

        /** In this (main) process. */
        @Volatile var running = false
            private set

        fun start(context: Context, wake: Boolean) {
            context.startForegroundService(
                Intent(context, PanelService::class.java).setAction(ACTION_START).putExtra(EXTRA_WAKE, wake),
            )
        }

        /** Ask for an immediate check; ignored unless the service is already running here. */
        fun check(context: Context) {
            if (running) context.startService(Intent(context, PanelService::class.java).setAction(ACTION_CHECK))
        }

        /**
         * From the `:rear` process, where [running] says nothing about the main one: ask for an
         * immediate check. Harmless if the panel is off (the service stops itself).
         */
        fun requestCheck(context: Context) {
            context.startService(Intent(context, PanelService::class.java).setAction(ACTION_CHECK))
        }

        /**
         * From the `:rear` process: send the current signals again (a page was just created).
         * Harmless if the panel is off (the service stops itself and nothing is sent).
         */
        fun requestSignals(context: Context) {
            context.startService(Intent(context, PanelService::class.java).setAction(ACTION_REQUEST_SIGNALS))
        }

        /**
         * From the `:rear` process: run the action [actionId] in the main process, with
         * [argument] if given. The argument is checked on arrival ([ActionDispatch]), not here.
         */
        fun requestAction(context: Context, actionId: String, argument: String? = null) {
            val intent = Intent(context, PanelService::class.java).setAction(ACTION_RUN_ACTION).putExtra(EXTRA_ACTION_ID, actionId)
            if (argument != null) intent.putExtra(EXTRA_ACTION_ARGUMENT, argument)
            context.startService(intent)
        }
    }
}

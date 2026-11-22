package app.spritepal.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import app.spritepal.R
import app.spritepal.rear.RearController
import app.spritepal.rear.RearPowerTracker
import app.spritepal.rear.ShizukuBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps the pet on the rear panel while it is switched on.
 *
 * Every [TICK_MS] it asks the shell side where the panel task is: on the rear -> nothing; on
 * another display (locking the phone hoists show-when-locked activities to the main display)
 * -> moved back; gone -> relaunched, at most once per [RELAUNCH_COOLDOWN_MS]. Only an explicit
 * user start wakes the rear panel; recoveries never light a dark one. (Policy as in Magic
 * Rear's watchdog, MIT.)
 *
 * Locking the phone is the one exception to "never light a dark rear". HyperOS sends the rear
 * panel to sleep together with the front on the power button, whatever the window flags say,
 * so a moment after the lock the rear alone is woken again (as Magic Rear does for its
 * always-on). Only when the rear went dark WITH the front: one that was already dark stays dark.
 */
class PanelService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutex = Mutex()
    private var loop: Job? = null
    /** Only touched inside [tick] (under [mutex]). */
    private var lastPlaceAt = -RELAUNCH_COOLDOWN_MS
    /** Set on the main thread by an explicit start, cleared by the tick that served it. */
    @Volatile private var wakeRequestedAt = 0L
    @Volatile private var shownStatus: String? = null
    @Volatile private var destroyed = false

    private val displays by lazy { getSystemService(DisplayManager::class.java) }
    private val rearPower = RearPowerTracker(WENT_DARK_TOGETHER_MS)

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {}
        override fun onDisplayRemoved(displayId: Int) {}

        // Fires on every property change (brightness, refresh rate), so only power edges count.
        override fun onDisplayChanged(displayId: Int) {
            if (displayId != RearController.displayId(this@PanelService)) return
            noteRearPower()
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> onFrontScreenOff()
                // Unlocking and waking can both move a show-when-locked task between displays.
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> scope.launch { tick() }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        noteRearPower()
        displays.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        registerReceiver(
            screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            },
        )
    }

    private fun rearIsOn(): Boolean =
        displays.getDisplay(RearController.displayId(this))?.state == Display.STATE_ON

    private fun noteRearPower() {
        rearPower.observe(rearIsOn(), SystemClock.elapsedRealtime())
    }

    private fun onFrontScreenOff() {
        val lockedAt = SystemClock.elapsedRealtime()
        // Read now: by the time the relight is due the sleep has already changed it.
        val litAtLock = rearPower.litAtLock(lockedAt, rearIsOn())
        scope.launch {
            delay(RELIGHT_AFTER_LOCK_MS)
            val wanted = RearController.isOn(this@PanelService) &&
                RearController.lastConfig(this@PanelService).stayOnWhenLocked
            if (!wanted || !litAtLock || !ShizukuBridge.isGranted()) {
                RearController.record("lock: rear left as is (wanted=$wanted, lit at lock=$litAtLock)")
                tick()
                return@launch
            }
            // A lock is a known, one-off cause: Xiaomi's rear launcher comes up over the pet
            // and the panel dozes or goes dark. Put the pet back at once, cooldown or not...
            tick(ignoreCooldown = true)
            // ...and light the rear again if the lock took it down (unless stopped meanwhile).
            if (!rearIsOn()) {
                val display = RearController.displayId(this@PanelService)
                ShizukuBridge.call(this@PanelService) {
                    if (stillOn()) it.wake(display) else "stopped"
                }
                    .onSuccess {
                        RearController.record(if (it == "stopped") "lock: stopped meanwhile, rear left dark" else "lock: rear was taken down with the front, relit")
                    }
                    .onFailure { RearController.record("lock: relight failed: ${it.message}") }
            } else {
                RearController.record("lock: rear still lit")
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        running = true
        goForeground(shownStatus ?: getString(R.string.rear_status_starting))
        when (intent?.action) {
            ACTION_STOP -> {
                RearController.stop(this) // persists "off" and stops this service
                return START_NOT_STICKY
            }
            ACTION_START -> if (intent.getBooleanExtra(EXTRA_WAKE, false)) wakeRequestedAt = SystemClock.elapsedRealtime()
        }
        if (!RearController.isOn(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (loop?.isActive != true) {
            loop = scope.launch {
                while (isActive) {
                    tick()
                    delay(TICK_MS)
                }
            }
        } else {
            scope.launch { tick() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        destroyed = true
        runCatching { unregisterReceiver(screenReceiver) }
        runCatching { displays.unregisterDisplayListener(displayListener) }
        scope.cancel()
        super.onDestroy()
    }

    /**
     * One watchdog step. [ignoreCooldown]: relaunch even if one happened recently (after a lock,
     * a known one-off cause). Every shell call re-checks "still on" immediately before it is
     * made, so a stop that lands while this waits for the mutex or for Shizuku to bind cannot be
     * undone by it. A call already running in the shell when the stop comes is undone by the
     * stop's own clean-up (see [RearController.stop]).
     */
    private suspend fun tick(ignoreCooldown: Boolean = false) = mutex.withLock {
        if (!RearController.isOn(this)) return@withLock
        if (!ShizukuBridge.isGranted()) {
            // Normal after a reboot until the user restarts Shizuku: just wait.
            val why = if (ShizukuBridge.isRunning()) R.string.rear_status_no_permission else R.string.rear_status_no_shizuku
            show(getString(why))
            return@withLock
        }
        val display = RearController.displayId(this)
        if (getSystemService(DisplayManager::class.java).getDisplay(display) == null) {
            // Never launch blind: the fallback would leave the panel on the main display.
            val status = getString(R.string.rear_status_no_display)
            if (shownStatus != status) RearController.record("watchdog: display $display not present")
            show(status)
            return@withLock
        }
        val config = RearController.lastConfig(this).toJson()
        val now = SystemClock.elapsedRealtime()
        val wakeAt = wakeRequestedAt
        val wake = wakeAt != 0L && now - wakeAt < WAKE_WINDOW_MS

        val result = if (wake) {
            // Not counted against the relaunch cooldown: that exists to avoid a tug of war with
            // the system, and the placement somebody asked for is not part of one.
            ShizukuBridge.call(this) { if (stillOn()) it.place(display, config, true) else STOPPED }
                .onSuccess { if (wakeRequestedAt == wakeAt) wakeRequestedAt = 0L } // not a newer start's
        } else {
            val allowRelaunch = ignoreCooldown || now - lastPlaceAt >= RELAUNCH_COOLDOWN_MS
            ShizukuBridge.call(this) { if (stillOn()) it.ensureOnRear(display, config, allowRelaunch) else STOPPED }
                .onSuccess { if (it.contains("relaunching")) lastPlaceAt = now }
        }
        if (result.getOrNull() == STOPPED) return@withLock
        result
            .onSuccess {
                if (it != "ensure: ok") RearController.record(it)
                show(getString(if (it.contains("FAILED") || it.contains("stuck")) R.string.rear_status_trouble else R.string.rear_status_on))
            }
            .onFailure {
                RearController.record("watchdog: ${it.message}")
                show(getString(R.string.rear_status_trouble))
            }
    }

    private fun stillOn() = !destroyed && RearController.isOn(this)

    private fun show(status: String) {
        // A tick that finishes after onDestroy must not post the notification again.
        if (status == shownStatus || destroyed) return
        goForeground(status)
    }

    private fun goForeground(status: String) {
        shownStatus = status
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.rear_channel_name), NotificationManager.IMPORTANCE_LOW),
            )
        }
        val stop = PendingIntent.getService(
            this, 1, Intent(this, PanelService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val open = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 2, it, PendingIntent.FLAG_IMMUTABLE)
        }
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_pet)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(status)
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, getString(R.string.rear_action_stop), stop).build())
            .build()
        try {
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } catch (e: Exception) {
            // e.g. ForegroundServiceStartNotAllowedException when started from the background.
            RearController.record("startForeground failed: $e")
        }
    }

    companion object {
        const val ACTION_START = "app.spritepal.action.PANEL_START"
        const val ACTION_CHECK = "app.spritepal.action.PANEL_CHECK"
        const val ACTION_STOP = "app.spritepal.action.PANEL_STOP"
        private const val EXTRA_WAKE = "wake"
        private const val CHANNEL = "panel"
        private const val NOTIFICATION_ID = 17
        const val TICK_MS = 6_000L
        const val RELAUNCH_COOLDOWN_MS = 15_000L
        /** An explicit start still wakes the panel if Shizuku becomes ready within this window. */
        private const val WAKE_WINDOW_MS = 60_000L
        /** How long after the lock the rear is lit again: past HyperOS's own sleep of it. */
        private const val RELIGHT_AFTER_LOCK_MS = 700L
        /** The rear counts as having gone dark with the front within this of the lock. */
        private const val WENT_DARK_TOGETHER_MS = 1_500L
        private const val STOPPED = "watchdog: stopped, call skipped"

        @Volatile var running = false
            private set

        fun start(context: Context, wake: Boolean) {
            context.startForegroundService(
                Intent(context, PanelService::class.java).setAction(ACTION_START).putExtra(EXTRA_WAKE, wake),
            )
        }

        /** Ask for an immediate check; ignored unless the service is already running. */
        fun check(context: Context) {
            if (running) context.startService(Intent(context, PanelService::class.java).setAction(ACTION_CHECK))
        }
    }
}

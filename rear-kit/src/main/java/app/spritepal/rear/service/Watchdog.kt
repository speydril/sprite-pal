package app.spritepal.rear.service

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.SystemClock
import app.spritepal.rear.shell.ShizukuBridge
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps the panel on the rear display while it is switched on. Each [tick] asks the shell side
 * where the panel's task is: on the rear and on top -> nothing; on another display (locking the
 * phone hoists show-when-locked activities to the main display) -> moved back; gone or covered by
 * another app -> relaunched, at most once per [WatchdogPolicy.RELAUNCH_COOLDOWN_MS]. Decisions are
 * in [WatchdogPolicy]; this class holds the state and makes the calls.
 *
 * Every shell call re-checks "still on" immediately before it is made, so a stop that lands while
 * a tick waits for the mutex or for Shizuku to bind cannot be undone by it. A call already running
 * in the shell when the stop comes is undone by the stop's own clean-up (RearController.stop).
 */
internal class Watchdog(private val context: Context, private val report: (PanelStatus) -> Unit) {

    private val mutex = Mutex()
    private val displays = context.getSystemService(DisplayManager::class.java)

    /** Only touched inside [tick] (under [mutex]). */
    private var lastPlaceAt = -WatchdogPolicy.RELAUNCH_COOLDOWN_MS
    private var lastStatus: PanelStatus? = null
    /** Set by an explicit start, cleared by the tick that served it. */
    @Volatile private var wakeRequestedAt = 0L
    /** Set when the service is going away: nothing may reach the shell after that. */
    @Volatile private var closed = false

    val lend = RearLend()

    fun requestWake() {
        wakeRequestedAt = SystemClock.elapsedRealtime()
    }

    fun close() {
        closed = true
    }

    fun stillOn(): Boolean = !closed && PanelState.isOn(context)

    suspend fun tick(ignoreCooldown: Boolean = false) = mutex.withLock {
        if (!PanelState.isOn(context)) return@withLock
        if (!ShizukuBridge.isGranted()) {
            // Normal after a reboot until the user restarts Shizuku: just wait.
            show(if (ShizukuBridge.isRunning()) PanelStatus.NO_PERMISSION else PanelStatus.NO_SHIZUKU)
            return@withLock
        }
        val display = PanelState.displayId(context)
        if (displays.getDisplay(display) == null) {
            // Never launch blind: the fallback would leave the panel on the main display.
            if (lastStatus != PanelStatus.NO_DISPLAY) RearLog.record("watchdog: display $display not present")
            show(PanelStatus.NO_DISPLAY)
            return@withLock
        }
        val config = PanelState.savedConfig(context).toJson()
        val now = SystemClock.elapsedRealtime()
        val wakeAt = wakeRequestedAt
        val result = when (val step = WatchdogPolicy.plan(now, wakeAt, lastPlaceAt, ignoreCooldown, lend.active(now))) {
            // Not counted against the relaunch cooldown: that exists to avoid a tug of war with
            // the system, and the placement somebody asked for is not part of one.
            TickStep.PlaceAndWake ->
                ShizukuBridge.call(context) { if (stillOn()) it.place(display, config, true) else STOPPED }
                    .onSuccess { if (wakeRequestedAt == wakeAt) wakeRequestedAt = 0L } // not a newer start's
            is TickStep.Ensure ->
                ShizukuBridge.call(context) {
                    if (stillOn()) it.ensureOnRear(display, config, step.allowRelaunch, step.recoverCovered) else STOPPED
                }.onSuccess {
                    if (WatchdogPolicy.relaunched(it)) lastPlaceAt = now
                    lend.observe(WatchdogPolicy.coveredWhileLent(it), WatchdogPolicy.onTop(it))
                }
        }
        if (result.getOrNull() == STOPPED) return@withLock
        result
            .onSuccess {
                if (!WatchdogPolicy.quiet(it)) RearLog.record(it)
                show(WatchdogPolicy.status(it))
            }
            .onFailure {
                RearLog.record("watchdog: ${it.message}")
                show(PanelStatus.TROUBLE)
            }
    }

    private fun show(status: PanelStatus) {
        lastStatus = status
        report(status)
    }

    private companion object {
        const val STOPPED = "watchdog: stopped, call skipped"
    }
}

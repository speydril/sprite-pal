package app.spritepal.rear.service

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.SystemClock
import app.spritepal.rear.host.RearLaunchConfig
import app.spritepal.rear.shell.ShizukuBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** An action's clean-up for when the rear display it lent comes back; returns a line for the log. */
internal typealias LendReturn = suspend () -> String

/**
 * Keeps the panel on the rear display while it is switched on. Each [tick] asks the shell side
 * where the panel's task is: on the rear and on top -> nothing; on another display (locking the
 * phone hoists show-when-locked activities to the main display) -> moved back; gone or covered by
 * another app -> relaunched, at most once per [WatchdogPolicy.RELAUNCH_COOLDOWN_MS]; while the
 * display is [lend]t to an action's guests and only they show there -> left alone. Decisions are
 * in [WatchdogPolicy] and [RearLend]; this class holds the state and makes the calls.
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
    /** Since when the panel could not be put up; 0 while it shows. Only touched inside [tick]. */
    private var failingSince = 0L

    /** The rear display lent to other apps by an action; see [RearLend]. */
    val lend = RearLend<LendReturn>()

    fun requestWake() {
        wakeRequestedAt = SystemClock.elapsedRealtime()
        ShizukuBridge.noteInterest()
    }

    fun close() {
        closed = true
        lend.drop()
    }

    /**
     * Runs the clean-up of a lend that just ended ([why]: what ended it) and logs the outcome.
     * Never throws: a failed clean-up leaves the guest's tasks around, nothing worse.
     */
    suspend fun giveBack(why: String, onReturn: LendReturn?) {
        if (onReturn == null) {
            RearLog.record("lend: ended ($why)")
            return
        }
        val outcome = try {
            onReturn()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "failed: $e"
        }
        RearLog.record("lend: ended ($why), clean-up: $outcome")
    }

    fun stillOn(): Boolean = !closed && PanelState.isOn(context)

    suspend fun tick(ignoreCooldown: Boolean = false) = mutex.withLock {
        if (closed || !PanelState.isOn(context)) return@withLock
        if (!ShizukuBridge.isGranted()) {
            // Normal after a reboot until the user restarts Shizuku: wait, and ask its app now and
            // then, because a restarted Shizuku does not announce itself to a running client.
            ShizukuBridge.askForBinder(context)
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
        val config = RearLaunchConfig.sign(PanelState.savedConfig(context).toJson(), PanelState.launchToken(context))
        val now = SystemClock.elapsedRealtime()
        val wakeAt = wakeRequestedAt
        if (lend.expire(now)) RearLog.record("lend: ended, no guest showed up within ${RearLend.GRACE_MS / 1000} s")
        val guests = lend.guests()
        var change: LendChange<LendReturn>? = null
        val result = when (val step = WatchdogPolicy.plan(now, wakeAt, lastPlaceAt, ignoreCooldown)) {
            // Not counted against the relaunch cooldown: that exists to avoid a tug of war with
            // the system, and the placement somebody asked for is not part of one.
            TickStep.PlaceAndWake ->
                ShizukuBridge.call(context) { if (stillOn()) it.place(display, config, true) else STOPPED }
                    .onSuccess { if (wakeRequestedAt == wakeAt) wakeRequestedAt = 0L } // not a newer start's
            is TickStep.Ensure ->
                ShizukuBridge.call(context) {
                    if (stillOn()) it.ensureOnRear(display, config, step.allowRelaunch, guests.toTypedArray()) else STOPPED
                }.onSuccess {
                    if (WatchdogPolicy.relaunched(it)) lastPlaceAt = now
                    if (it != STOPPED) change = lend.observe(WatchdogPolicy.guestInFront(it))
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
        // Xiaomi's own rear screen steps aside while the panel shows, and gets the display back
        // when the panel has not been showing for a while: never a rear display with nothing on it.
        failingSince = if (lastStatus == PanelStatus.ON) 0L else if (failingSince == 0L) now else failingSince
        val showing = WatchdogPolicy.panelCountsAsShowing(now, failingSince)
        if (stillOn()) XiaomiRearScreen.settle(context, showing, if (showing) "the panel is showing" else "the panel cannot be shown")
        when (val c = change) {
            LendChange.GuestArrived -> RearLog.record("lend: ${guests.sorted().joinToString()} in front, panel left under it (lent)")
            is LendChange.Ended -> giveBack("the guest left the rear display", c.onReturn)
            null -> Unit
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

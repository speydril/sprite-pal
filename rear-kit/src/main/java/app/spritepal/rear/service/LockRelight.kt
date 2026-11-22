package app.spritepal.rear.service

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.SystemClock
import android.view.Display
import app.spritepal.rear.shell.ShizukuBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Locking the phone is the one exception to "never light a dark rear". HyperOS sends the rear
 * display to sleep together with the front on the power button, whatever the window flags say,
 * so a moment after the lock the rear alone is woken again (as Magic Rear does for its
 * always-on). Only when the rear went dark WITH the front: one that was already dark stays dark.
 */
internal class LockRelight(
    private val context: Context,
    private val watchdog: Watchdog,
    private val scope: CoroutineScope,
) {
    private val displays = context.getSystemService(DisplayManager::class.java)
    private val rearPower = RearPowerTracker(WENT_DARK_TOGETHER_MS)

    /** Call on every rear display change (and once at start): power edges are what count. */
    fun noteRearPower() {
        rearPower.observe(rearIsOn(), SystemClock.elapsedRealtime())
    }

    fun onFrontScreenOff() {
        val lockedAt = SystemClock.elapsedRealtime()
        // Read now: by the time the relight is due the sleep has already changed it.
        val litAtLock = rearPower.litAtLock(lockedAt, rearIsOn())
        // Whatever the rear was lent to, the lock is where the panel takes it back: the guest (a
        // camera) is closed by its action's clean-up before the tick below, so after the lock the
        // rear shows the panel again, not the guest and not an empty display.
        val ended = watchdog.lend.end()
        scope.launch {
            if (ended != null) watchdog.giveBack("phone locked", ended.onReturn)
            delay(RELIGHT_AFTER_LOCK_MS)
            val wanted = PanelState.isOn(context) && PanelState.savedPanel(context).stayOnWhenLocked
            if (!wanted || !litAtLock || !ShizukuBridge.isGranted()) {
                RearLog.record("lock: rear left as is (wanted=$wanted, lit at lock=$litAtLock)")
                watchdog.tick()
                return@launch
            }
            // A lock is a known, one-off cause: Xiaomi's rear launcher comes up over the panel
            // and the display dozes or goes dark. Put the panel back at once, cooldown or not...
            watchdog.tick(ignoreCooldown = true)
            // ...and light the rear again if the lock took it down (unless stopped meanwhile).
            if (rearIsOn()) {
                RearLog.record("lock: rear still lit")
                return@launch
            }
            val display = PanelState.displayId(context)
            ShizukuBridge.call(context) { if (watchdog.stillOn()) it.wake(display) else STOPPED }
                .onSuccess {
                    RearLog.record(if (it == STOPPED) "lock: stopped meanwhile, rear left dark" else "lock: rear was taken down with the front, relit")
                }
                .onFailure { RearLog.record("lock: relight failed: ${it.message}") }
        }
    }

    private fun rearIsOn(): Boolean = displays.getDisplay(PanelState.displayId(context))?.state == Display.STATE_ON

    private companion object {
        /** How long after the lock the rear is lit again: past HyperOS's own sleep of it. */
        const val RELIGHT_AFTER_LOCK_MS = 700L
        /** The rear counts as having gone dark with the front within this of the lock. */
        const val WENT_DARK_TOGETHER_MS = 1_500L
        const val STOPPED = "stopped"
    }
}

/**
 * Remembers when the rear display was last known to be lit, from display-state observations.
 * Used on lock to tell "went dark together with the front" (relight it) from "was already dark"
 * (leave it). Only an observed on -> off edge counts as "lit until now": a lock-time reading of
 * "off" on its own never makes a long-dark display count as lit. Thread-safe.
 *
 * Known: on the emulator, where the fake rear shares the front's power group, the lock broadcast
 * can be handled before the listener's "went off" event, and the rear then counts as not lit.
 */
internal class RearPowerTracker(private val darkTogetherMs: Long) {
    private var on = false
    private var lastOnAtMs = Long.MIN_VALUE / 2

    /** A display-state reading (listener event, or the first look at start). */
    @Synchronized
    fun observe(isOn: Boolean, nowMs: Long) {
        if (isOn || on) lastOnAtMs = nowMs // on, or the edge where it just went off
        on = isOn
    }

    /** Whether the display counts as lit at a lock at [lockMs], where [onNow] is its state then. */
    @Synchronized
    fun litAtLock(lockMs: Long, onNow: Boolean): Boolean = onNow || lockMs - lastOnAtMs <= darkTogetherMs
}

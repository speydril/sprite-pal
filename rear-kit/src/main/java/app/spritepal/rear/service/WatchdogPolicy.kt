package app.spritepal.rear.service

import app.spritepal.rear.shell.RearUserService

/*
 * The watchdog's decisions, free of Android so they can be unit-tested. Policy as in Magic
 * Rear's watchdog (MIT): only an explicit user start wakes the rear display; recoveries never
 * light a dark one, and relaunches are rate-limited so the system is not fought every tick.
 */

/** What one watchdog tick asks the shell to do. */
internal sealed interface TickStep {
    /** An explicit start is still waiting to be served: place the panel and wake the display. */
    data object PlaceAndWake : TickStep

    /** Check the panel and repair it as allowed. */
    data class Ensure(val allowRelaunch: Boolean, val recoverCovered: Boolean) : TickStep
}

internal object WatchdogPolicy {
    const val TICK_MS = 6_000L
    const val RELAUNCH_COOLDOWN_MS = 15_000L
    /** An explicit start still wakes the panel if Shizuku becomes ready within this window. */
    const val WAKE_WINDOW_MS = 60_000L

    /**
     * [wakeRequestedAtMs] is 0 when no explicit start is pending. [ignoreCooldown]: relaunch even
     * if one happened recently (after a lock, a known one-off cause). [lent]: the rear display is
     * lent to another app, so a covered panel is left covered.
     */
    fun plan(nowMs: Long, wakeRequestedAtMs: Long, lastPlaceAtMs: Long, ignoreCooldown: Boolean, lent: Boolean): TickStep =
        if (wakeRequestedAtMs != 0L && nowMs - wakeRequestedAtMs < WAKE_WINDOW_MS) {
            TickStep.PlaceAndWake
        } else {
            TickStep.Ensure(
                allowRelaunch = ignoreCooldown || nowMs - lastPlaceAtMs >= RELAUNCH_COOLDOWN_MS,
                recoverCovered = !lent,
            )
        }

    /** The step relaunched the panel, so the cooldown starts now. */
    fun relaunched(result: String): Boolean = result.contains("relaunching")

    /** The panel is on the rear display and on top. */
    fun onTop(result: String): Boolean = result == "ensure: ok"

    /** The panel is covered on a lent display, and was left so. */
    fun coveredWhileLent(result: String): Boolean = result == RearUserService.COVERED_LENT

    /** Results that repeat every tick in a steady state and would flood the log. */
    fun quiet(result: String): Boolean = onTop(result) || coveredWhileLent(result)

    fun status(result: String): PanelStatus =
        if (result.contains("FAILED") || result.contains("stuck")) PanelStatus.TROUBLE else PanelStatus.ON
}

/**
 * The rear display lent to another app by a [app.spritepal.rear.RearAction] (see
 * `RearActionScope.lendRear`). The lend ends when the panel is seen on top again after having
 * been covered, when [end] is called (lock), or after [graceMs] if the other app never covered
 * the panel at all (it failed to start). Thread-safe.
 */
internal class RearLend(private val graceMs: Long = GRACE_MS) {
    private var startedAt: Long? = null
    private var seenCovered = false

    @Synchronized
    fun start(nowMs: Long) {
        startedAt = nowMs
        seenCovered = false
    }

    @Synchronized
    fun end() {
        startedAt = null
        seenCovered = false
    }

    @Synchronized
    fun active(nowMs: Long): Boolean {
        val since = startedAt ?: return false
        if (!seenCovered && nowMs - since >= graceMs) {
            end()
            return false
        }
        return true
    }

    /** After each watchdog step: what the shell saw. */
    @Synchronized
    fun observe(coveredWhileLent: Boolean, onTop: Boolean) {
        if (startedAt == null) return
        if (coveredWhileLent) seenCovered = true else if (onTop && seenCovered) end()
    }

    companion object {
        const val GRACE_MS = 15_000L
    }
}

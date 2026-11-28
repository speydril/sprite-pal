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

    /**
     * Check the panel and repair it as allowed. Whether the display is lent is not decided here:
     * the lent-to apps go to the shell with the step (see [RearLend.guests]).
     */
    data class Ensure(val allowRelaunch: Boolean) : TickStep
}

internal object WatchdogPolicy {
    const val TICK_MS = 6_000L
    /** Between ticks while nobody can see the panel; see [tickDelay]. */
    const val DARK_TICK_MS = 60_000L
    /** A panel that could not be put up for this long gives the rear display back to Xiaomi's screen. */
    const val GIVE_BACK_AFTER_MS = 45_000L
    const val RELAUNCH_COOLDOWN_MS = 15_000L
    /** An explicit start still wakes the panel if Shizuku becomes ready within this window. */
    const val WAKE_WINDOW_MS = 60_000L

    /**
     * How long to wait for the next tick. Each tick starts two processes in the shell, so with
     * the front screen off and the rear display dark (a phone locked for the night) it looks
     * ten times less often: nobody sees the panel then and little moves it. The service ticks
     * at once when either lights up again.
     */
    fun tickDelay(frontInteractive: Boolean, rearOn: Boolean): Long =
        if (frontInteractive || rearOn) TICK_MS else DARK_TICK_MS

    /**
     * [wakeRequestedAtMs] is 0 when no explicit start is pending. [ignoreCooldown]: relaunch even
     * if one happened recently (after a lock, a known one-off cause).
     */
    fun plan(nowMs: Long, wakeRequestedAtMs: Long, lastPlaceAtMs: Long, ignoreCooldown: Boolean): TickStep =
        if (wakeRequestedAtMs != 0L && nowMs - wakeRequestedAtMs < WAKE_WINDOW_MS) {
            TickStep.PlaceAndWake
        } else {
            TickStep.Ensure(allowRelaunch = ignoreCooldown || nowMs - lastPlaceAtMs >= RELAUNCH_COOLDOWN_MS)
        }

    /**
     * Whether Xiaomi's own rear screen should stay out of the panel's way: while the panel
     * shows, and through a hiccup ([failingSinceMs], 0 when none) shorter than
     * [GIVE_BACK_AFTER_MS]. A relaunch after a lock or a kill by the system takes a tick or two;
     * handing the display back and forth for that would only add flicker.
     */
    fun panelCountsAsShowing(nowMs: Long, failingSinceMs: Long): Boolean =
        failingSinceMs == 0L || nowMs - failingSinceMs < GIVE_BACK_AFTER_MS

    /** The step relaunched the panel, so the cooldown starts now. */
    fun relaunched(result: String): Boolean = result.contains("relaunching")

    /** The panel is on the rear display and on top. */
    fun onTop(result: String): Boolean = result == "ensure: ok"

    /** Only the apps the display is lent to show on it, and the panel was left alone. */
    fun guestInFront(result: String): Boolean = result == RearUserService.GUEST_IN_FRONT

    /** Results that repeat every tick in a steady state and would flood the log. */
    fun quiet(result: String): Boolean = onTop(result) || guestInFront(result)

    fun status(result: String): PanelStatus =
        if (result.contains("FAILED") || result.contains("stuck")) PanelStatus.TROUBLE else PanelStatus.ON
}

/**
 * The rear display lent by a [app.spritepal.rear.RearAction] to other apps, its guests (see
 * `RearActionScope.lendRear`): the camera and its gallery, say. Pure and thread-safe; the
 * [Watchdog] feeds it what the shell saw and runs what it hands back. [T] is the action's
 * clean-up for when the display comes back.
 *
 * While lent, the watchdog passes [guests] to the shell, which leaves the panel alone as long as
 * only guests show on the rear display; any other app covering the panel is still recovered.
 *
 * The lend ends:
 *  - when a guest has been seen in front and then no longer is (the user closed the camera):
 *    [observe] returns [LendChange.Ended] with the clean-up, exactly once;
 *  - when no guest has shown up within [graceMs] (the app failed to start): [expire], no clean-up,
 *    since nothing of the guest's reached the rear display;
 *  - on a lock: [end] returns [LendChange.Ended] with the clean-up (the guest is closed and the panel takes the display
 *    back, so what the user sees after the lock is the panel);
 *  - on a stop: [drop], no clean-up (the guest is what the user is using; it stays as it is).
 * A new [start] replaces a running lend.
 */
internal class RearLend<T : Any>(private val graceMs: Long = GRACE_MS) {
    private var startedAt: Long? = null
    private var guests: Set<String> = emptySet()
    private var guestSeen = false
    private var onReturn: T? = null

    @Synchronized
    fun start(nowMs: Long, guests: Set<String>, onReturn: T?) {
        require(guests.isNotEmpty()) { "a lend needs at least one guest" }
        startedAt = nowMs
        this.guests = guests
        this.onReturn = onReturn
        guestSeen = false
    }

    /** True exactly once, when a lend whose guest never showed up runs out at [nowMs]. */
    @Synchronized
    fun expire(nowMs: Long): Boolean {
        val since = startedAt ?: return false
        if (guestSeen || nowMs - since < graceMs) return false
        clear()
        return true
    }

    /** The apps the display is lent to now; empty when it is not lent. */
    @Synchronized
    fun guests(): Set<String> = guests

    /** After each watchdog step: whether only guests showed on the rear display. */
    @Synchronized
    fun observe(guestInFront: Boolean): LendChange<T>? {
        if (startedAt == null) return null
        return when {
            guestInFront && !guestSeen -> {
                guestSeen = true
                LendChange.GuestArrived
            }
            !guestInFront && guestSeen -> LendChange.Ended(onReturn).also { clear() }
            else -> null
        }
    }

    /** The phone was locked: a running lend ends (null when none was running). */
    @Synchronized
    fun end(): LendChange.Ended<T>? {
        if (startedAt == null) return null
        return LendChange.Ended(onReturn).also { clear() }
    }

    /** The panel was stopped: forget the lend without cleaning up. */
    @Synchronized
    fun drop() = clear()

    private fun clear() {
        startedAt = null
        guests = emptySet()
        guestSeen = false
        onReturn = null
    }

    companion object {
        const val GRACE_MS = 15_000L
    }
}

internal sealed interface LendChange<out T> {
    /** A guest showed on the rear display for the first time in this lend. */
    data object GuestArrived : LendChange<Nothing>

    /** The lend is over (the guest left, or the phone was locked): run [onReturn], if the action gave one. */
    data class Ended<T>(val onReturn: T?) : LendChange<T>
}

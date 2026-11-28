package app.spritepal.rear.service

import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import app.spritepal.rear.XiaomiRearAppState
import app.spritepal.rear.shell.RearUserService
import app.spritepal.rear.shell.ShizukuBridge

/**
 * Xiaomi's own rear screen and the panel take turns.
 *
 * Xiaomi's rear launcher comes up over the panel whenever the phone locks, so it has to be out
 * of the way while the panel shows. But moving it aside outlasts a reboot and can only be undone
 * from the shell (through Shizuku, or adb), and with it aside and no panel the rear display has
 * nothing to show at all. So it is aside only while the panel shows, and given back as soon as
 * the panel stops showing for any reason this app sees coming: the user stops it, the phone
 * shuts down or restarts, the panel cannot be put up. What this cannot cover is Shizuku itself
 * dying under a running panel: then it is given back the moment Shizuku is available again.
 *
 * Whether it may be moved aside at all is the user's choice ([wanted]).
 */
internal object XiaomiRearScreen {
    enum class Step { ASIDE, BACK, NONE }

    /** What to do, if anything. Pure. */
    fun plan(state: XiaomiRearAppState, wanted: Boolean, panelShowing: Boolean): Step = when {
        state == XiaomiRearAppState.ABSENT -> Step.NONE
        wanted && panelShowing -> if (state == XiaomiRearAppState.ACTIVE) Step.ASIDE else Step.NONE
        else -> if (state == XiaomiRearAppState.MOVED_ASIDE) Step.BACK else Step.NONE
    }

    /**
     * The user's choice. Never made (a phone set up by a build where moving it aside was a step
     * done by hand): it counts as made if it is aside now, and that is written down at once.
     * Read again later it would be lost: giving the screen back when the panel stops leaves it
     * active, which looked like "never allowed" and let it cover the panel at every lock.
     */
    fun wanted(context: Context): Boolean {
        PanelState.xiaomiAsideChoice(context)?.let { return it }
        if (state(context) != XiaomiRearAppState.MOVED_ASIDE) return false
        PanelState.setXiaomiAsideChoice(context, true)
        return true
    }

    /**
     * Active = installed for this user and not suspended, i.e. able to put itself on screen.
     * MATCH_UNINSTALLED_PACKAGES also finds it after `pm uninstall -k --user 0` (data kept).
     */
    fun state(context: Context): XiaomiRearAppState {
        val flags = runCatching {
            context.packageManager.getApplicationInfo(
                RearUserService.XIAOMI_REAR_APP,
                PackageManager.ApplicationInfoFlags.of(PackageManager.MATCH_UNINSTALLED_PACKAGES.toLong()),
            ).flags
        }.getOrNull()
        return XiaomiRearAppState.fromFlags(flags)
    }

    @Volatile private var failedStep = Step.NONE
    @Volatile private var failedAt = 0L

    /**
     * Puts Xiaomi's rear screen where it belongs now that the panel is [panelShowing] or not;
     * [why] goes into the log. Null when there was nothing to do; a failure (Shizuku not
     * running, the shell refusing) is not tried again for [RETRY_AFTER_MS], so a watchdog
     * calling this every tick does not hammer a shell that keeps saying no.
     */
    suspend fun settle(context: Context, panelShowing: Boolean, why: String): Result<String>? {
        val step = plan(state(context), wanted(context), panelShowing)
        if (step == Step.NONE) return null
        val now = SystemClock.elapsedRealtime()
        if (step == failedStep && now - failedAt < RETRY_AFTER_MS) return null
        return ShizukuBridge.call(context) { shell ->
            when {
                step == Step.BACK -> shell.restoreXiaomiRearApp()
                // Checked again right before the call: a stop in the meantime wants it back.
                PanelState.isOn(context) -> shell.removeXiaomiRearApp()
                else -> "skipped: the panel was stopped"
            }
        }
            .mapCatching { if (it.startsWith("FAILED")) throw IllegalStateException(it) else it }
            .onSuccess {
                failedStep = Step.NONE
                RearLog.record("xiaomi rear screen ${step.name.lowercase()} ($why): $it")
            }
            .onFailure {
                failedStep = step
                failedAt = now
                RearLog.record("xiaomi rear screen ${step.name.lowercase()} ($why) failed: ${it.message}")
            }
    }

    /** The user chose again: try at once whatever failed before. */
    fun forgetFailure() {
        failedStep = Step.NONE
    }

    const val RETRY_AFTER_MS = 60_000L
}

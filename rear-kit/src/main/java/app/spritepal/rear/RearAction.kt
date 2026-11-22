package app.spritepal.rear

import android.content.Context
import androidx.annotation.StringRes
import app.spritepal.rear.shell.IRearService

/**
 * Something the shell can do on request: bound to a [ShellGesture] in [PanelConfig.gestures], or
 * asked for by a page through [RearHost.requestAction]. Register one from
 * `Application.onCreate` with [RearRegistry.register].
 *
 * Actions run in the MAIN process, where the Shizuku binder lives, on a background coroutine.
 * The rear activity asks for them across the process boundary; [run] is only called while the
 * panel is on and, for actions that [needsShell], Shizuku is ready.
 */
interface RearAction {
    /** Stable id, stored in the user's gesture settings. Never change it. */
    val id: String

    /** Short user-facing name, shown in the gesture settings. */
    @get:StringRes val labelRes: Int

    /**
     * Whether this action can work on this device (the app it opens is installed, say). Only
     * available actions are offered in the gesture settings; one the user bound earlier that is
     * not available is shown as such and does nothing. Called in any process of the app, on any
     * thread, often: keep it cheap (a PackageManager lookup is fine).
     */
    fun isAvailable(context: Context): Boolean = true

    /**
     * Whether [run] calls [RearActionScope.shell]. Only such actions wait for Shizuku, and only
     * they make the service look at the rear display again right after running (something may
     * have come up there). Media controls, say, need neither.
     */
    val needsShell: Boolean get() = true

    /**
     * Whether the gesture settings offer this action for a swipe. Actions meant for a page's own
     * buttons (media controls) say false; they still run when requested.
     */
    val offeredForGestures: Boolean get() = true

    /** Does the work; the returned line goes into the diagnostics log. */
    suspend fun run(scope: RearActionScope): String

    /**
     * Does the work for a request that came with an [argument] (what to act on, such as a
     * notification's key; see [RearHost.requestAction]). [argument] has passed the process
     * boundary's checks ([MAX_ARGUMENT_LENGTH], no control characters) or is null. The default
     * ignores it, so actions that take none implement only [run] without one.
     */
    suspend fun run(scope: RearActionScope, argument: String?): String = run(scope)

    companion object {
        /** Longer arguments are refused at the process boundary, and the request with them. */
        const val MAX_ARGUMENT_LENGTH = 512
    }
}

/** What an action gets to work with. */
interface RearActionScope {
    /** The application context of the main process. */
    val context: Context

    /** The rear display's id (1 on the phone; a debug build may override it for the emulator). */
    val displayId: Int

    /**
     * Calls the shell service (uid 2000). Re-checks that the panel is still on right before the
     * call, so a stop that lands while this waits for Shizuku is not undone. Fails when Shizuku
     * is unavailable or the panel was stopped. A new kind of shell call is a new narrow method
     * on [IRearService], never a generic "run this command".
     */
    suspend fun shell(call: (IRearService) -> String): Result<String>

    /**
     * Lend the rear display to [guests], the packages of the app this action is about to show
     * there (a camera and the gallery it opens, say). Call it before starting that app. While only
     * guests show on the rear display the watchdog leaves the panel under them; any other app
     * covering the panel is still recovered as usual.
     *
     * The lend ends when a guest has been in front and no longer is (the user closed it), when
     * the phone is locked, or after 15 s if no guest ever showed up (it failed to start). In the
     * first two cases [onReturn] runs in the main process to tidy up after the guest (remove its
     * tasks, say); its result goes into the diagnostics log. It does not run when the panel is
     * stopped while lent: the guest is then left as the user has it.
     */
    fun lendRear(guests: Set<String>, onReturn: (suspend (RearActionScope) -> String)? = null)
}

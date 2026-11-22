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
 * panel is on and Shizuku is ready.
 */
interface RearAction {
    /** Stable id, stored in the user's gesture settings. Never change it. */
    val id: String

    /** Short user-facing name, shown in the gesture settings. */
    @get:StringRes val labelRes: Int

    /** Does the work; the returned line goes into the diagnostics log. */
    suspend fun run(scope: RearActionScope): String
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
     * Lend the rear display to another app (a camera, say) that this action is about to show
     * there. Until the panel is seen on top again, or the phone is locked, the watchdog will not
     * bring the panel back over it. Moved-away and gone panels are still recovered as usual.
     */
    fun lendRear()
}

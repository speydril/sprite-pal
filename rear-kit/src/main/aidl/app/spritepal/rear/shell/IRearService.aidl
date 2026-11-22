package app.spritepal.rear.shell;

/**
 * Shell-side (uid 2000, via Shizuku) operations for the rear panel. Deliberately narrow: the
 * component that gets launched is fixed inside the service, the only free-form inputs are the
 * config JSON (validated, then passed as one argv element) and the package names of guests (only
 * ever compared with what the system lists, never passed to a command). There is no "run command" call: a
 * RearAction that needs a new shell power adds one narrow method here.
 *
 * Every call returns a short human-readable result for diagnostics.
 */
interface IRearService {
    /** Shizuku's reserved transaction: tear the service process down. */
    void destroy() = 16777114;

    /**
     * Explicit user start: launch (or re-deliver config to) the panel on [displayId], fall back
     * to front-launch + move when the direct start is refused, then wake that display if [wake].
     */
    String place(int displayId, String configJson, boolean wake) = 1;

    /**
     * Watchdog step. Never wakes a display. [guests]: the apps the rear display is lent to (empty
     * when it is not lent). When what shows on the rear display is only guests, nothing is
     * touched and "ensure: guest in front, lent" is returned. Otherwise: on rear and on top,
     * no-op; elsewhere, moved back; gone, or covered by any other app, relaunched only if
     * [allowRelaunch], otherwise reported. (Transaction 2 was the older form with a boolean
     * "recoverCovered" in place of [guests]; retired, not reused.)
     */
    String ensureOnRear(int displayId, String configJson, boolean allowRelaunch, in String[] guests) = 10;

    /** Wake only [displayId] (input -d N keyevent KEYCODE_WAKEUP). */
    String wake(int displayId) = 3;

    /** Remove the panel's task (fallback when the stop broadcast did not finish it). */
    String removePanel() = 4;

    /**
     * Move com.xiaomi.subscreencenter aside: pm uninstall -k --user 0, and where that is refused
     * (HyperOS on Android 17) pm suspend --user 0. System partition untouched either way.
     */
    String removeXiaomiRearApp() = 6;

    /** Undo removeXiaomiRearApp: pm install-existing and pm unsuspend, both for user 0. */
    String restoreXiaomiRearApp() = 7;

    /** Plain-text snapshot: displays, our task, recent shell results. */
    String diagnostics() = 9;

    /**
     * Open the camera on [displayId] the way Xiaomi's rear launcher does: am start --display N
     * -f <CameraTarget.START_FLAGS> -n com.android.camera/.Camera. The component is fixed in the service (a debug
     * build may swap it for a stand-in, see CameraTarget).
     */
    String startCamera(int displayId) = 11;

    /**
     * After the camera gave the rear display back: remove the camera app's tasks (its front-screen
     * half too) and am kill it, so it does not wait on the front screen next time.
     */
    String closeCamera() = 12;
}

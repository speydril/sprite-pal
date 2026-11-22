package app.spritepal;

/**
 * Shell-side (uid 2000, via Shizuku) operations for the rear panel. Deliberately narrow: the
 * component that gets launched is fixed inside the service, the only free-form input is the
 * pet config JSON (validated, then passed as one argv element). There is no "run command" call.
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
     * Watchdog step. Never wakes a display. On rear: no-op. Elsewhere: moved back. Gone:
     * relaunched only if [allowRelaunch], otherwise reported.
     */
    String ensureOnRear(int displayId, String configJson, boolean allowRelaunch) = 2;

    /** Wake only [displayId] (input -d N keyevent KEYCODE_WAKEUP). */
    String wake(int displayId) = 3;

    /** Remove the panel's task (fallback when the stop broadcast did not finish it). */
    String removePanel() = 4;

    /** True when our panel task currently sits on [displayId]. */
    boolean isPanelOnRear(int displayId) = 5;

    /**
     * Move com.xiaomi.subscreencenter aside: pm uninstall -k --user 0, and where that is refused
     * (HyperOS on Android 17) pm suspend --user 0. System partition untouched either way.
     */
    String removeXiaomiRearApp() = 6;

    /** Undo removeXiaomiRearApp: pm install-existing and pm unsuspend, both for user 0. */
    String restoreXiaomiRearApp() = 7;

    /**
     * Best-effort HyperOS background-freeze exemption (Xiaomi only, otherwise a no-op).
     * UNVERIFIED setting format; nothing calls this, keep it that way until checked on a phone.
     */
    String allowBackground() = 8;

    /** Plain-text snapshot: displays, our task, recent shell results. */
    String diagnostics() = 9;
}

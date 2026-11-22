package app.spritepal.rear

import android.content.Context
import android.view.View

/**
 * A full-screen page shown on the rear display. Register one from `Application.onCreate` with
 * [RearRegistry.register]; [PanelConfig.pageId] picks which one is shown.
 *
 * Pages are created in the `:rear` process, on its main thread, by [RearActivity].
 */
interface RearPage {
    /** Stable id: the key of this page's settings in [RearConfig.pages]. Never change it. */
    val id: String

    fun create(host: RearHost): RearPageInstance
}

/** One live page on the rear display. Every callback runs on the main thread. */
interface RearPageInstance {
    /** Fills the whole rear display. */
    val view: View

    /**
     * This page's own settings, as the JSON object text the app stored under [RearPage.id] in
     * [RearConfig.pages]; null when there is none. Called right after creation and on every
     * change. Must tolerate unknown fields and missing values.
     */
    fun onConfig(json: String?) {}

    /**
     * Where the system keeps parts of the rear display for itself: the lens column on the left,
     * the Back band on the right and the strip along the bottom. Null when the activity has been
     * moved to the main display for a moment (lock screen), where none of that applies.
     */
    fun onGeometry(geometry: RearGeometry?) {}

    /**
     * Live facts about the phone ([RearSignals]: clock format, notifications, what is playing),
     * already reduced to what the user chose to show. Called soon after creation (not
     * necessarily before the first frame) and on every change; never while the panel is off.
     * Media controls are actions: ask for [MediaActions] ids with [RearHost.requestAction].
     */
    fun onSignals(signals: RearSignals) {}

    /** The rear display was dimmed for lack of touches, or is bright again. */
    fun onDimmed(dimmed: Boolean) {}

    /**
     * True when a touch starting at ([x], [y]) in [view]'s coordinates belongs to the page, so
     * the shell must not treat it as one of its gestures (see [ShellGesture]).
     */
    fun claimsTouch(x: Float, y: Float): Boolean = false

    /**
     * The user just made [gesture] on the page and it is running [actionId] (an available action;
     * nothing is called for a gesture bound to nothing). The action itself runs in another
     * process and may take a moment to show (a camera opening), so this is the page's chance to
     * acknowledge the swipe at once.
     */
    fun onGestureAction(gesture: ShellGesture, actionId: String) {}

    fun onDestroy() {}
}

/** What the rear display host offers a page. */
interface RearHost {
    /** The host activity. */
    val context: Context

    /**
     * Something happened that counts as the user being there (touches already count): restarts
     * the dim timer and undims the display.
     */
    fun onUserActivity()

    /** Ask the main process to run the [RearAction] with this id. Unknown ids are logged and ignored. */
    fun requestAction(actionId: String)
}

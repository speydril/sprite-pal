package app.spritepal.rear

import android.content.Context
import android.view.View

/**
 * A full-screen page of the rear display. Register one from `Application.onCreate` with
 * [RearRegistry.register].
 *
 * The registered pages stand side by side, in the order they were registered: the deck. The one
 * [PanelConfig.pageId] names is the home page, shown at the start; a swipe brings in the page
 * next to the one showing (see [ShellGesture]), Back and a dimmed display go home again.
 *
 * The home page lives as long as the panel is up. While another page shows, its view stays in
 * place but hidden (View.INVISIBLE), so it must stop animating while its view is not shown. Any
 * other page is created when the user swipes to it and destroyed when it is left.
 *
 * Pages are created in the `:rear` process, on its main thread, by [RearActivity].
 */
interface RearPage {
    /** Stable id: the key of this page's settings in [RearConfig.pages]. Never change it. */
    val id: String

    /**
     * Whether this page is in the deck under these panel settings (a player only while the user
     * wants music on the panel at all). Not asked about the home page, which always shows.
     */
    fun inDeck(panel: PanelConfig): Boolean = true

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
     * Media controls are actions: ask for [MediaActions] ids with [RearHost.requestAction];
     * dismissing a notification on the phone is [NotificationActions.DISMISS] with its key.
     */
    fun onSignals(signals: RearSignals) {}

    /** The rear display was dimmed for lack of touches, or is bright again. */
    fun onDimmed(dimmed: Boolean) {}

    /**
     * A [RearSheet] started to cover the page (true) or is closed again (false). While covered
     * the page gets no touches and is shown frosted behind the sheet; it may pause its own
     * animation (what it last drew stays on screen) to save the battery.
     */
    fun onCovered(covered: Boolean) {}

    /**
     * Asked when the display dims for lack of touches while this page shows in place of the
     * home page: true to stay (a player while music plays), false to give way to home. Also
     * asked again on every change of the signals while dimmed.
     */
    val holdsDeck: Boolean get() = false

    /**
     * True when a touch starting at ([x], [y]) in [view]'s coordinates belongs to the page, so
     * the shell must not treat it as one of its gestures (see [ShellGesture]); only a decisive
     * flick (twice as far, a quarter of a second, straighter) still is, so a page covered by
     * something it claims (a big creature) does not lose the swipes. A pull from the top edge
     * still opens a sheet there; from the lower part only when quick and decisive.
     */
    fun claimsTouch(x: Float, y: Float): Boolean = false

    /**
     * True when a touch starting at ([x], [y]) is wholly the page's: neither a shell gesture nor
     * a sheet pull, however decisive. For something dragged sideways on purpose (a progress bar
     * that is scrubbed, rows that are flicked away); claim no more than that.
     */
    fun claimsTouchExclusively(x: Float, y: Float): Boolean = false

    /**
     * The user just made [gesture] on the page and it is running [actionId] (an available action;
     * nothing is called for a gesture bound to nothing, or one that moved along the deck). The action itself runs in another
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

    /**
     * Ask the main process to run the [RearAction] with this id, with an optional [argument]
     * saying what to act on (a notification's key for [NotificationActions.DISMISS]). Unknown
     * ids are logged and ignored; a request whose argument is longer than
     * [RearAction.MAX_ARGUMENT_LENGTH], blank or holds control characters is refused.
     */
    fun requestAction(actionId: String, argument: String? = null)
}

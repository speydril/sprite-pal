package app.spritepal.rear

import android.content.Context
import android.view.View

/** The edge of the rear display a sheet slides in from, and is pulled from. */
enum class SheetEdge { TOP, BOTTOM }

/**
 * A native layer that slides over the current page from one edge and follows the finger: a
 * notification shade from the top, a music player from the bottom. The third extension point
 * beside [RearPage] and [RearAction]; register one from `Application.onCreate` with
 * [RearRegistry.register]. At most one sheet per edge.
 *
 * The host owns everything around the content: telling a pull from the edge apart from a page
 * touch or a swipe, following the finger and settling open or closed, the frosted backdrop (the
 * page behind is blurred and dimmed with the sheet's progress), closing by a reverse drag, a tap
 * beside the content, Back, [AUTO_CLOSE_MS] without a touch or the screen dimming. The sheet
 * only provides its content, built when it starts to open and dropped once it is closed, so a
 * closed sheet costs nothing but its instance.
 *
 * Created in the `:rear` process, on its main thread, with the page.
 */
interface RearSheet {
    /** Stable, lower-case id (see [RearRegistry]). */
    val id: String

    val edge: SheetEdge

    fun create(host: RearSheetHost): RearSheetInstance

    companion object {
        /** An open sheet nobody touches closes after this long. */
        const val AUTO_CLOSE_MS = 20_000L
    }
}

/**
 * One live sheet. It lives as long as the page does and gets the signals all the time (to know
 * whether it has anything to show, or to peek); its content view exists only while it is open or
 * moving. Every callback runs on the main thread.
 */
interface RearSheetInstance {
    /**
     * Whether a pull from the sheet's edge opens it now (the music sheet has nothing to open
     * without a media session). Read when a touch starts and on [RearSheetHost.open].
     */
    val canOpen: Boolean get() = true

    /** See [RearPageInstance.onSignals]. */
    fun onSignals(signals: RearSignals) {}

    /** See [RearPageInstance.onGeometry]. */
    fun onGeometry(geometry: RearGeometry?) {}

    /**
     * Builds the content as the sheet starts to open. The host lays it out in the free column
     * (right of the lens column, left of the Back band) as wide as that column and as tall as it
     * measures (at most the display's height), against the sheet's edge, and slides it. A touch
     * on it is the content's; beside it, the host's (a tap there closes). Transparent where
     * nothing is drawn: the frosted page shows through.
     */
    fun createView(context: Context): View

    /** The view from [createView] was removed for good (the sheet closed): drop it and all it holds. */
    fun onViewDestroyed() {}

    /** The sheet came to rest fully open. */
    fun onOpened() {}

    /** The sheet came to rest closed; [onViewDestroyed] follows at once. */
    fun onClosed() {}

    /**
     * While open, for a drag on the content toward the sheet's edge: true while the content
     * would scroll that way itself (a list not yet at its end). When it cannot, the host takes
     * the drag over and the sheet follows the finger shut, in the same gesture.
     */
    fun canScrollTowardEdge(): Boolean = false

    /**
     * A small control shown at the sheet's edge while it is closed, when [RearSheetHost.setHandleShown]
     * says so (a now-playing pill): a tap or a drag away from the edge opens the sheet. Built
     * each time it appears, dropped when it hides; its frosted frame is the host's. Null: none.
     */
    fun createHandleView(context: Context): View? = null

    /** The peek this sheet posted ([RearSheetHost.peek]) is gone (timed out, dismissed or opened). */
    fun onPeekGone() {}

    fun onDestroy() {}
}

/** What the host offers a sheet: everything a page gets, and control over the sheet itself. */
interface RearSheetHost : RearHost {
    /** Open the sheet, animated (from its handle or its peek, say). Ignored when it cannot open. */
    fun open()

    /** Close it, animated. */
    fun close()

    /** Whether the sheet is open or on its way (its content view exists). */
    val isOpen: Boolean

    /**
     * Show or hide the sheet's handle ([RearSheetInstance.createHandleView]) while it is closed.
     * Cheap to call with the same value again.
     */
    fun setHandleShown(shown: Boolean)

    /**
     * Show a small frosted card under the top edge, right of the lens column, for [durationMs]
     * (it stays while touched): a tap on it opens this sheet, a drag down pulls this sheet open,
     * a flick up puts it away. [content] builds the card's content (transparent; the frame is the
     * host's) and is called only when no peek of this sheet is showing: while one is, the peek
     * stays, its time starts again and the sheet updates its content itself (several arrivals
     * become one card). Returns false when nothing can show now: a sheet is open or moving,
     * the display is dimmed or off.
     */
    fun peek(durationMs: Long, content: (Context) -> View): Boolean

    /** Take this sheet's peek away now, if one is showing. */
    fun withdrawPeek()
}

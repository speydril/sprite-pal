package app.spritepal.rear.host

import app.spritepal.rear.ShellGesture

/**
 * The row of pages on the rear display and which one is showing. Pure: the host ([PageDeck])
 * creates, slides and destroys the pages this says to.
 *
 * The pages stand side by side in the order they were registered. A swipe moves along the row
 * the way the finger pushes it: [ShellGesture.SWIPE_LEFT] brings in the page to the right,
 * [ShellGesture.SWIPE_RIGHT] the one to the left. Where no page lies that way, the swipe is
 * free for the action the user bound to it (the camera, beyond the left end by default).
 */
internal class Deck {
    var ids: List<String> = emptyList()
        private set

    /** The page shown at the start and gone back to; "" while there are no pages. */
    var homeId: String = ""
        private set

    var currentId: String = ""
        private set

    val atHome: Boolean get() = currentId == homeId

    /**
     * The row is now [ids], with [homeId] (one of them) as home. A current page that is no
     * longer in the row gives way to home; returns true when that happened.
     */
    fun set(ids: List<String>, homeId: String): Boolean {
        require(ids.isEmpty() || homeId in ids) { "the home page '$homeId' is not in the deck $ids" }
        this.ids = ids.distinct()
        this.homeId = if (ids.isEmpty()) "" else homeId
        if (currentId in this.ids) return false
        val moved = currentId.isNotEmpty()
        currentId = this.homeId
        return moved
    }

    /** The page [gesture] would bring in from where the user is, or null at that end of the row. */
    fun neighbour(gesture: ShellGesture): String? {
        val i = ids.indexOf(currentId)
        if (i < 0) return null
        return ids.getOrNull(if (gesture == ShellGesture.SWIPE_LEFT) i + 1 else i - 1)
    }

    /** [id] (a page of the row) is showing now. */
    fun go(id: String) {
        require(id in ids) { "'$id' is not in the deck $ids" }
        currentId = id
    }
}

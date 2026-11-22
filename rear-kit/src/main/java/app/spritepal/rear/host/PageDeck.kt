package app.spritepal.rear.host

import android.util.Log
import android.view.View
import app.spritepal.rear.RearConfig
import app.spritepal.rear.RearGeometry
import app.spritepal.rear.RearHost
import app.spritepal.rear.RearPage
import app.spritepal.rear.RearPageInstance
import app.spritepal.rear.RearRegistry
import app.spritepal.rear.RearSignals
import app.spritepal.rear.ShellGesture

/**
 * The live pages of the rear display's [Deck]: which exist, which shows, and the slide between
 * them.
 *
 * The home page lives as long as the panel is up; while another page shows, its view stays in
 * place but hidden (View.INVISIBLE). Any other page is a visitor: created when the user swipes
 * to it and destroyed once it has slid away again, so a page nobody looks at costs nothing. Both
 * are kept up to date (settings, geometry, signals, dimmed, covered) while they exist.
 *
 * When the display dims for lack of touches, a visitor gives way to home again unless it says it
 * is still worth looking at ([RearPageInstance.holdsDeck]: a player while music plays).
 */
internal class PageDeck(
    private val shell: ShellGestureLayout,
    private val host: RearHost,
    private val registry: RearRegistry,
) {
    private class Live(val page: RearPage, val instance: RearPageInstance) {
        val view: View get() = instance.view
    }

    private val deck = Deck()
    private var home: Live? = null
    private var visitor: Live? = null

    private var config = RearConfig()
    private var geometry: RearGeometry? = null
    private var signals: RearSignals? = null
    private var dimmed = false
    private var covered = false

    /** The page that is showing (or sliding in). */
    val current: RearPageInstance? get() = (visitor ?: home)?.instance

    // ================================================================ what the pages are told

    /** New settings: (re)builds the row, creates the home page if it changed, hands out settings. */
    fun onConfig(c: RearConfig) {
        config = c
        val homePage = registry.pageFor(c.panel.pageId)
        if (homePage == null) {
            Log.w(TAG, "no page registered: showing nothing")
            return
        }
        if (home?.page?.id != homePage.id) {
            // Built before the old one goes: a home page that cannot be built leaves things as they are.
            val created = create(homePage) ?: return
            dropVisitor()
            val old = home
            home = created
            deck.set(emptyList(), "")
            shell.show(created.view) { view -> shell.page.removeView(view) }
            old?.let { destroy(it) }
        }
        val row = registry.pages
            .filter { p -> p.id == homePage.id || guarded(p.id, "inDeck") { p.inDeck(c.panel) } == true }
            .map { it.id }
        if (deck.set(row, homePage.id)) goHome(animated = false)
        home?.let { settings(it) }
        visitor?.let { settings(it) }
    }

    fun onGeometry(g: RearGeometry?) {
        geometry = g
        each("geometry") { it.onGeometry(g) }
    }

    fun onSignals(s: RearSignals) {
        signals = s
        each("signals") { it.onSignals(s) }
        settle()
    }

    fun onDimmed(dimmed: Boolean) {
        this.dimmed = dimmed
        each("dimmed") { it.onDimmed(dimmed) }
        settle()
    }

    fun onCovered(covered: Boolean) {
        this.covered = covered
        each("covered") { it.onCovered(covered) }
    }

    fun destroy() {
        dropVisitor()
        home?.let { destroy(it) }
        home = null
    }

    // ================================================================ moving along the row

    /** Moves to the page [gesture] brings in. False at that end of the row: the swipe is free. */
    fun step(gesture: ShellGesture): Boolean {
        val h = home ?: return false
        val targetId = deck.neighbour(gesture) ?: return false
        val fromRight = gesture == ShellGesture.SWIPE_LEFT
        if (targetId == h.page.id) {
            leaveVisitor(animated = true, homeFromRight = fromRight)
            return true
        }
        val page = registry.pages.firstOrNull { it.id == targetId } ?: return false
        // A page that cannot be built: the swipe did what it could, and is not the camera's.
        val arriving = create(page) ?: return true
        val leaving = visitor
        visitor = arriving
        deck.go(targetId)
        shell.slideTo(arriving.view, fromRight) { old ->
            if (leaving != null) remove(leaving) else old.visibility = View.INVISIBLE
        }
        Log.i(TAG, "deck: ${page.id}")
        return true
    }

    /** Back to the home page. False when it is already showing. */
    fun goHome(animated: Boolean): Boolean {
        if (visitor == null) return false
        // Home comes back from the side it went: the visitor's place in the row tells which.
        val visitorIndex = deck.ids.indexOf(visitor?.page?.id)
        val homeIndex = deck.ids.indexOf(deck.homeId)
        leaveVisitor(animated, homeFromRight = visitorIndex in 0 until homeIndex)
        return true
    }

    private fun leaveVisitor(animated: Boolean, homeFromRight: Boolean) {
        val h = home ?: return
        val leaving = visitor ?: return
        visitor = null
        if (deck.homeId in deck.ids) deck.go(deck.homeId)
        if (animated) shell.slideTo(h.view, homeFromRight) { remove(leaving) }
        else shell.show(h.view) { remove(leaving) }
        Log.i(TAG, "deck: ${h.page.id} (home)")
    }

    /** A dimmed display shows home, unless the visitor still has something worth a look. */
    private fun settle() {
        val v = visitor ?: return
        if (dimmed && guarded(v.page.id, "holdsDeck") { v.instance.holdsDeck } != true) goHome(animated = false)
    }

    // ================================================================ one page

    private fun create(page: RearPage): Live? {
        val instance = guarded(page.id, "create") { page.create(host) } ?: return null
        val live = Live(page, instance)
        guarded(page.id, "geometry") { instance.onGeometry(geometry) }
        if (dimmed) guarded(page.id, "dimmed") { instance.onDimmed(true) }
        if (covered) guarded(page.id, "covered") { instance.onCovered(true) }
        signals?.let { s -> guarded(page.id, "signals") { instance.onSignals(s) } }
        settings(live)
        return live
    }

    private fun settings(live: Live) {
        guarded(live.page.id, "config") { live.instance.onConfig(config.pageConfig(live.page.id)) }
    }

    /** The visitor goes at once, without a slide (the row changed under it, or the panel is going). */
    private fun dropVisitor() {
        val v = visitor ?: return
        visitor = null
        home?.let { h -> shell.show(h.view) { remove(v) } } ?: remove(v)
    }

    /** A visitor that is out of sight: its view goes and so does it. */
    private fun remove(live: Live) {
        shell.page.removeView(live.view)
        destroy(live)
    }

    private fun destroy(live: Live) {
        guarded(live.page.id, "destroy") { live.instance.onDestroy() }
    }

    private inline fun each(what: String, block: (RearPageInstance) -> Unit) {
        home?.let { guarded(it.page.id, what) { block(it.instance) } }
        visitor?.let { guarded(it.page.id, what) { block(it.instance) } }
    }

    private inline fun <T> guarded(pageId: String, what: String, block: () -> T): T? = try {
        block()
    } catch (t: Throwable) {
        if (t is VirtualMachineError) throw t
        Log.w(TAG, "page $pageId: $what failed", t)
        null
    }

    private companion object {
        const val TAG = "SpritePal/Rear"
    }
}

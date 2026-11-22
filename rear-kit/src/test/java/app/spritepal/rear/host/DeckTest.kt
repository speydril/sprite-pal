package app.spritepal.rear.host

import app.spritepal.rear.ShellGesture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DeckTest {
    private fun deck(vararg ids: String, home: String = ids.first()) = Deck().apply { set(ids.toList(), home) }

    @Test fun `it starts on the home page`() {
        val d = deck("pet", "music")
        assertEquals("pet", d.currentId)
        assertTrue(d.atHome)
    }

    @Test fun `the page follows the finger - left brings in the one to the right, right the one to the left`() {
        val d = deck("pet", "music", "more")
        assertEquals("music", d.neighbour(ShellGesture.SWIPE_LEFT))
        d.go("music")
        assertFalse(d.atHome)
        assertEquals("more", d.neighbour(ShellGesture.SWIPE_LEFT))
        assertEquals("pet", d.neighbour(ShellGesture.SWIPE_RIGHT))
    }

    @Test fun `at either end the swipe is free for its action`() {
        val d = deck("pet", "music")
        assertNull("beyond the left end: the camera's", d.neighbour(ShellGesture.SWIPE_RIGHT))
        d.go("music")
        assertNull(d.neighbour(ShellGesture.SWIPE_LEFT))
    }

    @Test fun `one page alone leaves both swipes free`() {
        val d = deck("pet")
        assertNull(d.neighbour(ShellGesture.SWIPE_LEFT))
        assertNull(d.neighbour(ShellGesture.SWIPE_RIGHT))
    }

    @Test fun `home need not be the first of the row`() {
        val d = deck("music", "pet", home = "pet")
        assertEquals("pet", d.currentId)
        assertEquals("music", d.neighbour(ShellGesture.SWIPE_RIGHT))
        assertNull(d.neighbour(ShellGesture.SWIPE_LEFT))
    }

    @Test fun `a page taken out of the row while showing gives way to home`() {
        val d = deck("pet", "music")
        d.go("music")
        assertTrue(d.set(listOf("pet"), "pet"))
        assertEquals("pet", d.currentId)
    }

    @Test fun `new settings leave the page showing alone while it is still in the row`() {
        val d = deck("pet", "music")
        d.go("music")
        assertFalse(d.set(listOf("pet", "music", "more"), "pet"))
        assertEquals("music", d.currentId)
        assertFalse("already home: nothing moved", deck("pet", "music").set(listOf("pet"), "pet"))
    }

    @Test fun `no pages, no moves`() {
        val d = Deck()
        assertNull(d.neighbour(ShellGesture.SWIPE_LEFT))
        d.set(emptyList(), "")
        assertEquals("", d.currentId)
    }

    @Test fun `a home page or a destination outside the row is a programming error`() {
        assertThrows(IllegalArgumentException::class.java) { Deck().set(listOf("pet"), "music") }
        assertThrows(IllegalArgumentException::class.java) { deck("pet").go("music") }
    }
}

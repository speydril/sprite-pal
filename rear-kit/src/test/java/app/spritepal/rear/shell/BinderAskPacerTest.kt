package app.spritepal.rear.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BinderAskPacerTest {
    /** The times, in seconds, at which a pacer polled every [stepSec] lets an ask through. */
    private fun asks(pacer: BinderAskPacer, fromSec: Long, toSec: Long, stepSec: Long = 1): List<Long> =
        (fromSec..toSec step stepSec).filter { pacer.due(it * 1000) }

    @Test fun `the first ask goes out at once`() {
        assertTrue(BinderAskPacer().due(123_456L))
    }

    @Test fun `with nobody around it asks every five minutes`() {
        assertEquals(listOf(0L, 300L, 600L, 900L), asks(BinderAskPacer(), 0, 1000))
    }

    @Test fun `after an unlock the gaps grow from ten seconds to a minute`() {
        val pacer = BinderAskPacer()
        pacer.interest(0)
        assertEquals(listOf(0L, 10L, 30L, 70L, 130L, 190L, 250L), asks(pacer, 0, 300))
    }

    @Test fun `half an hour after the unlock it is back to every five minutes`() {
        val pacer = BinderAskPacer()
        pacer.interest(0)
        val late = asks(pacer, 0, 3000).filter { it >= 1800 }
        assertEquals(listOf(300L, 300L, 300L), late.zipWithNext { a, b -> b - a }.take(3))
    }

    @Test fun `new interest asks again at once, however recent the last ask`() {
        val pacer = BinderAskPacer()
        assertTrue(pacer.due(0))
        assertFalse(pacer.due(1_000))
        pacer.interest(2_000)
        assertTrue(pacer.due(2_000))
        assertFalse(pacer.due(11_000))
        assertTrue(pacer.due(12_000))
    }

    @Test fun `the watchdog's six second tick does not change the pace`() {
        val pacer = BinderAskPacer()
        pacer.interest(0)
        // Polled every 6 s, each ask lands on the first tick at or after it is due.
        assertEquals(listOf(0L, 12L, 36L, 78L, 138L), asks(pacer, 0, 180, stepSec = 6))
    }
}

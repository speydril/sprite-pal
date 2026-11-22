package app.spritepal.feature.pet.sprites

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpriteLoaderTest {
    private val entries = listOf(SpriteEntry("0001", 1), SpriteEntry("0025", 3), SpriteEntry("0143", 1))

    @Test
    fun picksRequestedThenDefaultThenFirst() {
        assertEquals("0143", SpriteLoader.pickEntry(entries, "0143")?.id)
        assertEquals("0025", SpriteLoader.pickEntry(entries, "9999")?.id)
        assertEquals("0001", SpriteLoader.pickEntry(entries.filter { it.id != "0025" }, "9999")?.id)
        assertNull(SpriteLoader.pickEntry(emptyList(), "0025"))
    }

    @Test
    fun alphaBecomesBinary() {
        val px = intArrayOf(0x00123456, 0x7F123456, 0x80123456.toInt(), 0xFF123456.toInt())
        SpriteLoader.binarizeAlpha(px)
        assertEquals(0, px[0])
        assertEquals(0, px[1])
        assertEquals(0xFF123456.toInt(), px[2])
        assertEquals(0xFF123456.toInt(), px[3])
    }
}

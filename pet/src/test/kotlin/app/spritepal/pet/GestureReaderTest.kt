package app.spritepal.pet

import app.spritepal.pet.PetEvent.Carry
import app.spritepal.pet.PetEvent.Grab
import app.spritepal.pet.PetEvent.Release
import app.spritepal.pet.PetEvent.Stroke
import app.spritepal.pet.PetEvent.Tap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GestureReaderTest {
    private val pet = Box(0f, 0f, 50f, 50f)
    private val g = Pets.newGestureReader()

    @Test
    fun `quick still touch on the pet is a tap on it`() {
        assertEquals(emptyList(), g.onDown(1000, 10f, 10f, pet))
        assertEquals(emptyList(), g.onMove(1100, 13f, 14f, pet)) // 5 px: still within slop
        assertEquals(emptyList(), g.onFrame(1200))
        assertEquals(listOf<PetEvent>(Tap(10f, 10f, true)), g.onUp(1249, 13f, 14f))
    }

    @Test
    fun `quick touch off the pet is a tap elsewhere`() {
        g.onDown(0, 80f, 20f, pet)
        assertEquals(listOf<PetEvent>(Tap(80f, 20f, false)), g.onUp(120, 80f, 20f))
    }

    @Test
    fun `too long or too far is not a tap`() {
        g.onDown(0, 80f, 20f, pet)
        assertEquals(emptyList(), g.onUp(250, 80f, 20f)) // long press off the pet: nothing
        g.onDown(1000, 80f, 20f, pet)
        g.onMove(1050, 86f, 20f, pet) // exactly the slop
        assertEquals(emptyList(), g.onUp(1100, 86f, 20f))
    }

    @Test
    fun `hold on the pet grabs by time alone, then carries and releases with velocity`() {
        g.onDown(0, 20f, 20f, pet)
        assertEquals(emptyList(), g.onFrame(249))
        assertEquals(listOf<PetEvent>(Grab(20f, 20f)), g.onFrame(250))
        assertEquals(emptyList(), g.onFrame(260)) // only once
        assertEquals(listOf<PetEvent>(Carry(30f, 20f)), g.onMove(300, 30f, 20f, pet))
        assertEquals(listOf<PetEvent>(Carry(60f, 25f)), g.onMove(350, 60f, 25f, Box(0f, 0f, 0f, 0f)))
        g.onMove(400, 90f, 30f, pet)
        // Last 100 ms: (30,20)@300 -> (90,30)@400 = 600, 100 px/s.
        assertEquals(listOf<PetEvent>(Release(600f, 100f)), g.onUp(400, 90f, 30f))
    }

    @Test
    fun `velocity ignores movement older than the window`() {
        g.onDown(0, 20f, 20f, pet)
        g.onFrame(300)
        g.onMove(320, 120f, 20f, pet) // fast early flick ...
        g.onMove(600, 120f, 20f, pet) // ... then the finger rests
        assertEquals(listOf<PetEvent>(Release(0f, 0f)), g.onUp(650, 120f, 20f))
    }

    @Test
    fun `a move after the hold time grabs even without onFrame`() {
        g.onDown(0, 20f, 20f, pet)
        assertEquals(listOf(Grab(20f, 20f), Carry(22f, 20f)), g.onMove(260, 22f, 20f, pet))
    }

    @Test
    fun `lifting after the hold time without onFrame is a grab and a drop`() {
        g.onDown(0, 20f, 20f, pet)
        assertEquals(listOf(Grab(20f, 20f), Release(0f, 0f)), g.onUp(400, 20f, 20f))
    }

    @Test
    fun `cancel while holding releases with no velocity, cancel otherwise is silent`() {
        g.onDown(0, 20f, 20f, pet)
        g.onFrame(300)
        g.onMove(320, 40f, 20f, pet)
        assertEquals(listOf<PetEvent>(Release(0f, 0f)), g.onCancel())
        g.onDown(1000, 20f, 20f, pet)
        assertEquals(emptyList(), g.onCancel())
        assertEquals(emptyList(), g.onUp(1100, 20f, 20f))
    }

    @Test
    fun `moving over the pet early strokes, throttled, only inside the box, never grabs`() {
        g.onDown(0, 10f, 10f, pet)
        assertEquals(listOf<PetEvent>(Stroke(17f, 10f)), g.onMove(50, 17f, 10f, pet))
        assertEquals(emptyList(), g.onMove(100, 25f, 10f, pet)) // 50 ms after the last stroke
        assertEquals(listOf<PetEvent>(Stroke(30f, 10f)), g.onMove(130, 30f, 10f, pet))
        assertEquals(emptyList(), g.onMove(300, 70f, 10f, pet)) // outside the box
        assertEquals(emptyList(), g.onFrame(600))
        val moved = Box(60f, 0f, 110f, 50f) // the pet walked under the finger
        assertEquals(listOf<PetEvent>(Stroke(72f, 10f)), g.onMove(620, 72f, 10f, moved))
        assertEquals(emptyList(), g.onUp(700, 72f, 10f))
    }

    @Test
    fun `down off the pet that moves produces nothing at all`() {
        g.onDown(0, 80f, 80f, pet)
        val events = listOf(
            g.onMove(30, 70f, 70f, pet),
            g.onMove(60, 30f, 30f, pet), // even crossing the pet
            g.onFrame(400),
            g.onMove(500, 20f, 20f, pet),
            g.onUp(520, 20f, 20f),
        ).flatten()
        assertTrue(events.isEmpty(), "$events")
    }

    @Test
    fun `a second finger is ignored`() {
        g.onDown(0, 10f, 10f, pet)
        assertEquals(emptyList(), g.onDown(20, 90f, 90f, pet))
        assertEquals(listOf<PetEvent>(Tap(10f, 10f, true)), g.onUp(100, 10f, 10f))
    }
}

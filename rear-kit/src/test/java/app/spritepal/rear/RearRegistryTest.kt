package app.spritepal.rear

import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RearRegistryTest {

    private class Page(override val id: String) : RearPage {
        override fun create(host: RearHost): RearPageInstance = object : RearPageInstance {
            override val view: View get() = error("not needed")
        }
    }

    private class Action(override val id: String) : RearAction {
        override val labelRes = 0
        override suspend fun run(scope: RearActionScope) = "ran $id"
    }

    @Test fun `empty registry has no default page and finds nothing`() {
        val r = RearRegistry()
        assertEquals("", r.defaultPageId)
        assertNull(r.pageFor(""))
        assertNull(r.action("wake"))
        assertTrue(r.pages.isEmpty())
    }

    @Test fun `first registered page is the default, and blank or unknown ids fall back to it`() {
        val a = Page("pet")
        val b = Page("clock")
        val r = RearRegistry().register(a).register(b)
        assertEquals("pet", r.defaultPageId)
        assertSame(b, r.pageFor("clock"))
        assertSame(a, r.pageFor(""))
        assertSame(a, r.pageFor("gone-in-this-build"))
        assertEquals(listOf("pet", "clock"), r.pages.map { it.id })
    }

    @Test fun `actions are found by id in registration order`() {
        val r = RearRegistry().register(Action("wake")).register(Action("camera"))
        assertEquals("camera", r.action("camera")?.id)
        assertNull(r.action("Camera"))
        assertEquals(listOf("wake", "camera"), r.actions.map { it.id })
    }

    @Test fun `duplicate ids are refused`() {
        val r = RearRegistry().register(Page("pet")).register(Action("wake"))
        assertThrows(IllegalArgumentException::class.java) { r.register(Page("pet")) }
        assertThrows(IllegalArgumentException::class.java) { r.register(Action("wake")) }
        // Pages and actions are separate namespaces.
        r.register(Action("pet"))
    }

    @Test fun `malformed ids are refused`() {
        val r = RearRegistry()
        listOf("", " ", "Pet", "has space", "-lead", "ünï").forEach { id ->
            assertThrows(id, IllegalArgumentException::class.java) { r.register(Page(id)) }
        }
        r.register(Page("feature.pet_2-b"))
    }

    @Test fun `the process registry ships the built-in wake action`() {
        assertEquals("wake", RearKit.registry.action("wake")?.id)
    }
}

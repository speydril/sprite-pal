package app.spritepal.rear

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelConfigTest {

    @Test fun `round-trips every field`() {
        val c = PanelConfig(
            pageId = "clock",
            dimAfterMinutes = 15,
            stayOnWhenLocked = false,
            gestures = mapOf(ShellGesture.SWIPE_LEFT to "camera", ShellGesture.SWIPE_RIGHT to "wake"),
        )
        assertEquals(c, PanelConfig.fromJson(c.toJson()))
    }

    @Test fun `every field has a default and junk gives the defaults`() {
        assertEquals(PanelConfig(), PanelConfig.fromJson(null))
        assertEquals(PanelConfig(), PanelConfig.fromJson(""))
        assertEquals(PanelConfig(), PanelConfig.fromJson("{"))
        assertEquals(PanelConfig(), PanelConfig.fromJson("{}"))
        assertEquals(5, PanelConfig().dimAfterMinutes)
        assertTrue(PanelConfig().stayOnWhenLocked)
        assertTrue(PanelConfig().gestures.isEmpty())
    }

    @Test fun `out-of-range dim is clamped and unknown fields ignored`() {
        assertEquals(PanelConfig.MAX_DIM_MINUTES, PanelConfig.fromJson("""{"dimAfterMinutes":999}""").dimAfterMinutes)
        assertEquals(0, PanelConfig.fromJson("""{"dimAfterMinutes":-4}""").dimAfterMinutes)
        assertEquals(PanelConfig(stayOnWhenLocked = false), PanelConfig.fromJson("""{"stayOnWhenLocked":false,"future":{"x":1}}"""))
    }

    @Test fun `gestures default to nothing, unknown gesture keys and blank ids are dropped`() {
        val c = PanelConfig.fromJson("""{"gestures":{"swipeLeft":"wake","swipeRight":"","twirl":"camera"}}""")
        assertEquals(mapOf(ShellGesture.SWIPE_LEFT to "wake"), c.gestures)
        assertEquals("wake", c.actionFor(ShellGesture.SWIPE_LEFT))
        assertNull(c.actionFor(ShellGesture.SWIPE_RIGHT))
    }

    @Test fun `binding and unbinding a gesture`() {
        val bound = PanelConfig().withGesture(ShellGesture.SWIPE_RIGHT, "wake")
        assertEquals("wake", bound.actionFor(ShellGesture.SWIPE_RIGHT))
        assertEquals(PanelConfig(), bound.withGesture(ShellGesture.SWIPE_RIGHT, null))
        assertEquals(PanelConfig(), bound.withGesture(ShellGesture.SWIPE_RIGHT, ""))
    }
}

class RearConfigTest {
    private val pageJson = """{"spriteId":"0151","shiny":true,"worldScale":4}"""

    @Test fun `round-trips panel and every page's settings untouched`() {
        val c = RearConfig(
            panel = PanelConfig(pageId = "a", dimAfterMinutes = 1, gestures = mapOf(ShellGesture.SWIPE_LEFT to "wake")),
            pages = mapOf("a" to pageJson, "b" to """{"face":"analog"}"""),
        )
        val back = RearConfig.fromJson(c.toJson(), legacyPageId = "a")
        assertEquals(c.panel, back.panel)
        assertEquals(setOf("a", "b"), back.pages.keys)
        assertEquals(JSONObject(pageJson).toMap(), JSONObject(back.pageConfig("a")).toMap())
        assertNull(back.pageConfig("missing"))
    }

    @Test fun `panel keys sit at the top level beside pages`() {
        val o = JSONObject(RearConfig(PanelConfig(dimAfterMinutes = 2), mapOf("a" to "{}")).toJson())
        assertEquals(2, o.getInt("dimAfterMinutes"))
        assertTrue(o.getBoolean("stayOnWhenLocked"))
        assertTrue(o.getJSONObject("pages").has("a"))
    }

    @Test fun `old flat document is migrated, its page part going to the legacy page`() {
        val old = """{"spriteId":"0641-incarnate","shiny":true,"female":false,"worldScale":3,"background":"snow","dimAfterMinutes":2,"stayOnWhenLocked":false}"""
        val c = RearConfig.fromJson(old, legacyPageId = "pet")
        assertEquals(PanelConfig(dimAfterMinutes = 2, stayOnWhenLocked = false), c.panel)
        assertEquals(setOf("pet"), c.pages.keys)
        val page = JSONObject(c.pageConfig("pet"))
        assertEquals("0641-incarnate", page.getString("spriteId"))
        assertEquals("snow", page.getString("background"))
        // Panel settings now belong to the panel only.
        assertFalse(page.has("dimAfterMinutes"))
        assertFalse(page.has("stayOnWhenLocked"))
    }

    @Test fun `old flat document keeps its legacy black switch for the page to read`() {
        val c = RearConfig.fromJson("""{"spriteId":"0025","blackBackground":true}""", legacyPageId = "pet")
        assertTrue(JSONObject(c.pageConfig("pet")).getBoolean("blackBackground"))
        assertEquals(PanelConfig(), c.panel)
    }

    @Test fun `migrated document saves in the new shape and reads back the same`() {
        val migrated = RearConfig.fromJson("""{"spriteId":"0007","dimAfterMinutes":30}""", legacyPageId = "pet")
        val again = RearConfig.fromJson(migrated.toJson(), legacyPageId = "other")
        assertEquals(migrated.panel, again.panel)
        assertEquals(setOf("pet"), again.pages.keys)
    }

    @Test fun `with no page registered an old document keeps only its panel part`() {
        val c = RearConfig.fromJson("""{"spriteId":"0007","dimAfterMinutes":30}""", legacyPageId = "")
        assertEquals(30, c.panel.dimAfterMinutes)
        assertTrue(c.pages.isEmpty())
    }

    @Test fun `junk gives the defaults and non-object pages are dropped`() {
        assertEquals(RearConfig(), RearConfig.fromJson(null, "pet"))
        assertEquals(RearConfig(), RearConfig.fromJson("[1,2]", "pet"))
        val c = RearConfig.fromJson("""{"pages":{"a":{"x":1},"b":"text","c":3}}""", "a")
        assertEquals(setOf("a"), c.pages.keys)
    }

    private fun JSONObject.toMap(): Map<String, Any?> = keys().asSequence().associateWith { get(it) }
}

package app.spritepal.data

import app.spritepal.feature.pet.PetConfig
import app.spritepal.feature.pet.PetPage
import app.spritepal.rear.PanelConfig
import app.spritepal.rear.RearConfig
import app.spritepal.rear.ShellGesture
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigStoreTest {

    private class MemoryStore(initial: Map<String, String> = emptyMap()) : KeyValueStore {
        val map = initial.toMutableMap()
        var writes = 0
        override fun getString(key: String) = map[key]
        override fun putString(key: String, value: String) {
            writes++
            map[key] = value
        }
    }

    private fun doc(pet: PetConfig = PetConfig(), panel: PanelConfig = PanelConfig()) =
        RearConfig(panel, mapOf(PetPage.ID to pet.toJson()))

    @Test fun `empty storage uses the fallback without writing`() {
        val kv = MemoryStore()
        val store = ConfigStore(kv) { doc(PetConfig(spriteId = "0151", worldScale = 4), PanelConfig(dimAfterMinutes = 15)) }
        assertEquals(PetConfig(spriteId = "0151", worldScale = 4), store.pet.value)
        assertEquals(15, store.panel.value.dimAfterMinutes)
        assertEquals(0, kv.writes)
        assertTrue(store.favourites.value.isEmpty())
    }

    @Test fun `saved settings win over the fallback`() {
        val kv = MemoryStore(mapOf(ConfigStore.KEY_PET to PetConfig(spriteId = "0007").toJson()))
        val store = ConfigStore(kv) { doc(PetConfig(spriteId = "0151")) }
        assertEquals("0007", store.pet.value.spriteId)
    }

    @Test fun `update saves immediately and survives a reload`() {
        val kv = MemoryStore()
        val store = ConfigStore(kv)
        store.updatePet { it.copy(spriteId = "0386-attack", shiny = true, background = PetConfig.BACKGROUND_BLACK) }
        store.updatePanel { it.copy(dimAfterMinutes = 15).withGesture(ShellGesture.SWIPE_RIGHT, "wake") }
        val reloaded = ConfigStore(kv)
        assertEquals(store.pet.value, reloaded.pet.value)
        assertEquals(store.panel.value, reloaded.panel.value)
        assertEquals("0386-attack", reloaded.pet.value.spriteId)
        assertTrue(reloaded.pet.value.shiny)
        assertEquals("wake", reloaded.panel.value.actionFor(ShellGesture.SWIPE_RIGHT) { true })
    }

    @Test fun `the owner's saved gestures from before the camera read as never chosen, and an explicit nothing sticks`() {
        // What the earlier build stored for the panel, whatever was picked.
        val kv = MemoryStore(mapOf(ConfigStore.KEY_PANEL to """{"page":"","dimAfterMinutes":5,"stayOnWhenLocked":true,"gestures":{}}"""))
        val store = ConfigStore(kv)
        assertEquals("camera", store.panel.value.actionFor(ShellGesture.SWIPE_RIGHT) { it == "camera" })
        store.updatePanel { it.withGesture(ShellGesture.SWIPE_RIGHT, null) }
        val reloaded = ConfigStore(kv)
        assertNull(reloaded.panel.value.actionFor(ShellGesture.SWIPE_RIGHT) { true })
        // ...and the rear display gets the same explicit nothing.
        assertNull(reloaded.rearConfig().panel.actionFor(ShellGesture.SWIPE_RIGHT) { true })
    }

    @Test fun `update clamps out-of-range values`() {
        val store = ConfigStore(MemoryStore())
        assertEquals(5, store.updatePet { it.copy(worldScale = 9) }.worldScale)
        assertEquals(2, store.updatePet { it.copy(worldScale = 0) }.worldScale)
        assertEquals(0, store.updatePanel { it.copy(dimAfterMinutes = -3) }.dimAfterMinutes)
    }

    @Test fun `unchanged update does not write again`() {
        val kv = MemoryStore()
        val store = ConfigStore(kv)
        store.updatePet { it.copy(shiny = true) }
        store.updatePanel { it.copy(stayOnWhenLocked = false) }
        val writes = kv.writes
        store.updatePet { it }
        store.updatePanel { it }
        assertEquals(writes, kv.writes)
    }

    @Test fun `favourites toggle, persist and reload`() {
        val kv = MemoryStore()
        val store = ConfigStore(kv)
        assertTrue(store.toggleFavourite("0025"))
        assertTrue(store.toggleFavourite("0003"))
        assertFalse(store.toggleFavourite("0025"))
        assertEquals(setOf("0003"), store.favourites.value)
        assertEquals(setOf("0003"), ConfigStore(kv).favourites.value)
    }

    @Test fun `recents keep the newest first, without repeats, and reload`() {
        val kv = MemoryStore()
        val store = ConfigStore(kv)
        store.noteRecent("0025")
        store.noteRecent("0003")
        store.noteRecent("0025")
        assertEquals(listOf("0025", "0003"), store.recents.value)
        assertEquals(listOf("0025", "0003"), ConfigStore(kv).recents.value)
        val writes = kv.writes
        store.noteRecent("0025")
        assertEquals(writes, kv.writes)
    }

    @Test fun `recents are capped and tolerant of junk`() {
        val many = (1..ConfigStore.MAX_RECENTS + 5).map { it.toString() }
        val capped = many.fold(emptyList<String>()) { list, id -> ConfigStore.withRecent(list, id) }
        assertEquals(ConfigStore.MAX_RECENTS, capped.size)
        assertEquals(many.last(), capped.first())
        assertEquals(listOf("a", "b"), ConfigStore.decodeIds("[\"a\",\"\",\"b\",\"a\"]"))
        assertTrue(ConfigStore.decodeIds("not json").isEmpty())
    }

    @Test fun `favourites encoding is sorted and tolerant of junk`() {
        assertEquals("[\"0003\",\"0025\"]", ConfigStore.encodeFavourites(setOf("0025", "0003")))
        assertEquals(setOf("a", "b"), ConfigStore.decodeFavourites("[\"a\",\"b\",\"\",\"a\"]"))
        assertTrue(ConfigStore.decodeFavourites("not json").isEmpty())
        assertTrue(ConfigStore.decodeFavourites(null).isEmpty())
    }

    @Test fun `corrupt settings fall back to defaults`() {
        val kv = MemoryStore(mapOf(ConfigStore.KEY_PET to "{broken", ConfigStore.KEY_PANEL to "[]"))
        assertEquals(PetConfig(), ConfigStore(kv).pet.value)
        assertEquals(PanelConfig(), ConfigStore(kv).panel.value)
        assertNull(MemoryStore().getString(ConfigStore.KEY_FAVOURITES))
    }

    @Test fun `background choice saves and reloads`() {
        val kv = MemoryStore()
        ConfigStore(kv).updatePet { it.copy(background = "volcano") }
        assertEquals("volcano", ConfigStore(kv).pet.value.background)
    }

    @Test fun `old flat settings are migrated, favourites kept, and saved in the new form on the first change`() {
        val old = """{"spriteId":"0641-incarnate","shiny":true,"female":false,"worldScale":3,"background":"snow","dimAfterMinutes":2,"stayOnWhenLocked":false}"""
        val kv = MemoryStore(mapOf(ConfigStore.KEY_LEGACY_CONFIG to old, ConfigStore.KEY_FAVOURITES to """["0003","0010"]"""))
        val store = ConfigStore(kv) { doc(PetConfig(spriteId = "9999")) }
        assertEquals(PetConfig(spriteId = "0641-incarnate", shiny = true, worldScale = 3, background = "snow"), store.pet.value)
        assertEquals(PanelConfig(dimAfterMinutes = 2, stayOnWhenLocked = false), store.panel.value)
        assertEquals(setOf("0003", "0010"), store.favourites.value)
        assertEquals(0, kv.writes) // reading migrates nothing on disk

        store.updatePet { it.copy(female = true) }
        store.updatePanel { it.copy(dimAfterMinutes = 5) }
        assertFalse(JSONObject(kv.map.getValue(ConfigStore.KEY_PET)).has("dimAfterMinutes"))
        assertEquals(5, JSONObject(kv.map.getValue(ConfigStore.KEY_PANEL)).getInt("dimAfterMinutes"))
        // The old document is left as it was, so an older build still finds its settings.
        assertEquals(old, kv.map.getValue(ConfigStore.KEY_LEGACY_CONFIG))
        val reloaded = ConfigStore(kv)
        assertTrue(reloaded.pet.value.female)
        assertEquals(5, reloaded.panel.value.dimAfterMinutes)
    }

    @Test fun `old black background switch loads as black and is saved in the new form`() {
        val kv = MemoryStore(mapOf(ConfigStore.KEY_LEGACY_CONFIG to """{"spriteId":"0025","blackBackground":true}"""))
        val store = ConfigStore(kv)
        assertEquals(PetConfig.BACKGROUND_BLACK, store.pet.value.background)
        store.updatePet { it.copy(shiny = true) }
        assertTrue(kv.map.getValue(ConfigStore.KEY_PET).contains("\"background\":\"black\""))
        val off = MemoryStore(mapOf(ConfigStore.KEY_LEGACY_CONFIG to """{"blackBackground":false}"""))
        assertEquals(PetConfig.BACKGROUND_AUTO, ConfigStore(off).pet.value.background)
    }

    @Test fun `the rear document carries the panel settings and the creature as the pet page`() {
        val store = ConfigStore(MemoryStore())
        store.updatePet { it.copy(spriteId = "0007") }
        store.updatePanel { it.copy(dimAfterMinutes = 30) }
        val sent = RearConfig.fromJson(store.rearConfig().toJson(), legacyPageId = "")
        assertEquals(30, sent.panel.dimAfterMinutes)
        assertEquals("0007", PetConfig.fromJson(sent.pageConfig(PetPage.ID)).spriteId)
    }

    @Test fun `the back screen's info switches are saved and reach the rear document`() {
        val kv = MemoryStore()
        val store = ConfigStore(kv)
        assertEquals(app.spritepal.rear.PanelInfo(), store.panel.value.info)
        store.updatePanel { it.copy(info = app.spritepal.rear.PanelInfo(clock = false, music = false)) }
        val reopened = ConfigStore(kv)
        assertEquals(app.spritepal.rear.PanelInfo(clock = false, notifications = true, music = false), reopened.panel.value.info)
        assertEquals(reopened.panel.value.info, reopened.rearConfig().panel.info)
    }
}

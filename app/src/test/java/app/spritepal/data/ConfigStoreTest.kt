package app.spritepal.data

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

    @Test fun `empty storage uses the fallback without writing`() {
        val kv = MemoryStore()
        val store = ConfigStore(kv) { PetConfig(spriteId = "0151", worldScale = 4) }
        assertEquals(PetConfig(spriteId = "0151", worldScale = 4), store.config.value)
        assertEquals(0, kv.writes)
        assertTrue(store.favourites.value.isEmpty())
    }

    @Test fun `saved config wins over the fallback`() {
        val kv = MemoryStore(mapOf(ConfigStore.KEY_CONFIG to PetConfig(spriteId = "0007").toJson()))
        val store = ConfigStore(kv) { PetConfig(spriteId = "0151") }
        assertEquals("0007", store.config.value.spriteId)
    }

    @Test fun `update saves immediately and survives a reload`() {
        val kv = MemoryStore()
        val store = ConfigStore(kv)
        store.update { it.copy(spriteId = "0386-attack", shiny = true, background = PetConfig.BACKGROUND_BLACK, dimAfterMinutes = 15) }
        val reloaded = ConfigStore(kv)
        assertEquals(store.config.value, reloaded.config.value)
        assertEquals("0386-attack", reloaded.config.value.spriteId)
        assertTrue(reloaded.config.value.shiny)
    }

    @Test fun `update clamps out-of-range values`() {
        val store = ConfigStore(MemoryStore())
        assertEquals(5, store.update { it.copy(worldScale = 9) }.worldScale)
        assertEquals(2, store.update { it.copy(worldScale = 0) }.worldScale)
        assertEquals(0, store.update { it.copy(dimAfterMinutes = -3) }.dimAfterMinutes)
    }

    @Test fun `unchanged update does not write again`() {
        val kv = MemoryStore()
        val store = ConfigStore(kv)
        store.update { it.copy(shiny = true) }
        val writes = kv.writes
        store.update { it }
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

    @Test fun `favourites encoding is sorted and tolerant of junk`() {
        assertEquals("[\"0003\",\"0025\"]", ConfigStore.encodeFavourites(setOf("0025", "0003")))
        assertEquals(setOf("a", "b"), ConfigStore.decodeFavourites("[\"a\",\"b\",\"\",\"a\"]"))
        assertTrue(ConfigStore.decodeFavourites("not json").isEmpty())
        assertTrue(ConfigStore.decodeFavourites(null).isEmpty())
    }

    @Test fun `corrupt config falls back to defaults`() {
        val kv = MemoryStore(mapOf(ConfigStore.KEY_CONFIG to "{broken"))
        assertEquals(PetConfig(), ConfigStore(kv).config.value)
        assertNull(MemoryStore().getString(ConfigStore.KEY_FAVOURITES))
    }

    @Test fun `background choice saves and reloads`() {
        val kv = MemoryStore()
        ConfigStore(kv).update { it.copy(background = "volcano") }
        assertEquals("volcano", ConfigStore(kv).config.value.background)
    }

    @Test fun `old black background switch loads as black and is saved in the new form`() {
        val kv = MemoryStore(mapOf(ConfigStore.KEY_CONFIG to """{"spriteId":"0025","blackBackground":true}"""))
        val store = ConfigStore(kv)
        assertEquals(PetConfig.BACKGROUND_BLACK, store.config.value.background)
        assertTrue(store.config.value.blackBackground)
        store.update { it.copy(shiny = true) }
        assertTrue(kv.map.getValue(ConfigStore.KEY_CONFIG).contains("\"background\":\"black\""))
        val off = MemoryStore(mapOf(ConfigStore.KEY_CONFIG to """{"blackBackground":false}"""))
        assertEquals(PetConfig.BACKGROUND_AUTO, ConfigStore(off).config.value.background)
    }
}

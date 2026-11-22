package app.spritepal.feature.pet

import app.spritepal.rear.RearConfig
import org.junit.Assert.assertEquals
import org.junit.Test

class PetConfigTest {

    @Test fun `round-trips every field`() {
        val c = PetConfig(spriteId = "0386-attack", shiny = true, female = true, worldScale = 5, background = "cave")
        assertEquals(c, PetConfig.fromJson(c.toJson()))
    }

    @Test fun `defaults, clamping and junk`() {
        assertEquals(PetConfig(), PetConfig.fromJson(null))
        assertEquals(PetConfig(), PetConfig.fromJson("{broken"))
        assertEquals(5, PetConfig.fromJson("""{"worldScale":9}""").worldScale)
        assertEquals(2, PetConfig.fromJson("""{"worldScale":0}""").worldScale)
        assertEquals(PetConfig.DEFAULT_SPRITE, PetConfig.fromJson("""{"spriteId":""}""").spriteId)
    }

    @Test fun `old black switch still reads as black`() {
        assertEquals(PetConfig.BACKGROUND_BLACK, PetConfig.fromJson("""{"blackBackground":true}""").background)
        assertEquals(PetConfig.BACKGROUND_AUTO, PetConfig.fromJson("""{"blackBackground":false}""").background)
        assertEquals("forest", PetConfig.fromJson("""{"background":"forest","blackBackground":true}""").background)
    }

    @Test fun `the page's share of an old flat rear document is the same creature`() {
        val old = """{"spriteId":"0641-incarnate","shiny":true,"female":false,"worldScale":3,"background":"snow","dimAfterMinutes":2,"stayOnWhenLocked":true}"""
        val pageJson = RearConfig.fromJson(old, legacyPageId = PetPage.ID).pageConfig(PetPage.ID)
        assertEquals(
            PetConfig(spriteId = "0641-incarnate", shiny = true, worldScale = 3, background = "snow"),
            PetConfig.fromJson(pageJson),
        )
    }

    @Test fun `panel keys are not part of the creature's settings`() {
        assertEquals(setOf("spriteId", "shiny", "female", "worldScale", "background"), org.json.JSONObject(PetConfig().toJson()).keys().asSequence().toSet())
    }
}

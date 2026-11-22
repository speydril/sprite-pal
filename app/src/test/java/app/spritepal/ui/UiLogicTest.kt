package app.spritepal.ui

import app.spritepal.feature.pet.PetConfig
import app.spritepal.feature.pet.sprites.SpriteEntry
import app.spritepal.rear.SetupStatus
import app.spritepal.stage.Biome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiLogicTest {

    // Variant bits: n = back(1) | shiny(2) | female(4); bit n of the mask set when it exists.
    private val plain = 1 shl 0
    private val shiny = 1 shl 2
    private val female = 1 shl 4
    private fun e(id: String, mask: Int = plain or shiny) = SpriteEntry(id, mask)

    private val catalog = listOf(
        e("0003", plain or shiny or female),
        e("0025"),
        e("0201-question"),
        e("0250"),
        e("0251"),
        e("0386"),
        e("0386-attack"),
        e("0386-speed"),
        e("0550-blue-striped"),
        e("0egg"),
        e("0egg-manaphy"),
        e("0substitute"),
    )

    private fun ids(list: List<SpriteEntry>) = list.map { it.id }

    // ---------------------------------------------------------------------------- labels

    @Test fun `label drops leading zeros and keeps the form`() {
        assertEquals("25", SpriteLabels.label(e("0025")))
        assertEquals("386 attack", SpriteLabels.label(e("0386-attack")))
        assertEquals("550 blue striped", SpriteLabels.label(e("0550-blue-striped")))
        assertEquals("201 question", SpriteLabels.label(e("0201-question")))
    }

    @Test fun `cell lines split number and form`() {
        assertEquals("386", SpriteLabels.primary(e("0386-attack")))
        assertEquals("attack", SpriteLabels.secondary(e("0386-attack")))
        assertNull(SpriteLabels.secondary(e("0025")))
    }

    @Test fun `un-numbered files get a capitalised word and never their suffix name`() {
        assertEquals("Egg", SpriteLabels.label(e("0egg")))
        assertEquals("Egg alt", SpriteLabels.label(e("0egg-manaphy")))
        assertEquals("Substitute", SpriteLabels.label(e("0substitute")))
        assertFalse(SpriteLabels.label(e("0egg-manaphy")).contains("manaphy"))
    }

    // ---------------------------------------------------------------------------- search

    @Test fun `blank query returns everything in catalog order`() {
        assertEquals(ids(catalog), ids(filterSprites(catalog, "  ", false, emptySet())))
    }

    @Test fun `number matches by prefix with the exact number first`() {
        assertEquals(listOf("0025", "0250", "0251"), ids(filterSprites(catalog, "25", false, emptySet())))
    }

    @Test fun `leading zeros in the query are ignored`() {
        assertEquals(listOf("0025", "0250", "0251"), ids(filterSprites(catalog, "025", false, emptySet())))
    }

    @Test fun `exact number brings all its forms`() {
        assertEquals(listOf("0386", "0386-attack", "0386-speed"), ids(filterSprites(catalog, "386", false, emptySet())))
    }

    @Test fun `words match labels and combine with a number`() {
        assertEquals(listOf("0386-attack"), ids(filterSprites(catalog, "386 att", false, emptySet())))
        assertEquals(listOf("0egg", "0egg-manaphy"), ids(filterSprites(catalog, "EGG", false, emptySet())))
        assertEquals(listOf("0550-blue-striped"), ids(filterSprites(catalog, "striped", false, emptySet())))
    }

    @Test fun `hidden suffix names are not searchable`() {
        assertTrue(filterSprites(catalog, "manaphy", false, emptySet()).isEmpty())
    }

    @Test fun `zero alone matches every numbered creature`() {
        val result = filterSprites(catalog, "0", false, emptySet())
        assertTrue(result.all { it.number != null })
        assertEquals(catalog.count { it.number != null }, result.size)
    }

    @Test fun `no match gives an empty list`() {
        assertTrue(filterSprites(catalog, "999", false, emptySet()).isEmpty())
    }

    @Test fun `favourites filter applies before search`() {
        val favs = setOf("0250", "0386-speed", "missing")
        assertEquals(listOf("0250", "0386-speed"), ids(filterSprites(catalog, "", true, favs)))
        assertEquals(listOf("0250"), ids(filterSprites(catalog, "25", true, favs)))
        assertTrue(filterSprites(catalog, "", true, emptySet()).isEmpty())
    }

    // ---------------------------------------------------------------------------- variants

    @Test fun `selecting keeps looks the new creature has and drops the rest`() {
        val c = PetConfig(spriteId = "0003", shiny = true, female = true)
        val to25 = c.withSprite(e("0025", plain or shiny))
        assertEquals("0025", to25.spriteId)
        assertTrue(to25.shiny)
        assertFalse(to25.female)
        val toPlain = c.withSprite(e("0099", plain))
        assertFalse(toPlain.shiny)
        val toFemale = c.withSprite(e("0003", plain or shiny or female))
        assertTrue(toFemale.female)
    }

    @Test fun `caption splits number, form and the looks in effect`() {
        val entry = e("0386-attack", plain or shiny)
        assertEquals(
            CreatureCaption(name = "386", numbered = true, form = "attack", shiny = true, female = false),
            creatureCaption(entry, PetConfig(spriteId = entry.id, shiny = true, female = true)),
        )
        assertEquals(
            CreatureCaption(name = "386", numbered = true, form = null, shiny = false, female = false),
            creatureCaption(e("0386"), PetConfig(spriteId = "0386")),
        )
        assertEquals("blue striped", creatureCaption(e("0550-blue-striped"), PetConfig()).form)
    }

    @Test fun `caption for un-numbered creatures has no form and no number sign`() {
        val c = creatureCaption(e("0egg-manaphy"), PetConfig(spriteId = "0egg-manaphy"))
        assertEquals("Egg alt", c.name)
        assertFalse(c.numbered)
        assertNull(c.form)
    }

    @Test fun `caption before the catalog loads reads the saved id`() {
        val c = creatureCaption(null, PetConfig(spriteId = "0777-ordinary", shiny = true))
        assertEquals(CreatureCaption("777", true, "ordinary", shiny = true, female = false), c)
    }

    // ---------------------------------------------------------------------------- settings

    @Test fun `size steps run smallest creature first`() {
        assertEquals(listOf(2, 3, 4, 5), SIZE_STEPS)
    }

    @Test fun `a saved value that is one of the steps changes nothing`() {
        assertEquals(DIM_STEPS, stepsIncluding(5, DIM_STEPS))
        assertEquals(DIM_STEPS, stepsIncluding(0, DIM_STEPS))
    }

    @Test fun `a saved value off the steps is offered in order instead of snapped`() {
        assertEquals(listOf(0, 1, 2, 5, 15, 30), stepsIncluding(2, DIM_STEPS))
        assertEquals(listOf(0, 1, 5, 15, 30, 120), stepsIncluding(120, DIM_STEPS))
    }

    // ---------------------------------------------------------------------------- gestures

    @Test fun `gesture rows offer nothing first, then every available action in registry order`() {
        assertEquals(listOf(null, "wake", "camera"), gestureChoices(listOf("wake", "camera"), bound = null))
        assertEquals(listOf(null, "wake", "camera"), gestureChoices(listOf("wake", "camera"), bound = "camera"))
        assertEquals(listOf<String?>(null), gestureChoices(emptyList(), bound = null))
    }

    @Test fun `a gesture bound to an action that is not available here keeps it as a last choice`() {
        // The camera saved on a phone that has none (or an id this build does not know).
        assertEquals(listOf(null, "wake", "camera"), gestureChoices(listOf("wake"), bound = "camera"))
        assertEquals(listOf(null, "wake", "zoom"), gestureChoices(listOf("wake"), bound = "zoom"))
    }

    // ---------------------------------------------------------------------------- background

    @Test fun `background choices are auto, every scene, then black`() {
        assertEquals(PetConfig.BACKGROUND_AUTO, BACKGROUND_CHOICES.first())
        assertEquals(PetConfig.BACKGROUND_BLACK, BACKGROUND_CHOICES.last())
        assertEquals(Biome.entries.map { it.id }, BACKGROUND_CHOICES.subList(1, BACKGROUND_CHOICES.size - 1))
        assertEquals(12, BACKGROUND_CHOICES.size)
        assertEquals(BACKGROUND_CHOICES.size, BACKGROUND_CHOICES.toSet().size)
    }

    @Test fun `unknown saved background shows as auto, known ones as themselves`() {
        assertEquals(PetConfig.BACKGROUND_AUTO, backgroundChoice("lava-lamp"))
        assertEquals(PetConfig.BACKGROUND_AUTO, backgroundChoice(""))
        assertEquals("forest", backgroundChoice("forest"))
        assertEquals(PetConfig.BACKGROUND_BLACK, backgroundChoice(PetConfig.BACKGROUND_BLACK))
    }

    @Test fun `tile pictures follow the choice and auto waits for its scene`() {
        assertNull(sceneLook(PetConfig.BACKGROUND_AUTO, null))
        assertEquals(SceneLook.Scene(Biome.BEACH), sceneLook(PetConfig.BACKGROUND_AUTO, Biome.BEACH))
        assertEquals(SceneLook.Black, sceneLook(PetConfig.BACKGROUND_BLACK, Biome.BEACH))
        assertEquals(SceneLook.Scene(Biome.SNOW), sceneLook("snow", Biome.BEACH))
        assertNull(sceneLook("nowhere", Biome.BEACH))
    }

    // ---------------------------------------------------------------------------- setup

    private val allDone = SetupStatus(
        shizukuInstalled = true, shizukuRunning = true, shizukuGranted = true,
        xiaomiRearAppPresent = false, notificationsAllowed = true, batteryUnrestricted = true,
        rearDisplayPresent = true, xiaomiRearAppInstalled = true,
    )
    private val firstRun = SetupStatus(
        shizukuInstalled = false, shizukuRunning = false, shizukuGranted = false,
        xiaomiRearAppPresent = true, notificationsAllowed = false, batteryUnrestricted = false,
        rearDisplayPresent = true,
    )

    @Test fun `shizuku step follows install, run, allow`() {
        assertEquals(ShizukuStep.NOT_INSTALLED, shizukuStep(firstRun))
        assertEquals(ShizukuStep.NOT_RUNNING, shizukuStep(firstRun.copy(shizukuInstalled = true)))
        assertEquals(ShizukuStep.NOT_ALLOWED, shizukuStep(firstRun.copy(shizukuInstalled = true, shizukuRunning = true)))
        assertEquals(ShizukuStep.READY, shizukuStep(allDone))
        // Running wins over a package query that came back empty.
        assertEquals(ShizukuStep.NOT_ALLOWED, shizukuStep(firstRun.copy(shizukuRunning = true)))
    }

    @Test fun `everything done means nothing outstanding`() {
        assertTrue(outstandingSetup(allDone).isEmpty())
        assertTrue(setupComplete(allDone))
        assertFalse(SetupItem.BACK_SCREEN in setupRows(allDone))
    }

    @Test fun `first run lists every actionable row`() {
        assertEquals(
            listOf(SetupItem.SHIZUKU, SetupItem.XIAOMI_APP, SetupItem.BATTERY, SetupItem.NOTIFICATIONS),
            outstandingSetup(firstRun),
        )
    }

    @Test fun `missing back screen shows up first`() {
        val s = allDone.copy(rearDisplayPresent = false)
        assertEquals(listOf(SetupItem.BACK_SCREEN), outstandingSetup(s))
        assertEquals(SetupItem.BACK_SCREEN, setupRows(s).first())
    }

    @Test fun `xiaomi app counts as done once moved aside`() {
        assertTrue(isDone(SetupItem.XIAOMI_APP, allDone))
        assertFalse(isDone(SetupItem.XIAOMI_APP, allDone.copy(xiaomiRearAppPresent = true)))
    }

    @Test fun `xiaomi row is left out on a phone without that app`() {
        val none = allDone.copy(xiaomiRearAppInstalled = false)
        assertFalse(SetupItem.XIAOMI_APP in setupRows(none))
        assertTrue(SetupItem.XIAOMI_APP in setupRows(allDone))
        assertTrue(SetupItem.XIAOMI_APP in setupRows(firstRun))
        assertFalse(xiaomiWillCover(none))
    }

    @Test fun `xiaomi app covering the pet is flagged only while it is active`() {
        assertTrue(xiaomiWillCover(allDone.copy(xiaomiRearAppPresent = true)))
        assertFalse(xiaomiWillCover(allDone))
        assertFalse(xiaomiWillCover(null))
        assertFalse(xiaomiWillCover(firstRun.copy(rearDisplayPresent = false)))
    }

    // ---------------------------------------------------------------------------- start

    @Test fun `start is allowed once shizuku is ready and the back screen exists`() {
        assertNull(startBlocker(allDone, running = false))
        // Optional steps do not block.
        assertNull(startBlocker(allDone.copy(notificationsAllowed = false, batteryUnrestricted = false, xiaomiRearAppPresent = true), false))
    }

    @Test fun `start blockers in order of what to fix first`() {
        assertEquals(StartBlocker.CHECKING, startBlocker(null, false))
        assertEquals(StartBlocker.NO_BACK_SCREEN, startBlocker(firstRun.copy(rearDisplayPresent = false), false))
        assertEquals(StartBlocker.SHIZUKU_NOT_INSTALLED, startBlocker(firstRun, false))
        assertEquals(StartBlocker.SHIZUKU_NOT_RUNNING, startBlocker(firstRun.copy(shizukuInstalled = true), false))
        assertEquals(StartBlocker.SHIZUKU_NOT_ALLOWED, startBlocker(allDone.copy(shizukuGranted = false), false))
    }

    @Test fun `stop is never blocked`() {
        assertNull(startBlocker(null, running = true))
        assertNull(startBlocker(firstRun, running = true))
    }

    // ---------------------------------------------------------------------------- errors

    @Test fun `failure text drops the shell marker and joins lines`() {
        assertEquals(
            "restore x: Package x doesn't exist",
            failureText(IllegalStateException("FAILED: restore x:\n  Package x doesn't exist\n")),
        )
        assertEquals("Shizuku is not running", failureText(IllegalStateException("Shizuku is not running")))
        assertEquals("IllegalStateException", failureText(IllegalStateException()))
        assertEquals("IllegalStateException", failureText(IllegalStateException("FAILED")))
    }

    @Test fun `notification access is listed but optional`() {
        assertTrue(SetupItem.NOTIFICATION_ACCESS in setupRows(allDone))
        assertFalse(isDone(SetupItem.NOTIFICATION_ACCESS, allDone))
        assertTrue(setupComplete(allDone))
        assertFalse(SetupItem.NOTIFICATION_ACCESS in outstandingSetup(firstRun))
        assertTrue(isDone(SetupItem.NOTIFICATION_ACCESS, allDone.copy(notificationAccess = true)))
    }
}

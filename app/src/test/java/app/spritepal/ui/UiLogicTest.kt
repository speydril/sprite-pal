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

    @Test fun `name and number form take separate cell lines`() {
        val entry = e("0641-incarnate").copy(label = "Stormy", labelDe = "Sturmwind")
        assertEquals("Stormy", SpriteLabels.primary(entry))
        assertEquals("Sturmwind", SpriteLabels.primary(entry, preferGerman = true))
        assertEquals("#641 · incarnate", SpriteLabels.secondary(entry))
    }

    @Test fun `un-numbered files get a capitalised word and never their suffix name`() {
        assertEquals("Egg", SpriteLabels.label(e("0egg")))
        assertEquals("Egg alt", SpriteLabels.label(e("0egg-manaphy")))
        assertEquals("Substitute", SpriteLabels.label(e("0substitute")))
        assertFalse(SpriteLabels.label(e("0egg-manaphy")).contains("manaphy"))
    }

    // ---------------------------------------------------------------------------- search

    @Test fun `blank query returns everything in catalog order`() {
        assertEquals(ids(catalog), ids(filterSprites(catalog, "  ", PickerFilter.ALL, emptySet())))
    }

    @Test fun `generation choices follow sprite numbers and forms inherit their generation`() {
        val entries = listOf(e("0649-form"), e("0151"), e("0152"), e("0egg"), e("9999"), e("0000"))
        assertEquals(listOf(1, 2, 5), spriteGenerations(entries))
        assertEquals(listOf("0649-form"), ids(filterSprites(entries, "", PickerFilter.ALL, emptySet(), generation = 5)))
        assertEquals(ids(entries), ids(filterSprites(entries, "", PickerFilter.ALL, emptySet())))
    }

    @Test fun `generation combines with name search favourites and recent order`() {
        val entries = listOf(
            e("0151").copy(label = "Glowing Fern"),
            e("0152").copy(label = "Fern"),
            e("0153-form").copy(labelDe = "Farn"),
        )
        val favourites = setOf("0151", "0153-form")
        assertEquals(listOf("0153-form"), ids(filterSprites(entries, "far", PickerFilter.FAVOURITES, favourites, generation = 2)))
        assertEquals(listOf("0153-form", "0152"), ids(filterSprites(
            entries, "", PickerFilter.RECENT, favourites, listOf("0151", "0153-form", "0152"), generation = 2,
        )))
        assertEquals(PickerNoteKind.NO_GENERATION_MATCH, pickerNote(
            CatalogLoad.READY, empty = true, searching = false, PickerFilter.RECENT, hasFavourites = true, generation = 2,
        ))
    }

    @Test fun `number matches by prefix with the exact number first`() {
        assertEquals(listOf("0025", "0250", "0251"), ids(filterSprites(catalog, "25", PickerFilter.ALL, emptySet())))
    }

    @Test fun `leading zeros in the query are ignored`() {
        assertEquals(listOf("0025", "0250", "0251"), ids(filterSprites(catalog, "025", PickerFilter.ALL, emptySet())))
    }

    @Test fun `exact number brings all its forms`() {
        assertEquals(listOf("0386", "0386-attack", "0386-speed"), ids(filterSprites(catalog, "386", PickerFilter.ALL, emptySet())))
    }

    @Test fun `words match labels and combine with a number`() {
        assertEquals(listOf("0386-attack"), ids(filterSprites(catalog, "386 att", PickerFilter.ALL, emptySet())))
        assertEquals(listOf("0egg", "0egg-manaphy"), ids(filterSprites(catalog, "EGG", PickerFilter.ALL, emptySet())))
        assertEquals(listOf("0550-blue-striped"), ids(filterSprites(catalog, "striped", PickerFilter.ALL, emptySet())))
    }

    @Test fun `search matches case-insensitive word prefixes in either language`() {
        val entry = e("0641-incarnate").copy(label = "Little Storm", labelDe = "Kleiner Föhn")
        val entries = catalog + entry
        fun search(query: String) = filterSprites(entries, query, PickerFilter.ALL, emptySet())
        assertEquals(listOf(entry), search("STOR"))
        assertEquals(listOf(entry), search("fÖH"))
        assertEquals(listOf(entry), search("#0641 klein"))
        assertTrue(search("torm").isEmpty())
        assertTrue(search("641999999999").isEmpty())
    }

    @Test fun `sex symbols in names distinguish otherwise identical search results`() {
        val first = e("0641").copy(label = "Stormy♀")
        val second = e("0642").copy(label = "Stormy♂")
        val entries = listOf(first, second)
        assertEquals(listOf(first), filterSprites(entries, "stormy ♀", PickerFilter.ALL, emptySet()))
        assertNull(searchPick(entries, "stormy"))
    }

    @Test fun `hidden suffix names are not searchable`() {
        assertTrue(filterSprites(catalog, "manaphy", PickerFilter.ALL, emptySet()).isEmpty())
    }

    @Test fun `zero alone matches every numbered creature`() {
        val result = filterSprites(catalog, "0", PickerFilter.ALL, emptySet())
        assertTrue(result.all { it.number != null })
        assertEquals(catalog.count { it.number != null }, result.size)
    }

    @Test fun `no match gives an empty list`() {
        assertTrue(filterSprites(catalog, "999", PickerFilter.ALL, emptySet()).isEmpty())
    }

    @Test fun `favourites filter applies before search`() {
        val favs = setOf("0250", "0386-speed", "missing")
        assertEquals(listOf("0250", "0386-speed"), ids(filterSprites(catalog, "", PickerFilter.FAVOURITES, favs)))
        assertEquals(listOf("0250"), ids(filterSprites(catalog, "25", PickerFilter.FAVOURITES, favs)))
        assertTrue(filterSprites(catalog, "", PickerFilter.FAVOURITES, emptySet()).isEmpty())
    }

    @Test fun `recent filter lists newest first, skips ids gone from the catalog and still searches`() {
        val recents = listOf("0386-speed", "missing", "0025", "0250")
        assertEquals(listOf("0386-speed", "0025", "0250"), ids(filterSprites(catalog, "", PickerFilter.RECENT, emptySet(), recents)))
        // Exact number first, recency otherwise.
        assertEquals(listOf("0025", "0250"), ids(filterSprites(catalog, "25", PickerFilter.RECENT, emptySet(), recents)))
    }

    @Test fun `the creature in use always heads the recent picks`() {
        assertEquals(listOf("0003", "0025"), recentIds(listOf("0025", "0003"), "0003"))
        assertEquals(listOf("0386", "0025"), recentIds(listOf("0025"), "0386"))
        assertEquals(listOf("0386"), recentIds(emptyList(), "0386"))
    }

    @Test fun `search key picks the exact number or the only result`() {
        val all = filterSprites(catalog, "25", PickerFilter.ALL, emptySet())
        assertEquals("0025", searchPick(all, "25")?.id)
        assertEquals("0025", searchPick(all, "025")?.id)
        // Several forms of one number: its first.
        assertEquals("0386", searchPick(filterSprites(catalog, "386", PickerFilter.ALL, emptySet()), "386")?.id)
        assertEquals("0550-blue-striped", searchPick(filterSprites(catalog, "striped", PickerFilter.ALL, emptySet()), "striped")?.id)
    }

    @Test fun `search key picks nothing when the choice is unclear`() {
        assertNull(searchPick(filterSprites(catalog, "2", PickerFilter.ALL, emptySet()), "2"))
        assertNull(searchPick(filterSprites(catalog, "egg", PickerFilter.ALL, emptySet()), "egg"))
        assertNull(searchPick(emptyList(), "999"))
    }

    @Test fun `search key prefers an exact bilingual name and its base form`() {
        val form = e("0641-incarnate").copy(label = "Stormy", labelDe = "Sturmwind")
        val base = form.copy(id = "0641")
        val other = e("0642").copy(label = "Stormy Clouds", labelDe = "Sturmwind Wolken")
        val entries = listOf(form, base, other)
        fun pick(query: String) = searchPick(filterSprites(entries, query, PickerFilter.ALL, emptySet()), query)
        assertEquals(base, pick("STURMWIND"))
        assertEquals(base, pick("64 Sturmwind"))
        assertEquals(other, pick("cloud"))
        assertNull(pick("storm"))
        assertNull(pick("64 storm"))
    }

    @Test fun `picker note explains an empty grid, else hints at favourites on the full list`() {
        assertEquals(PickerNoteKind.LOADING, pickerNote(CatalogLoad.LOADING, empty = true, searching = false, PickerFilter.ALL, hasFavourites = false))
        assertEquals(PickerNoteKind.LOAD_FAILED, pickerNote(CatalogLoad.FAILED, empty = true, searching = false, PickerFilter.ALL, hasFavourites = false))
        assertEquals(PickerNoteKind.LOAD_FAILED, pickerNote(CatalogLoad.FAILED, empty = true, searching = true, PickerFilter.FAVOURITES, hasFavourites = true))
        assertEquals(PickerNoteKind.NO_MATCH, pickerNote(CatalogLoad.READY, empty = true, searching = true, PickerFilter.FAVOURITES, hasFavourites = true))
        assertEquals(PickerNoteKind.NO_FAVOURITES, pickerNote(CatalogLoad.READY, empty = true, searching = false, PickerFilter.FAVOURITES, hasFavourites = false))
        assertEquals(PickerNoteKind.FAVOURITE_HINT, pickerNote(CatalogLoad.READY, empty = false, searching = false, PickerFilter.ALL, hasFavourites = false))
        assertNull(pickerNote(CatalogLoad.READY, empty = false, searching = false, PickerFilter.RECENT, hasFavourites = false))
        assertNull(pickerNote(CatalogLoad.READY, empty = false, searching = false, PickerFilter.ALL, hasFavourites = true))
    }

    @Test fun `a catalog that cannot be read, or reads empty, is a failure, not loading`() {
        assertEquals(CatalogLoad.READY, catalogLoad(Result.success(catalog)))
        assertEquals(CatalogLoad.FAILED, catalogLoad(Result.success(emptyList())))
        assertEquals(CatalogLoad.FAILED, catalogLoad(Result.failure(java.io.IOException("no assets"))))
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
            CreatureCaption(name = null, number = "386", form = "attack", shiny = true, female = false),
            creatureCaption(entry, PetConfig(spriteId = entry.id, shiny = true, female = true)),
        )
        assertEquals(
            CreatureCaption(name = null, number = "386", form = null, shiny = false, female = false),
            creatureCaption(e("0386"), PetConfig(spriteId = "0386")),
        )
        assertEquals("blue striped", creatureCaption(e("0550-blue-striped"), PetConfig()).form)
    }

    @Test fun `caption for un-numbered creatures has no form and no number sign`() {
        val c = creatureCaption(e("0egg-manaphy"), PetConfig(spriteId = "0egg-manaphy"))
        assertEquals("Egg alt", c.name)
        assertNull(c.number)
        assertNull(c.form)
    }

    @Test fun `caption keeps both names and the number in display order`() {
        val entry = e("0641-incarnate").copy(label = "Stormy", labelDe = "Sturmwind")
        val caption = creatureCaption(entry, PetConfig(), preferGerman = true)
        assertEquals("Sturmwind", caption.name)
        assertEquals("Stormy", caption.alternateName)
        assertEquals("641", caption.number)
        assertEquals("incarnate", caption.form)
        assertNull(creatureCaption(entry.copy(label = "Sturmwind"), PetConfig()).alternateName)
        assertEquals("Sturmwind", creatureCaption(entry.copy(label = null), PetConfig()).name)
    }

    @Test fun `caption keeps both types in order for named creatures`() {
        val entry = e("0641").copy(label = "Stormy", types = listOf("flying", "electric"))
        assertEquals(listOf("Flying", "Electric"), creatureCaption(entry, PetConfig()).types)
        assertTrue(creatureCaption(entry.copy(label = null), PetConfig()).types.isEmpty())
    }

    @Test fun `caption before the catalog loads reads the saved id`() {
        val c = creatureCaption(null, PetConfig(spriteId = "0777-ordinary", shiny = true))
        assertEquals(CreatureCaption(null, "777", "ordinary", shiny = true, female = false), c)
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
        xiaomiRearAppPresent = false, batteryUnrestricted = true,
        rearDisplayPresent = true, xiaomiRearAppInstalled = true,
    )
    private val firstRun = SetupStatus(
        shizukuInstalled = false, shizukuRunning = false, shizukuGranted = false,
        xiaomiRearAppPresent = true, batteryUnrestricted = false,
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
        assertFalse(SetupItem.BACK_SCREEN in setupRows(allDone))
    }

    @Test fun `first run lists every actionable row`() {
        assertEquals(
            listOf(SetupItem.SHIZUKU, SetupItem.XIAOMI_APP, SetupItem.BATTERY),
            outstandingSetup(firstRun),
        )
    }

    @Test fun `missing back screen shows up first`() {
        val s = allDone.copy(rearDisplayPresent = false)
        assertEquals(listOf(SetupItem.BACK_SCREEN), outstandingSetup(s))
        assertEquals(SetupItem.BACK_SCREEN, setupRows(s).first())
    }

    @Test fun `xiaomi's screen counts as done once the owner lets it step aside, wherever it is right now`() {
        assertTrue("aside for a running pet", isDone(SetupItem.XIAOMI_APP, allDone))
        assertTrue("back while the pet is off", isDone(SetupItem.XIAOMI_APP, allDone.copy(xiaomiRearAppPresent = true)))
        assertFalse(isDone(SetupItem.XIAOMI_APP, allDone.copy(xiaomiRearAppPresent = true, xiaomiAsideWanted = false)))
        assertFalse(isDone(SetupItem.XIAOMI_APP, firstRun))
    }

    @Test fun `xiaomi row is left out on a phone without that app`() {
        val none = allDone.copy(xiaomiRearAppInstalled = false)
        assertFalse(SetupItem.XIAOMI_APP in setupRows(none))
        assertTrue(SetupItem.XIAOMI_APP in setupRows(allDone))
        assertTrue(SetupItem.XIAOMI_APP in setupRows(firstRun))
        assertFalse(xiaomiWillCover(none))
    }

    @Test fun `xiaomi's screen covering the pet is flagged only while it may not step aside`() {
        assertTrue(xiaomiWillCover(allDone.copy(xiaomiRearAppPresent = true, xiaomiAsideWanted = false)))
        assertFalse("allowed, and back because the pet is off", xiaomiWillCover(allDone.copy(xiaomiRearAppPresent = true)))
        assertFalse(xiaomiWillCover(allDone))
        assertFalse(xiaomiWillCover(null))
        assertFalse(xiaomiWillCover(firstRun.copy(rearDisplayPresent = false)))
    }

    // ---------------------------------------------------------------------------- start

    @Test fun `start is allowed once shizuku is ready and the back screen exists`() {
        assertNull(startBlocker(allDone, running = false))
        // Optional steps do not block.
        assertNull(startBlocker(allDone.copy(batteryUnrestricted = false, xiaomiRearAppPresent = true), false))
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

    // ---------------------------------------------------------------------------- navigation

    @Test fun `opens on setup only when the pet cannot go on the back`() {
        assertEquals(Section.SETUP, initialSection(firstRun))
        assertEquals(Section.SETUP, initialSection(allDone.copy(shizukuRunning = false)))
        assertEquals(Section.SETUP, initialSection(allDone.copy(rearDisplayPresent = false)))
        assertEquals(Section.CREATURE, initialSection(allDone))
        // Steps that only make it more reliable do not hijack the first screen.
        assertEquals(Section.CREATURE, initialSection(allDone.copy(batteryUnrestricted = false, xiaomiRearAppPresent = true)))
        assertEquals(Section.CREATURE, initialSection(null))
    }

    @Test fun `setup badge counts required steps left`() {
        assertEquals(0, setupBadge(allDone))
        assertEquals(0, setupBadge(null))
        assertEquals(3, setupBadge(firstRun))
        assertEquals(0, setupBadge(allDone.copy(notificationAccess = false)))
    }

    @Test fun `the preview says on the back only when the pet can be there`() {
        assertEquals(LiveState.OFF, liveState(allDone, running = false))
        assertEquals(LiveState.ON_THE_BACK, liveState(allDone, running = true))
        assertEquals("not known yet: no alarm", LiveState.ON_THE_BACK, liveState(null, running = true))
        // After a restart: still switched on, but Shizuku is gone and nothing can show.
        assertEquals(LiveState.WAITING, liveState(allDone.copy(shizukuRunning = false), running = true))
        assertEquals(LiveState.WAITING, liveState(allDone.copy(shizukuGranted = false), running = true))
        assertEquals(LiveState.WAITING, liveState(allDone.copy(rearDisplayPresent = false), running = true))
    }

    @Test fun `attention strip shows the most urgent problem, never on setup`() {
        assertNull(attention(allDone, Section.CREATURE))
        assertNull(attention(null, Section.CREATURE))
        assertEquals(Attention.SHIZUKU_NOT_INSTALLED, attention(firstRun, Section.CREATURE))
        assertEquals(Attention.SHIZUKU_NOT_RUNNING, attention(allDone.copy(shizukuRunning = false, xiaomiRearAppPresent = true), Section.SETTINGS))
        // Shizuku died under a running pet: Xiaomi's screen is still aside and nothing can show.
        assertEquals(Attention.BACK_SCREEN_EMPTY, attention(allDone.copy(shizukuRunning = false), Section.SETTINGS))
        assertTrue(backScreenEmpty(allDone.copy(shizukuRunning = false)))
        assertFalse(backScreenEmpty(allDone))
        assertFalse(backScreenEmpty(null))
        assertEquals(Attention.SHIZUKU_NOT_ALLOWED, attention(allDone.copy(shizukuGranted = false), Section.CREATURE))
        assertEquals(Attention.NO_BACK_SCREEN, attention(firstRun.copy(rearDisplayPresent = false), Section.CREATURE))
        assertEquals(Attention.XIAOMI_WILL_COVER, attention(allDone.copy(xiaomiRearAppPresent = true, xiaomiAsideWanted = false), Section.CREATURE))
        // Battery alone is left to the badge.
        assertNull(attention(allDone.copy(batteryUnrestricted = false), Section.CREATURE))
        assertNull(attention(firstRun, Section.SETUP))
    }

    @Test fun `power button follows transition, then running, then whether it can start`() {
        assertEquals(PowerState.STARTING, powerState(firstRun, running = false, Transition.STARTING))
        assertEquals(PowerState.STOPPING, powerState(allDone, running = true, Transition.STOPPING))
        assertEquals(PowerState.ON, powerState(firstRun, running = true, null))
        assertEquals(PowerState.READY, powerState(allDone, running = false, null))
        assertEquals(PowerState.BLOCKED, powerState(firstRun, running = false, null))
        assertEquals(PowerState.BLOCKED, powerState(null, running = false, null))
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
        assertTrue(outstandingSetup(allDone).isEmpty())
        assertFalse(SetupItem.NOTIFICATION_ACCESS in outstandingSetup(firstRun))
        assertTrue(isDone(SetupItem.NOTIFICATION_ACCESS, allDone.copy(notificationAccess = true)))
    }
}

package app.spritepal.ui

import app.spritepal.feature.pet.PetConfig
import app.spritepal.feature.pet.sprites.SpriteEntry
import app.spritepal.rear.SetupStatus
import app.spritepal.rear.XiaomiRearAppState
import app.spritepal.stage.Biome

/*
 * The screen's decisions, kept free of Android and Compose so they can be unit-tested:
 * sprite labels, search, which setup steps are outstanding and why the pet cannot start yet.
 * Anything user-facing that is not a sprite label is returned as an enum and worded in the UI
 * layer from string resources.
 */

// ------------------------------------------------------------------------------------ labels

object SpriteLabels {

    /** "25", "386 attack", "550 blue striped", "Egg", "Egg alt". */
    fun label(entry: SpriteEntry): String = listOfNotNull(primary(entry), secondary(entry)).joinToString(" ")

    /** The big line of a grid cell: the number without leading zeros, or a word for odd ones. */
    fun primary(entry: SpriteEntry): String =
        entry.number?.toString() ?: specialParts(entry.id).first().replaceFirstChar { it.uppercaseChar() }

    /** The small line of a grid cell: the form, if any. */
    fun secondary(entry: SpriteEntry): String? =
        if (entry.number != null) {
            entry.form?.replace('-', ' ')?.trim()?.ifEmpty { null }
        } else {
            // Suffixes on the un-numbered files are names, not descriptions: keep them out.
            if (specialParts(entry.id).size > 1) "alt" else null
        }

    /** "0egg-x" -> ["egg", "x"]; never empty. */
    private fun specialParts(id: String): List<String> {
        val parts = id.trimStart('0').split('-').filter { it.isNotBlank() }
        return parts.ifEmpty { listOf(id) }
    }
}

// ------------------------------------------------------------------------------------ search

/** Which creatures the picker lists before any search: all of them, the favourites, or the recent picks. */
enum class PickerFilter { ALL, FAVOURITES, RECENT }

/**
 * The sprites to show for a search [query] and [filter]. Digits match the start of the number
 * ("25" finds 25 and 250-259, exact match first; leading zeros are ignored); words match the
 * label ("attack", "egg"). Several terms must all match. [PickerFilter.RECENT] lists [recents]
 * newest first (ids no longer in the catalog are skipped); the others keep catalog order.
 */
fun filterSprites(
    entries: List<SpriteEntry>,
    query: String,
    filter: PickerFilter,
    favourites: Set<String>,
    recents: List<String> = emptyList(),
): List<SpriteEntry> {
    val pool = when (filter) {
        PickerFilter.ALL -> entries
        PickerFilter.FAVOURITES -> entries.filter { it.id in favourites }
        PickerFilter.RECENT -> {
            val byId = entries.associateBy { it.id }
            recents.mapNotNull { byId[it] }
        }
    }
    val terms = searchTerms(query)
    if (terms.isEmpty()) return pool
    val numberTerm = numberTerm(terms)
    val wordTerms = terms.filterNot { t -> t.all { it.isDigit() } }
    val matches = pool.filter { e ->
        val numberOk = when {
            numberTerm == null -> true
            numberTerm.isEmpty() -> e.number != null // "0", "00": every numbered one
            else -> e.number?.toString()?.startsWith(numberTerm) == true
        }
        numberOk && wordTerms.all { w -> SpriteLabels.label(e).lowercase().contains(w) }
    }
    if (numberTerm.isNullOrEmpty()) return matches
    val exact = numberTerm.toInt()
    // Stable partition: exact number first (all its forms), then the rest.
    return matches.filter { it.number == exact } + matches.filter { it.number != exact }
}

private fun searchTerms(query: String): List<String> = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }

/** The first all-digit term without leading zeros ("" for "0"); null when there is none. */
private fun numberTerm(terms: List<String>): String? = terms.firstOrNull { t -> t.all { it.isDigit() } }?.trimStart('0')

/**
 * What the keyboard's search key picks from [results] (as [filterSprites] returned them for
 * [query]), so "641" then search selects 641 without a tap on the grid: the only result, or
 * the creature with exactly the typed number. Null when the choice is not clear.
 */
fun searchPick(results: List<SpriteEntry>, query: String): SpriteEntry? {
    results.singleOrNull()?.let { return it }
    val exact = numberTerm(searchTerms(query))?.toIntOrNull() ?: return null
    return results.firstOrNull { it.number == exact }
}

/** Where reading the creature list stands. */
enum class CatalogLoad { LOADING, READY, FAILED }

/**
 * The state after reading the creature list. An empty list is a failure too: the images are
 * packed into the app at build time, so none at all means the build or install is broken.
 */
fun catalogLoad(result: Result<List<SpriteEntry>>): CatalogLoad =
    if (result.getOrNull().isNullOrEmpty()) CatalogLoad.FAILED else CatalogLoad.READY

/** The line above the grid, if any: why it is empty, or how to make a favourite. */
enum class PickerNoteKind { LOADING, LOAD_FAILED, NO_MATCH, NO_FAVOURITES, FAVOURITE_HINT }

fun pickerNote(catalog: CatalogLoad, empty: Boolean, searching: Boolean, filter: PickerFilter, hasFavourites: Boolean): PickerNoteKind? = when {
    catalog == CatalogLoad.LOADING -> PickerNoteKind.LOADING
    catalog == CatalogLoad.FAILED -> PickerNoteKind.LOAD_FAILED
    empty && searching -> PickerNoteKind.NO_MATCH
    empty && filter == PickerFilter.FAVOURITES -> PickerNoteKind.NO_FAVOURITES
    !hasFavourites && filter == PickerFilter.ALL -> PickerNoteKind.FAVOURITE_HINT
    else -> null
}

/**
 * The recent picks, newest first, with the creature in use always at the front: it is the
 * most recent one even before anything was picked in this build.
 */
fun recentIds(saved: List<String>, current: String): List<String> = (listOf(current) + saved).distinct()

// ------------------------------------------------------------------------------------ variants

fun SpriteEntry.hasShiny(): Boolean = has(shiny = true)
fun SpriteEntry.hasFemale(): Boolean = has(female = true)

/** Select [entry], dropping the shiny/female choice when the new creature has no such look. */
fun PetConfig.withSprite(entry: SpriteEntry): PetConfig = copy(
    spriteId = entry.id,
    shiny = shiny && entry.hasShiny(),
    female = female && entry.hasFemale(),
)

/**
 * What the line under the preview says about the selected creature, as parts the UI words:
 * [name] ("386", "Egg"), the [form] if any ("attack"), and the looks actually in effect.
 * [numbered] tells the UI whether to prefix the name with "#".
 */
data class CreatureCaption(
    val name: String,
    val numbered: Boolean,
    val form: String?,
    val shiny: Boolean,
    val female: Boolean,
)

fun creatureCaption(entry: SpriteEntry?, config: PetConfig): CreatureCaption {
    // Before the catalog loads (or if the saved id is gone) the id still names the creature;
    // which looks exist is unknown then, so the saved choice is shown as is.
    val e = entry ?: SpriteEntry(config.spriteId, 0)
    val numbered = e.number != null
    return CreatureCaption(
        name = if (numbered) SpriteLabels.primary(e) else SpriteLabels.label(e),
        numbered = numbered,
        form = if (numbered) SpriteLabels.secondary(e) else null,
        shiny = config.shiny && (entry == null || entry.hasShiny()),
        female = config.female && (entry == null || entry.hasFemale()),
    )
}

// ------------------------------------------------------------------------------------ settings

/** Creature size choices, smallest creature (most room to roam) first. */
val SIZE_STEPS: List<Int> = PetConfig.SCALES.toList()

/** Dim-after choices in minutes; 0 = never. */
val DIM_STEPS: List<Int> = listOf(0, 1, 5, 15, 30)

/**
 * The choices to offer for a setting whose saved [value] may not be one of [steps] (an older
 * build or another writer chose it). Rather than pretending it is the nearest step, the saved
 * value is offered as a choice of its own, in order, so what is selected is what is in effect.
 */
fun stepsIncluding(value: Int, steps: List<Int>): List<Int> = if (value in steps) steps else (steps + value).sorted()

/** Background choices in display order: auto first, the scenes, then plain black. */
val BACKGROUND_CHOICES: List<String> =
    listOf(PetConfig.BACKGROUND_AUTO) + Biome.entries.map { it.id } + PetConfig.BACKGROUND_BLACK

/** The choice to mark as picked. Ids this build does not know are drawn as auto, so show auto. */
fun backgroundChoice(saved: String): String = if (saved in BACKGROUND_CHOICES) saved else PetConfig.BACKGROUND_AUTO

/** What a background tile pictures. */
sealed interface SceneLook {
    data class Scene(val biome: Biome) : SceneLook
    data object Black : SceneLook
}

/**
 * The picture for background [choice]. Auto shows the scene it resolves to for the selected
 * creature ([autoBiome]); null while that is still being worked out.
 */
fun sceneLook(choice: String, autoBiome: Biome?): SceneLook? = when (choice) {
    PetConfig.BACKGROUND_AUTO -> autoBiome?.let { SceneLook.Scene(it) }
    PetConfig.BACKGROUND_BLACK -> SceneLook.Black
    else -> Biome.fromId(choice)?.let { SceneLook.Scene(it) }
}

/**
 * The choices for one gesture row: null ("Nothing") first, then every action available on this
 * phone ([availableIds], registry order). A gesture already [bound] to an action that is not
 * available (or not in this build) keeps that as a last choice, so the row shows what is really
 * saved; picking anything else drops it.
 */
fun gestureChoices(availableIds: List<String>, bound: String?): List<String?> =
    listOf<String?>(null) + availableIds + listOfNotNull(bound?.takeIf { it !in availableIds })

// ------------------------------------------------------------------------------------ setup

enum class ShizukuStep { NOT_INSTALLED, NOT_RUNNING, NOT_ALLOWED, READY }

fun shizukuStep(s: SetupStatus): ShizukuStep = when {
    s.shizukuRunning && s.shizukuGranted -> ShizukuStep.READY
    s.shizukuRunning -> ShizukuStep.NOT_ALLOWED
    // Running implies installed; checked in this order in case the package query is hidden.
    !s.shizukuInstalled -> ShizukuStep.NOT_INSTALLED
    else -> ShizukuStep.NOT_RUNNING
}

/**
 * Rows of the setup checklist, in display order: what the pet cannot start without, then what
 * it cannot stay without (Xiaomi's own rear screen takes over on lock; HyperOS closes it in the
 * background), then the nice-to-have.
 */
enum class SetupItem {
    BACK_SCREEN, SHIZUKU, XIAOMI_APP, BATTERY,
    /** Optional: only notifications and music on the back screen need it. */
    NOTIFICATION_ACCESS;

    /** The pet works without it: it never holds setup back from "complete". */
    val optional: Boolean get() = this == NOTIFICATION_ACCESS
}

fun isDone(item: SetupItem, s: SetupStatus): Boolean = when (item) {
    SetupItem.BACK_SCREEN -> s.rearDisplayPresent
    SetupItem.SHIZUKU -> shizukuStep(s) == ShizukuStep.READY
    SetupItem.BATTERY -> s.batteryUnrestricted
    SetupItem.XIAOMI_APP -> s.xiaomiRearApp != XiaomiRearAppState.ACTIVE
    SetupItem.NOTIFICATION_ACCESS -> s.notificationAccess
}

/**
 * The rows to list. The back screen row only appears when it is missing: there is nothing the
 * user can do about it, but they need to know why nothing works. The Xiaomi row is left out
 * on a phone that does not have that app at all (as opposed to having it moved aside).
 */
fun setupRows(s: SetupStatus): List<SetupItem> = SetupItem.entries.filter {
    when (it) {
        SetupItem.BACK_SCREEN -> !s.rearDisplayPresent
        SetupItem.XIAOMI_APP -> s.xiaomiRearApp != XiaomiRearAppState.ABSENT
        else -> true
    }
}

/** Required rows not done yet; optional ones never count. */
fun outstandingSetup(s: SetupStatus): List<SetupItem> = setupRows(s).filterNot { it.optional || isDone(it, s) }

/**
 * True when the pet would be covered by Xiaomi's own rear screen the next time the phone is
 * locked, because that app is still active. Raised as a strip under the preview (see [attention]).
 */
fun xiaomiWillCover(s: SetupStatus?): Boolean =
    s != null && s.rearDisplayPresent && s.xiaomiRearApp == XiaomiRearAppState.ACTIVE

/** Why the pet cannot start (the button then looks muted and leads to Setup); null when it can. */
enum class StartBlocker { CHECKING, NO_BACK_SCREEN, SHIZUKU_NOT_INSTALLED, SHIZUKU_NOT_RUNNING, SHIZUKU_NOT_ALLOWED }

/**
 * Only what makes starting impossible blocks it. Notifications, battery and Xiaomi's app make
 * the pet more reliable but it can run without them. Stopping is never blocked.
 */
fun startBlocker(s: SetupStatus?, running: Boolean): StartBlocker? {
    if (running) return null
    if (s == null) return StartBlocker.CHECKING
    if (!s.rearDisplayPresent) return StartBlocker.NO_BACK_SCREEN
    return when (shizukuStep(s)) {
        ShizukuStep.NOT_INSTALLED -> StartBlocker.SHIZUKU_NOT_INSTALLED
        ShizukuStep.NOT_RUNNING -> StartBlocker.SHIZUKU_NOT_RUNNING
        ShizukuStep.NOT_ALLOWED -> StartBlocker.SHIZUKU_NOT_ALLOWED
        ShizukuStep.READY -> null
    }
}

// ------------------------------------------------------------------------------------ navigation

/** The three parts of the screen, one per bottom-bar tab, in bar order. */
enum class Section { CREATURE, SETTINGS, SETUP }

/**
 * Where the screen opens: on Setup when the pet cannot go on the back at all (first run, or
 * Shizuku not started after a restart), so the fix is the first thing seen; otherwise on the
 * creature.
 */
fun initialSection(s: SetupStatus?): Section {
    val blocker = startBlocker(s, running = false)
    return if (blocker != null && blocker != StartBlocker.CHECKING) Section.SETUP else Section.CREATURE
}

/** The count on the Setup tab: required steps still to do. */
fun setupBadge(s: SetupStatus?): Int = s?.let { outstandingSetup(it).size } ?: 0

/**
 * A problem worth a strip under the preview on every tab but Setup (which lists it anyway):
 * what stops the pet from going on the back, then Xiaomi's screen taking over on lock.
 */
enum class Attention { NO_BACK_SCREEN, SHIZUKU_NOT_INSTALLED, SHIZUKU_NOT_RUNNING, SHIZUKU_NOT_ALLOWED, XIAOMI_WILL_COVER }

/** The one problem to surface in [section], most urgent first; null when there is none. */
fun attention(s: SetupStatus?, section: Section): Attention? {
    if (s == null || section == Section.SETUP) return null
    if (!s.rearDisplayPresent) return Attention.NO_BACK_SCREEN
    return when (shizukuStep(s)) {
        ShizukuStep.NOT_INSTALLED -> Attention.SHIZUKU_NOT_INSTALLED
        ShizukuStep.NOT_RUNNING -> Attention.SHIZUKU_NOT_RUNNING
        ShizukuStep.NOT_ALLOWED -> Attention.SHIZUKU_NOT_ALLOWED
        ShizukuStep.READY -> if (xiaomiWillCover(s)) Attention.XIAOMI_WILL_COVER else null
    }
}

/** A start or stop just asked for; the button holds still for a moment so it is not undone by a double tap. */
enum class Transition { STARTING, STOPPING }

/** What the on/off button shows. [BLOCKED] looks off and leads to Setup instead of starting. */
enum class PowerState { READY, BLOCKED, STARTING, ON, STOPPING }

fun powerState(s: SetupStatus?, running: Boolean, transition: Transition?): PowerState = when {
    transition == Transition.STARTING -> PowerState.STARTING
    transition == Transition.STOPPING -> PowerState.STOPPING
    running -> PowerState.ON
    startBlocker(s, running = false) == null -> PowerState.READY
    else -> PowerState.BLOCKED
}

// ------------------------------------------------------------------------------------ errors

/** A shell failure as one readable line: the shell's "FAILED:" marker and blank lines dropped. */
fun failureText(error: Throwable): String {
    val raw = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
    return raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
        .removePrefix("FAILED").trimStart(':', ' ')
        .ifEmpty { error.javaClass.simpleName }
}

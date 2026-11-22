package app.spritepal.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.spritepal.R
import app.spritepal.feature.pet.PetConfig
import app.spritepal.feature.pet.sprites.SpriteEntry
import kotlinx.coroutines.flow.drop

/** What the creature tab can change. */
class CreatureActions(
    val onQuery: (String) -> Unit,
    val onFilter: (PickerFilter) -> Unit,
    val onGeneration: (Int?) -> Unit,
    val onSelect: (SpriteEntry) -> Unit,
    val onToggleFavourite: (String) -> Unit,
    val onShiny: (Boolean) -> Unit,
    val onFemale: (Boolean) -> Unit,
)

/**
 * The creature tab: the selected creature's looks and star, search and the all / favourites /
 * recent switch stay at the top; only the grid below them scrolls.
 */
@Composable
fun CreatureSection(
    catalog: List<SpriteEntry>,
    catalogLoad: CatalogLoad,
    config: PetConfig,
    selected: SpriteEntry?,
    favourites: Set<String>,
    recents: List<String>,
    query: String,
    filter: PickerFilter,
    generation: Int?,
    gridState: LazyGridState,
    actions: CreatureActions,
) {
    val focus = LocalFocusManager.current
    val preferGerman = LocalConfiguration.current.locales[0].language == "de"
    // Taken when the filter is switched (or the tab opened), not on every pick: picking from
    // the recent list must not reorder it under the finger.
    val recentList = remember(filter) { recentIds(recents, config.spriteId) }
    val generations = remember(catalog) { spriteGenerations(catalog) }
    val visible = remember(catalog, query, filter, favourites, recentList, generation) {
        filterSprites(catalog, query, filter, favourites, recentList, generation)
    }
    // A new search or filter starts at the top of its results. Not on first composition: coming
    // back to this tab keeps the place in the list.
    val searchKey by rememberUpdatedState(Triple(query, filter, generation))
    LaunchedEffect(gridState) {
        snapshotFlow { searchKey }.drop(1).collect { gridState.scrollToItem(0) }
    }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = Pal.Gutter), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CreatureBar(
                entry = selected,
                config = config,
                preferGerman = preferGerman,
                favourite = config.spriteId in favourites,
                onToggleFavourite = { actions.onToggleFavourite(config.spriteId) },
                onShiny = actions.onShiny,
                onFemale = actions.onFemale,
            )
            SearchRow(
                query = query,
                onQuery = actions.onQuery,
                onSearch = { searchPick(visible, query)?.let(actions.onSelect) },
                filter = filter,
                favouriteCount = favourites.size,
                onFilter = { focus.clearFocus(); actions.onFilter(it) },
            )
            if (generations.isNotEmpty()) {
                GenerationMenu(generations, generation) {
                    focus.clearFocus()
                    actions.onGeneration(it)
                }
            }
        }
        Box(Modifier.weight(1f)) {
            CreatureGrid(
                visible = visible,
                catalogLoad = catalogLoad,
                config = config,
                selected = selected,
                favourites = favourites,
                preferGerman = preferGerman,
                query = query,
                filter = filter,
                generation = generation,
                gridState = gridState,
                actions = actions,
                onPicked = { focus.clearFocus() },
            )
            TopFade()
        }
    }
}

@Composable
private fun generationLabel(generation: Int?): String = when (generation) {
    null -> stringResource(R.string.picker_all_generations)
    else -> stringResource(R.string.picker_generation, generation)
}

@Composable
private fun GenerationMenu(generations: List<Int>, generation: Int?, onSelect: (Int?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Text(generationLabel(generation), style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.width(6.dp))
            Text("▾", modifier = Modifier.semantics { contentDescription = "" })
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            (listOf(null) + generations).forEach { option ->
                DropdownMenuItem(
                    text = { Text(generationLabel(option)) },
                    onClick = { open = false; onSelect(option) },
                    modifier = Modifier.semantics { selected = generation == option },
                )
            }
        }
    }
}

@Composable
private fun CreatureGrid(
    visible: List<SpriteEntry>,
    catalogLoad: CatalogLoad,
    config: PetConfig,
    selected: SpriteEntry?,
    favourites: Set<String>,
    preferGerman: Boolean,
    query: String,
    filter: PickerFilter,
    generation: Int?,
    gridState: LazyGridState,
    actions: CreatureActions,
    onPicked: () -> Unit,
) {
    // Fewer, wider cells at large text so numbers and forms stay legible.
    val fontScale = LocalDensity.current.fontScale
    val cellMin = 68.dp * (1f + (fontScale - 1f).coerceAtLeast(0f) * 0.6f)
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = cellMin),
        state = gridState,
        contentPadding = PaddingValues(start = Pal.Gutter, end = Pal.Gutter, top = 10.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(Pal.Gap),
        verticalArrangement = Arrangement.spacedBy(Pal.Gap),
        modifier = Modifier.fillMaxSize(),
    ) {
        val note = pickerNote(catalogLoad, visible.isEmpty(), query.isNotBlank(), filter, favourites.isNotEmpty(), generation)
        if (note != null) {
            item(key = "note", span = { GridItemSpan(maxLineSpan) }, contentType = "note") {
                when (note) {
                    PickerNoteKind.LOADING -> PickerNote(stringResource(R.string.picker_loading))
                    PickerNoteKind.LOAD_FAILED -> PickerNote(stringResource(R.string.picker_load_failed))
                    PickerNoteKind.NO_MATCH -> PickerNote(
                        stringResource(
                            when (filter) {
                                PickerFilter.ALL -> R.string.picker_no_match
                                PickerFilter.FAVOURITES -> R.string.picker_no_match_favourites
                                PickerFilter.RECENT -> R.string.picker_no_match_recent
                            },
                            query.trim(),
                        ),
                        emptyIcon = PixelGlyph.Search,
                        action = stringResource(R.string.picker_clear) to { actions.onQuery("") },
                    )
                    PickerNoteKind.NO_FAVOURITES -> PickerNote(
                        stringResource(R.string.picker_no_favourites),
                        emptyIcon = PixelGlyph.Star,
                        action = stringResource(R.string.picker_show_all) to { actions.onFilter(PickerFilter.ALL) },
                    )
                    PickerNoteKind.NO_GENERATION_MATCH -> PickerNote(
                        stringResource(R.string.picker_no_generation),
                        emptyIcon = PixelGlyph.Search,
                        action = generationLabel(null) to { actions.onGeneration(null) },
                    )
                    PickerNoteKind.FAVOURITE_HINT -> PickerNote(stringResource(R.string.picker_long_press_hint))
                }
            }
        }
        val selectedId = config.spriteId
        val selectedPath = selected?.assetPath(shiny = config.shiny, female = config.female)
        items(visible, key = { it.id }, contentType = { "sprite" }) { entry ->
            val isSelected = entry.id == selectedId
            val plainPath = remember(entry) { entry.assetPath() }
            SpriteCell(
                entry = entry,
                preferGerman = preferGerman,
                selected = isSelected,
                favourite = entry.id in favourites,
                // The selected one shows the chosen look; the rest the plain one.
                thumbPath = if (isSelected && selectedPath != null) selectedPath else plainPath,
                onSelect = { onPicked(); actions.onSelect(entry) },
                onToggleFavourite = { actions.onToggleFavourite(entry.id) },
            )
        }
    }
}

/** The selected creature's name, its look toggles and its favourite star, on one line. */
@Composable
private fun CreatureBar(
    entry: SpriteEntry?,
    config: PetConfig,
    preferGerman: Boolean,
    favourite: Boolean,
    onToggleFavourite: () -> Unit,
    onShiny: (Boolean) -> Unit,
    onFemale: (Boolean) -> Unit,
) {
    val shinyOk = entry?.hasShiny() == true
    val femaleOk = entry?.hasFemale() == true
    val caption = creatureCaption(entry, config, preferGerman)
    val identity = listOfNotNull(
        caption.number?.let { stringResource(R.string.caption_number, it) },
        caption.name ?: caption.form,
    ).joinToString(stringResource(R.string.caption_separator))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            identity,
            style = MaterialTheme.typography.titleMedium.copy(fontFamily = Pal.Mono),
            color = Pal.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        ToggleChip(stringResource(R.string.picker_shiny), config.shiny && shinyOk, shinyOk, onShiny)
        Spacer(Modifier.width(6.dp))
        ToggleChip(stringResource(R.string.picker_female), config.female && femaleOk, femaleOk, onFemale)
        FavouriteButton(favourite, onToggleFavourite)
    }
}

@Composable
private fun FavouriteButton(favourite: Boolean, onToggle: () -> Unit) {
    val label = stringResource(if (favourite) R.string.picker_favourite_remove else R.string.picker_favourite_add)
    Box(
        Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(Pal.ControlRadius))
            .clickable(role = Role.Button, onClick = onToggle)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        PixelIcon(PixelGlyph.Star, if (favourite) Pal.Accent else Pal.TextFaint, size = 20.dp)
    }
}

/**
 * Search plus a compact all / favourites / recent switch, on one line. The keyboard's
 * search key ([onSearch]) accepts a single or unambiguous match.
 */
@Composable
private fun SearchRow(
    query: String,
    onQuery: (String) -> Unit,
    onSearch: () -> Unit,
    filter: PickerFilter,
    favouriteCount: Int,
    onFilter: (PickerFilter) -> Unit,
) {
    val focus = LocalFocusManager.current
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(Pal.ControlRadius))
                .background(Pal.Surface)
                .padding(start = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PixelIcon(PixelGlyph.Search, Pal.TextMuted, size = 14.dp)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    FitText(stringResource(R.string.picker_search_hint), style = MaterialTheme.typography.bodyMedium, color = Pal.TextFaint, minSize = 10.sp)
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQuery,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = Pal.Text, fontFamily = Pal.Mono),
                    cursorBrush = SolidColor(Pal.Accent),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch(); focus.clearFocus() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (query.isNotEmpty()) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(Pal.ControlRadius))
                        .clickable(role = Role.Button) { onQuery(""); focus.clearFocus() }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.picker_clear), style = MaterialTheme.typography.labelMedium, color = Pal.TextMuted)
                }
            }
        }
        Spacer(Modifier.width(Pal.Gap))
        val allLabel = stringResource(R.string.picker_all)
        val favDescription = stringResource(R.string.picker_favourites_only)
        val recentDescription = stringResource(R.string.picker_recent)
        Segmented(
            options = PickerFilter.entries,
            selected = filter,
            label = {
                when (it) {
                    PickerFilter.ALL -> allLabel
                    PickerFilter.FAVOURITES -> if (favouriteCount > 0) favouriteCount.toString() else ""
                    PickerFilter.RECENT -> ""
                }
            },
            onSelect = onFilter,
            modifier = Modifier.width(168.dp),
            description = {
                when (it) {
                    PickerFilter.ALL -> null
                    PickerFilter.FAVOURITES -> favDescription
                    PickerFilter.RECENT -> recentDescription
                }
            },
            leading = {
                val tint = if (it == filter) Pal.Accent else Pal.TextMuted
                when (it) {
                    PickerFilter.ALL -> Unit
                    PickerFilter.FAVOURITES -> PixelIcon(PixelGlyph.Star, tint, size = 11.dp)
                    PickerFilter.RECENT -> PixelIcon(PixelGlyph.Recent, tint, size = 12.dp)
                }
            },
        )
    }
}

/** One creature in the grid. Tap selects, long-press toggles favourite. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SpriteCell(
    entry: SpriteEntry,
    preferGerman: Boolean,
    selected: Boolean,
    favourite: Boolean,
    thumbPath: String,
    onSelect: () -> Unit,
    onToggleFavourite: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val shape = RoundedCornerShape(Pal.ControlRadius)
    val primary = SpriteLabels.primary(entry, preferGerman)
    val secondary = SpriteLabels.secondary(entry)
    val label = SpriteLabels.label(entry, preferGerman)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) Pal.AccentDim else Pal.Surface)
            .then(if (selected) Modifier.border(2.dp, Pal.Accent, shape) else Modifier)
            .semantics(mergeDescendants = true) {
                this.selected = selected
                contentDescription = label
            }
            .combinedClickable(
                role = Role.Button,
                onClickLabel = null,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggleFavourite()
                },
                onClick = onSelect,
            ),
    ) {
        Column(Modifier.fillMaxWidth().padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            SpriteThumb(thumbPath, null, Modifier.fillMaxWidth().aspectRatio(1f).padding(2.dp))
            Text(
                primary,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Default, letterSpacing = 0.sp),
                color = if (selected) Pal.Accent else Pal.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val detailHeight = with(LocalDensity.current) { CellFormStyle.lineHeight.toDp() }
            Box(Modifier.height(detailHeight), contentAlignment = Alignment.Center) {
                if (secondary != null) {
                    FitText(secondary, style = CellFormStyle, color = Pal.TextMuted, minSize = 7.sp)
                }
            }
        }
        if (favourite) {
            PixelIcon(PixelGlyph.Star, Pal.Accent, Modifier.align(Alignment.TopEnd).padding(5.dp), size = 11.dp)
        }
    }
}

private val CellFormStyle = TextStyle(fontSize = 11.sp, lineHeight = 14.sp)

/** A hint above the grid, or the whole message when there is nothing to show. */
@Composable
private fun PickerNote(text: String, emptyIcon: PixelGlyph? = null, action: Pair<String, () -> Unit>? = null) {
    val empty = emptyIcon != null
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = if (empty) 28.dp else 2.dp),
        horizontalAlignment = if (empty) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        if (emptyIcon != null) {
            PixelIcon(emptyIcon, Pal.TextFaint, size = 18.dp)
            Spacer(Modifier.height(10.dp))
        }
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = Pal.TextMuted,
            textAlign = if (empty) TextAlign.Center else TextAlign.Start,
        )
        if (action != null) {
            Spacer(Modifier.height(8.dp))
            SmallAction(action.first, action.second)
        }
    }
}

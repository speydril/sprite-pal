package app.spritepal.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.spritepal.R
import app.spritepal.feature.pet.PetConfig
import app.spritepal.feature.pet.sprites.SpriteEntry

/** The selected creature, its favourite star and its look toggles. */
@Composable
fun CreatureHeader(
    entry: SpriteEntry?,
    config: PetConfig,
    favourite: Boolean,
    onToggleFavourite: () -> Unit,
    onShiny: (Boolean) -> Unit,
    onFemale: (Boolean) -> Unit,
) {
    val shinyOk = entry?.hasShiny() == true
    val femaleOk = entry?.hasFemale() == true
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(Pal.ControlRadius))
                    .background(Pal.SurfaceHigh)
                    .padding(6.dp),
            ) {
                entry?.let {
                    SpriteThumb(it.assetPath(shiny = config.shiny, female = config.female), null, Modifier.fillMaxSize())
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    entry?.let { "#" + SpriteLabels.label(it) } ?: config.spriteId,
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = Pal.Mono),
                    color = Pal.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ToggleChip(stringResource(R.string.picker_shiny), config.shiny && shinyOk, shinyOk, onShiny)
                    ToggleChip(stringResource(R.string.picker_female), config.female && femaleOk, femaleOk, onFemale)
                }
            }
            FavouriteButton(favourite, onToggleFavourite)
        }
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

/** Number search plus a compact all / favourites switch, on one line. */
@Composable
fun SearchRow(
    query: String,
    onQuery: (String) -> Unit,
    favouritesOnly: Boolean,
    favouriteCount: Int,
    onFavouritesOnly: (Boolean) -> Unit,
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
                    onValueChange = { onQuery(it.take(12)) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = Pal.Text, fontFamily = Pal.Mono),
                    cursorBrush = SolidColor(Pal.Accent),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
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
        val favLabel = if (favouriteCount > 0) favouriteCount.toString() else ""
        val allLabel = stringResource(R.string.picker_all)
        val favDescription = stringResource(R.string.picker_favourites_only)
        Segmented(
            options = listOf(false, true),
            selected = favouritesOnly,
            label = { if (it) favLabel else allLabel },
            onSelect = onFavouritesOnly,
            modifier = Modifier.width(136.dp),
            description = { if (it) favDescription else null },
            leading = { if (it) PixelIcon(PixelGlyph.Star, if (favouritesOnly) Pal.Accent else Pal.TextMuted, size = 11.dp) },
        )
    }
}

/** One creature in the grid. Tap selects, long-press toggles favourite. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SpriteCell(
    entry: SpriteEntry,
    selected: Boolean,
    favourite: Boolean,
    thumbPath: String,
    onSelect: () -> Unit,
    onToggleFavourite: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val shape = RoundedCornerShape(Pal.ControlRadius)
    val primary = SpriteLabels.primary(entry)
    val secondary = SpriteLabels.secondary(entry)
    val label = SpriteLabels.label(entry)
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
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) Pal.Accent else Pal.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Forms are words ("incarnate", "blue striped"): proportional type fits more of
            // them, and the line shrinks before it cuts off. Most cells have none; they keep
            // the line's height (so rows line up) without paying for a text layout.
            if (secondary != null) {
                FitText(secondary, style = CellFormStyle, color = Pal.TextMuted, minSize = 7.sp)
            } else {
                Spacer(Modifier.height(with(LocalDensity.current) { CellFormStyle.lineHeight.toDp() }))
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
fun PickerNote(text: String, emptyIcon: PixelGlyph? = null, action: Pair<String, () -> Unit>? = null) {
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

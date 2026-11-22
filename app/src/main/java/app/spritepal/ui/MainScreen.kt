package app.spritepal.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.spritepal.R
import app.spritepal.feature.pet.PetConfig
import app.spritepal.feature.pet.sprites.SpriteEntry
import app.spritepal.rear.SetupStatus
import kotlin.math.roundToInt

class HostActions(
    val setup: SetupActions,
    val copyText: (String) -> Unit,
)

@Composable
fun SpritePalApp(vm: MainViewModel, host: HostActions) {
    // Held here, outside the screen switch, so coming back from Diagnostics lands where the
    // list and the preview were rather than at the top.
    val gridState = rememberLazyGridState()
    val collapse = rememberPreviewCollapse()
    if (vm.diagnosticsOpen) {
        BackHandler { vm.closeDiagnostics() }
        DiagnosticsScreen(vm.diagnostics, vm::closeDiagnostics, vm::loadDiagnostics, host.copyText)
    } else {
        MainScreen(vm, host, gridState, collapse)
    }
}

@Composable
private fun MainScreen(vm: MainViewModel, host: HostActions, gridState: LazyGridState, collapse: PreviewCollapse) {
    val config by vm.pet.collectAsStateWithLifecycle()
    val panel by vm.panel.collectAsStateWithLifecycle()
    val favourites by vm.favourites.collectAsStateWithLifecycle()
    val running by vm.running.collectAsStateWithLifecycle()
    val status = vm.status
    val catalog = vm.catalog
    val selected = remember(catalog, config.spriteId) { catalog.firstOrNull { it.id == config.spriteId } }
    val visible = remember(catalog, vm.query, vm.favouritesOnly, favourites) {
        filterSprites(catalog, vm.query, vm.favouritesOnly, favourites)
    }
    val focus = LocalFocusManager.current
    val bottomInset = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding()
    // Fewer, wider cells at large text so numbers and forms stay legible.
    val fontScale = LocalDensity.current.fontScale
    val cellMin = 68.dp * (1f + (fontScale - 1f).coerceAtLeast(0f) * 0.6f)

    Column(
        Modifier
            .fillMaxSize()
            .background(Pal.Background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .nestedScroll(collapse),
    ) {
        PinnedHeader(
            config = config,
            showClock = panel.info.clock,
            selected = selected,
            running = running,
            status = status,
            transition = vm.transition,
            collapse = collapse,
            onStartStop = vm::startOrStop,
            onDiagnostics = vm::openDiagnostics,
        )

        // ---- scrolling: setup, then creature picker or settings
        Box(Modifier.weight(1f)) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = cellMin),
                state = gridState,
                contentPadding = PaddingValues(start = Pal.Gutter, end = Pal.Gutter, top = 6.dp, bottom = 24.dp + bottomInset),
                horizontalArrangement = Arrangement.spacedBy(Pal.Gap),
                verticalArrangement = Arrangement.spacedBy(Pal.Gap),
                modifier = Modifier.fillMaxSize().imePadding(),
            ) {
                if (status != null) {
                    full("setup") {
                        SetupCard(
                            status = status,
                            expanded = vm.setupExpanded,
                            onExpandedChange = { vm.setupExpanded = it },
                            xiaomiBusy = vm.xiaomiBusy,
                            xiaomiError = vm.xiaomiError,
                            actions = host.setup,
                        )
                    }
                }
                full("tabs") {
                    Segmented(
                        options = Tab.entries,
                        selected = vm.tab,
                        label = { stringResource(if (it == Tab.CREATURE) R.string.tab_creature else R.string.tab_settings) },
                        onSelect = { vm.tab = it; focus.clearFocus() },
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                when (vm.tab) {
                    Tab.CREATURE -> creatureItems(vm, config, selected, favourites, visible, catalog.isEmpty(), onPicked = { focus.clearFocus() })
                    Tab.SETTINGS -> full("settings") {
                        SettingsCard(
                            config = config,
                            panel = panel,
                            creaturePath = selected?.assetPath(shiny = config.shiny, female = config.female),
                            actions = vm.actions,
                            availableActionIds = vm.availableActionIds,
                            onScale = vm::setScale,
                            onBackground = vm::setBackground,
                            onDim = vm::setDimAfter,
                            onStayOnWhenLocked = vm::setStayOnWhenLocked,
                            onGesture = vm::setGesture,
                            notificationAccess = status?.notificationAccess == true,
                            onInfo = vm::setInfo,
                            onOpenNotificationAccess = host.setup.openNotificationAccess,
                        )
                    }
                }
            }
            // Soft edge where the list slides under the pinned header.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .background(Brush.verticalGradient(listOf(Pal.Background, Pal.Background.copy(alpha = 0f)))),
            )
        }
    }
}

private fun LazyGridScope.creatureItems(
    vm: MainViewModel,
    config: PetConfig,
    selected: SpriteEntry?,
    favourites: Set<String>,
    visible: List<SpriteEntry>,
    loading: Boolean,
    onPicked: () -> Unit,
) {
    full("creature") {
        CreatureHeader(
            entry = selected,
            config = config,
            favourite = config.spriteId in favourites,
            onToggleFavourite = { vm.toggleFavourite(config.spriteId) },
            onShiny = vm::setShiny,
            onFemale = vm::setFemale,
        )
    }
    full("search") {
        SearchRow(
            query = vm.query,
            onQuery = { vm.query = it },
            favouritesOnly = vm.favouritesOnly,
            favouriteCount = favourites.size,
            onFavouritesOnly = { vm.favouritesOnly = it },
        )
    }
    val searching = vm.query.isNotBlank()
    when {
        loading -> full("note") { PickerNote(stringResource(R.string.picker_loading)) }
        visible.isEmpty() && searching -> full("note") {
            PickerNote(
                stringResource(if (vm.favouritesOnly) R.string.picker_no_match_favourites else R.string.picker_no_match, vm.query.trim()),
                emptyIcon = PixelGlyph.Search,
                action = stringResource(R.string.picker_clear) to { vm.query = "" },
            )
        }
        visible.isEmpty() -> full("note") {
            PickerNote(
                stringResource(R.string.picker_no_favourites),
                emptyIcon = PixelGlyph.Star,
                action = stringResource(R.string.picker_show_all) to { vm.favouritesOnly = false },
            )
        }
        favourites.isEmpty() -> full("note") { PickerNote(stringResource(R.string.picker_long_press_hint)) }
    }
    val selectedId = config.spriteId
    val selectedPath = selected?.assetPath(shiny = config.shiny, female = config.female)
    items(visible, key = { it.id }, contentType = { "sprite" }) { entry ->
        val isSelected = entry.id == selectedId
        val plainPath = remember(entry) { entry.assetPath() }
        SpriteCell(
            entry = entry,
            selected = isSelected,
            favourite = entry.id in favourites,
            // The selected one shows the chosen look; the rest the plain one.
            thumbPath = if (isSelected && selectedPath != null) selectedPath else plainPath,
            onSelect = { onPicked(); vm.select(entry) },
            onToggleFavourite = { vm.toggleFavourite(entry.id) },
        )
    }
}

/**
 * Title, preview (shrinks while browsing), the caption and the one primary control. Its own
 * scope so list scrolling and picker state do not recompose it.
 */
@Composable
private fun PinnedHeader(
    config: PetConfig,
    showClock: Boolean,
    selected: SpriteEntry?,
    running: Boolean,
    status: SetupStatus?,
    transition: Transition?,
    collapse: PreviewCollapse,
    onStartStop: () -> Unit,
    onDiagnostics: () -> Unit,
) {
    Column(Modifier.padding(horizontal = Pal.Gutter), horizontalAlignment = Alignment.CenterHorizontally) {
        TopBar(onDiagnostics = onDiagnostics)
        // Width is read during layout, not composition: collapsing relayouts, never recomposes.
        PreviewPanel(config, showClock, running, Modifier.layoutWidthFraction { collapse.widthFraction })
        Spacer(Modifier.height(6.dp))
        // One line whatever is selected, so picking a creature never moves the button.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                captionText(creatureCaption(selected, config)),
                style = MaterialTheme.typography.labelSmall,
                color = Pal.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 12.dp),
            )
            Text(stringResource(R.string.preview_lens_hint), style = MaterialTheme.typography.labelSmall, color = Pal.TextFaint, maxLines = 1)
        }
        Spacer(Modifier.height(12.dp))
        val blocker = startBlocker(status, running)
        PrimaryButton(
            text = stringResource(
                when (transition) {
                    Transition.STARTING -> R.string.action_starting
                    Transition.STOPPING -> R.string.action_stopping
                    null -> if (running) R.string.action_stop else R.string.action_show
                },
            ),
            enabled = blocker == null || transition != null,
            outlined = running,
            busy = transition != null,
            onClick = onStartStop,
            modifier = Modifier.fillMaxWidth(),
        )
        val note = when {
            running && xiaomiWillCover(status) -> stringResource(R.string.running_xiaomi_hint)
            running -> stringResource(R.string.running_hint)
            blocker != null -> stringResource(blocker.message())
            xiaomiWillCover(status) -> stringResource(R.string.ready_xiaomi_hint)
            else -> null
        }
        if (note != null) {
            Text(
                note,
                style = MaterialTheme.typography.bodySmall,
                color = Pal.TextMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** "#386 · Attack form · shiny · female". */
@Composable
private fun captionText(c: CreatureCaption): String {
    val sep = stringResource(R.string.caption_separator)
    val parts = buildList {
        add(if (c.numbered) stringResource(R.string.caption_number, c.name) else c.name)
        c.form?.let { add(stringResource(R.string.caption_form, it.replaceFirstChar { ch -> ch.uppercaseChar() })) }
        if (c.shiny) add(stringResource(R.string.caption_shiny))
        if (c.female) add(stringResource(R.string.caption_female))
    }
    return parts.joinToString(sep)
}

/** Fills [fraction] of the available width, reading it at layout time; centred by the parent. */
private fun Modifier.layoutWidthFraction(fraction: () -> Float): Modifier = layout { measurable, constraints ->
    val w = (constraints.maxWidth * fraction()).roundToInt().coerceIn(constraints.minWidth, constraints.maxWidth)
    val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/**
 * Shrinks the preview (to [MIN_FRACTION] of its width) as the list below is scrolled up, and
 * grows it back once the list is pulled down at its top, so the grid gets room while browsing.
 */
@Stable
class PreviewCollapse(private val rangePx: Float) : NestedScrollConnection {
    private var offset by mutableFloatStateOf(0f)

    val widthFraction: Float get() = 1f - (1f - MIN_FRACTION) * (offset / rangePx)

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (available.y >= 0f) return Offset.Zero
        val next = (offset - available.y).coerceAtMost(rangePx)
        val used = next - offset
        offset = next
        return Offset(0f, -used)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (available.y <= 0f) return Offset.Zero
        val next = (offset - available.y).coerceAtLeast(0f)
        val used = offset - next
        offset = next
        return Offset(0f, used)
    }

    companion object {
        const val MIN_FRACTION = 0.6f
    }
}

@Composable
private fun rememberPreviewCollapse(): PreviewCollapse {
    val range = with(LocalDensity.current) { 160.dp.toPx() }
    return remember(range) { PreviewCollapse(range) }
}

private fun LazyGridScope.full(key: String, content: @Composable () -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }, contentType = key) { content() }

private fun StartBlocker.message(): Int = when (this) {
    StartBlocker.CHECKING -> R.string.blocked_checking
    StartBlocker.NO_BACK_SCREEN -> R.string.blocked_no_back_screen
    StartBlocker.SHIZUKU_NOT_INSTALLED -> R.string.blocked_shizuku_install
    StartBlocker.SHIZUKU_NOT_RUNNING -> R.string.blocked_shizuku_start
    StartBlocker.SHIZUKU_NOT_ALLOWED -> R.string.blocked_shizuku_allow
}

@Composable
private fun TopBar(onDiagnostics: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
        PixelIcon(PixelGlyph.Pal, Pal.Accent, size = 22.dp)
        Spacer(Modifier.width(10.dp))
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, color = Pal.Text, modifier = Modifier.weight(1f))
        Box(
            Modifier
                .defaultMinSize(minHeight = 48.dp)
                .clip(RoundedCornerShape(Pal.ControlRadius))
                .clickable(role = Role.Button, onClick = onDiagnostics)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.diagnostics), style = MaterialTheme.typography.labelMedium, color = Pal.TextMuted)
        }
    }
}

/**
 * The big control. Filled accent to start; outlined with a live dot to stop. While [busy] it
 * keeps its look, shows a spinner and ignores taps.
 */
@Composable
fun PrimaryButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    outlined: Boolean = false,
    busy: Boolean = false,
) {
    val shape = RoundedCornerShape(14.dp)
    val bg = when {
        !enabled -> Pal.SurfaceHigh
        outlined -> Pal.Surface
        else -> Pal.Accent
    }
    val fg = when {
        !enabled -> Pal.TextFaint
        outlined -> Pal.Accent
        else -> Pal.OnAccent
    }
    Row(
        modifier
            .defaultMinSize(minHeight = 52.dp)
            .clip(shape)
            .background(bg)
            .then(if (outlined && enabled) Modifier.border(1.5.dp, Pal.Accent, shape) else Modifier)
            .clickable(enabled = enabled && !busy, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            busy -> {
                CircularProgressIndicator(Modifier.size(14.dp), color = fg, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
            }
            outlined -> {
                Box(Modifier.size(8.dp).clip(CircleShape).background(Pal.Accent))
                Spacer(Modifier.width(10.dp))
            }
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg, textAlign = TextAlign.Center)
    }
}

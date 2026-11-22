package app.spritepal.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

class HostActions(
    val setup: SetupActions,
    val copyText: (String) -> Unit,
)

/** Each tab's scroll position, held above the tab switch so leaving a tab never loses its place. */
@Stable
class SectionScroll(val creature: LazyGridState, val settings: ScrollState, val setup: ScrollState) {
    fun atTop(section: Section): Boolean = when (section) {
        Section.CREATURE -> creature.firstVisibleItemIndex == 0 && creature.firstVisibleItemScrollOffset == 0
        Section.SETTINGS -> settings.value == 0
        Section.SETUP -> setup.value == 0
    }

    suspend fun toTop(section: Section) = when (section) {
        Section.CREATURE -> creature.animateScrollToItem(0)
        Section.SETTINGS -> settings.animateScrollTo(0)
        Section.SETUP -> setup.animateScrollTo(0)
    }
}

@Composable
fun SpritePalApp(vm: MainViewModel, host: HostActions) {
    // Held here, outside the screen switch, so coming back from Diagnostics lands where the
    // lists and the preview were rather than at the top.
    val creature = rememberLazyGridState()
    val settings = rememberScrollState()
    val setup = rememberScrollState()
    val scroll = remember(creature, settings, setup) { SectionScroll(creature, settings, setup) }
    val collapse = rememberPreviewCollapse()
    if (vm.diagnosticsOpen) {
        BackHandler { vm.closeDiagnostics() }
        DiagnosticsScreen(vm.diagnostics, vm::closeDiagnostics, vm::loadDiagnostics, host.copyText)
    } else {
        MainScreen(vm, host, scroll, collapse)
    }
}

/** Pinned header with the preview, the open tab's content, and the tab bar. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MainScreen(vm: MainViewModel, host: HostActions, scroll: SectionScroll, collapse: PreviewCollapse) {
    val config by vm.pet.collectAsStateWithLifecycle()
    val panel by vm.panel.collectAsStateWithLifecycle()
    val running by vm.running.collectAsStateWithLifecycle()
    val status = vm.status
    val section = vm.section
    val selected = remember(vm.catalog, config.spriteId) { vm.catalog.firstOrNull { it.id == config.spriteId } }
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    val open: (Section) -> Unit = { target ->
        focus.clearFocus()
        if (target == vm.section) {
            // The open tab again: back to its top, preview full size.
            scope.launch { scroll.toTop(target) }
            collapse.expand()
        } else {
            vm.section = target
            // A tab opened at its top shows the preview at full size; one left scrolled keeps its size.
            if (scroll.atTop(target)) collapse.expand()
        }
    }
    // Straight to the steps, at the top where the first one left is.
    val openSetup: () -> Unit = {
        open(Section.SETUP)
        scope.launch { scroll.setup.scrollTo(0) }
    }
    // The keyboard takes half the screen: give the search results the preview's room meanwhile.
    val imeVisible = WindowInsets.isImeVisible
    LaunchedEffect(imeVisible) {
        if (imeVisible) collapse.collapse() else if (scroll.atTop(vm.section)) collapse.expand()
    }
    // Back from another tab goes to the creature first, then leaves.
    BackHandler(enabled = section != Section.CREATURE) { open(Section.CREATURE) }

    Column(
        Modifier
            .fillMaxSize()
            .background(Pal.Background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
    ) {
        val power = powerState(status, running, vm.transition)
        Header(
            config = config,
            showClock = panel.info.clock,
            selected = selected,
            running = running,
            power = power,
            attention = attention(status, section),
            collapse = collapse,
            onPower = { if (power == PowerState.BLOCKED) openSetup() else vm.togglePower() },
            attentionActions = AttentionActions(host.setup, openSetup),
        )
        Box(Modifier.weight(1f).imePadding().nestedScroll(collapse)) {
            when (section) {
                Section.CREATURE -> CreatureSection(
                    catalog = vm.catalog,
                    config = config,
                    selected = selected,
                    favourites = vm.favourites.collectAsStateWithLifecycle().value,
                    recents = vm.recents.collectAsStateWithLifecycle().value,
                    query = vm.query,
                    filter = vm.filter,
                    gridState = scroll.creature,
                    actions = remember(vm) {
                        CreatureActions(
                            onQuery = { vm.query = it },
                            onFilter = { vm.filter = it },
                            onSelect = vm::select,
                            onToggleFavourite = { vm.toggleFavourite(it) },
                            onShiny = vm::setShiny,
                            onFemale = vm::setFemale,
                        )
                    },
                )
                Section.SETTINGS -> SettingsSection(
                    config = config,
                    panel = panel,
                    creaturePath = selected?.assetPath(shiny = config.shiny, female = config.female),
                    actions = vm.actions,
                    availableActionIds = vm.availableActionIds,
                    notificationAccess = status?.notificationAccess == true,
                    scrollState = scroll.settings,
                    on = remember(vm, host) {
                        SettingsActions(
                            onScale = vm::setScale,
                            onBackground = vm::setBackground,
                            onInfo = vm::setInfo,
                            onStayOnWhenLocked = vm::setStayOnWhenLocked,
                            onDim = vm::setDimAfter,
                            onGesture = vm::setGesture,
                            onOpenNotificationAccess = host.setup.openNotificationAccess,
                        )
                    },
                )
                Section.SETUP -> SetupSection(
                    status = status,
                    xiaomiBusy = vm.xiaomiBusy,
                    xiaomiError = vm.xiaomiError,
                    actions = host.setup,
                    onDiagnostics = vm::openDiagnostics,
                    scrollState = scroll.setup,
                )
            }
        }
        // The keyboard covers the bar anyway; hiding it gives the search results that room.
        if (!imeVisible) {
            BottomNav(section, setupBadge(status), open)
        }
    }
}

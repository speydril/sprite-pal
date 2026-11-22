package app.spritepal.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.spritepal.data.ConfigStore
import app.spritepal.feature.pet.PetConfig
import app.spritepal.feature.pet.sprites.SpriteCatalog
import app.spritepal.feature.pet.sprites.SpriteEntry
import app.spritepal.rear.PanelConfig
import app.spritepal.rear.PanelInfo
import app.spritepal.rear.RearAction
import app.spritepal.rear.RearController
import app.spritepal.rear.RearKit
import app.spritepal.rear.SetupStatus
import app.spritepal.rear.ShellGesture
import app.spritepal.stage.Biome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * State for the one screen. Choices go through [ConfigStore] (saved immediately) and the whole
 * rear document is then handed to [RearController.pushConfig], which updates a running panel
 * live and is also what the Quick Settings tile starts from, so it is called whether or not the
 * pet is on.
 */
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val store = ConfigStore.open(app) { RearController.savedConfig(app) }

    val pet: StateFlow<PetConfig> = store.pet
    val panel: StateFlow<PanelConfig> = store.panel
    /** Every registered action, built-in ones first. */
    val actions: List<RearAction> = RearKit.registry.actions
    /** The ids of those that can work on this phone: what a gesture is offered. */
    val availableActionIds: List<String> = actions
        .filter { it.offeredForGestures && runCatching { it.isAvailable(app) }.getOrDefault(false) }
        .map { it.id }
    val favourites: StateFlow<Set<String>> = store.favourites
    val recents: StateFlow<List<String>> = store.recents
    val running: StateFlow<Boolean> = RearController.running

    var catalog by mutableStateOf<List<SpriteEntry>>(emptyList())
        private set
    /** Whether [catalog] is still being read, was read, or could not be read. */
    var catalogLoad by mutableStateOf(CatalogLoad.LOADING)
        private set
    var status by mutableStateOf<SetupStatus?>(null)
        private set

    var section by mutableStateOf(Section.CREATURE)
    var query by mutableStateOf("")
    var filter by mutableStateOf(PickerFilter.ALL)
    var generation by mutableStateOf<Int?>(null)

    var xiaomiBusy by mutableStateOf(false)
        private set
    var xiaomiError by mutableStateOf<String?>(null)
        private set

    var transition by mutableStateOf<Transition?>(null)
        private set
    private var transitionJob: Job? = null

    var diagnosticsOpen by mutableStateOf(false)
        private set
    var diagnostics by mutableStateOf<String?>(null)
        private set
    private var diagnosticsJob: Job? = null
    private var statusJob: Job? = null

    init {
        // status() also loads `running` from storage; do it once synchronously so the first
        // frame shows the right button and opens on the right tab.
        status = runCatching { RearController.status(app) }.getOrNull()
        section = initialSection(status)
        RearController.pushConfig(app, store.rearConfig())
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { SpriteCatalog.entries(app) } }
            catalog = result.getOrDefault(emptyList())
            catalogLoad = catalogLoad(result)
            // Warm what the first screen shows: the selected creature's look and scene, then
            // the top of the grid. All off the main thread; the caches are bounded.
            selectedEntry()?.let { e ->
                val c = pet.value
                if (Biome.forCreatureType(e.types.firstOrNull()) == null) {
                    launch { SceneThumbnails.autoBiome(app, e.assetPath(shiny = c.shiny, female = c.female)) }
                }
            }
            SpriteThumbnails.prefetch(app, catalog.take(PREFETCH_THUMBS).map { it.assetPath() })
        }
    }

    private fun selectedEntry(): SpriteEntry? = catalog.firstOrNull { it.id == pet.value.spriteId }

    fun refreshStatus() {
        if (statusJob?.isActive == true) return
        statusJob = viewModelScope.launch {
            val s = withContext(Dispatchers.Default) { runCatching { RearController.status(getApplication()) }.getOrNull() }
            if (s != null) status = s
        }
    }

    // ---- choices

    fun select(entry: SpriteEntry) {
        updatePet { it.withSprite(entry) }
        store.noteRecent(entry.id)
    }
    fun setShiny(on: Boolean) = updatePet { it.copy(shiny = on) }
    fun setFemale(on: Boolean) = updatePet { it.copy(female = on) }
    fun setScale(scale: Int) = updatePet { it.copy(worldScale = scale) }
    fun setBackground(choice: String) = updatePet { it.copy(background = choice) }
    fun setDimAfter(minutes: Int) = updatePanel { it.copy(dimAfterMinutes = minutes) }
    fun setStayOnWhenLocked(on: Boolean) = updatePanel { it.copy(stayOnWhenLocked = on) }
    fun setGesture(gesture: ShellGesture, actionId: String?) = updatePanel { it.withGesture(gesture, actionId) }
    fun setInfo(info: PanelInfo) = updatePanel { it.copy(info = info) }
    fun toggleFavourite(id: String) = store.toggleFavourite(id)

    private fun updatePet(transform: (PetConfig) -> PetConfig) {
        val before = pet.value
        if (store.updatePet(transform) != before) push()
    }

    private fun updatePanel(transform: (PanelConfig) -> PanelConfig) {
        val before = panel.value
        if (store.updatePanel(transform) != before) push()
    }

    private fun push() = RearController.pushConfig(getApplication(), store.rearConfig())

    // ---- rear

    /** The on/off button when it can act: starts or stops. (While the pet cannot start it leads to Setup instead.) */
    fun togglePower() {
        when (powerState(status, running.value, transition)) {
            PowerState.READY, PowerState.ON -> startOrStop()
            PowerState.BLOCKED, PowerState.STARTING, PowerState.STOPPING -> Unit
        }
    }

    private fun startOrStop() {
        val app = getApplication<Application>()
        transition = if (running.value) {
            RearController.stop(app)
            Transition.STOPPING
        } else {
            RearController.start(app, store.rearConfig())
            Transition.STARTING
        }
        transitionJob?.cancel()
        transitionJob = viewModelScope.launch {
            delay(TRANSITION_MS)
            transition = null
        }
    }

    fun moveXiaomiApp(aside: Boolean) {
        if (xiaomiBusy) return
        xiaomiBusy = true
        xiaomiError = null
        viewModelScope.launch {
            val app = getApplication<Application>()
            val result = if (aside) RearController.removeXiaomiRearApp(app) else RearController.restoreXiaomiRearApp(app)
            xiaomiError = result.exceptionOrNull()?.let { failureText(it) }
            xiaomiBusy = false
            refreshStatus()
        }
    }

    // ---- diagnostics

    fun openDiagnostics() {
        diagnosticsOpen = true
        loadDiagnostics()
    }

    fun closeDiagnostics() {
        diagnosticsOpen = false
    }

    fun loadDiagnostics() {
        diagnosticsJob?.cancel()
        diagnostics = null
        diagnosticsJob = viewModelScope.launch {
            diagnostics = RearController.diagnostics(getApplication())
        }
    }

    private companion object {
        /** About how long the rear panel takes to come up or go away. */
        const val TRANSITION_MS = 1_500L
        /** Roughly two screenfuls of the grid. */
        const val PREFETCH_THUMBS = 60
    }
}

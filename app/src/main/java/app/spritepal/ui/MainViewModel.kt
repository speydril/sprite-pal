package app.spritepal.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.spritepal.data.ConfigStore
import app.spritepal.data.PetConfig
import app.spritepal.data.SpriteCatalog
import app.spritepal.data.SpriteEntry
import app.spritepal.rear.RearController
import app.spritepal.rear.RearController.SetupStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Tab { CREATURE, SETTINGS }

/** A start or stop just asked for; the button holds still for a moment so it is not undone by a double tap. */
enum class Transition { STARTING, STOPPING }

/**
 * State for the one screen. Choices go through [ConfigStore] (saved immediately) and are then
 * handed to [RearController.pushConfig], which updates a running pet live and is also what the
 * Quick Settings tile starts from, so it is called whether or not the pet is on.
 */
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val store = ConfigStore.open(app) { RearController.lastConfig(app) }

    val config: StateFlow<PetConfig> = store.config
    val favourites: StateFlow<Set<String>> = store.favourites
    val running: StateFlow<Boolean> = RearController.running

    var catalog by mutableStateOf<List<SpriteEntry>>(emptyList())
        private set
    var status by mutableStateOf<SetupStatus?>(null)
        private set

    var tab by mutableStateOf(Tab.CREATURE)
    var query by mutableStateOf("")
    var favouritesOnly by mutableStateOf(false)
    var setupExpanded by mutableStateOf(false)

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
        // frame shows the right button.
        status = runCatching { RearController.status(app) }.getOrNull()
        RearController.pushConfig(app, config.value)
        viewModelScope.launch {
            catalog = withContext(Dispatchers.IO) { runCatching { SpriteCatalog.entries(app) }.getOrDefault(emptyList()) }
            // Warm what the first screen shows: the selected creature's look and scene, then
            // the top of the grid. All off the main thread; the caches are bounded.
            selectedEntry()?.let { e ->
                val c = config.value
                launch { SceneThumbnails.autoBiome(app, e.assetPath(shiny = c.shiny, female = c.female)) }
            }
            SpriteThumbnails.prefetch(app, catalog.take(PREFETCH_THUMBS).map { it.assetPath() })
        }
    }

    fun selectedEntry(): SpriteEntry? = catalog.firstOrNull { it.id == config.value.spriteId }

    fun refreshStatus() {
        if (statusJob?.isActive == true) return
        statusJob = viewModelScope.launch {
            val s = withContext(Dispatchers.Default) { runCatching { RearController.status(getApplication()) }.getOrNull() }
            if (s != null) status = s
        }
    }

    // ---- choices

    fun select(entry: SpriteEntry) = update { it.withSprite(entry) }
    fun setShiny(on: Boolean) = update { it.copy(shiny = on) }
    fun setFemale(on: Boolean) = update { it.copy(female = on) }
    fun setScale(scale: Int) = update { it.copy(worldScale = scale) }
    fun setBackground(choice: String) = update { it.copy(background = choice) }
    fun setDimAfter(minutes: Int) = update { it.copy(dimAfterMinutes = minutes) }
    fun setStayOnWhenLocked(on: Boolean) = update { it.copy(stayOnWhenLocked = on) }
    fun toggleFavourite(id: String) = store.toggleFavourite(id)

    private fun update(transform: (PetConfig) -> PetConfig) {
        val before = config.value
        val after = store.update(transform)
        if (after != before) RearController.pushConfig(getApplication(), after)
    }

    // ---- rear

    fun startOrStop() {
        if (transition != null) return
        val app = getApplication<Application>()
        transition = if (running.value) {
            RearController.stop(app)
            Transition.STOPPING
        } else if (startBlocker(status, running = false) == null) {
            RearController.start(app, config.value)
            Transition.STARTING
        } else {
            return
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
            val result = if (aside) RearController.removeXiaomiRearApp() else RearController.restoreXiaomiRearApp()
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

package app.spritepal.data

import android.content.Context
import android.content.SharedPreferences
import app.spritepal.feature.pet.PetConfig
import app.spritepal.feature.pet.PetPage
import app.spritepal.rear.PanelConfig
import app.spritepal.rear.RearConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

/** The two calls [ConfigStore] needs from storage; lets tests run without Android. */
interface KeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
}

class SharedPrefsStore(private val prefs: SharedPreferences) : KeyValueStore {
    override fun getString(key: String): String? = prefs.getString(key, null)
    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }
}

/**
 * The front screen's saved choices: the creature ([pet]), the rear panel's own settings
 * ([panel]), the set of favourite sprite ids and the recently picked ones ([recents]). Every change is written straight away. The
 * settings screen is the only writer; [rearConfig] is what it hands to the rear display.
 *
 * Builds before the module split kept creature and panel settings in one flat document under
 * [KEY_LEGACY_CONFIG]; that is read when the new keys are missing, and left in place.
 * [fallback] supplies the settings when nothing at all has been saved (the last document the
 * rear side knows, so a panel set up before this screen existed keeps its look).
 */
class ConfigStore(private val kv: KeyValueStore, fallback: () -> RearConfig = { RearConfig() }) {

    private val lock = Any()

    private val _pet: MutableStateFlow<PetConfig>
    val pet: StateFlow<PetConfig>

    private val _panel: MutableStateFlow<PanelConfig>
    val panel: StateFlow<PanelConfig>

    private val _favourites = MutableStateFlow(decodeFavourites(kv.getString(KEY_FAVOURITES)))
    val favourites: StateFlow<Set<String>> = _favourites.asStateFlow()

    private val _recents = MutableStateFlow(decodeIds(kv.getString(KEY_RECENTS)))
    /** Sprite ids picked lately, newest first, at most [MAX_RECENTS]. */
    val recents: StateFlow<List<String>> = _recents.asStateFlow()

    init {
        val savedPet = kv.getString(KEY_PET)
        val savedPanel = kv.getString(KEY_PANEL)
        val earlier by lazy {
            kv.getString(KEY_LEGACY_CONFIG)?.let { RearConfig.fromJson(it, PetPage.ID) } ?: fallback()
        }
        // fromJson clamps, so both come out valid whichever source they are read from.
        _pet = MutableStateFlow(PetConfig.fromJson(savedPet ?: earlier.pageConfig(PetPage.ID)))
        _panel = MutableStateFlow(PanelConfig.fromJson(savedPanel ?: earlier.panel.toJson()))
        pet = _pet.asStateFlow()
        panel = _panel.asStateFlow()
    }

    /** The document for the rear display: the panel settings plus the creature as the pet page's. */
    fun rearConfig(): RearConfig = RearConfig(panel.value, mapOf(PetPage.ID to pet.value.toJson()))

    /** Applies [transform], clamps the result to valid values, saves it and returns it. */
    fun updatePet(transform: (PetConfig) -> PetConfig): PetConfig =
        update(_pet, KEY_PET, transform, ::normalize, PetConfig::toJson)

    /** Applies [transform], clamps the result to valid values, saves it and returns it. */
    fun updatePanel(transform: (PanelConfig) -> PanelConfig): PanelConfig =
        update(_panel, KEY_PANEL, transform, ::normalize, PanelConfig::toJson)

    /** Adds or removes [id]; returns true when it is now a favourite. */
    fun toggleFavourite(id: String): Boolean = synchronized(lock) {
        val now = _favourites.value.let { if (id in it) it - id else it + id }
        kv.putString(KEY_FAVOURITES, encodeFavourites(now))
        _favourites.value = now
        id in now
    }

    /** Moves [id] to the front of [recents]; writes only when the order changes. */
    fun noteRecent(id: String) {
        synchronized(lock) {
            val now = withRecent(_recents.value, id)
            if (now != _recents.value) {
                kv.putString(KEY_RECENTS, JSONArray(now).toString())
                _recents.value = now
            }
        }
    }

    private fun <T> update(
        state: MutableStateFlow<T>,
        key: String,
        transform: (T) -> T,
        normalize: (T) -> T,
        toJson: (T) -> String,
    ): T = synchronized(lock) {
        val old = state.value
        val new = normalize(transform(old))
        if (new != old || kv.getString(key) == null) {
            kv.putString(key, toJson(new))
            state.value = new
        }
        new
    }

    companion object {
        private const val PREFS = "settings"
        internal const val KEY_PET = "pet_json"
        internal const val KEY_PANEL = "panel_json"
        internal const val KEY_LEGACY_CONFIG = "config_json"
        internal const val KEY_FAVOURITES = "favourites_json"
        internal const val KEY_RECENTS = "recents_json"
        const val MAX_RECENTS = 15

        fun open(context: Context, fallback: () -> RearConfig = { RearConfig() }): ConfigStore =
            ConfigStore(SharedPrefsStore(context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)), fallback)

        /** Round-trips through JSON so out-of-range values are clamped the same way on load. */
        internal fun normalize(c: PetConfig): PetConfig = PetConfig.fromJson(c.toJson())

        internal fun normalize(c: PanelConfig): PanelConfig = PanelConfig.fromJson(c.toJson())

        internal fun encodeFavourites(ids: Set<String>): String = JSONArray(ids.sorted()).toString()

        internal fun decodeFavourites(json: String?): Set<String> = decodeIds(json).toSet()

        /** [list] with [id] first and no repeats, cut to [max]. */
        internal fun withRecent(list: List<String>, id: String, max: Int = MAX_RECENTS): List<String> =
            (listOf(id) + list.filter { it != id }).take(max)

        /** A JSON array of ids in order, blanks and repeats dropped; empty for anything unreadable. */
        internal fun decodeIds(json: String?): List<String> {
            if (json.isNullOrBlank()) return emptyList()
            return try {
                val arr = JSONArray(json)
                (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }.distinct()
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}

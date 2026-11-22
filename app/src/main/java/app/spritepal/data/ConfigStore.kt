package app.spritepal.data

import android.content.Context
import android.content.SharedPreferences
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
 * The front screen's saved choices: the pet config and the set of favourite sprite ids.
 * Every change is written straight away. The settings screen is the only writer.
 *
 * [fallback] supplies the config when nothing has been saved yet (the last config the rear
 * side knows, so a pet set up before this screen existed keeps its look).
 */
class ConfigStore(private val kv: KeyValueStore, fallback: () -> PetConfig = { PetConfig() }) {

    private val lock = Any()

    private val _config = MutableStateFlow(
        kv.getString(KEY_CONFIG)?.let { PetConfig.fromJson(it) } ?: normalize(fallback()),
    )
    val config: StateFlow<PetConfig> = _config.asStateFlow()

    private val _favourites = MutableStateFlow(decodeFavourites(kv.getString(KEY_FAVOURITES)))
    val favourites: StateFlow<Set<String>> = _favourites.asStateFlow()

    /** Applies [transform], clamps the result to valid values, saves it and returns it. */
    fun update(transform: (PetConfig) -> PetConfig): PetConfig = synchronized(lock) {
        val old = _config.value
        val new = normalize(transform(old))
        if (new != old || kv.getString(KEY_CONFIG) == null) {
            kv.putString(KEY_CONFIG, new.toJson())
            _config.value = new
        }
        new
    }

    /** Adds or removes [id]; returns true when it is now a favourite. */
    fun toggleFavourite(id: String): Boolean = synchronized(lock) {
        val now = _favourites.value.let { if (id in it) it - id else it + id }
        kv.putString(KEY_FAVOURITES, encodeFavourites(now))
        _favourites.value = now
        id in now
    }

    companion object {
        private const val PREFS = "settings"
        internal const val KEY_CONFIG = "config_json"
        internal const val KEY_FAVOURITES = "favourites_json"

        fun open(context: Context, fallback: () -> PetConfig = { PetConfig() }): ConfigStore =
            ConfigStore(SharedPrefsStore(context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)), fallback)

        /** Round-trips through JSON so out-of-range values are clamped the same way on load. */
        internal fun normalize(c: PetConfig): PetConfig = PetConfig.fromJson(c.toJson())

        internal fun encodeFavourites(ids: Set<String>): String = JSONArray(ids.sorted()).toString()

        internal fun decodeFavourites(json: String?): Set<String> {
            if (json.isNullOrBlank()) return emptySet()
            return try {
                val arr = JSONArray(json)
                buildSet { for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let(::add) }
            } catch (_: Exception) {
                emptySet()
            }
        }
    }
}

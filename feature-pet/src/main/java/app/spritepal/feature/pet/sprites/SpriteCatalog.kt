package app.spritepal.feature.pet.sprites

import android.content.Context
import org.json.JSONObject

/**
 * One creature image set, as listed in the packed `sprites/index.json`.
 * [mask] bit n is set when the variant n = back(1) | shiny(2) | female(4) exists.
 */
data class SpriteEntry(
    val id: String,
    val mask: Int,
    val label: String? = null,
    val labelDe: String? = null,
    val types: List<String> = emptyList(),
) {
    /** Leading four-digit number, or null for the odd ones out ("0egg", "0substitute"). */
    val number: Int? = NUMBERED.find(id)?.groupValues?.get(1)?.toInt()

    /** Text after the number ("attack" in "0386-attack"), or null. */
    val form: String? = NUMBERED.find(id)?.groupValues?.get(2)?.ifEmpty { null }

    fun has(back: Boolean = false, shiny: Boolean = false, female: Boolean = false): Boolean =
        mask and (1 shl variant(back, shiny, female)) != 0

    /**
     * Asset path of the closest variant that exists: drops female, then shiny, then back until
     * a file is found. The plain front image always exists.
     */
    fun assetPath(back: Boolean = false, shiny: Boolean = false, female: Boolean = false): String {
        val tries = listOf(
            Triple(back, shiny, female), Triple(back, shiny, false),
            Triple(back, false, false), Triple(false, shiny, false), Triple(false, false, false),
        )
        val (b, s, f) = tries.first { has(it.first, it.second, it.third) }
        return buildString {
            append("sprites/")
            if (b) append("back/")
            if (s) append("shiny/")
            if (f) append("female/")
            append(id).append(".png")
        }
    }

    companion object {
        private val NUMBERED = Regex("""^(\d{4})(?:-(.+))?$""")
        fun variant(back: Boolean, shiny: Boolean, female: Boolean) =
            (if (back) 1 else 0) or (if (shiny) 2 else 0) or (if (female) 4 else 0)
    }
}

/** The list of packed sprites, read once per process. */
object SpriteCatalog {
    @Volatile
    private var cached: List<SpriteEntry>? = null

    fun entries(context: Context): List<SpriteEntry> = cached ?: synchronized(this) {
        cached ?: load(context).also { cached = it }
    }

    fun find(context: Context, id: String): SpriteEntry? = entries(context).firstOrNull { it.id == id }

    private fun load(context: Context): List<SpriteEntry> {
        val text = context.assets.open("sprites/index.json").bufferedReader().use { it.readText() }
        return parse(text)
    }

    fun parse(json: String): List<SpriteEntry> {
        val arr = JSONObject(json).getJSONArray("sprites")
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val types = o.optJSONArray("types")
            SpriteEntry(
                id = o.getString("id"),
                mask = o.getInt("v"),
                label = (o.opt("label") as? String)?.takeIf(String::isNotBlank),
                labelDe = (o.opt("labelDe") as? String)?.takeIf(String::isNotBlank),
                types = List(types?.length() ?: 0) { types?.opt(it) }
                    .mapNotNull { (it as? String)?.takeIf(String::isNotBlank) },
            )
        }
    }
}

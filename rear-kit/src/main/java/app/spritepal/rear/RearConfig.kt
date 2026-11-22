package app.spritepal.rear

import org.json.JSONObject

/**
 * The one settings document that travels to the rear display: the launch extra, the live-update
 * broadcast and what the kit saves for relaunches. The kit reads [panel]; each page gets its own
 * entry of [pages], untouched.
 *
 *     {"page":"…","dimAfterMinutes":5,"stayOnWhenLocked":true,"gestures":{"swipeLeft":"wake"},
 *      "pages":{"<page id>":{…that page's own settings…}}}
 *
 * The panel keys sit at the top level, where the older single-page document kept the same
 * settings. A document without "pages" is that older form; see [fromJson].
 */
data class RearConfig(
    val panel: PanelConfig = PanelConfig(),
    /** Page id -> that page's settings as JSON object text. */
    val pages: Map<String, String> = emptyMap(),
) {
    /** The settings for page [id], or null when the document has none. */
    fun pageConfig(id: String): String? = pages[id]

    fun toJson(): String {
        val pagesJson = JSONObject()
        pages.forEach { (id, json) -> pagesJson.put(id, runCatching { JSONObject(json) }.getOrElse { JSONObject() }) }
        return panel.toJsonObject().put(KEY_PAGES, pagesJson).toString()
    }

    companion object {
        private const val KEY_PAGES = "pages"

        /**
         * Parses a document. Never throws: anything unreadable gives the defaults.
         *
         * A document without "pages" is the older single-page form (everything at the top
         * level): its panel keys are read as usual and the rest becomes the settings of
         * [legacyPageId], normally [RearRegistry.defaultPageId].
         */
        fun fromJson(json: String?, legacyPageId: String): RearConfig {
            if (json.isNullOrBlank()) return RearConfig()
            return try {
                val o = JSONObject(json)
                val panel = PanelConfig.fromJsonObject(o)
                val pagesJson = o.optJSONObject(KEY_PAGES)
                val pages = when {
                    pagesJson != null -> pagesJson.keys().asSequence()
                        .mapNotNull { id -> pagesJson.optJSONObject(id)?.let { id to it.toString() } }
                        .toMap()
                    legacyPageId.isNotBlank() -> mapOf(legacyPageId to withoutKeys(o, PanelConfig.KEYS).toString())
                    else -> emptyMap()
                }
                RearConfig(panel, pages)
            } catch (_: Exception) {
                RearConfig()
            }
        }

        private fun withoutKeys(o: JSONObject, keys: Set<String>): JSONObject {
            val copy = JSONObject(o.toString())
            keys.forEach { copy.remove(it) }
            return copy
        }
    }
}

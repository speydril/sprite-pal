package app.spritepal.rear.host

import app.spritepal.rear.RearConfig
import org.json.JSONObject

/** Which settings the rear activity shows when it is created. */
internal object RearLaunchConfig {
    enum class Source { LAUNCH_EXTRA, PROCESS_MEMORY, SAVED }

    /** Top-level key of the launch token in a launch document; no settings class reads it. */
    private const val KEY_TOKEN = "launchToken"

    /**
     * [configJson] with [token] in it: the document the main process hands the shell to start
     * the activity with. The activity is exported (the shell could not start it otherwise), so
     * any app can start it with an extra of its own making; the token, which only this app
     * knows, is how the activity tells its own launches apart ([trusted]).
     */
    fun sign(configJson: String, token: String): String =
        runCatching { JSONObject(configJson).put(KEY_TOKEN, token).toString() }.getOrDefault(configJson)

    /** Whether [extraJson] is a launch document signed with [token]. */
    fun trusted(extraJson: String?, token: String?): Boolean {
        if (extraJson.isNullOrBlank() || token.isNullOrEmpty()) return false
        return runCatching { JSONObject(extraJson).optString(KEY_TOKEN) == token }.getOrDefault(false)
    }

    /**
     * The launch extra when the intent carries one of ours ([trusted]); otherwise what this process showed last
     * (activity re-created in a live process); otherwise the last document the controller saved.
     * Never the bare defaults, which would put the wrong content up for a moment and make the
     * page build state it throws away straight after.
     */
    fun choose(
        extraJson: String?,
        token: String?,
        lastShown: RearConfig?,
        legacyPageId: String,
        saved: () -> RearConfig,
    ): Pair<RearConfig, Source> = when {
        trusted(extraJson, token) -> RearConfig.fromJson(extraJson, legacyPageId) to Source.LAUNCH_EXTRA
        lastShown != null -> lastShown to Source.PROCESS_MEMORY
        else -> saved() to Source.SAVED
    }
}

package app.spritepal.rear.host

import app.spritepal.rear.RearConfig

/** Which settings the rear activity shows when it is created. */
internal object RearLaunchConfig {
    enum class Source { LAUNCH_EXTRA, PROCESS_MEMORY, SAVED }

    /**
     * The launch extra when the intent carries one; otherwise what this process showed last
     * (activity re-created in a live process); otherwise the last document the controller saved.
     * Never the bare defaults, which would put the wrong content up for a moment and make the
     * page build state it throws away straight after.
     */
    fun choose(
        extraJson: String?,
        lastShown: RearConfig?,
        legacyPageId: String,
        saved: () -> RearConfig,
    ): Pair<RearConfig, Source> = when {
        !extraJson.isNullOrBlank() -> RearConfig.fromJson(extraJson, legacyPageId) to Source.LAUNCH_EXTRA
        lastShown != null -> lastShown to Source.PROCESS_MEMORY
        else -> saved() to Source.SAVED
    }
}

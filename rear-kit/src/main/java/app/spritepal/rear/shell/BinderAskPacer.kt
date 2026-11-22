package app.spritepal.rear.shell

/**
 * How often to ask the Shizuku app for its server while there is no connection (see
 * [ShizukuBridge.askForBinder]). Pure: fed times, so it is unit-tested without a device.
 *
 * Each ask is a broadcast that may have to start the Shizuku app's process, so it is paced:
 * while somebody is likely to be starting Shizuku (for [EAGER_FOR_MS] after an explicit start of
 * the panel or an unlock, see [interest]) the gaps grow from [FIRST_GAP_MS] to [EAGER_GAP_MS];
 * after that, one ask every [IDLE_GAP_MS] covers a Shizuku that came up unattended.
 */
internal class BinderAskPacer {
    private var interestAt: Long? = null
    private var lastAskAt: Long? = null
    private var gap = FIRST_GAP_MS

    /** Somebody wants the panel now: the next [due] is true, and asks are frequent for a while. */
    @Synchronized
    fun interest(nowMs: Long) {
        interestAt = nowMs
        lastAskAt = null
        gap = FIRST_GAP_MS
    }

    /** True when an ask should go out now; the caller then sends it. */
    @Synchronized
    fun due(nowMs: Long): Boolean {
        val last = lastAskAt
        val since = interestAt
        val eager = since != null && nowMs - since < EAGER_FOR_MS
        if (last != null && nowMs - last < (if (eager) gap else IDLE_GAP_MS)) return false
        if (last != null) gap = (gap * 2).coerceAtMost(EAGER_GAP_MS)
        lastAskAt = nowMs
        return true
    }

    companion object {
        const val FIRST_GAP_MS = 10_000L
        const val EAGER_GAP_MS = 60_000L
        const val EAGER_FOR_MS = 30 * 60_000L
        const val IDLE_GAP_MS = 5 * 60_000L
    }
}

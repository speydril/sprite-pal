package app.spritepal.rear

/**
 * Tells which notifications in a new [RearSignals] snapshot just asked for attention, so a page
 * or a sheet can react to arrivals (perk up, peek in) without re-reacting to what it has seen.
 *
 * The first snapshot only seeds it: what is already there when a page starts is not news. After
 * that, a notification is fresh when its [RearNotification.alertTime] is newer than the one last
 * acknowledged for its key. Keys are remembered for a while after they leave the list (the last
 * [MEMORY] of them), so one that comes back unchanged (notifications switched off and on again,
 * access granted again) is not news either; one really posted again has a newer alert time and is.
 *
 * Pure; one instance per consumer.
 */
class FreshNotifications {
    private var seeded = false
    private val seen = object : LinkedHashMap<String, Long>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?) = size > MEMORY
    }

    /** The notifications of [current] that are news, newest alert first; empty on the first call. */
    fun update(current: List<RearNotification>): List<RearNotification> {
        if (!seeded) {
            seeded = true
            current.forEach { seen[it.key] = it.alertTime }
            return emptyList()
        }
        val fresh = current.filter { it.alertTime > (seen[it.key] ?: Long.MIN_VALUE) }
        current.forEach { n -> seen[n.key] = maxOf(seen[n.key] ?: Long.MIN_VALUE, n.alertTime) }
        return fresh.sortedByDescending { it.alertTime }
    }

    companion object {
        const val MEMORY = 128
    }
}

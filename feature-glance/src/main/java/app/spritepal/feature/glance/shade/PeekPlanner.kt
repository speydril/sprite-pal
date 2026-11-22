package app.spritepal.feature.glance.shade

import app.spritepal.rear.RearNotification

/**
 * What the peek card says. Arrivals while a peek is up join it: one arrival is a card like the
 * shade's (app, sender); several are one card, "3 new" over who they are from, newest first.
 * One dismissed on the phone meanwhile leaves the card; when none is left the card should go.
 * Pure.
 */
internal class PeekPlanner {
    /** The card: [lead] is the newest; [count] how many it stands for; [names] who, newest first. */
    data class Peek(val lead: RearNotification, val count: Int, val names: List<String>, val icons: List<RearNotification>)

    private val batch = LinkedHashMap<String, RearNotification>()

    /** [fresh] arrived (newest first). The card to show now, or null when nothing did. */
    fun arrive(fresh: List<RearNotification>): Peek? {
        if (fresh.isEmpty()) return null
        for (n in fresh.sortedBy { it.alertTime }) {
            batch.remove(n.key)
            batch[n.key] = n
        }
        return current()
    }

    /** The phone's list now holds [keys]: those of the card that are gone leave it. */
    fun retain(keys: Set<String>): Peek? {
        batch.keys.retainAll(keys)
        return current()
    }

    /** The card went away: the next arrival starts a new one. */
    fun clear() = batch.clear()

    fun current(): Peek? {
        if (batch.isEmpty()) return null
        val newestFirst = batch.values.reversed()
        val names = newestFirst.map { it.title.ifBlank { it.appLabel } }.distinct()
        val icons = newestFirst.distinctBy { it.packageName }.take(MAX_ICONS)
        return Peek(newestFirst.first(), batch.size, names, icons)
    }

    private companion object {
        const val MAX_ICONS = 3
    }
}

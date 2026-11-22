package app.spritepal.feature.glance.shade

import app.spritepal.rear.RearNotification

/**
 * What the shade lists: the notifications of the latest snapshot, newest first, minus those the
 * user just swiped away here. A swiped one stays hidden until the phone drops it from the
 * snapshot; if the phone has not after [REFUSED_AFTER_MS] (it refused), it comes back. Pure.
 */
internal class ShadeModel {
    private var items: List<RearNotification> = emptyList()
    private val hidden = LinkedHashMap<String, Long>()

    /** The newest snapshot's notifications, at [nowMs]. */
    fun setItems(list: List<RearNotification>, nowMs: Long) {
        items = list.sortedWith(compareByDescending<RearNotification> { it.alertTime }.thenByDescending { it.postTime })
        val keys = list.mapTo(HashSet()) { it.key }
        hidden.keys.retainAll(keys)
        expire(nowMs)
    }

    /** Swiped away at [nowMs]: hidden at once. False when it may not be (not clearable, unknown). */
    fun dismiss(key: String, nowMs: Long): Boolean {
        val n = items.firstOrNull { it.key == key } ?: return false
        if (!n.clearable) return false
        hidden[key] = nowMs
        return true
    }

    /** "Clear": every clearable one hidden at once; the keys it hid. */
    fun dismissAll(nowMs: Long): List<String> {
        val keys = visible(nowMs).filter { it.clearable }.map { it.key }
        keys.forEach { hidden[it] = nowMs }
        return keys
    }

    /** What shows at [nowMs]. */
    fun visible(nowMs: Long): List<RearNotification> {
        expire(nowMs)
        return items.filter { it.key !in hidden }
    }

    /** When a hidden one would come back if the phone keeps refusing; null when none is hidden. */
    fun nextExpiryAt(): Long? = hidden.values.minOrNull()?.plus(REFUSED_AFTER_MS)

    val anyClearable: Boolean get() = items.any { it.clearable && it.key !in hidden }

    private fun expire(nowMs: Long) {
        hidden.entries.removeAll { nowMs - it.value >= REFUSED_AFTER_MS }
    }

    companion object {
        const val REFUSED_AFTER_MS = 5_000L
    }
}

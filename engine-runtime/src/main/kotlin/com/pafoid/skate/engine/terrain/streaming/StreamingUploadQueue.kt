package com.pafoid.skate.engine.terrain.streaming

/**
 * Drained in order while the frame's time and byte budgets last. The first item of a frame always runs, so a large
 * upload can't stall forever. Equal values share one entry: a newer one takes the waiting one's place, so repeated
 * adds never delay the others.
 */
class StreamingUploadQueue<T : Any>(
    var timeBudgetNs: Long = 1_500_000L,
    var byteBudget: Long = 4L * 1024 * 1024,
    private val clock: () -> Long = System::nanoTime,
) {
    private class Item<T>(val value: T, val bytes: Long)

    private val items = LinkedHashMap<T, Item<T>>()

    val size: Int get() = items.size

    var lastDrainNs = 0L
        private set
    var lastDrained = 0
        private set

    fun add(value: T, bytes: Long) { items[value] = Item(value, bytes) }

    fun removeIf(predicate: (T) -> Boolean) { items.values.removeIf { predicate(it.value) } }

    fun clear() = items.clear()

    /**
     * Returns how many ran. [budgeted] false drains everything: a deterministic capture must not let the frame's
     * timing decide which items are resident.
     */
    fun drain(budgeted: Boolean = true, upload: (T) -> Unit): Int {
        val start = clock()
        var bytes = 0L
        var done = 0
        while (items.isNotEmpty()) {
            val next = items.values.first()
            if (budgeted && done > 0 && overBudget(start, bytes + next.bytes)) break
            items.remove(next.value)
            upload(next.value)
            bytes += next.bytes
            done++
        }
        lastDrainNs = clock() - start
        lastDrained = done
        return done
    }

    private fun overBudget(start: Long, bytes: Long): Boolean = clock() - start >= timeBudgetNs || bytes > byteBudget
}

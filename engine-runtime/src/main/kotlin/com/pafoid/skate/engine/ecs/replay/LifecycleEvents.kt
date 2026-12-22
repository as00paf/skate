package com.pafoid.skate.engine.ecs.replay

internal const val UNKNOWN: Byte = 0
internal const val ALIVE: Byte = 1
internal const val DEAD: Byte = 2
internal const val ALIVE_BEFORE_DESPAWN: Byte = 3
internal const val DEAD_BEFORE_SPAWN: Byte = 4

internal fun isAliveState(state: Byte): Boolean = state == UNKNOWN || state == ALIVE || state == ALIVE_BEFORE_DESPAWN

/** A preallocated ring of spawn and despawn events, oldest overwritten first. */
internal class LifecycleEvents(private val capacity: Int) {
    private val frame = LongArray(capacity)
    private val entity = IntArray(capacity)
    private val spawn = BooleanArray(capacity)
    private var next = 0L

    /** The oldest frame whose events are all still in the ring. */
    var validFrom = Long.MIN_VALUE
        private set

    val memoryBytes: Long get() = capacity * (8L + 4L + 1L)

    fun add(atFrame: Long, index: Int, isSpawn: Boolean) {
        val at = (next % capacity).toInt()
        if (next >= capacity) validFrom = maxOf(validFrom, frame[at] + 1)
        frame[at] = atFrame
        entity[at] = index
        spawn[at] = isSpawn
        next++
    }

    /**
     * Fills [state] for entities 0 until [count] at [target]: the last event at or before it decides; with none, the
     * first event after it tells what the entity was before (a later spawn means it did not exist yet).
     */
    fun resolve(target: Long, state: ByteArray, count: Int) {
        state.fill(UNKNOWN, 0, count)
        for (e in maxOf(0L, next - capacity) until next) {
            val at = (e % capacity).toInt()
            val i = entity[at]
            if (frame[at] <= target) {
                state[i] = if (spawn[at]) ALIVE else DEAD
            } else if (state[i] == UNKNOWN) {
                state[i] = if (spawn[at]) DEAD_BEFORE_SPAWN else ALIVE_BEFORE_DESPAWN
            }
        }
    }

    fun clear() {
        next = 0
        validFrom = Long.MIN_VALUE
    }
}

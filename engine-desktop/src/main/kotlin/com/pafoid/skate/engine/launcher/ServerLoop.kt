package com.pafoid.skate.engine.launcher

/**
 * The dedicated server's fixed-rate loop: [update] runs [tickRate] times a second with a constant step, sleeping
 * between ticks. A server that falls more than [MAX_LAG_TICKS] behind drops the lost time instead of racing to
 * catch up, so one slow tick does not become a burst of them.
 */
class ServerLoop(
    private val tickRate: Int,
    private val nowNanos: () -> Long = System::nanoTime,
    private val sleepNanos: (Long) -> Unit = { Thread.sleep(it / NANOS_PER_MILLI, (it % NANOS_PER_MILLI).toInt()) },
    private val update: (dt: Float) -> Unit,
    private val shouldStop: () -> Boolean,
) {
    init {
        require(tickRate > 0) { "tickRate must be > 0" }
    }

    /** Ticks until [shouldStop]; returns the number of ticks run. */
    fun run(): Long {
        val stepNanos = NANOS_PER_SECOND / tickRate
        val dt = 1f / tickRate
        var next = nowNanos()
        var ticks = 0L
        while (!shouldStop()) {
            update(dt)
            ticks++
            next += stepNanos
            val wait = next - nowNanos()
            when {
                wait > 0 -> sleepNanos(wait)
                wait < -stepNanos * MAX_LAG_TICKS -> next = nowNanos()
            }
        }
        return ticks
    }

    companion object {
        const val MAX_LAG_TICKS = 5
        private const val NANOS_PER_SECOND = 1_000_000_000L
        private const val NANOS_PER_MILLI = 1_000_000L
    }
}

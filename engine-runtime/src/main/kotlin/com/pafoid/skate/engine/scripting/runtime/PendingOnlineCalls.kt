package com.pafoid.skate.engine.scripting.runtime

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * The scripts' online calls (`ctx.leaderboards`) the engine has not answered yet. A headless run waits for them
 * before each frame's scripts ([com.pafoid.skate.engine.ecs.systems.ScriptingSystem.waitForOnline]), so an answer
 * reaches its script the frame after the call whatever the wall clock. [forget] drops the calls in flight (a stopped
 * run, a wait that timed out): their late answers no longer count.
 */
class PendingOnlineCalls {
    private val pending = AtomicInteger()

    @Volatile
    private var generation = 0

    /** Calls still waiting for their answer. */
    val count: Int get() = pending.get()

    /** Counts a new call; the function it returns marks it answered, and only its first run counts. */
    fun begin(): () -> Unit {
        val started = generation
        pending.incrementAndGet()
        val answered = AtomicBoolean()
        return {
            if (answered.compareAndSet(false, true) && generation == started) pending.decrementAndGet()
        }
    }

    @Synchronized
    fun forget() {
        generation++
        pending.set(0)
    }
}

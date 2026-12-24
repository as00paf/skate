package com.pafoid.skate.engine.ecs

import java.util.concurrent.atomic.AtomicLong

/**
 * Numbers every time an object is switched off, so a system that looks once per step also notices the objects that
 * were switched off and on again in between.
 */
internal object SwitchOffs {
    private val count = AtomicLong()

    val latest: Long get() = count.get()

    fun next(): Long = count.incrementAndGet()
}

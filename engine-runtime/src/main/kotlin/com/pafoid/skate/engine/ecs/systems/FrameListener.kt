package com.pafoid.skate.engine.ecs.systems

/** A [System] that is also called around the updates of all systems, paused or not, but not in replay mode. */
interface FrameListener {
    /** Before any system updates: what changed since [endFrame] was changed from outside, such as by the editor. */
    fun beginFrame()

    /** After every system has updated. */
    fun endFrame()
}

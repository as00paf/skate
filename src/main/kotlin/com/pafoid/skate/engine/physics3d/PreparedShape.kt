package com.pafoid.skate.engine.physics3d

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Built ahead of its body so the costly part can run on a worker: [IPhysics3D.prepareShape] works from any thread,
 * [IPhysics3D.createRigidBody] then only adds the body. Used at most once; one never used must be [discard]ed to free
 * native memory.
 */
class PreparedShape(
    val shape: ColliderShape,
    val native: Any? = null,
    private val release: (() -> Unit)? = null,
) {
    private val used = AtomicBoolean(false)

    val isUsed: Boolean get() = used.get()

    /** Marks the shape consumed by a body; returns false when it was already used or discarded. */
    fun consume(): Boolean = used.compareAndSet(false, true)

    /** Frees a shape that will never get a body; does nothing after [consume]. */
    fun discard() {
        if (used.compareAndSet(false, true)) release?.invoke()
    }
}

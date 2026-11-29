package com.pafoid.skate.engine.physics3d

import java.util.concurrent.atomic.AtomicBoolean

/**
 * A collision shape built ahead of its body (PHY-28), so the costly part (heightfield hierarchies, hulls) can run on a
 * worker thread: [IPhysics3D.prepareShape] may be called from any thread, [IPhysics3D.createRigidBody] then only adds
 * the body. [native] is the backend's own shape object, opaque here; null when the backend builds at creation.
 *
 * Used at most once: a prepared shape is consumed by the body made from it. One that will never be used must be
 * [discard]ed, which frees native memory on backends that hold any.
 */
class PreparedShape(
    val shape: ColliderShape,
    val native: Any? = null,
    private val release: (() -> Unit)? = null,
) {
    private val used = AtomicBoolean(false)

    /** True once the shape was consumed by a body or discarded. */
    val isUsed: Boolean get() = used.get()

    /** Marks the shape consumed by a body; returns false when it was already used or discarded. */
    fun consume(): Boolean = used.compareAndSet(false, true)

    /** Frees a shape that will never get a body; does nothing after [consume]. */
    fun discard() {
        if (used.compareAndSet(false, true)) release?.invoke()
    }
}

package com.pafoid.skate.engine.physics3d

import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.IdentityHashMap

/**
 * A body over a terrain chunk whose collider is not loaded yet must not fall through it. A frozen body is kinematic and
 * pinned every [hold], so controllers writing velocities do not move it. Static and kinematic bodies are never frozen.
 */
class BodyFreezer {
    private class Frozen(val linear: Vector3f, val angular: Vector3f, val position: Vector3f, val rotation: Quaternionf)

    private val frozen = IdentityHashMap<IRigidBodyHandle, Frozen>()
    private val zero = Vector3f()

    val size: Int get() = frozen.size

    fun isFrozen(handle: IRigidBodyHandle): Boolean = handle in frozen

    /** Freezes [handle] where it is; returns false when it is already frozen, static or kinematic. */
    fun freeze(handle: IRigidBodyHandle): Boolean {
        if (handle in frozen || handle.mass <= 0f || handle.isKinematic) return false
        frozen[handle] = Frozen(
            handle.linearVelocity, handle.angularVelocity, handle.getLocation(Vector3f()), handle.getRotation(Quaternionf()),
        )
        handle.isKinematic = true
        handle.linearVelocity = zero
        handle.angularVelocity = zero
        return true
    }

    /** Makes [handle] dynamic again with the velocities it had when frozen; returns false when it was not frozen. */
    fun unfreeze(handle: IRigidBodyHandle): Boolean {
        val state = frozen.remove(handle) ?: return false
        handle.isKinematic = false
        handle.linearVelocity = state.linear
        handle.angularVelocity = state.angular
        return true
    }

    /** For teleports and respawns, where the old velocity no longer applies. False when it was not frozen. */
    fun release(handle: IRigidBodyHandle): Boolean {
        frozen.remove(handle) ?: return false
        handle.isKinematic = false
        handle.linearVelocity = zero
        handle.angularVelocity = zero
        return true
    }

    /** Drops [handle] without touching it (its body left the world). */
    fun forget(handle: IRigidBodyHandle) {
        frozen.remove(handle)
    }

    /** Keeps every frozen body at its frozen pose and at rest; call once per fixed step, before the world steps. */
    fun hold() {
        for ((handle, state) in frozen) {
            handle.linearVelocity = zero
            handle.angularVelocity = zero
            handle.setLocation(state.position)
            handle.setRotation(state.rotation)
        }
    }

    fun frozenHandles(): List<IRigidBodyHandle> = frozen.keys.toList()

    /** Makes every frozen body dynamic again at rest (the scene stopped: poses are about to be reset). */
    fun releaseAll() {
        frozenHandles().forEach(::release)
    }

    /** Forgets frozen bodies [keep] rejects, without touching them (their bodies left the world). */
    fun retainOnly(keep: (IRigidBodyHandle) -> Boolean) {
        frozen.keys.removeIf { !keep(it) }
    }

    /** Forgets every frozen body without touching it (the world is being destroyed or reloaded). */
    fun clear() = frozen.clear()
}

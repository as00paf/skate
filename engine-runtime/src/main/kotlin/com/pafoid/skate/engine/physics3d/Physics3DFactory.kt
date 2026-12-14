package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.physics3d.bullet.BulletPhysics3D
import com.pafoid.skate.engine.physics3d.jolt.JoltPhysics3D
import com.pafoid.skate.engine.physics3d.jolt.JoltRuntime
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.physics3d.simple.SimplePhysics3D
import com.pafoid.skate.engine.render.renderer.DebugRenderer

/**
 * [SIMPLE] is a dependency-free backend (bounding spheres only, no joints). [JOLT] is Jolt Physics through jolt-jni.
 */
enum class PhysicsBackend { BULLET, SIMPLE, JOLT }

/** Single entry point for creating [IPhysics3D] backends. */
object Physics3DFactory {
    /** `PhysicsSystem` rebuilds its world on it at the next scene load or edit-mode frame. */
    @Volatile
    var defaultBackend: PhysicsBackend = PhysicsBackend.BULLET

    /** Clamped to [SolverIterations.MIN]..[SolverIterations.MAX]. */
    @Volatile
    var solverIterations: Int = SolverIterations.DEFAULT
        set(value) {
            field = SolverIterations.clamp(value)
        }

    /** Bodies read it when added; the running `PhysicsSystem` re-applies every mask when it is replaced. */
    @Volatile
    var collisionLayers: CollisionLayerTable = CollisionLayerTable()

    /** Loads Jolt; returns null when ready, otherwise why it is unavailable. Replaced in tests to force a fallback. */
    internal var loadJolt: () -> String? = { if (JoltRuntime.ensureLoaded()) null else JoltRuntime.failure ?: "unknown error" }

    fun create(
        debugRenderer: DebugRenderer?,
        backend: PhysicsBackend = defaultBackend,
        onFallback: ((PhysicsBackendFallback) -> Unit)? = null,
    ): IPhysics3D =
        createWorld(debugRenderer, backend, onFallback).also { it.solverIterations = solverIterations }

    private fun createWorld(
        debugRenderer: DebugRenderer?,
        backend: PhysicsBackend,
        onFallback: ((PhysicsBackendFallback) -> Unit)?,
    ): IPhysics3D =
        when (backend) {
            PhysicsBackend.BULLET -> BulletPhysics3D(debugRenderer)
            PhysicsBackend.SIMPLE -> SimplePhysics3D()
            PhysicsBackend.JOLT -> when (val failure = loadJolt()) {
                null -> JoltPhysics3D(debugRenderer)
                else -> {
                    onFallback?.invoke(PhysicsBackendFallback(PhysicsBackend.JOLT, PhysicsBackend.BULLET, failure))
                    NativeLibraryLoader().loadNativeLibrary()
                    BulletPhysics3D(debugRenderer)
                }
            }
        }
}

data class PhysicsBackendFallback(val requested: PhysicsBackend, val used: PhysicsBackend, val reason: String)

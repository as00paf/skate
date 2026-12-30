package com.pafoid.skate.engine.render

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

object EngineStats {
    val drawCalls = AtomicInteger(0)

    /** Redundant ones are skipped. */
    val stateChanges = AtomicInteger(0)

    /** Evaluated / skipped by the off-screen throttle in the last update. */
    val animationsUpdated = AtomicInteger(0)
    val animationsSkipped = AtomicInteger(0)

    /** Since start; grows only when a composite changes. */
    val textureComposites = AtomicInteger(0)

    /** Performed / avoided (palette unchanged) this frame. */
    val skinUploads = AtomicInteger(0)
    val skinUploadsSkipped = AtomicInteger(0)

    /** ShadowBlock uploads (ShadowMatrixUbo); programs sharing unchanged matrices add none. */
    val shadowMatrixUploads = AtomicInteger(0)
    val physicsStepTime = AtomicLong(0) // Nanoseconds

    /** Instanced draw calls and the instances they drew this frame. */
    val instancedDraws = AtomicInteger(0)
    val instances = AtomicInteger(0)

    /** Meshes the geometry pass drew through automatic instancing this frame (part of [instances]). */
    val meshesInstanced = AtomicInteger(0)

    /** Meshes the geometry pass left out this frame: outside the camera frustum. */
    val meshesCulled = AtomicInteger(0)

    /** Instances and instanced draws of the vegetation colour pass this frame. */
    val foliageInstances = AtomicInteger(0)
    val foliageDraws = AtomicInteger(0)

    /** Resident detail chunks, chunks waiting to load, upload time and memory. */
    val terrainResidentChunks = AtomicInteger(0)
    val terrainQueued = AtomicInteger(0)
    val terrainUploadNs = AtomicLong(0)
    val terrainGpuBytes = AtomicLong(0)
    val terrainCpuBytes = AtomicLong(0)
    /** Deformation field texels uploaded this frame, trail tiles in memory. */
    val trailTexelsUploaded = AtomicLong(0)
    val trailTiles = AtomicInteger(0)

    /** The same for the trails on meshes. */
    val meshTrailTexelsUploaded = AtomicLong(0)
    val meshTrailTiles = AtomicInteger(0)

    /** `StreamingFocus` bodies frozen because their ground had no collider yet. */
    val terrainFrozenFocus = AtomicInteger(0)
    /** Bytes of remembered scatter state over all terrains. */
    val terrainStateBytes = AtomicLong(0)
    val terrainFarTiles = AtomicInteger(0)

    /** All passes. */
    val terrainTriangles = AtomicInteger(0)

    /** Bytes preallocated by the replay recorder's buffer (0 without a recorder). */
    val replayBytes = AtomicLong(0)

    fun resetDrawCalls() {
        drawCalls.set(0)
        instancedDraws.set(0)
        instances.set(0)
        meshesInstanced.set(0)
        foliageInstances.set(0)
        foliageDraws.set(0)
        terrainTriangles.set(0)
        terrainFarTiles.set(0)
    }

    fun resetStateChanges() {
        stateChanges.set(0)
    }
}

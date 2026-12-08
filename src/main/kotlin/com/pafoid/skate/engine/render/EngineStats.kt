package com.pafoid.skate.engine.render

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

object EngineStats {
    val drawCalls = AtomicInteger(0)

    /** GL state changes actually applied this frame (toggles, VAO and texture binds); redundant ones are skipped. */
    val stateChanges = AtomicInteger(0)

    /** Skinned characters whose animation was evaluated / skipped (off-screen throttle) in the last update. */
    val animationsUpdated = AtomicInteger(0)
    val animationsSkipped = AtomicInteger(0)

    /** Texture composites (tattoo bakes, REN-32) run since start; grows only when a composite changes. */
    val textureComposites = AtomicInteger(0)

    /** Bone palette UBO uploads performed / avoided (palette unchanged since the last upload) this frame. */
    val skinUploads = AtomicInteger(0)
    val skinUploadsSkipped = AtomicInteger(0)
    val physicsStepTime = AtomicLong(0) // Nanoseconds

    /** Instanced draw calls and the instances they drew this frame (REN-29 §4.1). */
    val instancedDraws = AtomicInteger(0)
    val instances = AtomicInteger(0)

    /** Vegetation (REN-29 §4.2): instances and instanced draws of the vegetation colour pass this frame. */
    val foliageInstances = AtomicInteger(0)
    val foliageDraws = AtomicInteger(0)

    /** Terrain streaming (REN-28 §15.5): resident detail chunks, chunks waiting to load, upload time and memory. */
    val terrainResidentChunks = AtomicInteger(0)
    val terrainQueued = AtomicInteger(0)
    val terrainUploadNs = AtomicLong(0)
    val terrainGpuBytes = AtomicLong(0)
    val terrainCpuBytes = AtomicLong(0)
    /** Trails (REN-44 §4): deformation field texels uploaded this frame, trail tiles in memory. */
    val trailTexelsUploaded = AtomicLong(0)
    val trailTiles = AtomicInteger(0)
    /**
     * `StreamingFocus` bodies frozen because their ground had no collider yet (REN-28 §15.5): PHY-28 increments it;
     * the *Big Island* check (task 22) shows it stays 0 at normal speeds.
     */
    val terrainFrozenFocus = AtomicInteger(0)
    /** Bytes of remembered scatter state over all terrains (REN-28 §15.10.4). */
    val terrainStateBytes = AtomicLong(0)
    /** Far-field tiles drawn this frame (REN-28 §15.4). */
    val terrainFarTiles = AtomicInteger(0)

    /** Terrain triangles drawn this frame, all passes (REN-28 §4.1). */
    val terrainTriangles = AtomicInteger(0)

    fun resetDrawCalls() {
        drawCalls.set(0)
        instancedDraws.set(0)
        instances.set(0)
        foliageInstances.set(0)
        foliageDraws.set(0)
        terrainTriangles.set(0)
        terrainFarTiles.set(0)
    }

    fun resetStateChanges() {
        stateChanges.set(0)
    }
}

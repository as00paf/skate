package com.pafoid.skate.engine.terrain

import kotlinx.serialization.Serializable

/**
 * A model (instanced, no behaviour), a prefab (spawned as entities, capped) or a foliage type. Placement is per chunk,
 * seeded `"<seedName>/scatter/<id>/<cx>,<cz>"`, so it is independent of other chunks and rules.
 */
@Serializable
data class ScatterRule(
    /** Names the seed stream and remembered state. */
    val id: String = "rule",
    /** Drawn as instance batches. */
    val model: String = "",
    /** For every part of [model]. */
    val material: String = "",
    /** GUID or path, spawned as entities under the terrain, at most [maxEntities]. */
    val prefab: String = "",
    /**
     * Drawn by the vegetation pass with the type's LODs, wind and shadow rules, never spawned. `engine:foliage/grass`
     * is the built-in grass.
     */
    val foliageType: String = "",
    val densityPer100m2: Float = 1f,
    val minHeight: Float = -1e6f,
    val maxHeight: Float = 1e6f,
    val minSlope: Float = 0f,
    val maxSlope: Float = 35f,
    /** The jittered grid's cell size. */
    val minSpacing: Float = 2f,
    val scaleMin: Float = 0.8f,
    val scaleMax: Float = 1.2f,
    /** Degrees; 360 = any. */
    val yawJitter: Float = 360f,
    /** 0 = upright, 1 = aligned to the ground normal. */
    val alignToNormal: Float = 0f,
    val collider: Boolean = false,
    /** Metres from the camera. */
    val streamRadius: Float = 150f,
    /** Metres; items thin out from here to [streamRadius]. */
    val fadeStart: Float = 100f,
    /** No rocks on the half-pipe. */
    val avoidStamps: Boolean = true,
    val maxEntities: Int = 64,
    /** Game seconds; 0 = never. Taken items never respawn. */
    val respawnAfterSeconds: Float = 0f,
)

/**
 * Terrain-local; yaw in radians. [random] (0..1, seeded) orders distance thinning and feeds instance tint; [key] is
 * stable per chunk and rule.
 */
data class ScatterInstance(
    val rule: Int,
    val key: Int,
    val x: Float,
    val y: Float,
    val z: Float,
    val yaw: Float,
    val scale: Float,
    val nx: Float,
    val ny: Float,
    val nz: Float,
    val random: Float,
)

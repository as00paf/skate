package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.render.vegetation.FoliageRuntime
import com.pafoid.skate.engine.render.vegetation.FoliageType
import com.pafoid.skate.engine.render.vegetation.SurfaceHitMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/** Where a foliage patch's plants stand (REN-29 §3.3). */
@Serializable
enum class FoliagePlacement {
    /** On a plane at the entity's height. */
    FLAT,

    /** On the terrain below (its height field and normal). */
    TERRAIN,

    /** On static colliders below, by vertical rays (§4.6). */
    MESH,
}

/** One kind of plant in a patch: REN-28 §7 scatter rule fields, minus height and slope. */
@Serializable
data class FoliageLayer(
    /** `.skfoliage` asset; blank or [FoliageType.DEFAULT_GRASS_ID] = the built-in grass. */
    var foliageType: String = FoliageType.DEFAULT_GRASS_ID,
    var densityPer100m2: Float = 300f,
    /** Distance between plants (the jittered grid's cell size), in metres. */
    var minSpacing: Float = 0.5f,
    var scaleMin: Float = 0.8f,
    var scaleMax: Float = 1.2f,
    /** Random yaw range in degrees (360 = any). */
    var yawJitter: Float = 360f,
    /** 0 = upright, 1 = aligned to the surface normal. */
    var alignToNormal: Float = 0f,
)

/**
 * A patch of vegetation without terrain scatter (REN-29 §3.3): grass, bushes or trees over an [areaSizeX] ×
 * [areaSizeZ] m rectangle centred on the entity (only its position and yaw are used). Placement is seeded from
 * [seedName], so a patch regenerates identically; the vegetation pass draws it instanced.
 */
@Serializable
data class FoliageComponent(
    var areaSizeX: Float = 10f,
    var areaSizeZ: Float = 10f,
    /** Up to [MAX_LAYERS]; extra entries stay in the file but are ignored. */
    val layers: MutableList<FoliageLayer> = mutableListOf(FoliageLayer()),
    var placement: FoliagePlacement = FoliagePlacement.FLAT,
    /** `MESH` only: rays run from the entity down by this much. */
    var areaHeight: Float = 10f,
    /** `MESH` only: collision layer mask the rays hit. */
    var surfaceLayers: Int = -1,
    /** `MESH` only: the first hit per ray, or every upward-facing hit. */
    var surfaces: SurfaceHitMode = SurfaceHitMode.TOP,
    /** `TERRAIN` and `MESH`: steeper surfaces get no plants (degrees). */
    var maxSlope: Float = 45f,
    /** Random stream name; blank = `"foliage/<entity name>"`. */
    var seedName: String = "",
    /** Changes every placement without changing the name (the inspector's reroll). */
    var seedOffset: Int = 0,
) : Component() {

    @Transient
    val runtime: FoliageRuntime = FoliageRuntime()

    fun effectiveLayers(): List<FoliageLayer> = layers.take(MAX_LAYERS)

    /** The stream name in use: [seedName], or `"foliage/<entity name>"` while it is blank. Never writes [seedName]. */
    fun resolvedSeedName(): String = seedName.ifBlank { "foliage/${gameObject?.name ?: "Foliage"}" }

    companion object {
        const val MAX_LAYERS = 8
    }
}

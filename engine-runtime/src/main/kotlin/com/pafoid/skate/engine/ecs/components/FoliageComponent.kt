package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.render.vegetation.FoliageRuntime
import com.pafoid.skate.engine.render.vegetation.FoliageType
import com.pafoid.skate.engine.render.vegetation.SurfaceHitMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
enum class FoliagePlacement {
    FLAT,

    TERRAIN,

    MESH,
}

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
 * Over an [areaSizeX] × [areaSizeZ] m rectangle centred on the entity (only its position and yaw are used). Placement
 * is seeded from [seedName], so a patch regenerates identically.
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
    var surfaceLayers: Int = -1,
    var surfaces: SurfaceHitMode = SurfaceHitMode.TOP,
    /** `TERRAIN` and `MESH`: steeper surfaces get no plants (degrees). */
    var maxSlope: Float = 45f,
    /** Random stream name; blank = `"foliage/<entity name>"`. */
    var seedName: String = "",
    var seedOffset: Int = 0,
) : Component() {

    @Transient
    val runtime: FoliageRuntime = FoliageRuntime()

    fun effectiveLayers(): List<FoliageLayer> = layers.take(MAX_LAYERS)

    fun resolvedSeedName(): String = seedName.ifBlank { "foliage/${gameObject?.name ?: "Foliage"}" }

    companion object {
        const val MAX_LAYERS = 8
    }
}

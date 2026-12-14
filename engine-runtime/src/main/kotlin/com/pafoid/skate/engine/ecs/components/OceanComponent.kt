package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.environment.GerstnerWave
import com.pafoid.skate.engine.environment.OceanRuntime
import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector2f

/**
 * Infinite and camera-following; only the first enabled one per scene is used. Over a terrain the sea floods only the
 * areas below [seaLevel] connected to the terrain border.
 */
@Serializable
data class OceanComponent(
    /** World Y. */
    var seaLevel: Float = 0f,
    /** Extra entries are ignored. */
    val waves: MutableList<GerstnerWave> = WaterPreset.OCEAN_SWELL.waves(),
    /** Also turns wave 0 into the wind. */
    var windDrivenWaves: Boolean = true,
    /** Or a bundled preset ([WaterMaterials]). */
    var material: String = WaterMaterials.OCEAN,
    /** Of the innermost clipmap ring; each of the 8 rings doubles it. */
    @Range(min = MIN_QUAD_SIZE.toDouble(), max = 8.0, step = 0.05) var quadSize: Float = 0.5f,
    var shoreMask: ShoreMask = ShoreMask.AUTO,
    /** Metres; shallower water scales waves down and crest foam up. */
    @Range(min = 0.0, max = 200.0, step = 0.5) var shoalingDepth: Float = 8f,
    /** m/s on world XZ, for floating bodies and foam scroll. */
    @Contextual
    val current: Vector2f = Vector2f(),
    /** kg/m³. */
    var density: Float = 1025f,
    /** Per second, scaled by the displaced water. */
    var linearDrag: Float = 1f,
    /** Per second, scaled by the submerged fraction. */
    var angularDrag: Float = 0.5f,
    /** Water never casts. */
    var receiveShadows: Boolean = true,
) : Component() {

    /** Shared by the renderer, the underwater view and physics. */
    @Transient
    val runtime: OceanRuntime = OceanRuntime()

    override fun reset() {
        seaLevel = 0f
        waves.clear(); waves.addAll(WaterPreset.OCEAN_SWELL.waves())
        windDrivenWaves = true
        material = WaterMaterials.OCEAN
        quadSize = 0.5f
        shoreMask = ShoreMask.AUTO
        shoalingDepth = 8f
        current.zero()
        density = 1025f; linearDrag = 1f; angularDrag = 0.5f
        receiveShadows = true
    }

    companion object {
        const val MIN_QUAD_SIZE = 0.1f
    }
}

enum class ShoreMask {
    /** Connected to open water; the sea everywhere without a terrain. */
    AUTO,

    /** Land still hides it by depth. */
    NONE,
}

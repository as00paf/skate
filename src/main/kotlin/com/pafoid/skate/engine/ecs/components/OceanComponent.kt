package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.environment.GerstnerWave
import com.pafoid.skate.engine.environment.OceanRuntime
import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector2f

/**
 * The infinite, camera-following ocean (REN-29 §3.5, §6.7). At most one per scene: only the first enabled one is used.
 * It has no position or rotation; [seaLevel] is the world Y of the still surface. Over a REN-28 terrain the sea floods
 * only the areas below [seaLevel] connected to the terrain border ([shoreMask] `AUTO`, `OceanMask`).
 */
@Serializable
data class OceanComponent(
    /** World Y of the still surface, in metres. */
    var seaLevel: Float = 0f,
    /** Up to 4 Gerstner waves, as [WaterComponent.waves]; extra entries are ignored. */
    val waves: MutableList<GerstnerWave> = WaterPreset.OCEAN_SWELL.waves(),
    /** Scales wave amplitudes with the wind speed and turns wave 0 into the wind. */
    var windDrivenWaves: Boolean = true,
    /** `.skmat` with schema `"water"`, or a bundled preset ([WaterMaterials]). */
    var material: String = WaterMaterials.OCEAN,
    /** Quad size of the innermost clipmap ring, in metres; each of the 8 rings doubles it. */
    @Range(min = MIN_QUAD_SIZE.toDouble(), max = 8.0, step = 0.05) var quadSize: Float = 0.5f,
    /** `AUTO`: the sea floods the terrain only where connected to open water. `NONE`: the sea is everywhere. */
    var shoreMask: ShoreMask = ShoreMask.AUTO,
    /** Water shallower than this scales waves down and crest foam up, in metres. */
    @Range(min = 0.0, max = 200.0, step = 0.5) var shoalingDepth: Float = 8f,
    /** Constant drift (m/s, world XZ) for floating bodies and foam scroll. */
    @Contextual
    val current: Vector2f = Vector2f(),
    /** Fluid density in kg/m³ (buoyancy). */
    var density: Float = 1025f,
    /** Linear drag per second, scaled by the displaced water. */
    var linearDrag: Float = 1f,
    /** Angular drag per second, scaled by the submerged fraction. */
    var angularDrag: Float = 0.5f,
    /** Sun shadows on the surface; water never casts. */
    var receiveShadows: Boolean = true,
) : Component() {

    /** Not serialized: the sea mask and waves shared by the renderer, the underwater view and physics. */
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

/** Where the ocean floods (REN-29 §3.5). */
enum class ShoreMask {
    /** Below sea level and connected to the terrain border; the sea everywhere without a terrain. */
    AUTO,

    /** The sea everywhere, terrain or not (land still hides it by depth). */
    NONE,
}

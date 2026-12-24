package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.environment.GerstnerWave
import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import org.joml.Vector2f

/**
 * [sizeX] × [sizeZ] m centred on the Transform (only position and yaw are used). `BuoyancySystem` floats bodies in it
 * with the same waves and clock.
 */
@Serializable
data class WaterComponent(
    var sizeX: Float = 20f,
    var sizeZ: Float = 20f,
    /** Buoyancy bounds and the absorption fallback. */
    var depth: Float = 2f,
    /** Extra entries are ignored. */
    val waves: MutableList<GerstnerWave> = WaterPreset.LAKE.waves(),
    /** Also turns wave 0 into the wind. */
    var windDrivenWaves: Boolean = false,
    /** m/s on XZ: scrolls detail normals and foam, and drags floating bodies. */
    @Contextual
    val flowVelocity: Vector2f = Vector2f(),
    /** Or a bundled preset ([WaterMaterials]). */
    var material: String = WaterMaterials.DEFAULT,
    /** Metres, near the camera. */
    var quadSize: Float = 0.5f,
    /** kg/m³. */
    var density: Float = 1000f,
    /** Per second, scaled by the submerged fraction. */
    var linearDrag: Float = 1f,
    /** Per second, scaled by the submerged fraction. */
    var angularDrag: Float = 0.5f,
    /** Water never casts. */
    var receiveShadows: Boolean = true,
    /** Over an ocean, the ocean is neither drawn nor queried inside this rectangle. */
    var cutsOcean: Boolean = true,
    /** The ambience and splash fields use the engine default (`AudioSystem.waterAudio`) when null. */
    var ambienceClip: String? = null,
    var ambienceVolume: Float? = null,
    /** Metres from the edge. */
    var ambienceMinDistance: Float? = null,
    /** Metres from the edge. */
    var ambienceMaxDistance: Float? = null,
    /** Picked at random per splash. */
    var splashClips: List<String>? = null,
    var splashVolume: Float? = null,
    var splashMinDistance: Float? = null,
    var splashMaxDistance: Float? = null,
) : Component() {

    fun applyPreset(preset: WaterPreset) {
        waves.clear()
        waves.addAll(preset.waves())
        flowVelocity.set(preset.flow, 0f)
        material = preset.material
    }

    override fun reset() {
        sizeX = 20f; sizeZ = 20f; depth = 2f
        applyPreset(WaterPreset.LAKE)
        windDrivenWaves = false
        quadSize = 0.5f
        density = 1000f; linearDrag = 1f; angularDrag = 0.5f
        receiveShadows = true; cutsOcean = true
        ambienceClip = null; ambienceVolume = null; ambienceMinDistance = null; ambienceMaxDistance = null
        splashClips = null; splashVolume = null; splashMinDistance = null; splashMaxDistance = null
    }
}

/** The renderer knows them without a file. */
object WaterMaterials {
    const val DEFAULT = "engine:Materials/water_default.skmat"
    const val POOL = "engine:Materials/water_pool.skmat"
    const val OCEAN = "engine:Materials/water_ocean.skmat"

    val ALL = listOf(DEFAULT, POOL, OCEAN)
}

enum class WaterPreset(val flow: Float, val material: String) {
    CALM_POOL(0f, WaterMaterials.POOL),
    LAKE(0f, WaterMaterials.DEFAULT),
    OCEAN_SWELL(0f, WaterMaterials.OCEAN),
    RIVER(1f, WaterMaterials.DEFAULT);

    fun waves(): MutableList<GerstnerWave> = when (this) {
        CALM_POOL -> mutableListOf(
            GerstnerWave(directionDeg = 20f, wavelength = 3f, amplitude = 0.01f, steepness = 0.2f),
            GerstnerWave(directionDeg = 110f, wavelength = 1.7f, amplitude = 0.006f, steepness = 0.2f),
        )
        LAKE -> mutableListOf(
            GerstnerWave(directionDeg = 30f, wavelength = 8f, amplitude = 0.06f, steepness = 0.4f),
            GerstnerWave(directionDeg = 75f, wavelength = 4.5f, amplitude = 0.03f, steepness = 0.4f),
            GerstnerWave(directionDeg = -20f, wavelength = 2.3f, amplitude = 0.015f, steepness = 0.3f),
        )
        OCEAN_SWELL -> mutableListOf(
            GerstnerWave(directionDeg = 0f, wavelength = 40f, amplitude = 0.6f, steepness = 0.6f),
            GerstnerWave(directionDeg = 25f, wavelength = 18f, amplitude = 0.25f, steepness = 0.6f),
            GerstnerWave(directionDeg = -35f, wavelength = 9f, amplitude = 0.1f, steepness = 0.5f),
            GerstnerWave(directionDeg = 60f, wavelength = 4f, amplitude = 0.04f, steepness = 0.4f),
        )
        RIVER -> mutableListOf(
            GerstnerWave(directionDeg = 90f, wavelength = 2.5f, amplitude = 0.02f, steepness = 0.3f),
            GerstnerWave(directionDeg = 60f, wavelength = 1.2f, amplitude = 0.01f, steepness = 0.3f),
        )
    }
}

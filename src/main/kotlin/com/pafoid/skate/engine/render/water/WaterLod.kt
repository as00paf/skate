package com.pafoid.skate.engine.render.water

import com.pafoid.skate.engine.render.lod.LodSettings
import com.pafoid.skate.engine.render.lod.ScreenErrorLod

/** The error of skipping vertices grows with the step and the wave amplitude, so flat water coarsens quickly. */
object WaterLod {
    const val MAX_PIXEL_ERROR = 2f

    /** Metres per level. */
    fun errors(quadSize: Float, totalAmplitude: Float, out: FloatArray = FloatArray(WaterMeshBuilder.LOD_STEPS.size)): FloatArray {
        val roughness = MIN_ROUGHNESS + totalAmplitude
        for (i in out.indices) out[i] = quadSize * (WaterMeshBuilder.LOD_STEPS[i] - 1) * roughness
        return out
    }

    fun select(errors: FloatArray, distance: Float, projectionScale: Float, settings: LodSettings.Values = LodSettings.current()): Int =
        LodSettings.biased(ScreenErrorLod.select(errors, distance, projectionScale, MAX_PIXEL_ERROR * settings.pixelErrorScale), settings.bias, errors.size)

    /** Even mirror-flat water keeps some detail for reflections and foam. */
    private const val MIN_ROUGHNESS = 0.05f
}

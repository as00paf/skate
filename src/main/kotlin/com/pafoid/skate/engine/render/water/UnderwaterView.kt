package com.pafoid.skate.engine.render.water

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.environment.OceanRuntime
import com.pafoid.skate.engine.environment.WaterWaves
import com.pafoid.skate.engine.render.fog.FogUniforms
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * The underwater view (REN-29 §6.6, task 12; REN-39): finds the water the camera is in, if any, and turns its material
 * into the frame's [FogUniforms.UnderwaterFog]. It works for bounded water and the ocean, and for any camera.
 *
 * - **Detection:** bounded waters first (the same rectangle and waves as `WaterQueries`): the camera is under one when
 *   it is inside its rectangle, below the moving surface and above its floor. A bounded water that cuts the ocean hides
 *   the ocean there. Then the ocean: below its moving surface where the [com.pafoid.skate.engine.environment.OceanMask]
 *   says sea. Physics sees no faded waves either, so what you see from below is what floats.
 * - **Fog:** the material's `deepColor` lit like the water body in `water.glsl` (ambient plus sun), mapped to display
 *   space like the shaders' output, with density 1 / `absorptionDistance`: Beer–Lambert, as seen from above.
 *
 * No caustics, god rays or particles; underwater audio is an AUD follow-up.
 */
class UnderwaterView(private val renderer: WaterRenderer) {
    private val draws = ArrayList<WaterRenderer.Draw>()
    private val waves = WaterWaves()
    private val fog = FogUniforms.UnderwaterFog()
    private val light = Vector3f()
    private val params = java.util.IdentityHashMap<WaterMaterial, FloatArray>()

    /** The water the camera was in at the last [update] (its game object), or null. */
    var source: GameObject? = null
        private set

    /**
     * The fog for a camera at ([x], [y], [z]) at time [t] in the scene under [root], or null above water. The returned
     * object is reused by the next call.
     */
    fun update(root: GameObject, x: Float, y: Float, z: Float, t: Float, env: EnvironmentComponent?, sun: DirectionalLightComponent?): FogUniforms.UnderwaterFog? {
        source = null
        val material = materialAt(root, x, y, z, t, env) ?: return null
        // deep colour rgb and absorption distance, read once per material (param() copies); reloads make new materials
        if (params.size > MAX_CACHED) params.clear()
        val p = params.getOrPut(renderer.material(material)) {
            val m = renderer.material(material)
            m.param(WaterSchema.Param.DEEP_COLOR).copyOf(4).also { it[3] = m.param(WaterSchema.Param.ABSORPTION_DISTANCE)[0] }
        }
        bodyLight(env, sun, light)
        fog.color.set(display(p[0] * light.x), display(p[1] * light.y), display(p[2] * light.z))
        fog.density = 1f / max(p[3], MIN_ABSORPTION)
        return fog
    }

    /** The material of the water the camera is in, or null; sets [source] and [FogUniforms.UnderwaterFog.surfaceY]. */
    private fun materialAt(root: GameObject, x: Float, y: Float, z: Float, t: Float, env: EnvironmentComponent?): String? {
        renderer.collect(root, draws)
        var oceanCut = false
        for (draw in draws) {
            val water = draw.water
            val mtx = draw.transform.worldMatrix
            val yaw = WaterRenderer.yawOf(mtx)
            val dx = x - mtx.m30(); val dz = z - mtx.m32()
            val c = cos(yaw); val s = sin(yaw)
            if (abs(dx * c - dz * s) > water.sizeX * 0.5f || abs(dx * s + dz * c) > water.sizeZ * 0.5f) continue
            waves.configure(water.waves, water.windDrivenWaves, env?.windSpeed ?: 0f, env?.windDirection ?: 0f)
            val surface = mtx.m31() + waves.heightAt(x, z, t)
            if (y < surface && y > mtx.m31() - water.depth) {
                source = draw.go
                fog.surfaceY = surface
                draws.clear()
                return water.material
            }
            if (water.cutsOcean) oceanCut = true
        }
        draws.clear()
        if (oceanCut) return null
        val ocean = OceanRuntime.find(root) ?: return null
        val runtime = ocean.runtime
        runtime.refresh(ocean, OceanRuntime.findTerrain(root), env)
        if (y > ocean.seaLevel + runtime.waves.totalAmplitude) return null
        val surface = runtime.surfaceY(x, z, t)
        if (surface.isNaN() || y >= surface) return null
        source = ocean.gameObject
        fog.surfaceY = surface
        return ocean.material
    }

    companion object {
        /** Absorption distances under this (m) are clamped: fog that thick hides everything a metre away anyway. */
        const val MIN_ABSORPTION = 0.1f
        private const val MAX_CACHED = 32

        /** Light reaching the water body, as `water.glsl`'s `bodyLight` without the sky term: ambient plus sun. */
        fun bodyLight(env: EnvironmentComponent?, sun: DirectionalLightComponent?, out: Vector3f): Vector3f {
            if (env?.enabled == true) env.ambient(out) else out.zero()
            if (sun != null) {
                val up = max(-sun.direction.y, 0f)
                out.add(sun.color.x * sun.intensity * up, sun.color.y * sun.intensity * up, sun.color.z * sun.intensity * up)
            }
            return out
        }

        /** Linear radiance to the shaders' display output: Reinhard, then gamma 2.2 (fog mixes in display space). */
        fun display(v: Float): Float = (v / (v + 1f)).pow(1f / 2.2f)
    }
}

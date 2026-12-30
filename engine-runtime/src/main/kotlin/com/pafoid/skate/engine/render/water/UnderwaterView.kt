package com.pafoid.skate.engine.render.water

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.environment.OceanRuntime
import com.pafoid.skate.engine.environment.WaterWaves
import com.pafoid.skate.engine.render.fog.FogUniforms
import com.pafoid.skate.engine.render.post.ToneUniforms
import org.joml.Vector3f
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Bounded waters first (one that cuts the ocean hides it), then the ocean's mask. Physics sees no faded waves either,
 * so what you see from below is what floats.
 */
class UnderwaterView(private val renderer: WaterRenderer) {
    private val draws = ArrayList<WaterRenderer.Draw>()
    private val waves = WaterWaves()
    private val fog = FogUniforms.UnderwaterFog()
    private val light = Vector3f()

    /** Read once per material: param() copies, and a reload makes a new material. */
    private val params = IdentityHashMap<WaterMaterial, FloatArray>()

    /** Its game object, or null. */
    var source: GameObject? = null
        private set

    /** Null above water. The returned object is reused by the next call. */
    fun update(root: GameObject, x: Float, y: Float, z: Float, t: Float, env: EnvironmentComponent?, sun: DirectionalLightComponent?): FogUniforms.UnderwaterFog? {
        source = null
        val material = materialAt(root, x, y, z, t, env) ?: return null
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

    /** Sets [source] and [FogUniforms.UnderwaterFog.surfaceY]. */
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
        /** Fog that thick hides everything a metre away anyway. */
        const val MIN_ABSORPTION = 0.1f
        private const val MAX_CACHED = 32

        /** As `water.glsl`'s `bodyLight` without the sky term. */
        fun bodyLight(env: EnvironmentComponent?, sun: DirectionalLightComponent?, out: Vector3f): Vector3f {
            if (env?.enabled == true) env.ambient(out) else out.zero()
            if (sun != null) {
                val up = max(-sun.currentDirection.y, 0f)
                val color = sun.currentColor
                val level = sun.currentIntensity * up
                out.add(color.x * level, color.y * level, color.z * level)
            }
            return out
        }

        /** The scene's tone curve and gamma: fog mixes in display space. */
        fun display(v: Float): Float = ToneUniforms.curve.map(v, ToneUniforms.exposure)
    }
}

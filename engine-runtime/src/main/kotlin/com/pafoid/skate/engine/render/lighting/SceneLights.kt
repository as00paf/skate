package com.pafoid.skate.engine.render.lighting

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.SpotLightComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getAllComponents
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.ShaderLimits
import org.joml.Vector3f
import kotlin.math.cos
import kotlin.math.max

object SceneLights {
    /**
     * Point lights then spot lights, in a stable order, so the shadow and geometry passes agree on light indices. Above
     * [limit] (the `LightBlock` size), only the [limit] nearest [camera] stay, in the same order: the lighting shader
     * indexes no further. Both passes pass the frame's camera, so they keep the same lights.
     */
    fun collect(scene: Scene, out: MutableList<LightData>, camera: Vector3f? = null, limit: Int = deviceLimit()): MutableList<LightData> {
        out.clear()
        scene.getAllComponents<PointLightComponent>()
            .filter { it.enabled && it.gameObject?.isVisible == true }
            .mapNotNullTo(out) { it.gameObject?.let(::point) }
        scene.getAllComponents<SpotLightComponent>()
            .filter { it.enabled && it.gameObject?.isVisible == true }
            .mapNotNullTo(out) { it.gameObject?.let(::spot) }
        return keepNearest(out, limit, camera)
    }

    /** `LightBlock` lights on the current device (fewer on GL ES 3.0). */
    fun deviceLimit(): Int = RhiContext.shaderLimit(ShaderLimits.MAX_LIGHTS, LightPacking.MAX_LIGHTS)

    /**
     * Drops the farthest from [camera] until [limit] remain, ranked as LocalShadows ranks them (distance to the range
     * sphere, then to the light); the last of equals goes first. No camera: the first [limit]. Allocation-free.
     */
    fun keepNearest(lights: MutableList<LightData>, limit: Int, camera: Vector3f?): MutableList<LightData> {
        val keep = limit.coerceAtLeast(0)
        if (camera == null) {
            while (lights.size > keep) lights.removeAt(lights.lastIndex)
            return lights
        }
        while (lights.size > keep) {
            var worst = 0
            for (i in 1 until lights.size) if (!farther(lights[worst], lights[i], camera)) worst = i
            lights.removeAt(worst)
        }
        return lights
    }

    /** Whether [a] ranks strictly after [b]. */
    private fun farther(a: LightData, b: LightData, camera: Vector3f): Boolean {
        val outsideA = max(0f, a.position.distance(camera) - a.range)
        val outsideB = max(0f, b.position.distance(camera) - b.range)
        if (outsideA != outsideB) return outsideA > outsideB
        return a.position.distanceSquared(camera) > b.position.distanceSquared(camera)
    }

    fun point(go: GameObject): LightData? {
        val t = go.getComponent<Transform>() ?: return null
        val l = go.getComponent<PointLightComponent>() ?: return null
        return LightData(
            LightType.POINT, Vector3f(t.worldMatrix.getTranslation(Vector3f())), Vector3f(),
            Vector3f(l.color).mul(l.intensity), l.constant, l.linear, l.quadratic,
        ).also { it.castsShadows = l.castsShadows }
    }

    /** The component stores cone angles in degrees; the shader wants cosines. */
    fun spot(go: GameObject): LightData? {
        val t = go.getComponent<Transform>() ?: return null
        val l = go.getComponent<SpotLightComponent>() ?: return null
        return LightData(
            LightType.SPOT, Vector3f(t.worldMatrix.getTranslation(Vector3f())), Vector3f(l.direction),
            Vector3f(l.color).mul(l.intensity), l.constant, l.linear, l.quadratic,
            cos(Math.toRadians(l.cutOff.toDouble())).toFloat(), cos(Math.toRadians(l.outerCutOff.toDouble())).toFloat(),
        )
    }
}

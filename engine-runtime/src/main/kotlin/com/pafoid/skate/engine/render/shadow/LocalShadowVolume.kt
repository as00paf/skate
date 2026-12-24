package com.pafoid.skate.engine.render.shadow

import com.pafoid.skate.engine.render.lighting.LightData
import com.pafoid.skate.engine.render.lighting.LightType
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector4f
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The part of the world one spot or point light layer can show: its light view within the light's range, and for a spot
 * only the lit cone. A caster it rejects leaves no depth that a lit receiver samples.
 */
class LocalShadowVolume {
    private val position = Vector3f()
    private val direction = Vector3f()
    private val planes = Array(SIDES + 1) { Vector4f() }
    private var range = 0f
    private var coneSin = 0f
    private var coneCos = 0f
    private var cone = false

    /** [coneMargin]: radians a receiver at the cone's edge samples outside it ([samplingMargin]). */
    fun set(light: LightData, matrix: Matrix4f, coneMargin: Float): LocalShadowVolume {
        position.set(light.position)
        range = light.range
        matrix.frustumPlane(Matrix4f.PLANE_NX, planes[0])
        matrix.frustumPlane(Matrix4f.PLANE_PX, planes[1])
        matrix.frustumPlane(Matrix4f.PLANE_NY, planes[2])
        matrix.frustumPlane(Matrix4f.PLANE_PY, planes[3])
        planes[SIDES].set(matrix.m03(), matrix.m13(), matrix.m23(), matrix.m33()).div(
            sqrt(matrix.m03() * matrix.m03() + matrix.m13() * matrix.m13() + matrix.m23() * matrix.m23()),
        )
        val half = acos(light.cosOuter.coerceIn(-1f, 1f)) + coneMargin
        cone = light.type == LightType.SPOT && half < PI.toFloat() / 2f &&
            light.direction.lengthSquared() > MIN_DIRECTION
        if (cone) {
            direction.set(light.direction).normalize()
            coneSin = sin(half)
            coneCos = cos(half)
        }
        return this
    }

    /** Casters nearer than the near plane count: depth clamping keeps them. */
    fun intersects(center: Vector3f, radius: Float): Boolean {
        val reach = range + radius
        return position.distanceSquared(center) <= reach * reach && inView(center, radius) &&
            (!cone || inCone(center, radius))
    }

    private fun inView(center: Vector3f, radius: Float): Boolean {
        for (p in planes) if (p.x * center.x + p.y * center.y + p.z * center.z + p.w < -radius) return false
        return true
    }

    private fun inCone(center: Vector3f, radius: Float): Boolean {
        val along = (center.x - position.x) * direction.x + (center.y - position.y) * direction.y +
            (center.z - position.z) * direction.z
        val aside = sqrt(max(0f, position.distanceSquared(center) - along * along))
        return aside * coneCos - along * coneSin <= radius
    }

    companion object {
        private const val SIDES = 4
        private const val MIN_DIRECTION = 1e-12f

        /**
         * The angle the shader's normal offset and its filter kernel can add to a receiver's direction from the light.
         */
        fun samplingMargin(tanHalfFov: Float, resolution: Int, pcfRadius: Int): Float =
            LocalShadows.texelWorldSize(1f, tanHalfFov, resolution) * (2f + 1.5f * pcfRadius)
    }
}

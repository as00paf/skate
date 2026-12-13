package com.pafoid.skate.engine.render.shadow

import com.pafoid.skate.engine.render.rhi.RhiTexture
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector4f
import kotlin.math.abs

/** [consume] hands it over once, so a disabled shadow pass leaves the next geometry pass without stale shadows. */
class ShadowFrame {
    var valid = false
        private set

    var quality: ShadowQualityLevel = ShadowQualityLevel.DEFAULT
    var cascadeCount = 0
    val cascades = Array(CascadeSplits.MAX_CASCADES) { CascadeFit() }

    /** `splits[0]` is the camera near plane. */
    val splits = FloatArray(CascadeSplits.MAX_CASCADES + 1)
    var cascadeTexture: RhiTexture? = null
    var cascadeResolution = 0

    val localSlots = ArrayList<LocalShadowSlot>(LocalShadows.MAX_SHADOWED_LIGHTS)
    val localMatrices = Array(LocalShadows.MAX_LAYERS) { Matrix4f() }
    var localTexture: RhiTexture? = null
    var localResolution = 0

    /** Metres. */
    var extraDepthBias = 0f
    var extraNormalOffset = 0f

    fun publish() { valid = true }

    fun reset() {
        valid = false
        cascadeCount = 0
        localSlots.clear()
    }

    fun consume(): Boolean {
        val was = valid
        valid = false
        return was
    }
}

object ShadowCulling {
    private val tmp = Vector4f() // render thread only

    /**
     * Casters nearer to the light than the box are kept: depth clamping flattens them onto the near plane
     * ("pancaking").
     */
    fun intersectsCascade(fit: CascadeFit, center: Vector3f, radius: Float): Boolean {
        if (fit.radius <= 0f) return false
        fit.matrix.transform(tmp.set(center, 1f))
        val rxy = radius / fit.radius
        val rz = 2f * radius / fit.depthRange
        return abs(tmp.x) <= 1f + rxy && abs(tmp.y) <= 1f + rxy && tmp.z <= 1f + rz
    }

    fun intersectsLight(lightPosition: Vector3f, range: Float, center: Vector3f, radius: Float): Boolean {
        val r = range + radius
        return lightPosition.distanceSquared(center) <= r * r
    }
}

package com.pafoid.skate.engine.animation

import kotlinx.serialization.Serializable
import org.joml.FrustumIntersection
import org.joml.Matrix4f
import org.joml.Vector3f

interface AnimationVisibility {
    /** Called once per frame before any [isVisible] query. */
    fun beginFrame() {}
    fun isVisible(center: Vector3f, radius: Float): Boolean

    /** Null when distance LOD should not apply. */
    fun viewerPosition(out: Vector3f): Vector3f? = null
}

/** Refreshed each frame from [matrices] (`projection`, `view`). */
class FrustumVisibility(private val matrices: () -> Pair<Matrix4f, Matrix4f>) : AnimationVisibility {
    private val frustum = FrustumIntersection()
    private val viewProjection = Matrix4f()
    private val viewer = Vector3f()

    override fun beginFrame() {
        val (projection, view) = matrices()
        update(projection, view)
    }

    fun update(projection: Matrix4f, view: Matrix4f) {
        frustum.set(projection.mul(view, viewProjection))
        view.originAffine(viewer)
    }

    override fun viewerPosition(out: Vector3f): Vector3f = out.set(viewer)

    override fun isVisible(center: Vector3f, radius: Float) =
        frustum.testSphere(center.x, center.y, center.z, radius)
}

/** Rates are updates per second; 0 means every frame. */
@Serializable
data class AnimationLodSettings(
    val enabled: Boolean = true,
    val nearDistance: Float = 15f,
    val farDistance: Float = 40f,
    val midRate: Float = 30f,
    val farRate: Float = 10f,
    val offscreenRate: Float = 4f,
) {
    /** Seconds; 0 updates every frame. Null [distance] (no camera) skips the distance bands. */
    fun intervalFor(visible: Boolean, distance: Float?): Float {
        if (!enabled) return 0f
        val rate = when {
            !visible -> offscreenRate
            distance == null || distance <= nearDistance -> 0f
            distance <= farDistance -> midRate
            else -> farRate
        }
        return if (rate > 0f) 1f / rate else 0f
    }

    fun sanitized(): AnimationLodSettings {
        val near = nearDistance.coerceAtLeast(0f)
        return copy(
            nearDistance = near,
            farDistance = farDistance.coerceAtLeast(near),
            midRate = midRate.coerceAtLeast(0f),
            farRate = farRate.coerceAtLeast(0f),
            offscreenRate = offscreenRate.coerceAtLeast(0f),
        )
    }
}

/**
 * Skipped frames accumulate time and the next update simulates all of it, so playback stays in sync (and shadows of
 * off-screen casters never freeze for long).
 */
class AnimationUpdateGate {
    private var accumulated = 0f

    /** 0 when the update should be skipped; [interval] 0 never skips. */
    fun consume(interval: Float, dt: Float): Float {
        accumulated += dt
        if (accumulated >= interval) {
            val out = accumulated
            accumulated = 0f
            return out
        }
        return 0f
    }
}

package com.pafoid.skate.engine.animation

import kotlinx.serialization.Serializable
import org.joml.FrustumIntersection
import org.joml.Matrix4f
import org.joml.Vector3f

/** Answers whether a world-space bounding sphere can be seen by the active camera. */
interface AnimationVisibility {
    /** Called once per frame before any [isVisible] query. */
    fun beginFrame() {}
    fun isVisible(center: Vector3f, radius: Float): Boolean

    /** The camera's world position in [out], or null when distance LOD should not apply. */
    fun viewerPosition(out: Vector3f): Vector3f? = null
}

/** Frustum test against the camera's `projection * view`, refreshed each frame from [matrices]. */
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

/**
 * Distance and visibility update rates of one animated object. Within [nearDistance] of the camera it updates every
 * frame, up to [farDistance] at [midRate] updates per second, beyond it at [farRate], and off-screen at [offscreenRate].
 * A rate of 0 means every frame.
 */
@Serializable
data class AnimationLodSettings(
    val enabled: Boolean = true,
    val nearDistance: Float = 15f,
    val farDistance: Float = 40f,
    val midRate: Float = 30f,
    val farRate: Float = 10f,
    val offscreenRate: Float = 4f,
) {
    /** Seconds between updates; 0 updates every frame. [distance] null (no camera) skips the distance bands. */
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

    /** Keeps distances and rates non-negative and the far distance at or beyond the near one. */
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
 * Per-object update throttle. Skipped frames accumulate time and the next update simulates the whole accumulated
 * delta, so playback stays in sync (and shadows/reflections of off-screen casters never freeze for long).
 */
class AnimationUpdateGate {
    private var accumulated = 0f

    /** Returns the delta to simulate this frame, or 0 when the update should be skipped; [interval] 0 never skips. */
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

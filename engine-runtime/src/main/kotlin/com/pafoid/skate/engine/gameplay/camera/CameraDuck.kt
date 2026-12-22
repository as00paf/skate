package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.freeFlyForward
import com.pafoid.skate.engine.utils.CameraMotion
import org.joml.Vector3f

/** How far a sphere rises from one point to another before it meets a ceiling: fraction 0..1, or null when clear. */
fun interface CeilingProbe {
    fun cast(from: Vector3f, to: Vector3f, radius: Float): Float?
}

/**
 * How far a follow camera has ducked below its usual pose to stay under a low ceiling: metres off the pivot, degrees
 * off the pitch. It is laid over the pose the player's orbit and settings ask for, which it never changes.
 */
class CameraDuck {
    var pivotDrop = 0f
        private set
    var pitchDrop = 0f
        private set

    private var wantedPivotDrop = 0f
    private var wantedPitchDrop = 0f

    private var lowHeight = Float.NaN

    /**
     * The drops the arm is swept with. A camera still on its way down sweeps from where it is going, because its pivot
     * may be inside the ceiling until it gets there.
     */
    val sweptPivotDrop: Float get() = maxOf(pivotDrop, wantedPivotDrop)
    val sweptPitchDrop: Float get() = maxOf(pitchDrop, wantedPitchDrop)

    /**
     * Ducks as soon as a ceiling is low over the target or the lagging pivot, only as far as the arm needs, and stays
     * down until the arm is clear again. [snap] takes the new pose at once.
     */
    fun update(camera: FollowCameraComponent, target: FollowTarget, arm: SphereProbe?, ceiling: CeilingProbe?, snap: Boolean, dt: Float) {
        val low = if (camera.collision && camera.duckUnderCeilings && arm != null && ceiling != null) {
            lowestPivot(camera, target, ceiling)
        } else {
            null
        }
        if (low != null) lowHeight = low
        if (arm == null || lowHeight.isNaN() || !camera.duckUnderCeilings || !camera.collision) {
            release()
        } else {
            choosePose(camera, arm, overhead = low != null)
        }
        val k = if (snap || camera.duckSharpness <= 0f) 1f else CameraMotion.smoothing(camera.duckSharpness, dt)
        pivotDrop += (wantedPivotDrop - pivotDrop) * k
        pitchDrop += (wantedPitchDrop - pitchDrop) * k
    }

    private fun release() {
        lowHeight = Float.NaN
        wantedPivotDrop = 0f
        wantedPitchDrop = 0f
    }

    private fun choosePose(camera: FollowCameraComponent, arm: SphereProbe, overhead: Boolean) {
        val s = camera.state
        val fullPivotDrop = (s.pivotHeight - lowHeight).coerceAtLeast(0f)
        val fullPitchDrop = s.pitch.coerceAtLeast(0f)
        val reaches = FloatArray(POSES + 1) { step ->
            val k = step / POSES.toFloat()
            reach(camera, arm, if (overhead) fullPivotDrop else fullPivotDrop * k, fullPitchDrop * k)
        }
        val bestStep = if (reaches.last() >= s.distance) highestReachable(reaches, s.distance) else longestReach(reaches)
        if (!overhead && bestStep == 0) return release()
        val k = bestStep / POSES.toFloat()
        wantedPivotDrop = if (overhead) fullPivotDrop else fullPivotDrop * k
        wantedPitchDrop = fullPitchDrop * k
    }

    /** The highest pose with nothing in the way between it and the lowest one, so the arm never rises through a roof. */
    private fun highestReachable(reaches: FloatArray, distance: Float): Int = reaches.indexOfLast { it < distance } + 1

    private fun longestReach(reaches: FloatArray): Int {
        var best = 0
        for (step in reaches.indices) if (reaches[step] > reaches[best] + MIN_ARM_GAIN) best = step
        return best
    }

    private fun reach(camera: FollowCameraComponent, arm: SphereProbe, pivotDrop: Float, pitchDrop: Float): Float {
        val s = camera.state
        val from = Vector3f(s.pivot).sub(0f, pivotDrop, 0f)
        val to = Vector3f(from).fma(-s.distance, freeFlyForward(Vector3f(s.pitch - pitchDrop, s.yaw, 0f)))
        return SpringArm.clampedLength(s.distance, arm.cast(from, to, camera.probeRadius), 0f)
    }

    private fun lowestPivot(camera: FollowCameraComponent, target: FollowTarget, ceiling: CeilingProbe): Float? {
        val s = camera.state
        val atTarget = pivotUnder(camera, target.position, ceiling)
        val atPivot = pivotUnder(camera, Vector3f(s.pivot).sub(0f, s.pivotHeight, 0f), ceiling)
        return listOfNotNull(atTarget, atPivot).minOrNull()
    }

    private fun pivotUnder(camera: FollowCameraComponent, feet: Vector3f, ceiling: CeilingProbe): Float? {
        val bottom = camera.probeRadius + CONTACT_MARGIN
        val top = camera.state.pivotHeight + camera.duckHeadroom
        if (top <= bottom) return null
        val hit = ceiling.cast(Vector3f(feet).add(0f, bottom, 0f), Vector3f(feet).add(0f, top, 0f), camera.probeRadius)
        return hit?.let { bottom + it.coerceIn(0f, 1f) * (top - bottom) - CONTACT_MARGIN }
    }

    private companion object {
        const val POSES = 6
        const val MIN_ARM_GAIN = 0.05f
        const val CONTACT_MARGIN = 0.05f
    }
}

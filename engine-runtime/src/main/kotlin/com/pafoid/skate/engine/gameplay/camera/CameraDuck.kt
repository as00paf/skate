package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.freeFlyForward
import com.pafoid.skate.engine.utils.CameraMotion
import org.joml.Vector3f

/**
 * How far a follow camera has ducked below its usual pose to stay under a low ceiling: metres off the pivot, degrees
 * off the pitch. It is laid over the pose the player's orbit and settings ask for, which it never changes. Monkey bars
 * over the target count up to the camera's height. The ones he hangs from ([FollowTarget.barsHeight]) are a ceiling
 * without an end, so they never come between the camera and his hands.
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
    fun update(camera: FollowCameraComponent, target: FollowTarget, probe: SphereProbe?, snap: Boolean, dt: Float) {
        val arm = probe?.takeIf { camera.collision && camera.duckUnderCeilings }
        val low = arm?.let { lowestPivot(camera, target, it) }
        if (low != null) lowHeight = low
        if (arm == null || lowHeight.isNaN()) {
            release()
        } else {
            choosePose(camera, arm, overhead = low != null, underBars = target.barsHeight != null)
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

    private fun choosePose(camera: FollowCameraComponent, arm: SphereProbe, overhead: Boolean, underBars: Boolean) {
        val s = camera.state
        val pivotHeight = s.pivotHeight + s.aim.y
        val fullPivotDrop = (pivotHeight - lowHeight).coerceAtLeast(0f)
        val fullPitchDrop = s.pitch.coerceAtLeast(0f)
        val reaches = FloatArray(POSES + 1) { step ->
            val k = step / POSES.toFloat()
            val pivotDrop = if (overhead) fullPivotDrop else fullPivotDrop * k
            val reach = reach(camera, arm, pivotDrop, fullPitchDrop * k)
            if (underBars) {
                minOf(reach, reachUnderBars(pivotHeight - pivotDrop, s.pitch - fullPitchDrop * k))
            } else {
                reach
            }
        }
        val levelIsClear = reaches.last() >= s.distance
        val bestStep = if (levelIsClear) highestReachable(reaches, s.distance) else longestReach(reaches)
        if (!overhead && bestStep == 0) return release()
        val k = bestStep / POSES.toFloat()
        wantedPivotDrop = if (overhead) fullPivotDrop else fullPivotDrop * k
        wantedPitchDrop = fullPitchDrop * k
    }

    /** The highest pose with nothing between it and the lowest one: the arm never rises through a roof. */
    private fun highestReachable(reaches: FloatArray, distance: Float): Int = reaches.indexOfLast { it < distance } + 1

    private fun longestReach(reaches: FloatArray): Int {
        var best = 0
        for (step in reaches.indices) if (reaches[step] > reaches[best] + MIN_ARM_GAIN) best = step
        return best
    }

    private fun reach(camera: FollowCameraComponent, arm: SphereProbe, pivotDrop: Float, pitchDrop: Float): Float {
        val s = camera.state
        val from = Vector3f(s.pivot).sub(0f, pivotDrop, 0f)
        val to = Vector3f(from).fma(-s.distance, freeFlyForward(Vector3f(s.pitch - pitchDrop, s.viewYaw, 0f)))
        return SpringArm.clampedLength(s.distance, arm.cast(from, to, camera.probeRadius), 0f)
    }

    private fun reachUnderBars(pivotHeight: Float, pitch: Float): Float {
        val rise = -freeFlyForward(Vector3f(pitch, 0f, 0f)).y
        return if (rise <= 0f) Float.POSITIVE_INFINITY else (lowHeight - pivotHeight).coerceAtLeast(0f) / rise
    }

    private fun lowestPivot(camera: FollowCameraComponent, target: FollowTarget, probe: SphereProbe): Float? {
        val s = camera.state
        val atTarget = pivotUnder(camera, target.position, probe)
        val atPivot = pivotUnder(camera, Vector3f(s.pivot).sub(s.pivotOver(Vector3f())), probe)
        val underBars = target.barsHeight?.let { it - camera.probeRadius - CONTACT_MARGIN }
        return listOfNotNull(atTarget, atPivot, underBars).minOrNull()
    }

    private fun pivotUnder(camera: FollowCameraComponent, feet: Vector3f, probe: SphereProbe): Float? {
        val s = camera.state
        val pivotHeight = s.pivotHeight + s.aim.y
        val overArm = pivotHeight + camera.probeRadius - s.distance * freeFlyForward(Vector3f(s.pitch, 0f, 0f)).y
        return lowest(feet, pivotHeight + camera.duckHeadroom, camera.probeRadius, probe::ceiling)
            ?: lowest(feet, overArm, camera.probeRadius, probe::monkeyBars)
    }

    private fun lowest(feet: Vector3f, top: Float, radius: Float, cast: (Vector3f, Vector3f, Float) -> Float?): Float? {
        val bottom = radius + CONTACT_MARGIN
        if (top <= bottom) return null
        val hit = cast(Vector3f(feet).add(0f, bottom, 0f), Vector3f(feet).add(0f, top, 0f), radius)
        return hit?.let { bottom + it.coerceIn(0f, 1f) * (top - bottom) - CONTACT_MARGIN }
    }

    private companion object {
        const val POSES = 6
        const val MIN_ARM_GAIN = 0.05f
        const val CONTACT_MARGIN = 0.05f
    }
}

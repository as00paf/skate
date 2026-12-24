package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraState
import com.pafoid.skate.engine.utils.CameraMotion
import org.joml.Vector3f
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.tan

/** What a follow camera adds behind a fast target: a wider view at speed, a look into the corner, a limited trail. */
object ChaseView {

    fun reset(camera: FollowCameraComponent, target: FollowTarget) {
        camera.state.speedShare = speedShare(camera, target.speed)
        camera.state.lookAhead = 0f
    }

    /** The player's own look input wins: the view turns into corners only once the camera may swing back by itself. */
    fun update(camera: FollowCameraComponent, target: FollowTarget, dt: Float) {
        limitTrail(camera, target)
        val s = camera.state
        val k = CameraMotion.smoothing(SHARPNESS, dt)
        s.speedShare += (speedShare(camera, target.speed) - s.speedShare) * k
        val looking = target.look.x != 0f || target.look.y != 0f || s.idle < camera.autoAlignDelay
        val wanted = if (looking) 0f else lookAhead(camera, target.turnRate)
        s.lookAhead += (wanted - s.lookAhead) * k
    }

    /** Brings the pivot back to within [FollowCameraComponent.maxTrail] of its place over the target. */
    private fun limitTrail(camera: FollowCameraComponent, target: FollowTarget) {
        if (camera.maxTrail <= 0f) return
        val s = camera.state
        val place = Vector3f(target.position).add(0f, s.pivotHeight, 0f)
        val trail = s.pivot.distance(place)
        if (trail > camera.maxTrail) s.pivot.sub(place).mul(camera.maxTrail / trail).add(place)
    }

    /** The look into the corner as seen now: looking back, the road just driven curves to the other side. */
    fun cornerTurn(state: FollowCameraState): Float =
        state.lookAhead * cos(Math.toRadians(state.yawOffset.toDouble())).toFloat()

    /**
     * [fov] widened as much as [extra] degrees widen the [authored] one (narrowed when negative): the view shrinks by
     * the same factor whatever field of view the player picked.
     */
    fun widened(fov: Float, authored: Float, extra: Float): Float {
        if (extra == 0f) return fov
        val factor = halfTan((authored + extra).coerceIn(MIN_FOV, MAX_FOV)) / halfTan(authored)
        return Math.toDegrees(2.0 * atan(halfTan(fov) * factor)).toFloat().coerceIn(MIN_FOV, MAX_FOV)
    }

    private fun halfTan(degrees: Float): Double = tan(Math.toRadians(degrees.toDouble()) / 2.0)

    private fun speedShare(camera: FollowCameraComponent, speed: Float): Float =
        if (camera.speedFovAt <= 0f) 1f else (speed / camera.speedFovAt).coerceIn(0f, 1f)

    /** The camera's yaw falls as the target's grows, see [FollowCameraRig.yawBehind]. */
    private fun lookAhead(camera: FollowCameraComponent, turnRate: Float): Float {
        val most = camera.lookAheadMax.coerceAtLeast(0f)
        return (-Math.toDegrees(turnRate.toDouble()).toFloat() * camera.lookAhead).coerceIn(-most, most)
    }

    private const val SHARPNESS = 4f
    const val MIN_FOV = 1f
    const val MAX_FOV = 170f
}

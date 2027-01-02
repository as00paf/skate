package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.gameplay.ground.GroundMath
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import kotlin.math.hypot

/**
 * Keeps a character that stands still where it is on a slope it can walk: no friction holds its capsule, so gravity
 * alone would slide it down.
 */
internal class SlopeHold(
    private val world: IPhysics3D, private val owner: GameObject, private val desc: CharacterDescription,
) {
    private val along = Vector3f()

    /**
     * Before a step of [dt] seconds: takes the share of [gravity] along the slope of [normal] off [velocity], in place.
     * One that moves keeps it, and so does one whose centre is past an edge.
     */
    fun hold(feet: Vector3f, velocity: Vector3f, normal: Vector3f, gravity: Vector3f, dt: Float): Boolean {
        val still = hypot(velocity.x, velocity.z) < STILL && velocity.y < STILL
        if (!still || normal.y > LEVEL || !standsOver(feet, normal)) return false
        gravity.fma(-gravity.dot(normal), normal, along)
        velocity.fma(-dt, along)
        return true
    }

    private fun standsOver(feet: Vector3f, normal: Vector3f): Boolean {
        val from = Vector3f(feet).add(0f, desc.radius, 0f)
        val to = Vector3f(feet).sub(0f, GROUND_DISTANCE + GroundMath.footLift(normal, desc.radius), 0f)
        val hit = world.raycast(from, to, desc.collisionMask, owner.getComponent<CharacterBody3D>()) ?: return false
        val lift = GroundMath.footLift(hit.normal, desc.radius)
        return feet.y - hit.point.y <= GROUND_DISTANCE + lift
    }

    private companion object {
        /** Metres per second. */
        const val STILL = 0.1f

        /** The cosine of a slope that slides nobody. */
        const val LEVEL = 0.99999f
        const val GROUND_DISTANCE = 0.05f
    }
}

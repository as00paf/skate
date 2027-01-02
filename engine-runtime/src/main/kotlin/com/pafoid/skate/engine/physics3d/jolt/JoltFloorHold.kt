package com.pafoid.skate.engine.physics3d.jolt

import com.github.stephengold.joltjni.CharacterVirtual
import com.github.stephengold.joltjni.ExtendedUpdateSettings
import com.github.stephengold.joltjni.Vec3
import com.github.stephengold.joltjni.enumerate.EGroundState
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.CharacterDescription
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsHit
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sqrt

/** Decides when a Jolt character is pulled down to the floor: onto a slope, not below an upright edge. */
internal class JoltFloorHold(
    private val world: IPhysics3D, private val owner: GameObject, private val desc: CharacterDescription,
) {
    private val stickDown = Vec3(0f, -max(desc.stepHeight, MIN_STICK_DOWN), 0f)
    val settings: ExtendedUpdateSettings = ExtendedUpdateSettings()
        .setStickToFloorStepDown(stickDown)
        .setWalkStairsStepUp(Vec3(0f, desc.stepHeight, 0f))
    private var sticks = true
    private var wasGuided = false
    private var headOnly = false

    /** The last move ended on a slope too steep to stand on that Jolt calls ground. */
    var landedSteep = false
        private set

    var guided = false

    /** Moves in one step: Jolt takes an edge ahead for a plane, which stops a fast character that would pass it. */
    val parts: Int get() = if (guided) GUIDED_PARTS else 1

    /** Radians; no edge is a wall to a guided character. */
    private val maxSlope: Float get() = if (guided) STEEP else desc.maxSlopeAngle

    /** Before a step of [dt] seconds from [feet] at [velocity]; one that [floats] is not pulled down. */
    fun prepare(feet: Vector3f, velocity: Vector3f, dt: Float, standing: Boolean, floats: Boolean) {
        val checksEdge = standing && !wasGuided
        val sticksNow = !floats && !guided && !(checksEdge && leavesEdge(feet, velocity, dt))
        if (sticksNow != sticks) settings.setStickToFloorStepDown(if (sticksNow) stickDown else Vec3(0f, 0f, 0f))
        sticks = sticksNow
        wasGuided = guided
    }

    /**
     * Jolt takes away a character's speed towards whatever it touches that is too steep for ground. Where only its head
     * touches something, nothing is too steep for the next move, so it slides along; then [judgeLanding] has to follow.
     */
    fun limitSlope(character: CharacterVirtual) {
        headOnly = character.groundState == EGroundState.NotSupported
        character.setMaxSlopeAngle(if (headOnly) NO_SLOPE_LIMIT else maxSlope)
    }

    fun judgeLanding(character: CharacterVirtual) {
        character.setMaxSlopeAngle(maxSlope)
        landedSteep = headOnly && character.groundState == EGroundState.OnGround &&
            character.isSlopeTooSteep(character.groundNormal)
    }

    private fun leavesEdge(feet: Vector3f, velocity: Vector3f, dt: Float): Boolean {
        val speed = sqrt(velocity.x * velocity.x + velocity.z * velocity.z)
        if (speed < MIN_SPEED) return false
        val ahead = Vector3f(velocity.x, 0f, velocity.z).div(speed)
        val below = Vector3f(feet).fma(speed * dt, ahead).sub(0f, EDGE_DEPTH, 0f)
        val ground = cast(Vector3f(below).add(0f, 2f * EDGE_DEPTH, 0f), below)
        val behind = Vector3f(feet).fma(-desc.radius, ahead).sub(0f, EDGE_DEPTH, 0f)
        val face = if (ground == null) cast(below, behind) else null
        return face != null && face.normal.y < MAX_FACE_NORMAL_Y
    }

    private fun cast(from: Vector3f, to: Vector3f): PhysicsHit? =
        world.raycast(from, to, desc.collisionMask, owner.getComponent<CharacterBody3D>())

    fun close() = settings.close()

    private companion object {
        const val MIN_STICK_DOWN = 0.1f
        const val MIN_SPEED = 0.01f

        /** Metres below the feet where an edge shows its face; a lower one is no drop. */
        const val EDGE_DEPTH = 0.05f

        /** The cosine of 65 degrees: a face at least that steep is an edge. */
        const val MAX_FACE_NORMAL_Y = 0.42f
        const val GUIDED_PARTS = 4
        const val STEEP = 1.5f

        /** Radians: even a ceiling is no steeper. */
        const val NO_SLOPE_LIMIT = PI.toFloat()
    }
}

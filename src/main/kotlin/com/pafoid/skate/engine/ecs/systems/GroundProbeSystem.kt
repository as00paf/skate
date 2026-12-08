package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.ground.GroundDetector
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import org.joml.Vector3f

/**
 * Probes the ground below each [GroundStateComponent] body after every physics step: surface, slope, tag under the
 * feet and a climbable step ahead. (Foot IK probes its own ground under the animated feet: `FootIkSystem`.)
 *
 * Works on a `RigidBody3D` or a [CharacterBody3D] (GPL-60): the probes skip the character's own body (Jolt's inner
 * body or the fallback capsule), and a native character's standing and ground normal come from its `groundState` and
 * `groundNormal` ([CharacterBodies.nativeGround]); the probe still gives the distance, the tag and the step ahead.
 */
class GroundProbeSystem(private val queries: GroundQueries) : System() {
    override val phase = SystemPhase.FIXED_UPDATE
    override val runsAfter = listOf(PhysicsSystem::class)

    private val probed = query(GroundStateComponent::class, IPhysicsBody3D::class)

    override fun fixedUpdate(fixedDt: Float) {
        if (!scene.isRunning) return
        probed.forEach { go ->
            val state = go.getComponent<GroundStateComponent>() ?: return@forEach
            val body = CharacterBodies.of(go) ?: return@forEach
            probe(state, body)
        }
    }

    private fun probe(state: GroundStateComponent, body: IPhysicsBody3D) {
        val config = state.config
        val mask = CharacterBodies.collisionMask(body)
        // Probe only what the character collides with: a ridden board (mount layer) must not count as ground
        val detector = GroundDetector(config) { from, to -> queries.raycast(from, to, mask, body)?.fraction }
        val feet = CharacterBodies.feet(body, config.footOffset)

        state.wasGrounded = state.ground.standing
        val probedGround = detector.probe(feet)
        state.ground = if (body is CharacterBody3D && CharacterBodies.isNative(body)) {
            CharacterBodies.nativeGround(probedGround, body.groundState, body.groundNormal)
        } else {
            probedGround
        }
        // A sphere as wide as the ground samples, so a thin rail between the rays still counts as underfoot.
        state.groundTag = queries.sphereCast(
            maxOf(config.sampleRadius, TAG_MIN_RADIUS),
            Vector3f(feet).add(0f, config.probeStartHeight + TAG_MIN_RADIUS, 0f),
            Vector3f(feet).sub(0f, config.snapDistance, 0f),
            mask, body,
        )?.takeIf { it.normal.y > TAG_MIN_NORMAL_Y }?.gameObject?.tag?.takeIf { it.isNotEmpty() }

        val velocity = CharacterBodies.velocity(body)
        state.stepAhead = if (config.stepUp) detector.findStep(feet, velocity.x, velocity.z) else null
    }
}

private const val TAG_MIN_RADIUS = 0.05f

/** Only a surface hit from above counts as underfoot, not the side of a ledge brushed in passing. */
private const val TAG_MIN_NORMAL_Y = 0.5f

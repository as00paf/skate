package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.ground.GroundDetector
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.terrain.surface.SurfaceQueries
import org.joml.Vector3f

/**
 * On a native character, standing and ground normal come from its `groundState` and `groundNormal`; the probe still
 * gives the distance, the tag and the steps around it ([StepWalker]).
 */
class GroundProbeSystem(private val queries: GroundQueries) : System() {
    override val phase = SystemPhase.FIXED_UPDATE
    override val runsAfter = listOf(PhysicsSystem::class)

    private val steps = StepWalker(queries)
    private val probed = query(GroundStateComponent::class, IPhysicsBody3D::class)

    override fun fixedUpdate(fixedDt: Float) {
        probed.forEach { go ->
            val state = go.getComponent<GroundStateComponent>() ?: return@forEach
            val body = CharacterBodies.of(go) ?: return@forEach
            val rider = go.getComponent<MountRiderComponent>()?.takeIf { it.enabled && it.mounted }
            val feet = probe(go, state, body, rider, fixedDt)
            if (rider == null && state.stepUp) steps.track(go, state, body, feet) else state.climb.cancel()
            (body as? CharacterBody3D)?.rawCharacter?.guided = state.climb.active
        }
    }

    private fun roundEnd(go: GameObject, otherwise: Float): Float =
        go.getComponent<CapsuleCollider3D>()?.radius ?: otherwise

    private fun probe(
        go: GameObject,
        state: GroundStateComponent,
        body: IPhysicsBody3D,
        rider: MountRiderComponent?,
        dt: Float,
    ): Vector3f {
        val config = state.config
        val mask = CharacterBodies.collisionMask(body)
        val detector = GroundDetector(config) { from, to -> queries.raycast(from, to, mask, body)?.fraction }
        val feet = CharacterBodies.feet(body, config.footOffset)

        state.wasGrounded = state.ground.standing
        val mountGround = rider?.let {
            MountGroundProbe(queries, config, mask, body).probe(feet, it, roundEnd(go, config.sampleRadius))
        }
        rider?.let { it.tilt.step(mountGround, it.surface.following, it.hoverHeight, dt) }
        val probedGround = mountGround?.info ?: detector.probe(feet)
        state.ground = if (body is CharacterBody3D && CharacterBodies.isNative(body)) {
            CharacterBodies.nativeGround(probedGround, body.groundState, body.groundNormal)
        } else {
            probedGround
        }
        if (state.ground.standing || CharacterBodies.velocity(body).y > RISING_SPEED) state.settled = true
        val landingHeight = rider?.let { it.hoverHeight + config.groundedDistance }
        state.landingIn = landingHeight?.takeIf { !state.ground.found || state.ground.distance > it }
            ?.let { FallProbe(queries, mask, body).seconds(feet, CharacterBodies.velocity(body), it) } ?: Float.NaN
        val underfoot = queries.sphereCast(
            maxOf(config.sampleRadius, TAG_MIN_RADIUS),
            Vector3f(feet).add(0f, config.probeStartHeight + TAG_MIN_RADIUS, 0f),
            Vector3f(feet).sub(0f, config.snapDistance, 0f),
            mask, body,
        )?.takeIf { it.normal.y > TAG_MIN_NORMAL_Y }?.gameObject
        state.groundTag = underfoot?.tag?.takeIf { it.isNotEmpty() }
        state.groundSurface = (underfoot ?: mountGround?.on)?.takeIf { it.getComponent<TerrainComponent>() == null }
            ?.let { SurfaceQueries.surfaceOfMesh(it).id }

        return feet
    }
}

/** Metres per second. */
private const val RISING_SPEED = 0.1f

private const val TAG_MIN_RADIUS = 0.05f

/** Only a surface hit from above counts as underfoot, not the side of a ledge brushed in passing. */
private const val TAG_MIN_NORMAL_Y = 0.5f

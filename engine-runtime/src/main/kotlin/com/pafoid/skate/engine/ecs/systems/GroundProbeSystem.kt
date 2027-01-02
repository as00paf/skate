package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.ground.GrindEdge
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
        val underfoot = touch(state, feet, body, mask, rider != null)
        state.groundSurface = (underfoot ?: mountGround?.on)?.takeIf { it.getComponent<TerrainComponent>() == null }
            ?.let { SurfaceQueries.surfaceOfMesh(it).id }

        return feet
    }

    /** What he stands on, a thin rail too; a grindable one is measured for a board. */
    private fun touch(
        state: GroundStateComponent,
        feet: Vector3f,
        body: IPhysicsBody3D,
        mask: Int,
        rides: Boolean,
    ): GameObject? {
        val config = state.config
        val radius = maxOf(config.sampleRadius, TAG_MIN_RADIUS)
        val from = Vector3f(feet).add(0f, config.probeStartHeight + TAG_MIN_RADIUS, 0f)
        val to = Vector3f(feet).sub(0f, config.snapDistance, 0f)
        val touched = queries.sphereCast(
            radius, from, to,
            mask, body,
        )?.takeIf { it.normal.y > TAG_MIN_NORMAL_Y }
        val underfoot = touched?.gameObject
        state.groundTag = underfoot?.tag?.takeIf { it.isNotEmpty() }
        state.grindEdge = touched?.takeIf { rides && state.groundTag == PrefabsGenerator.GRINDABLE_TAG }
            ?.let { grindEdge(feet, Vector3f(from).lerp(to, it.fraction).fma(-radius, it.normal), body, mask) }
        return underfoot
    }

    /** [GrindEdge.narrow] and [GrindEdge.fitsDeck] look for something under the wheels on both sides. */
    private fun grindEdge(feet: Vector3f, touch: Vector3f, body: IPhysicsBody3D, mask: Int): GrindEdge {
        val velocity = CharacterBodies.velocity(body)
        val side = Vector3f(velocity.z, 0f, -velocity.x)
        if (side.length() > 0f) side.normalize()
        fun free(reach: Float) = listOf(-reach, reach).all { offset ->
            val from = Vector3f(side).mul(offset).add(touch)
            val above = Vector3f(from).add(0f, GRIND_CLEARANCE, 0f)
            queries.raycast(above, from.sub(0f, GRIND_CLEARANCE, 0f), mask, body) == null
        }
        val aside = Vector3f(touch).sub(feet).setComponent(1, 0f)
        return GrindEdge(aside, feet.y - touch.y, free(WHEEL_SIDE), free(TRUCK_INSIDE))
    }
}

/** Metres per second. */
private const val RISING_SPEED = 0.1f

private const val TAG_MIN_RADIUS = 0.05f

/** Metres above and below a bar that have to be empty beside it. */
private const val GRIND_CLEARANCE = 0.12f

/** Metres from the middle of a board to the middle of its wheels, and along it to the inside of its trucks. */
private const val WHEEL_SIDE = 0.08f
private const val TRUCK_INSIDE = 0.19f

/** Only a surface hit from above counts as underfoot, not the side of a ledge brushed in passing. */
private const val TAG_MIN_NORMAL_Y = 0.5f

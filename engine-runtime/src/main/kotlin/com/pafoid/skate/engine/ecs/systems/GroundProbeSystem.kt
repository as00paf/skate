package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.MotionIntent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.ground.GroundConfig
import com.pafoid.skate.engine.gameplay.ground.GroundDetector
import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import com.pafoid.skate.engine.gameplay.ground.GroundMath
import com.pafoid.skate.engine.gameplay.ground.GroundMotion
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.terrain.surface.SurfaceQueries
import org.joml.Vector3f

/**
 * On a native character, standing and ground normal come from its `groundState` and `groundNormal`; the probe still
 * gives the distance, the tag and the step ahead.
 */
class GroundProbeSystem(private val queries: GroundQueries) : System() {
    override val phase = SystemPhase.FIXED_UPDATE
    override val runsAfter = listOf(PhysicsSystem::class)

    private val probed = query(GroundStateComponent::class, IPhysicsBody3D::class)

    override fun fixedUpdate(fixedDt: Float) {
        probed.forEach { go ->
            val state = go.getComponent<GroundStateComponent>() ?: return@forEach
            val body = CharacterBodies.of(go) ?: return@forEach
            val mounted = go.getComponent<MountRiderComponent>()?.let { it.enabled && it.mounted } == true
            val intent = go.getComponent<MotionIntent>()
            probe(state, body, mounted, intent)
        }
    }

    private fun probe(state: GroundStateComponent, body: IPhysicsBody3D, mounted: Boolean, intent: MotionIntent?) {
        val config = state.config
        val mask = CharacterBodies.collisionMask(body)
        val detector = GroundDetector(config) { from, to -> queries.raycast(from, to, mask, body)?.fraction }
        val feet = CharacterBodies.feet(body, config.footOffset)

        state.wasGrounded = state.ground.standing
        val probedGround = (if (mounted) rolled(feet, config, mask, body) else null) ?: detector.probe(feet)
        state.ground = if (body is CharacterBody3D && CharacterBodies.isNative(body)) {
            CharacterBodies.nativeGround(probedGround, body.groundState, body.groundNormal)
        } else {
            probedGround
        }
        val underfoot = queries.sphereCast(
            maxOf(config.sampleRadius, TAG_MIN_RADIUS),
            Vector3f(feet).add(0f, config.probeStartHeight + TAG_MIN_RADIUS, 0f),
            Vector3f(feet).sub(0f, config.snapDistance, 0f),
            mask, body,
        )?.takeIf { it.normal.y > TAG_MIN_NORMAL_Y }?.gameObject
        state.groundTag = underfoot?.tag?.takeIf { it.isNotEmpty() }
        state.groundSurface = underfoot?.takeIf { it.getComponent<TerrainComponent>() == null }
            ?.let { SurfaceQueries.surfaceOfMesh(it).id }

        if (mounted || !config.stepUp || CharacterBodies.isNative(body)) {
            state.climb.cancel()
        } else {
            climb(state, CharacterBodies.velocity(body), feet, detector, intent)
        }
    }

    /** A walker the step already stops has no velocity of its own left, so what it asks for leads. */
    private fun climb(
        state: GroundStateComponent,
        velocity: Vector3f,
        feet: Vector3f,
        detector: GroundDetector,
        intent: MotionIntent?,
    ) {
        val heading = intent?.velocity?.takeIf { intent.hasVelocity } ?: velocity
        val standing = state.ground.standing && velocity.y <= GroundMotion.risingLimit(state.ground, velocity)
        state.climb.track(feet, heading, standing, detector.findStep(feet, heading.x, heading.z), state.config)
        if (state.climb.active) state.ground = GroundInfo(found = true, distance = 0f, grounded = true)
    }

    /**
     * The ground a mount rolls on, swept as spheres under its middle and, along its travel, its front and rear: the
     * slope between those two follows a curve and rolls over a small edge. Null on ground too steep to ride, such as
     * the side of a ledge.
     */
    private fun rolled(feet: Vector3f, config: GroundConfig, mask: Int, body: IPhysicsBody3D): GroundInfo? {
        val under = roll(feet, config, mask, body)
        val travel = CharacterBodies.velocity(body).apply { y = 0f }
        if (under == null || travel.length() < MIN_TRAVEL_SPEED) return under
        travel.normalize(config.sampleRadius)
        val front = roll(Vector3f(feet).add(travel), config, mask, body)
        val rear = roll(Vector3f(feet).sub(travel), config, mask, body)
        val normal = Vector3f(under.normal)
        if (front != null && rear != null && travel.lengthSquared() > 0f) {
            normal.set(travel).mul(front.distance - rear.distance)
            normal.y = 2f * travel.lengthSquared()
            normal.normalize()
        }
        val slope = GroundMath.slopeDegrees(normal)
        val walkable = GroundMath.isWalkable(slope, config.maxSlopeDeg)
        return under.copy(normal = normal, slopeDeg = slope, walkable = walkable)
    }

    private fun roll(feet: Vector3f, config: GroundConfig, mask: Int, body: IPhysicsBody3D): GroundInfo? {
        val radius = maxOf(config.sampleRadius, TAG_MIN_RADIUS)
        val top = Vector3f(feet).add(0f, config.probeStartHeight + radius, 0f)
        val bottom = Vector3f(feet).add(0f, radius - config.snapDistance, 0f)
        return queries.sphereCast(radius, top, bottom, mask, body)?.takeIf { it.fraction > 0f }?.let { hit ->
            val slope = GroundMath.slopeDegrees(hit.normal)
            val distance = hit.fraction * (config.probeStartHeight + config.snapDistance) - config.probeStartHeight
            GroundInfo(true, distance, Vector3f(hit.normal), slope, grounded = distance <= config.groundedDistance)
                .takeIf { GroundMath.isWalkable(slope, config.maxSlopeDeg) }
        }
    }
}

private const val MIN_TRAVEL_SPEED = 0.1f
private const val TAG_MIN_RADIUS = 0.05f

/** Only a surface hit from above counts as underfoot, not the side of a ledge brushed in passing. */
private const val TAG_MIN_NORMAL_Y = 0.5f

package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.acos

/**
 * A `CharacterBody3D` on a backend without native characters (Bullet, Simple), PHY-19e: a dynamic capsule that does
 * not rotate (angular factor 0, like the characters before it), frictionless so it slides along walls instead of
 * sticking to them. Gravity and pushing come from the backend; climbing steps and holding slopes stay with gameplay's
 * ground handling. [update] probes the ground after each step; crouching rebuilds the capsule.
 */
class RigidBodyCharacter private constructor(
    private val world: IPhysics3D,
    private val owner: GameObject,
    private val desc: CharacterDescription,
    capsule: IRigidBodyHandle,
) : ICharacterHandle {

    /** The current capsule body (replaced when crouching changes). */
    var capsule: IRigidBodyHandle = capsule
        private set

    override val body: IRigidBodyHandle get() = capsule

    override var crouching = false
        private set

    override var groundState = CharacterGround.IN_AIR
        private set

    private val normal = Vector3f(WORLD_UP)
    private val tmp = Vector3f()

    override val mass: Float get() = desc.mass

    override fun getPosition(out: Vector3f): Vector3f = capsule.getLocation(out).sub(0f, desc.centerHeight(crouching), 0f)

    override fun getRotation(out: Quaternionf): Quaternionf = capsule.getRotation(out)

    override fun setRotation(rotation: Quaternionf) = capsule.setRotation(CharacterDescription.yawOnly(rotation))

    override fun setPose(position: Vector3f, rotation: Quaternionf, clearMotion: Boolean) {
        capsule.setLocation(Vector3f(position).add(0f, desc.centerHeight(crouching), 0f))
        setRotation(rotation)
        if (clearMotion) {
            capsule.linearVelocity = Vector3f()
            capsule.angularVelocity = Vector3f()
        }
    }

    override var linearVelocity: Vector3f
        get() = capsule.linearVelocity
        set(value) {
            capsule.linearVelocity = value
            // Wakes a capsule the backend put to sleep, so it follows the new velocity
            capsule.applyCentralForce(ZERO)
        }

    /** Kept on the capsule body, and carried over when crouching rebuilds it. */
    override var gravityScale: Float
        get() = capsule.gravityScale
        set(value) { capsule.gravityScale = value }

    override fun groundNormal(out: Vector3f): Vector3f = out.set(normal)

    override fun setCrouching(crouch: Boolean): Boolean {
        if (crouch == crouching) return true
        val feet = getPosition(Vector3f())
        val rotation = getRotation(Quaternionf())
        if (!crouch && blockedOverhead(feet, rotation)) return false
        val velocity = capsule.linearVelocity
        val rebuilt = build(world, owner, desc, crouch, feet, rotation) ?: return false
        world.removeRigidBody(capsule)
        rebuilt.linearVelocity = velocity
        rebuilt.gravityScale = capsule.gravityScale
        capsule = rebuilt
        crouching = crouch
        return true
    }

    /** True when the standing capsule would overlap something solid other than this character. */
    private fun blockedOverhead(feet: Vector3f, rotation: Quaternionf): Boolean {
        val center = Vector3f(feet).add(0f, desc.centerHeight(false) + STAND_UP_CLEARANCE, 0f)
        return world.overlap(desc.capsule(false), center, rotation, desc.collisionMask, owner.getComponent<CharacterBody3D>())
            .any { it !== owner }
    }

    /**
     * Probes the ground under the feet with a sphere slightly narrower than the capsule: walkable ground within
     * [GROUND_DISTANCE] is [CharacterGround.ON_GROUND], steeper ground [CharacterGround.ON_STEEP_GROUND].
     */
    fun update() {
        val probeRadius = desc.radius * PROBE_RADIUS_FRACTION
        val feet = getPosition(tmp)
        val from = Vector3f(feet).add(0f, desc.radius, 0f)
        val to = Vector3f(feet).add(0f, probeRadius - GROUND_DISTANCE, 0f)
        val hit = world.shapeCast(
            ColliderShape.Capsule(probeRadius, PROBE_CAPSULE_HEIGHT, 1), from, to, desc.collisionMask,
            owner.getComponent<CharacterBody3D>(),
        )
        if (hit == null || hit.normal.y <= 0f) {
            groundState = CharacterGround.IN_AIR
            normal.set(WORLD_UP)
            return
        }
        normal.set(hit.normal).normalize()
        val slope = acos(normal.y.coerceIn(-1f, 1f))
        groundState = if (slope <= desc.maxSlopeAngle) CharacterGround.ON_GROUND else CharacterGround.ON_STEEP_GROUND
    }

    companion object {
        private val ZERO = Vector3f()

        /** How far below the feet ground still counts as underfoot, in metres. */
        const val GROUND_DISTANCE = 0.05f
        private const val PROBE_RADIUS_FRACTION = 0.9f
        private const val PROBE_CAPSULE_HEIGHT = 1e-3f
        private const val STAND_UP_CLEARANCE = 0.01f

        /** Builds the capsule for [desc] in [world], owned by [owner] (rays and triggers report it); null if it cannot. */
        fun create(world: IPhysics3D, desc: CharacterDescription, owner: GameObject): RigidBodyCharacter? {
            val capsule = build(world, owner, desc, false, desc.position, desc.rotation) ?: return null
            return RigidBodyCharacter(world, owner, desc, capsule)
        }

        private fun build(
            world: IPhysics3D,
            owner: GameObject,
            desc: CharacterDescription,
            crouch: Boolean,
            feet: Vector3f,
            rotation: Quaternionf,
        ): IRigidBodyHandle? {
            val body = BodyDescription(
                motionType = BodyType.Dynamic,
                mass = desc.mass,
                parts = listOf(ShapePart(desc.capsule(crouch), Vector3f())),
                position = Vector3f(feet).add(0f, desc.centerHeight(crouch), 0f),
                rotation = Quaternionf(rotation),
                scale = Vector3f(1f),
                friction = 0f,
                restitution = 0f,
                linearDamping = 0f,
                angularDamping = 0f,
                collisionLayer = desc.collisionLayer,
                collisionMask = desc.collisionMask,
                isTrigger = false,
                ccdRadius = null,
                boxMargin = null,
            )
            val handle = world.addBody(body, owner) ?: return null
            handle.setAngularFactor(Vector3f())
            return handle
        }
    }
}

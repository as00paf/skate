package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.getComponent
import org.joml.Quaternionf
import org.joml.Vector3f
import org.joml.Vector3fc

/**
 * A non-rotating, frictionless dynamic capsule, so it slides along walls. Steps and slopes stay with gameplay's ground
 * handling.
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

    private val ground = CapsuleGround(world, owner, desc)
    override val groundState: CharacterGround get() = ground.state

    private val tmp = Vector3f()
    private val carry = GroundCarry()
    private var carried = false
    private var raised = 0f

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
        carry.reset()
        carried = false
    }

    override var linearVelocity: Vector3f
        get() = capsule.linearVelocity
        set(value) {
            capsule.linearVelocity = value
            capsule.applyCentralForce(ZERO)
        }

    /** Kept on the capsule body, and carried over when crouching rebuilds it. */
    override var gravityScale: Float
        get() = capsule.gravityScale
        set(value) { capsule.gravityScale = value }

    override val groundVelocity: Vector3fc get() = carry.velocity

    override fun groundNormal(out: Vector3f): Vector3f = out.set(ground.normal)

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
     * Before a step of [dt] seconds: adds the motion of the ground to the capsule's, which [update] takes off again.
     * A kinematic body already stands where the step ends, so the capsule is raised with it for the solver, or the
     * overlap would throw it up.
     */
    fun beforeStep(dt: Float) {
        carried = carry.active && carry.beforeStep(getPosition(tmp), dt)
        if (!carried) return
        raised = if (carry.body?.isKinematic == true) carry.velocity.y() * dt else 0f
        capsule.raise(raised)
        if (carry.yaw != 0f) capsule.setRotation(capsule.getRotation(Quaternionf()).rotateLocalY(carry.yaw))
        capsule.linearVelocity = carry.addTo(capsule.linearVelocity)
        capsule.wake()
    }

    /** After a step: takes the ground's motion off the capsule's and looks for the ground. */
    fun update() {
        if (carried) {
            carried = false
            capsule.raise(-raised)
            capsule.linearVelocity = carry.takeOff(capsule.linearVelocity, getPosition(tmp), capsule.gravityScale == 0f)
        }
        ground.probe(getPosition(tmp))
        val lift = carry.afterStep(groundState != CharacterGround.IN_AIR, ground.body, capsule.linearVelocity)
        if (lift != 0f) capsule.linearVelocity = capsule.linearVelocity.add(0f, lift, 0f)
    }

    private fun IRigidBodyHandle.raise(height: Float) {
        if (height != 0f) setLocation(getLocation(Vector3f()).add(0f, height, 0f))
    }

    companion object {
        private val ZERO = Vector3f()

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
            val pose = WorldPose()
            pose.position.set(feet).add(0f, desc.centerHeight(crouch), 0f)
            pose.rotation.set(rotation)
            val body = BodyDescription(
                BodyMotion(BodyType.Dynamic, desc.mass),
                listOf(ShapePart(desc.capsule(crouch), Vector3f())),
                BodyCollision(desc.collisionLayer, desc.collisionMask),
                pose,
            )
            val handle = world.addBody(body, owner) ?: return null
            handle.setAngularFactor(Vector3f())
            return handle
        }
    }
}

package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.physics3d.constraints.IPhysicsConstraint
import org.joml.Quaternionf
import org.joml.Vector3f

interface IPhysics3D {
    var debugEnabled: Boolean
    fun getGravity(): Vector3f
    fun setGravity(gravity: Vector3f)
    var contactListener: PhysicsContactListener?

    /**
     * Surface lookup for contacts with bodies that have [IRigidBodyHandle.usesContactSurfaces] (PHY-46): per-contact
     * friction and rolling resistance. Null keeps every body's own friction. Backends without support ignore it.
     */
    var contactSurfaces: ContactSurfaces?
        get() = null
        set(@Suppress("UNUSED_PARAMETER") value) {}

    /**
     * Constraint solver iterations per step (PHY-40): more iterations make stacks, joints and ragdolls stiffer and
     * steadier at a CPU cost. 0 means the backend has no iterative solver (Simple), which ignores the setter.
     */
    var solverIterations: Int
        get() = 0
        set(@Suppress("UNUSED_PARAMETER") value) {}

    /** Number of rigid bodies currently in the world (GameObject bodies, standalone bodies and anchors). */
    val rigidBodyCount: Int

    /** Bodies currently simulated (awake); sleeping and static bodies are not counted. Defaults to [rigidBodyCount]. */
    val activeBodyCount: Int get() = rigidBodyCount

    /** Fraction of the closest ray hit, or null. Triggers are ignored. */
    fun raycastClosest(from: Vector3f, to: Vector3f, excludeBody: IPhysicsBody3D? = null): Float? =
        raycast(from, to, ALL_LAYERS, excludeBody)?.fraction

    /** Closest hit along the ray against bodies whose layer matches [layerMask]; triggers are ignored. */
    fun raycast(from: Vector3f, to: Vector3f, layerMask: Int = ALL_LAYERS, excludeBody: IPhysicsBody3D? = null): PhysicsHit?

    /** All hits along the ray, sorted from nearest to farthest. */
    fun raycastAll(from: Vector3f, to: Vector3f, layerMask: Int = ALL_LAYERS, excludeBody: IPhysicsBody3D? = null): List<PhysicsHit>

    /**
     * Sweeps a convex [shape] (box, capsule, cylinder or hull) from [from] to [to] and returns the first hit.
     * The hit point is the shape's center at the time of impact.
     */
    fun shapeCast(
        shape: ColliderShape,
        from: Vector3f,
        to: Vector3f,
        layerMask: Int = ALL_LAYERS,
        excludeBody: IPhysicsBody3D? = null,
    ): PhysicsHit?

    /**
     * Scene objects whose colliders touch or penetrate [shape] placed at [position] with [rotation] (PHY-22), nearest
     * body origin first, each once. Triggers, bodies off [layerMask], [excludeBody] and bodies that belong to no
     * GameObject (terrain chunks, joint anchors) are left out. [shape] must not be a triangle mesh or heightfield.
     */
    fun overlap(
        shape: ColliderShape,
        position: Vector3f,
        rotation: Quaternionf = Quaternionf(),
        layerMask: Int = ALL_LAYERS,
        excludeBody: IPhysicsBody3D? = null,
    ): List<GameObject>

    fun add(go: GameObject)

    /**
     * Moves [go]'s body to its Transform pose (position and rotation) and clears its velocities and forces, for poses
     * set outside the simulation (editor edits, undo, respawn). Adds the body if it is not in the world yet.
     * Scale changes need a rebuild: [remove] then [add].
     */
    fun teleport(go: GameObject)

    /** Adds an immovable body at [location] to the world, usable as the fixed end of a joint. */
    fun createStaticAnchor(location: Vector3f): IRigidBodyHandle

    /** Creates a standalone body (e.g. a ragdoll bone) that is not tied to a GameObject and adds it to the world. */
    fun createRigidBody(shape: ColliderShape, mass: Float): IRigidBodyHandle

    /**
     * Builds the backend shape for [shape] ahead of [createRigidBody] (PHY-28). Safe to call from any thread, unlike
     * the rest of this interface. The default defers the work to [createRigidBody].
     */
    fun prepareShape(shape: ColliderShape): PreparedShape = PreparedShape(shape)

    /** Creates a standalone body from a shape built by [prepareShape] (consuming it) and adds it to the world. */
    fun createRigidBody(prepared: PreparedShape, mass: Float): IRigidBodyHandle {
        check(prepared.consume()) { "PreparedShape already used" }
        return createRigidBody(prepared.shape, mass)
    }

    /** Removes a body created by [createRigidBody] or [createStaticAnchor] from the world. */
    fun removeRigidBody(handle: IRigidBodyHandle)

    /**
     * Adds a body built from [desc] that belongs to [owner] without a `RigidBody3D` on it (PHY-19e): rays, shape casts,
     * overlaps, contacts and triggers report [owner]. Remove it with [removeRigidBody]. Null when the backend cannot.
     */
    fun addBody(desc: BodyDescription, owner: GameObject): IRigidBodyHandle? = null

    /**
     * Creates the native character for [owner]'s `CharacterBody3D` (PHY-19e). Null when the backend has none: the
     * caller then builds a [RigidBodyCharacter] through [addBody]. A native character is moved by [step] (walking,
     * stairs, sticking to the floor) and removed with [removeCharacter].
     */
    fun createCharacter(desc: CharacterDescription, owner: GameObject): ICharacterHandle? = null

    /** Removes a character made by [createCharacter]. */
    fun removeCharacter(handle: ICharacterHandle) {}
    fun remove(go: GameObject)
    fun addConstraint(constraint: IPhysicsConstraint)
    fun removeConstraint(constraint: IPhysicsConstraint)

    /** Whether [setJointMotorTarget] drives joints on this backend (PHY-19a). */
    val supportsJointMotors: Boolean get() = false

    /**
     * Drives the motor of [constraint] (a [com.pafoid.skate.engine.physics3d.constraints.ConeTwistConstraint3D] with a
     * motor, added to this world) toward [targetInConstraintSpace]: the rotation of body B's joint frame relative to
     * body A's. Returns false when the backend, the joint type or a missing motor does not allow it.
     */
    fun setJointMotorTarget(constraint: IPhysicsConstraint, targetInConstraintSpace: Quaternionf): Boolean = false

    /** Turns [constraint]'s motor off until the next [setJointMotorTarget]: the joint is limp again (PHY-19b). */
    fun releaseJointMotor(constraint: IPhysicsConstraint): Boolean = false

    /**
     * Whether this backend simulates [VehicleComponent]s itself (PHY-19c: Jolt's `VehicleConstraint`). Otherwise
     * `PhysicsSystem` runs the same model in `RaycastVehicleSolver`.
     */
    val supportsNativeVehicles: Boolean get() = false

    /**
     * Before [step]: builds the native vehicle of [vehicle] on [go]'s chassis body (rebuilt when its settings or body
     * changed) and passes this step's inputs. Returns false when unsupported or the chassis has no body yet.
     */
    fun driveVehicle(go: GameObject, vehicle: VehicleComponent): Boolean = false

    /** After [step]: fills [vehicle]'s read-back (wheel states, engine RPM, gear) from [go]'s native vehicle. */
    fun readVehicle(go: GameObject, vehicle: VehicleComponent) {}

    /** Removes [go]'s native vehicle; the chassis body stays. */
    fun removeVehicle(go: GameObject) {}

    /** Advances the simulation by exactly one fixed step of [fixedDt] seconds. */
    fun step(fixedDt: Float)
    fun debugDraw(dt: Float)
    fun destroy()
}

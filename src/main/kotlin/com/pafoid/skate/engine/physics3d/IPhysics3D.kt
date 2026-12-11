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

    /** Per-contact friction and rolling resistance for [IRigidBodyHandle.usesContactSurfaces] bodies; null: none. */
    var contactSurfaces: ContactSurfaces?
        get() = null
        set(@Suppress("UNUSED_PARAMETER") value) {}

    /** More iterations make stacks and joints steadier at a CPU cost; 0: no iterative solver (Simple). */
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

    /** The hit point is the shape's centre at impact; [shape] must be convex (box, capsule, cylinder or hull). */
    fun shapeCast(
        shape: ColliderShape,
        from: Vector3f,
        to: Vector3f,
        layerMask: Int = ALL_LAYERS,
        excludeBody: IPhysicsBody3D? = null,
    ): PhysicsHit?

    /** Nearest first; skips triggers, [excludeBody] and object-less bodies. Not for meshes or heightfields. */
    fun overlap(
        shape: ColliderShape,
        position: Vector3f,
        rotation: Quaternionf = Quaternionf(),
        layerMask: Int = ALL_LAYERS,
        excludeBody: IPhysicsBody3D? = null,
    ): List<GameObject>

    fun add(go: GameObject)

    /** For poses set outside the simulation; clears velocities. Scale changes need [remove] then [add]. */
    fun teleport(go: GameObject)

    fun createStaticAnchor(location: Vector3f): IRigidBodyHandle

    /** Creates a standalone body (e.g. a ragdoll bone) that is not tied to a GameObject and adds it to the world. */
    fun createRigidBody(shape: ColliderShape, mass: Float): IRigidBodyHandle

    /** Safe from any thread, unlike the rest of this interface; the default defers to [createRigidBody]. */
    fun prepareShape(shape: ColliderShape): PreparedShape = PreparedShape(shape)

    /** Creates a standalone body from a shape built by [prepareShape] (consuming it) and adds it to the world. */
    fun createRigidBody(prepared: PreparedShape, mass: Float): IRigidBodyHandle {
        check(prepared.consume()) { "PreparedShape already used" }
        return createRigidBody(prepared.shape, mass)
    }

    fun removeRigidBody(handle: IRigidBodyHandle)

    /** Queries, contacts and triggers report [owner]; remove with [removeRigidBody]. Null when unsupported. */
    fun addBody(desc: BodyDescription, owner: GameObject): IRigidBodyHandle? = null

    /** Null when the backend has none: the caller then builds a [RigidBodyCharacter] through [addBody]. */
    fun createCharacter(desc: CharacterDescription, owner: GameObject): ICharacterHandle? = null

    fun removeCharacter(handle: ICharacterHandle) {}
    fun remove(go: GameObject)
    fun addConstraint(constraint: IPhysicsConstraint)
    fun removeConstraint(constraint: IPhysicsConstraint)

    val supportsJointMotors: Boolean get() = false

    /** Target: body B's joint frame relative to A's. False when the backend, joint type or motor does not allow it. */
    fun setJointMotorTarget(constraint: IPhysicsConstraint, targetInConstraintSpace: Quaternionf): Boolean = false

    /** Turns [constraint]'s motor off until the next [setJointMotorTarget]: the joint is limp again. */
    fun releaseJointMotor(constraint: IPhysicsConstraint): Boolean = false

    /** Otherwise `PhysicsSystem` runs the same model in `RaycastVehicleSolver`. */
    val supportsNativeVehicles: Boolean get() = false

    /**
     * Before [step]; rebuilt when its settings or body changed. False when unsupported or the chassis has no body yet.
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

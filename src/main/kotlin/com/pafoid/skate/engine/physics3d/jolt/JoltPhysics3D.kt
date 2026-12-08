package com.pafoid.skate.engine.physics3d.jolt

import com.pafoid.skate.engine.physics3d.WorldPose
import com.pafoid.skate.engine.physics3d.ContactSurfaces
import com.pafoid.skate.engine.physics3d.RollingDrag
import com.pafoid.skate.engine.physics3d.SolverIterations
import com.github.stephengold.joltjni.AllHitCastRayCollector
import com.github.stephengold.joltjni.AllHitCastShapeCollector
import com.github.stephengold.joltjni.AllHitCollideShapeCollector
import com.github.stephengold.joltjni.CollideShapeSettings
import com.github.stephengold.joltjni.BodyCreationSettings
import com.github.stephengold.joltjni.BodyFilter
import com.github.stephengold.joltjni.BodyInterface
import com.github.stephengold.joltjni.BodyLockWrite
import com.github.stephengold.joltjni.BroadPhaseLayerFilter
import com.github.stephengold.joltjni.CombineFunction
import com.github.stephengold.joltjni.JobSystemThreadPool
import com.github.stephengold.joltjni.Jolt
import com.github.stephengold.joltjni.JoltPhysicsObject
import com.github.stephengold.joltjni.ObjectLayerFilter
import com.github.stephengold.joltjni.PhysicsSystem
import com.github.stephengold.joltjni.Quat
import com.github.stephengold.joltjni.RMat44
import com.github.stephengold.joltjni.RRayCast
import com.github.stephengold.joltjni.RShapeCast
import com.github.stephengold.joltjni.RVec3
import com.github.stephengold.joltjni.RayCastSettings
import com.github.stephengold.joltjni.ShapeCastSettings
import com.github.stephengold.joltjni.ShapeFilter
import com.github.stephengold.joltjni.ShapeRefC
import com.github.stephengold.joltjni.TempAllocatorImpl
import com.github.stephengold.joltjni.Vec3
import com.github.stephengold.joltjni.enumerate.EActivation
import com.github.stephengold.joltjni.enumerate.EBackFaceMode
import com.github.stephengold.joltjni.enumerate.EBodyType
import com.github.stephengold.joltjni.enumerate.EMotionQuality
import com.github.stephengold.joltjni.enumerate.EMotionType
import com.github.stephengold.joltjni.enumerate.EOverrideMassProperties
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.BodyDescription
import com.pafoid.skate.engine.physics3d.queryBody
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.CharacterDescription
import com.pafoid.skate.engine.physics3d.ICharacterHandle
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.PreparedShape
import com.pafoid.skate.engine.physics3d.PhysicsContactListener
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.physics3d.ShapePart
import com.pafoid.skate.engine.physics3d.constraints.IPhysicsConstraint
import com.pafoid.skate.engine.physics3d.constraints.ConeTwistConstraint3D
import com.github.stephengold.joltjni.enumerate.EMotorState
import com.github.stephengold.joltjni.SwingTwistConstraint
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.IdentityHashMap

/**
 * Jolt Physics backend, created only by `Physics3DFactory` after [JoltRuntime.ensureLoaded].
 *
 * Implemented: bodies from [BodyDescription], shapes, layer/mask filtering, triggers as sensors, CCD, stepping,
 * teleport, standalone bodies and anchors, ray and shape queries (slice b), collision and trigger events through
 * [JoltContacts] (slice c), joints through [JoltJoints] (slice d), debug draw through [JoltDebugDraw] (slice e).
 * Not thread-safe: call it from the thread that steps it.
 */
class JoltPhysics3D internal constructor(
    private val debugRenderer: DebugRenderer,
    threads: Int = defaultThreadCount(),
) : IPhysics3D {
    private val layers = JoltLayers()
    private val tempAllocator = TempAllocatorImpl(TEMP_ALLOCATOR_BYTES)
    private val jobSystem = JobSystemThreadPool(Jolt.cMaxPhysicsJobs, Jolt.cMaxPhysicsBarriers, threads)
    private val system = PhysicsSystem().init(
        MAX_BODIES, 0, MAX_BODY_PAIRS, MAX_CONTACT_CONSTRAINTS,
        layers.broadPhaseLayers, layers.objectVsBroadPhase, layers.pairFilter,
    )
    private val bodies: BodyInterface = system.bodyInterfaceNoLock
    private val handles = HashMap<Int, JoltRigidBodyHandle>()
    private val contacts = JoltContacts { handles[it] }

    override var contactSurfaces: ContactSurfaces?
        get() = contacts.surfaces
        set(value) { contacts.surfaces = value }
    private val joints = LinkedHashSet<JoltJoint>()

    /** Native vehicles by chassis object (PHY-19c). */
    private val vehicles = IdentityHashMap<GameObject, JoltVehicle>()

    /** Characters (PHY-19e), updated before each step. */
    private val characters = LinkedHashSet<JoltCharacter>()
    private var lastStepDt = 1f / 60f

    // Bullet combines friction and restitution as a product; match it so material values mean the same
    private val combineFriction = CombineFunction.product(true)
    private val combineRestitution = CombineFunction.product(false)

    // Reused query objects (default filters accept everything; layer, trigger and exclusion filtering is done here)
    private val broadPhaseFilter = BroadPhaseLayerFilter()
    private val objectLayerFilter = ObjectLayerFilter()
    private val bodyFilter = BodyFilter()
    private val shapeFilter = ShapeFilter()
    private val rayCollector = AllHitCastRayCollector()
    private val shapeCollector = AllHitCastShapeCollector()
    private val raySettings = RayCastSettings().apply {
        // Bullet: triangle meshes are two-sided, and a ray starting inside a convex body does not hit it
        setBackFaceModeTriangles(EBackFaceMode.CollideWithBackFaces)
        setTreatConvexAsSolid(false)
    }
    private val shapeCastSettings = ShapeCastSettings().apply {
        setBackFaceModeTriangles(EBackFaceMode.CollideWithBackFaces)
    }
    private val overlapCollector = AllHitCollideShapeCollector()
    private val overlapSettings = CollideShapeSettings().apply {
        setBackFaceMode(EBackFaceMode.CollideWithBackFaces)
    }
    private val origin = RVec3()
    private val tempR = RVec3()
    private val tempQ = Quaternionf()
    private var destroyed = false

    override var debugEnabled = false

    override var contactListener: PhysicsContactListener? = null

    /**
     * Jolt's velocity steps per update, its counterpart of Bullet's iterations (both default to 10). The
     * position steps keep Jolt's default.
     */
    override var solverIterations: Int
        get() = if (destroyed) 0 else system.physicsSettings.numVelocitySteps
        set(value) {
            if (destroyed) return
            val settings = system.physicsSettings
            settings.numVelocitySteps = SolverIterations.clamp(value)
            system.setPhysicsSettings(settings)
        }

    override val rigidBodyCount: Int get() = system.numBodies

    override val activeBodyCount: Int get() = system.getNumActiveBodies(EBodyType.RigidBody)

    init {
        system.setGravity(0f, -9.81f, 0f)
        system.setCombineFriction(combineFriction)
        system.setCombineRestitution(combineRestitution)
        system.setContactListener(contacts.listener)
    }

    override fun getGravity(): Vector3f = system.gravity.let { Vector3f(it.x, it.y, it.z) }

    override fun setGravity(gravity: Vector3f) {
        system.setGravity(gravity.x, gravity.y, gravity.z)
    }

    // --- bodies ---

    override fun add(go: GameObject) {
        val rb = go.getComponent<RigidBody3D>() ?: return
        val desc = BodyDescription.of(go) ?: return
        (rb.rawBody as? JoltRigidBodyHandle)?.let { existing ->
            if (existing.mass == desc.mass && existing.motionType == desc.motionType) {
                existing.setPose(desc.position, desc.rotation, clearMotion = false)
                syncMaterial(existing, rb)
                return
            }
            // Build the replacement first so its contact pairs carry over before the old body goes
            val rebuilt = createBody(desc, go)
            contacts.rebind(existing.id, rebuilt.id)
            destroyBody(existing, report = false)
            rb.rawBody = rebuilt
            return
        }
        rb.rawBody = createBody(desc, go)
    }

    private fun createBody(desc: BodyDescription, go: GameObject): JoltRigidBodyHandle {
        val shape = JoltShapes.body(desc.parts, desc.scale)
        val moving = desc.motionType != BodyType.Static
        // Like Bullet, a dynamic trigger is held kinematic: triggers detect, they are never pushed
        val nativeType = if (desc.isTrigger && desc.motionType == BodyType.Dynamic) BodyType.Kinematic else desc.motionType
        val settings = BodyCreationSettings(
            shape,
            RVec3(desc.position.x.toDouble(), desc.position.y.toDouble(), desc.position.z.toDouble()),
            Quat(desc.rotation.x, desc.rotation.y, desc.rotation.z, desc.rotation.w),
            motionTypeOf(nativeType),
            layers.objectLayer(desc.collisionLayer, desc.collisionMask, moving),
        )
        settings.setFriction(desc.friction)
        settings.setRestitution(desc.restitution)
        settings.setLinearDamping(JoltConversions.damping(desc.linearDamping))
        settings.setAngularDamping(JoltConversions.damping(desc.angularDamping))
        settings.setIsSensor(desc.isTrigger)
        if (moving) dynamicCapable(settings, desc.mass)
        if (desc.ccdRadius != null) settings.setMotionQuality(EMotionQuality.LinearCast)
        return addBody(settings, shape, desc.motionType, desc.mass, desc.collisionLayer, desc.collisionMask,
            desc.isTrigger, desc.linearDamping, desc.angularDamping, go, desc.parts, desc.scale)
    }

    /**
     * Lets a moving body switch between kinematic and dynamic, with its mass set and inertia computed from the shape.
     * Kinematic bodies also touch static and kinematic ones, so contacts and triggers report them like Bullet does.
     */
    private fun dynamicCapable(settings: BodyCreationSettings, mass: Float) {
        settings.setAllowDynamicOrKinematic(true)
        settings.setCollideKinematicVsNonDynamic(true)
        settings.setOverrideMassProperties(EOverrideMassProperties.CalculateInertia)
        settings.massPropertiesOverride.setMass(if (mass > 0f) mass else 1f)
    }

    private fun addBody(
        settings: BodyCreationSettings,
        shape: ShapeRefC,
        motionType: BodyType,
        mass: Float,
        layer: Int,
        mask: Int,
        trigger: Boolean,
        linearDamping: Float,
        angularDamping: Float,
        go: GameObject?,
        parts: List<ShapePart>,
        scale: Vector3f = Vector3f(1f),
    ): JoltRigidBodyHandle {
        try {
            val body = bodies.createBody(settings)
            bodies.addBody(body.id, EActivation.Activate)
            val handle = JoltRigidBodyHandle(
                bodies, layers, body, motionType, mass, layer, mask, trigger, linearDamping, angularDamping, go, parts, scale,
            )
            handles[handle.id] = handle
            return handle
        } finally {
            settings.close()
            shape.close()
        }
    }

    private fun syncMaterial(handle: JoltRigidBodyHandle, rb: RigidBody3D) {
        handle.friction = rb.friction
        handle.restitution = rb.restitution
        handle.setDamping(rb.linearDamping, rb.angularDamping)
    }

    override fun teleport(go: GameObject) {
        val rb = go.getComponent<RigidBody3D>() ?: return
        val handle = rb.rawBody as? JoltRigidBodyHandle ?: return add(go)
        if (go.getComponent<Transform>() == null) return
        val pose = WorldPose.of(go)
        handle.setPose(pose.position, tempQ.set(pose.rotation), clearMotion = true)
        syncMaterial(handle, rb)
    }

    override fun remove(go: GameObject) {
        val rb = go.getComponent<RigidBody3D>() ?: return
        (rb.rawBody as? JoltRigidBodyHandle)?.let { destroyBody(it) }
        rb.rawBody = null
    }

    /** Standalone bodies use Bullet's defaults for them: layer 1, colliding with layer 1 only. */
    override fun createRigidBody(shape: ColliderShape, mass: Float): IRigidBodyHandle =
        addStandalone(shape, JoltShapes.create(shape), mass)

    /** Jolt builds shapes from settings on any thread; a discarded one releases its reference. */
    override fun prepareShape(shape: ColliderShape): PreparedShape {
        val joltShape = JoltShapes.create(shape)
        return PreparedShape(shape, joltShape) { joltShape.close() }
    }

    override fun createRigidBody(prepared: PreparedShape, mass: Float): IRigidBodyHandle {
        check(prepared.consume()) { "PreparedShape already used" }
        val joltShape = prepared.native as? ShapeRefC ?: JoltShapes.create(prepared.shape)
        return addStandalone(prepared.shape, joltShape, mass)
    }

    /** Takes ownership of [joltShape] (closed by [addBody]). */
    private fun addStandalone(shape: ColliderShape, joltShape: ShapeRefC, mass: Float): IRigidBodyHandle {
        val type = if (mass > 0f && shape !is ColliderShape.Heightfield) BodyType.Dynamic else BodyType.Static
        val settings = BodyCreationSettings(
            joltShape, RVec3(), Quat(0f, 0f, 0f, 1f), motionTypeOf(type),
            layers.objectLayer(STANDALONE_LAYER, STANDALONE_LAYER, type != BodyType.Static),
        )
        if (type != BodyType.Static) dynamicCapable(settings, mass)
        return addBody(
            settings, joltShape, type, if (type == BodyType.Static) 0f else mass, STANDALONE_LAYER, STANDALONE_LAYER,
            false, 0f, 0f, null, listOf(ShapePart(shape, Vector3f())),
        )
    }

    /** A pivot, not an obstacle: a tiny static sensor, so it never pushes the body jointed to it. */
    override fun createStaticAnchor(location: Vector3f): IRigidBodyHandle {
        val anchorShape = ColliderShape.Box(Vector3f(ANCHOR_HALF_EXTENT), 0f)
        val joltShape = JoltShapes.create(anchorShape)
        val settings = BodyCreationSettings(
            joltShape,
            RVec3(location.x.toDouble(), location.y.toDouble(), location.z.toDouble()),
            Quat(0f, 0f, 0f, 1f), EMotionType.Static,
            layers.objectLayer(STANDALONE_LAYER, STANDALONE_LAYER, false),
        )
        settings.setIsSensor(true)
        return addBody(
            settings, joltShape, BodyType.Static, 0f, STANDALONE_LAYER, STANDALONE_LAYER, true, 0f, 0f, null,
            listOf(ShapePart(anchorShape, Vector3f())),
        )
    }

    override fun removeRigidBody(handle: IRigidBodyHandle) {
        (handle as? JoltRigidBodyHandle)?.let { destroyBody(it) }
    }

    // --- characters ---

    /**
     * A `CharacterVirtual` (PHY-19e) with its inner kinematic body registered as a handle owned by [owner], so rays,
     * shape casts, overlaps and contacts report the character's object.
     */
    override fun createCharacter(desc: CharacterDescription, owner: GameObject): ICharacterHandle? {
        if (destroyed) return null
        val objectLayer = layers.objectLayer(desc.collisionLayer, desc.collisionMask, true)
        val character = JoltCharacter.create(system, tempAllocator, desc, owner, objectLayer)
        val body = BodyLockWrite(system.bodyLockInterfaceNoLock, character.character.innerBodyId).use { it.body }
        val inner = JoltRigidBodyHandle(
            bodies, layers, body, BodyType.Kinematic, desc.mass, desc.collisionLayer, desc.collisionMask, false, 0f, 0f,
            owner, listOf(ShapePart(desc.capsule(false), Vector3f(0f, desc.centerHeight(false), 0f))), Vector3f(1f),
        )
        inner.isCharacterInner = true
        handles[inner.id] = inner
        character.inner = inner
        characters += character
        return character
    }

    override fun removeCharacter(handle: ICharacterHandle) {
        val character = handle as? JoltCharacter ?: return
        if (!characters.remove(character)) return
        val listener = contactListener
        character.triggers.forEach { id -> handles[id]?.gameObject?.let { listener?.onTriggerExit(it, character.owner) } }
        character.triggers.clear()
        character.inner?.let { inner ->
            contacts.forget(inner, null)
            handles.remove(inner.id)
        }
        // Jolt removes and destroys the inner body with the character
        character.close()
    }

    /**
     * Trigger enter / exit for characters: Jolt's inner body is kinematic without kinematic-vs-static contacts, so
     * static sensors never see it; instead each character's capsule is tested against the triggers after every step.
     */
    private fun reportCharacterTriggers() {
        if (characters.isEmpty()) return
        val listener = contactListener
        val position = Vector3f()
        val rotation = Quaternionf()
        for (character in characters) {
            val inner = character.inner ?: continue
            val now = LinkedHashSet<Int>()
            collideAt(character.currentShape, character.getPosition(position), character.getRotation(rotation))
            for (i in 0 until overlapCollector.countHits()) {
                val trigger = handles[overlapCollector.get(i).bodyId2] ?: continue
                if (!trigger.isTrigger || trigger.gameObject === character.owner) continue
                if ((trigger.collisionLayer and inner.collisionMask) == 0 || (trigger.collisionMask and inner.collisionLayer) == 0) continue
                now += trigger.id
            }
            for (id in now) if (id !in character.triggers) handles[id]?.gameObject?.let { listener?.onTriggerEnter(it, character.owner) }
            for (id in character.triggers) if (id !in now) handles[id]?.gameObject?.let { listener?.onTriggerExit(it, character.owner) }
            character.triggers.clear()
            character.triggers += now
        }
    }

    /** With [report], a body leaving a trigger makes it report an exit (as Bullet does on removal). */
    private fun destroyBody(handle: JoltRigidBodyHandle, report: Boolean = true) {
        // A character's inner body goes with its character (removeCharacter)
        if (handle.isCharacterInner || !handles.containsKey(handle.id)) return
        // A trigger going away reports the characters inside it leaving
        for (character in characters) {
            if (character.triggers.remove(handle.id) && report) {
                handle.gameObject?.let { contactListener?.onTriggerExit(it, character.owner) }
            }
        }
        // A vehicle goes before its chassis body (it is rebuilt on the next drive if the body is re-added)
        vehicles.entries.filter { it.value.chassis === handle }.forEach { detachVehicle(it.key, it.value) }
        // Jolt would keep a dangling body in its joints: drop them first (the descriptor can be re-added later)
        joints.filter { it.bodyA === handle || it.bodyB === handle }.forEach { detach(it) }
        contacts.forget(handle, if (report) contactListener else null)
        handles.remove(handle.id)
        bodies.removeBody(handle.id)
        bodies.destroyBody(handle.id)
    }

    // --- joints ---

    /** Adds the joint; a descriptor added before (and removed) is re-added, rebuilt if one of its bodies was rebuilt. */
    override fun addConstraint(constraint: IPhysicsConstraint) {
        val existing = constraint.rawJoint as? JoltJoint
        val joint = if (existing != null && existing in joints && isLive(existing)) existing
        else {
            existing?.let { detach(it) }
            JoltJoints.create(constraint, ::bodyOf).also { joints += it }
        }
        constraint.rawJoint = joint
        if (joint.added) return
        system.addConstraint(joint.ref)
        joint.added = true
        bodies.activateConstraint(joint.constraint)
    }

    override fun removeConstraint(constraint: IPhysicsConstraint) {
        val joint = constraint.rawJoint as? JoltJoint ?: return
        if (joint !in joints) return
        if (joint.added) {
            // Wake the bodies so a body held at rest starts falling
            bodies.activateConstraint(joint.constraint)
            system.removeConstraint(joint.constraint)
            joint.added = false
        }
    }

    override val supportsJointMotors: Boolean get() = true

    /** PHY-19a: both swing-twist motors to position mode, toward [targetInConstraintSpace]. */
    override fun setJointMotorTarget(constraint: IPhysicsConstraint, targetInConstraintSpace: Quaternionf): Boolean {
        if (constraint !is ConeTwistConstraint3D || constraint.motor == null) return false
        val joint = constraint.rawJoint as? JoltJoint ?: return false
        if (joint !in joints || !joint.added) return false
        val swingTwist = joint.constraint as? SwingTwistConstraint ?: return false
        val q = JoltJoints.swingTwistTarget(targetInConstraintSpace)
        swingTwist.setSwingMotorState(EMotorState.Position)
        swingTwist.setTwistMotorState(EMotorState.Position)
        swingTwist.setTargetOrientationCs(Quat(q.x, q.y, q.z, q.w))
        bodies.activateConstraint(joint.constraint)
        return true
    }

    override fun releaseJointMotor(constraint: IPhysicsConstraint): Boolean {
        if (constraint !is ConeTwistConstraint3D || constraint.motor == null) return false
        val joint = constraint.rawJoint as? JoltJoint ?: return false
        if (joint !in joints || !joint.added) return false
        val swingTwist = joint.constraint as? SwingTwistConstraint ?: return false
        swingTwist.setSwingMotorState(EMotorState.Off)
        swingTwist.setTwistMotorState(EMotorState.Off)
        bodies.activateConstraint(joint.constraint)
        return true
    }

    // --- vehicles (PHY-19c) ---

    override val supportsNativeVehicles: Boolean get() = true

    override fun driveVehicle(go: GameObject, vehicle: VehicleComponent): Boolean {
        if (destroyed) return false
        val chassis = (go.getComponent<RigidBody3D>()?.rawBody as? JoltRigidBodyHandle)?.takeIf { handles[it.id] === it }
        if (chassis == null || vehicle.wheels.isEmpty() || chassis.motionType != BodyType.Dynamic) {
            removeVehicle(go)
            return false
        }
        var native = vehicles[go]
        if (native != null && (native.chassis !== chassis || native.settings != vehicle)) {
            detachVehicle(go, native)
            native = null
        }
        if (native == null) {
            native = JoltVehicle.create(chassis, vehicle, layers.objectLayer(chassis.collisionLayer, chassis.collisionMask, true))
            system.addConstraint(native.ref)
            system.addStepListener(native.listener)
            native.added = true
            vehicles[go] = native
        }
        native.drive(vehicle)
        // A sleeping car does not react to its controls: wake it while it is driven
        if (vehicle.throttle != 0f || vehicle.brake != 0f || vehicle.steering != 0f || vehicle.handBrake != 0f) bodies.activateBody(chassis.id)
        return true
    }

    override fun readVehicle(go: GameObject, vehicle: VehicleComponent) {
        vehicles[go]?.read(vehicle, lastStepDt)
    }

    override fun removeVehicle(go: GameObject) {
        vehicles[go]?.let { detachVehicle(go, it) }
    }

    private fun detachVehicle(go: GameObject, native: JoltVehicle) {
        vehicles.remove(go)
        if (native.added) {
            system.removeStepListener(native.listener)
            system.removeConstraint(native.constraint)
            native.added = false
        }
        native.close()
    }

    private fun isLive(joint: JoltJoint) = handles[joint.bodyA.id] === joint.bodyA && handles[joint.bodyB.id] === joint.bodyB

    /** Removes the joint from the system and frees it. */
    private fun detach(joint: JoltJoint) {
        if (!joints.remove(joint)) return
        if (joint.added) system.removeConstraint(joint.constraint)
        joint.added = false
        joint.ref.close()
    }

    private fun bodyOf(handle: IRigidBodyHandle): JoltRigidBodyHandle =
        (handle as? JoltRigidBodyHandle)?.takeIf { handles[it.id] === it }
            ?: throw IllegalArgumentException("Rigid body was not created by this Jolt world")

    // --- simulation ---

    override fun step(fixedDt: Float) {
        if (destroyed || !fixedDt.isFinite() || fixedDt <= 0f) return
        val start = System.nanoTime()
        lastStepDt = fixedDt
        if (characters.isNotEmpty()) {
            val gravity = getGravity()
            for (character in characters) character.update(fixedDt, gravity)
        }
        system.update(fixedDt, 1, tempAllocator, jobSystem)
        contacts.drainRolling { id, r ->
            val handle = handles[id] ?: return@drainRolling
            val k = RollingDrag.factor(r, fixedDt)
            if (k < 1f) {
                handle.linearVelocity = handle.linearVelocity.mul(k)
                handle.angularVelocity = handle.angularVelocity.mul(k)
            }
        }
        EngineStats.physicsStepTime.set(System.nanoTime() - start)
        contacts.afterStep(contactListener)
        reportCharacterTriggers()
    }

    /** Draws every body's collider wireframe (see [JoltDebugDraw]) when [debugEnabled]. */
    override fun debugDraw(dt: Float) {
        if (!debugEnabled || destroyed) return
        for (handle in handles.values) JoltDebugDraw.draw(debugRenderer, handle)
    }

    // --- queries ---

    override fun raycastClosest(from: Vector3f, to: Vector3f, excludeBody: IPhysicsBody3D?): Float? {
        castRay(from, to)
        val excluded = excludedHandle(excludeBody)
        var closest: Float? = null
        for (i in 0 until rayCollector.countHits()) {
            val hit = rayCollector.get(i)
            val handle = handles[hit.bodyId] ?: continue
            if (isQueryable(handle, ALL_LAYERS, excluded) && (closest == null || hit.fraction < closest)) closest = hit.fraction
        }
        return closest
    }

    override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): PhysicsHit? =
        raycastAll(from, to, layerMask, excludeBody).firstOrNull()

    override fun raycastAll(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): List<PhysicsHit> {
        castRay(from, to)
        rayCollector.sort()
        val excluded = excludedHandle(excludeBody)
        val result = ArrayList<PhysicsHit>()
        for (i in 0 until rayCollector.countHits()) {
            val hit = rayCollector.get(i)
            val handle = handles[hit.bodyId] ?: continue
            if (!isQueryable(handle, layerMask, excluded)) continue
            val point = Vector3f(to).sub(from).mul(hit.fraction).add(from)
            tempR.set(point.x.toDouble(), point.y.toDouble(), point.z.toDouble())
            val normal = handle.body.getWorldSpaceSurfaceNormal(hit.subShapeId2, tempR)
            result += PhysicsHit(handle.gameObject, point, Vector3f(normal.x, normal.y, normal.z), hit.fraction)
        }
        return result
    }

    private fun castRay(from: Vector3f, to: Vector3f) {
        if (debugEnabled) debugRenderer.addLine3D(from, to, Vector3f(1f, 0f, 1f), 1)
        rayCollector.reset()
        val ray = RRayCast(
            RVec3(from.x.toDouble(), from.y.toDouble(), from.z.toDouble()),
            Vec3(to.x - from.x, to.y - from.y, to.z - from.z),
        )
        try {
            system.narrowPhaseQueryNoLock.castRay(
                ray, raySettings, rayCollector, broadPhaseFilter, objectLayerFilter, bodyFilter, shapeFilter,
            )
        } finally {
            ray.close()
        }
    }

    override fun shapeCast(
        shape: ColliderShape,
        from: Vector3f,
        to: Vector3f,
        layerMask: Int,
        excludeBody: IPhysicsBody3D?,
    ): PhysicsHit? {
        require(shape !is ColliderShape.TriangleMesh && shape !is ColliderShape.CompoundHull && shape !is ColliderShape.Heightfield) { "Shape casts need a convex shape" }
        val castShape = JoltShapes.create(shape)
        val excluded = excludedHandle(excludeBody)
        shapeCollector.reset()
        val com = castShape.centerOfMass
        // The cast moves the shape's centre of mass; start it where the shape's origin is at [from]
        val start = RMat44.sRotationTranslation(
            Quat(0f, 0f, 0f, 1f),
            RVec3((from.x + com.x).toDouble(), (from.y + com.y).toDouble(), (from.z + com.z).toDouble()),
        )
        val cast = RShapeCast(castShape, Vec3(1f, 1f, 1f), start, Vec3(to.x - from.x, to.y - from.y, to.z - from.z))
        try {
            origin.set(0.0, 0.0, 0.0)
            system.narrowPhaseQueryNoLock.castShape(
                cast, shapeCastSettings, origin, shapeCollector, broadPhaseFilter, objectLayerFilter, bodyFilter, shapeFilter,
            )
        } finally {
            cast.close()
            start.close()
            castShape.close()
        }

        var best: JoltRigidBodyHandle? = null
        var bestFraction = Float.MAX_VALUE
        val normal = Vector3f()
        for (i in 0 until shapeCollector.countHits()) {
            val hit = shapeCollector.get(i)
            val handle = handles[hit.bodyId2] ?: continue
            if (!isQueryable(handle, layerMask, excluded) || hit.fraction >= bestFraction) continue
            best = handle
            bestFraction = hit.fraction
            // The penetration axis points from the cast shape into the hit body; the surface normal faces back
            val axis = hit.penetrationAxis
            normal.set(-axis.x, -axis.y, -axis.z)
        }
        val hitHandle = best ?: return null
        if (normal.lengthSquared() > 0f) normal.normalize()
        return PhysicsHit(hitHandle.gameObject, Vector3f(to).sub(from).mul(bestFraction).add(from), normal, bestFraction)
    }

    override fun overlap(
        shape: ColliderShape,
        position: Vector3f,
        rotation: Quaternionf,
        layerMask: Int,
        excludeBody: IPhysicsBody3D?,
    ): List<GameObject> {
        ScenePhysicsQueries.requireQueryShape(shape)
        val queryShape = JoltShapes.create(shape)
        val excluded = excludedHandle(excludeBody)
        try {
            collideAt(queryShape, position, rotation)
        } finally {
            queryShape.close()
        }
        val found = LinkedHashMap<GameObject, Vector3f>()
        for (i in 0 until overlapCollector.countHits()) {
            val handle = handles[overlapCollector.get(i).bodyId2] ?: continue
            if (!isQueryable(handle, layerMask, excluded)) continue
            val go = handle.gameObject ?: continue
            if (go !in found) found[go] = handle.getLocation(Vector3f())
        }
        return ScenePhysicsQueries.nearestFirst(position, found)
    }

    /** Fills [overlapCollector] with what [queryShape], its origin at [position], overlaps. */
    private fun collideAt(queryShape: ShapeRefC, position: Vector3f, rotation: Quaternionf) {
        overlapCollector.reset()
        // Jolt places the shape by its centre of mass
        val com = queryShape.centerOfMass.let { rotation.transform(Vector3f(it.x, it.y, it.z)) }
        val q = Quat(rotation.x, rotation.y, rotation.z, rotation.w)
        val transform = RMat44.sRotationTranslation(
            q, RVec3((position.x + com.x).toDouble(), (position.y + com.y).toDouble(), (position.z + com.z).toDouble()),
        )
        try {
            origin.set(0.0, 0.0, 0.0)
            system.narrowPhaseQueryNoLock.collideShape(
                queryShape, Vec3(1f, 1f, 1f), transform, overlapSettings, origin, overlapCollector,
                broadPhaseFilter, objectLayerFilter, bodyFilter, shapeFilter,
            )
        } finally {
            transform.close()
        }
    }

    private fun excludedHandle(body: IPhysicsBody3D?): JoltRigidBodyHandle? =
        body.queryBody() as? JoltRigidBodyHandle

    /** Same rule as the Bullet backend: not excluded, not a trigger, and on a layer in [layerMask]. */
    private fun isQueryable(handle: JoltRigidBodyHandle, layerMask: Int, excluded: JoltRigidBodyHandle?): Boolean =
        handle !== excluded && !handle.isTrigger && (handle.collisionLayer and layerMask) != 0

    // --- lifecycle ---

    override fun destroy() {
        if (destroyed) return
        destroyed = true
        vehicles.entries.toList().forEach { detachVehicle(it.key, it.value) }
        joints.toList().forEach { detach(it) }
        characters.toList().forEach { it.triggers.clear(); removeCharacter(it) }
        handles.values.toList().forEach { destroyBody(it, report = false) }
        system.close()
        jobSystem.close()
        tempAllocator.close()
        layers.close()
        contacts.close()
        listOf(
            rayCollector, shapeCollector, raySettings, shapeCastSettings, overlapCollector, overlapSettings,
            broadPhaseFilter, objectLayerFilter, bodyFilter, shapeFilter,
        ).forEach { it.close() }
    }

    /** Native objects this world owns and must free in [destroy] (leak tests check each one was released). */
    internal fun ownedNativeObjects(): List<JoltPhysicsObject> = listOf(
        system, jobSystem, tempAllocator, contacts.listener,
        layers.pairFilter, layers.broadPhaseLayers, layers.objectVsBroadPhase,
        rayCollector, shapeCollector, raySettings, shapeCastSettings, overlapCollector, overlapSettings,
        broadPhaseFilter, objectLayerFilter, bodyFilter, shapeFilter,
    ) + joints.map { it.ref } + vehicles.values.flatMap { it.ownedNativeObjects } +
        characters.flatMap { it.ownedNativeObjects }

    private fun motionTypeOf(type: BodyType) = when (type) {
        BodyType.Static -> EMotionType.Static
        BodyType.Kinematic -> EMotionType.Kinematic
        BodyType.Dynamic -> EMotionType.Dynamic
    }
}

private const val MAX_BODIES = 65_536
private const val MAX_BODY_PAIRS = 65_536
private const val MAX_CONTACT_CONSTRAINTS = 20_480
private const val TEMP_ALLOCATOR_BYTES = 16 * 1024 * 1024
private const val STANDALONE_LAYER = 1
private const val ANCHOR_HALF_EXTENT = 0.01f
private const val THREADS_PROPERTY = "skate.jolt.threads"

/** Solver threads: the `skate.jolt.threads` system property, else one less than the cores, between 1 and 4. */
private fun defaultThreadCount(): Int =
    System.getProperty(THREADS_PROPERTY)?.toIntOrNull()?.coerceAtLeast(1)
        ?: (Runtime.getRuntime().availableProcessors() - 1).coerceIn(1, 4)

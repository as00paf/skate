package com.pafoid.skate.engine.physics3d.jolt

import com.github.stephengold.joltjni.AllHitCastRayCollector
import com.github.stephengold.joltjni.AllHitCastShapeCollector
import com.github.stephengold.joltjni.AllHitCollideShapeCollector
import com.github.stephengold.joltjni.BodyCreationSettings
import com.github.stephengold.joltjni.BodyFilter
import com.github.stephengold.joltjni.BodyInterface
import com.github.stephengold.joltjni.BodyLockWrite
import com.github.stephengold.joltjni.BroadPhaseLayerFilter
import com.github.stephengold.joltjni.CollideShapeSettings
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
import com.github.stephengold.joltjni.SwingTwistConstraint
import com.github.stephengold.joltjni.TempAllocatorImpl
import com.github.stephengold.joltjni.Vec3
import com.github.stephengold.joltjni.enumerate.EActivation
import com.github.stephengold.joltjni.enumerate.EBackFaceMode
import com.github.stephengold.joltjni.enumerate.EBodyType
import com.github.stephengold.joltjni.enumerate.EMotionQuality
import com.github.stephengold.joltjni.enumerate.EMotionType
import com.github.stephengold.joltjni.enumerate.EMotorState
import com.github.stephengold.joltjni.enumerate.EOverrideMassProperties
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.BodyCollision
import com.pafoid.skate.engine.physics3d.BodyDescription
import com.pafoid.skate.engine.physics3d.BodyMotion
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.CharacterDescription
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.ContactSurfaces
import com.pafoid.skate.engine.physics3d.ICharacterHandle
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.PhysicsContactListener
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.physics3d.PreparedShape
import com.pafoid.skate.engine.physics3d.RollingDrag
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.physics3d.ShapePart
import com.pafoid.skate.engine.physics3d.SolverIterations
import com.pafoid.skate.engine.physics3d.VehicleAerodynamics
import com.pafoid.skate.engine.physics3d.WorldPose
import com.pafoid.skate.engine.physics3d.constraints.ConeTwistConstraint3D
import com.pafoid.skate.engine.physics3d.constraints.IPhysicsConstraint
import com.pafoid.skate.engine.physics3d.isPartOf
import com.pafoid.skate.engine.physics3d.queryBody
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.IdentityHashMap

/**
 * Created only by `Physics3DFactory` after [JoltRuntime.ensureLoaded]. Not thread-safe: call it from the stepping
 * thread.
 */
class JoltPhysics3D internal constructor(
    private val debugRenderer: DebugRenderer?,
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

    private val vehicles = IdentityHashMap<GameObject, JoltVehicle>()

    private val characters = LinkedHashSet<JoltCharacter>()
    private val squeeze = JoltSqueeze(characters) { handles[it] }
    private val descending = ArrayList<JoltCharacter>()
    private var lastStepDt = 1f / 60f

    private val combineFriction = CombineFunction.product(true)
    private val combineRestitution = CombineFunction.product(false)

    private val broadPhaseFilter = BroadPhaseLayerFilter()
    private val objectLayerFilter = ObjectLayerFilter()
    private val bodyFilter = BodyFilter()
    private val shapeFilter = ShapeFilter()
    private val rayCollector = AllHitCastRayCollector()
    private val shapeCollector = AllHitCastShapeCollector()
    private val raySettings = RayCastSettings().apply {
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

    /** Stays false without a debug renderer (headless worlds draw nothing). */
    override var debugEnabled = false
        set(value) {
            field = value && debugRenderer != null
        }

    override var contactListener: PhysicsContactListener? = null

    /** Jolt's velocity steps, its counterpart of Bullet's iterations; the position steps keep Jolt's default. */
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

    override fun add(go: GameObject) {
        val rb = go.getComponent<RigidBody3D>() ?: return
        val desc = BodyDescription.of(go) ?: return
        (rb.rawBody as? JoltRigidBodyHandle)?.let { existing ->
            val sameMotion = existing.mass == desc.mass && existing.motionType == desc.motionType
            if (sameMotion && existing.centerOfMass == desc.centerOfMass) {
                existing.setPose(desc.position, desc.rotation, clearMotion = false)
                syncMaterial(existing, rb)
                return
            }
            val rebuilt = createBody(desc, go)
            contacts.rebind(existing.id, rebuilt.id)
            destroyBody(existing, report = false)
            rb.rawBody = rebuilt
            return
        }
        rb.rawBody = createBody(desc, go)
    }

    private fun createBody(desc: BodyDescription, go: GameObject): JoltRigidBodyHandle {
        val shape = JoltShapes.balancedAt(JoltShapes.body(desc.parts, desc.scale), desc.centerOfMass)
        val moving = desc.motionType != BodyType.Static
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
        return addBody(settings, shape, desc, go)
    }

    /**
     * Kinematic bodies also touch static and kinematic ones here, so contacts and triggers report them as Bullet does.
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
        desc: BodyDescription,
        go: GameObject?,
    ): JoltRigidBodyHandle {
        try {
            val body = bodies.createBody(settings)
            bodies.addBody(body.id, EActivation.Activate)
            val handle = JoltRigidBodyHandle(bodies, layers, body, desc, go)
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
        val desc = BodyDescription(
            BodyMotion(type, if (type == BodyType.Static) 0f else mass),
            listOf(ShapePart(shape, Vector3f())),
            BodyCollision(STANDALONE_LAYER, STANDALONE_LAYER),
        )
        return addBody(settings, joltShape, desc, go = null)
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
        val desc = BodyDescription(
            BodyMotion(BodyType.Static, 0f),
            listOf(ShapePart(anchorShape, Vector3f())),
            BodyCollision(STANDALONE_LAYER, STANDALONE_LAYER, isTrigger = true),
        )
        return addBody(settings, joltShape, desc, go = null)
    }

    override fun removeRigidBody(handle: IRigidBodyHandle) {
        (handle as? JoltRigidBodyHandle)?.let { destroyBody(it) }
    }

    /** Bodies with an owner, for the characters' filters: a `CharacterVirtual` does not ask the contact listener. */
    private val parts = LinkedHashSet<JoltRigidBodyHandle>()

    override fun attachPart(handle: IRigidBodyHandle, owner: GameObject?) {
        val part = (handle as? JoltRigidBodyHandle)?.takeIf { handles[it.id] === it } ?: return
        val previous = part.partOf
        part.partOf = owner
        if (owner != null) parts += part else parts -= part
        bodies.invalidateContactCache(part.id)
        characters.filter { it.owner === owner || it.owner === previous }.forEach(::ignoreParts)
    }

    private val passable = LinkedHashSet<JoltRigidBodyHandle>()

    override fun setPassable(handle: IRigidBodyHandle, passable: Boolean) {
        val body = (handle as? JoltRigidBodyHandle)?.takeIf { handles[it.id] === it } ?: return
        if (body.passable == passable) return
        body.passable = passable
        if (passable) this.passable += body else this.passable -= body
        bodies.invalidateContactCache(body.id)
        characters.forEach(::ignoreParts)
    }

    /** A corpse's own capsule passes through the other characters too, so they do not shove it. */
    private fun ignoreParts(character: JoltCharacter) {
        val inner = character.inner
        val others = if (inner?.passable == true) characters.mapNotNull { it.inner } else passable
        val ignored = parts.filter { it.partOf === character.owner } + others.filter { it !== inner }
        character.ignoreOnly(ignored.map { it.id }.distinct())
    }

    /** The inner body is registered as a handle owned by [owner], so queries and contacts report the character. */
    override fun createCharacter(desc: CharacterDescription, owner: GameObject): ICharacterHandle? {
        if (destroyed) return null
        val objectLayer = layers.objectLayer(desc.collisionLayer, desc.collisionMask, true)
        val space = JoltCharacterSpace(this, system, tempAllocator, squeeze)
        val character = JoltCharacter.create(space, desc, owner, objectLayer)
        val body = BodyLockWrite(system.bodyLockInterfaceNoLock, character.character.innerBodyId).use { it.body }
        val innerDesc = BodyDescription(
            BodyMotion(BodyType.Kinematic, desc.mass),
            listOf(ShapePart(desc.capsule(false), Vector3f(0f, desc.centerHeight(false), 0f))),
            BodyCollision(desc.collisionLayer, desc.collisionMask),
        )
        val inner = JoltRigidBodyHandle(bodies, layers, body, innerDesc, owner)
        inner.isCharacterInner = true
        handles[inner.id] = inner
        character.inner = inner
        characters += character
        if (passable.isEmpty()) ignoreParts(character) else characters.forEach(::ignoreParts)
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
            if (passable.remove(inner)) characters.forEach(::ignoreParts)
        }
        character.close()
    }

    /** Jolt's kinematic inner body has no kinematic-vs-static contacts, so each capsule is tested against triggers. */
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
                if (trigger.gameObject !== character.owner && trigger.senses(inner)) now += trigger.id
            }
            for (id in now) if (id !in character.triggers) handles[id]?.gameObject?.let { listener?.onTriggerEnter(it, character.owner) }
            for (id in character.triggers) if (id !in now) handles[id]?.gameObject?.let { listener?.onTriggerExit(it, character.owner) }
            character.triggers.clear()
            character.triggers += now
        }
    }

    /** With [report], a body leaving a trigger makes it report an exit (as Bullet does on removal). */
    private fun destroyBody(handle: JoltRigidBodyHandle, report: Boolean = true) {
        if (handle.isCharacterInner || !handles.containsKey(handle.id)) return
        for (character in characters) {
            if (character.triggers.remove(handle.id) && report) {
                handle.gameObject?.let { contactListener?.onTriggerExit(it, character.owner) }
            }
            character.carry.release(handle)
        }
        vehicles.entries.filter { it.value.chassis === handle }.forEach { detachVehicle(it.key, it.value) }
        joints.filter { it.bodyA === handle || it.bodyB === handle }.forEach {
            (if (it.bodyA === handle) it.bodyB else it.bodyA).wake()
            detach(it)
        }
        contacts.forget(handle, if (report) contactListener else null)
        handles.remove(handle.id)
        val wasPart = parts.remove(handle)
        if (passable.remove(handle)) {
            characters.forEach(::ignoreParts)
        } else if (wasPart) {
            characters.filter { it.owner === handle.partOf }.forEach(::ignoreParts)
        }
        bodies.removeBody(handle.id)
        bodies.destroyBody(handle.id)
    }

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
            bodies.activateConstraint(joint.constraint)
            system.removeConstraint(joint.constraint)
            joint.added = false
        }
    }

    override val supportsJointMotors: Boolean get() = true

    /** Both swing-twist motors to position mode, toward [targetInConstraintSpace]. */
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
        applyVehicleDrag(native, vehicle)
        if (vehicle.throttle != 0f || vehicle.brake != 0f || vehicle.steering != 0f || vehicle.handBrake != 0f) bodies.activateBody(chassis.id)
        return true
    }

    private fun applyVehicleDrag(native: JoltVehicle, vehicle: VehicleComponent) {
        val chassis = native.chassis
        val force = VehicleAerodynamics.force(
            vehicle, chassis.linearVelocity, chassis.getRotation(tempQ), lastStepDt / chassis.mass, Vector3f(),
        )
        val rolling = native.rollingDrag(lastStepDt, Vector3f())
        if (chassis.linearVelocity.length() > MIN_DRAG_SPEED) force.fma(chassis.mass / lastStepDt, rolling)
        if (force.lengthSquared() > 0f) chassis.applyCentralForce(force)
    }

    override fun readVehicle(go: GameObject, vehicle: VehicleComponent) {
        vehicles[go]?.read(vehicle, lastStepDt, contactSurfaces) { handles[it] }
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

    private fun detach(joint: JoltJoint) {
        if (!joints.remove(joint)) return
        if (joint.added) system.removeConstraint(joint.constraint)
        joint.added = false
        joint.ref.close()
    }

    private fun bodyOf(handle: IRigidBodyHandle): JoltRigidBodyHandle =
        (handle as? JoltRigidBodyHandle)?.takeIf { handles[it.id] === it }
            ?: throw IllegalArgumentException("Rigid body was not created by this Jolt world")

    override fun step(fixedDt: Float) {
        if (destroyed || !fixedDt.isFinite() || fixedDt <= 0f) return
        val start = System.nanoTime()
        lastStepDt = fixedDt
        val gravity = getGravity()
        descending.clear()
        for (character in characters) {
            if (character.descends) descending += character else character.update(fixedDt, gravity, bodiesMoved = false)
        }
        system.update(fixedDt, 1, tempAllocator, jobSystem)
        for (character in descending) character.update(fixedDt, gravity, bodiesMoved = true)
        for (character in characters) character.afterStep(::carrier)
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

    /** Characters and their parts do not carry the character that stands on them. */
    private fun carrier(id: Int): JoltRigidBodyHandle? =
        handles[id]?.takeIf { !it.isCharacterInner && it.partOf == null }

    override fun debugDraw(dt: Float) {
        val renderer = debugRenderer
        if (!debugEnabled || destroyed || renderer == null) return
        for (handle in handles.values) JoltDebugDraw.draw(renderer, handle)
    }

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
            val facing = Vector3f(normal.x, normal.y, normal.z)
            result += PhysicsHit(handle.reportedObject, point, facing, hit.fraction, handle.asPart)
        }
        return result
    }

    private fun castRay(from: Vector3f, to: Vector3f) {
        if (debugEnabled) debugRenderer?.addLine3D(from, to, Vector3f(1f, 0f, 1f), 1)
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
    ): PhysicsHit? = shapeCastAll(shape, from, to, layerMask, excludeBody).firstOrNull()

    override fun shapeCastAll(
        shape: ColliderShape,
        from: Vector3f,
        to: Vector3f,
        layerMask: Int,
        excludeBody: IPhysicsBody3D?,
    ): List<PhysicsHit> {
        require(shape !is ColliderShape.TriangleMesh && shape !is ColliderShape.CompoundHull && shape !is ColliderShape.Heightfield) { "Shape casts need a convex shape" }
        val castShape = JoltShapes.create(shape)
        val excluded = excludedHandle(excludeBody)
        shapeCollector.reset()
        val com = castShape.centerOfMass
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

        val hits = ArrayList<PhysicsHit>()
        for (i in 0 until shapeCollector.countHits()) {
            val hit = shapeCollector.get(i)
            val handle = handles[hit.bodyId2] ?: continue
            if (!isQueryable(handle, layerMask, excluded)) continue
            val axis = hit.penetrationAxis
            val normal = Vector3f(-axis.x, -axis.y, -axis.z)
            if (normal.lengthSquared() > 0f) normal.normalize()
            val point = Vector3f(to).sub(from).mul(hit.fraction).add(from)
            hits += PhysicsHit(handle.reportedObject, point, normal, hit.fraction, handle.asPart)
        }
        hits.sortBy { it.fraction }
        return hits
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
            val go = handle.reportedObject ?: continue
            ScenePhysicsQueries.addNearest(found, go, handle.getLocation(Vector3f()), position)
        }
        return ScenePhysicsQueries.nearestFirst(position, found)
    }

    private fun collideAt(queryShape: ShapeRefC, position: Vector3f, rotation: Quaternionf) {
        overlapCollector.reset()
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
        handle !== excluded && !handle.isTrigger && !handle.passable && (handle.collisionLayer and layerMask) != 0 &&
            !isPartOf(excluded?.gameObject, handle.partOf)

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

/** m/s: rolling resistance leaves slower vehicles alone, so that they can sleep. */
private const val MIN_DRAG_SPEED = 0.05f
private const val THREADS_PROPERTY = "skate.jolt.threads"

/** Solver threads: the `skate.jolt.threads` system property, else one less than the cores, between 1 and 4. */
private fun defaultThreadCount(): Int =
    System.getProperty(THREADS_PROPERTY)?.toIntOrNull()?.coerceAtLeast(1)
        ?: (Runtime.getRuntime().availableProcessors() - 1).coerceIn(1, 4)

private fun JoltRigidBodyHandle.senses(body: JoltRigidBodyHandle): Boolean =
    isTrigger && (collisionLayer and body.collisionMask) != 0 && (collisionMask and body.collisionLayer) != 0

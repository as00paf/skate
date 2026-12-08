package com.pafoid.skate.engine.physics3d.bullet
import com.pafoid.skate.engine.physics3d.WorldPose
import com.pafoid.skate.engine.physics3d.SolverIterations
import com.jme3.bullet.PhysicsSpace
import com.jme3.bullet.collision.PhysicsCollisionListener
import com.jme3.bullet.collision.PhysicsCollisionObject
import com.jme3.bullet.collision.ManifoldPoints
import com.pafoid.skate.engine.physics3d.ContactSurface
import com.pafoid.skate.engine.physics3d.ContactSurfaces
import com.pafoid.skate.engine.physics3d.RollingDrag
import com.jme3.bullet.collision.shapes.ConvexShape
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.PhysicsContactListener
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.jme3.bullet.RotationOrder
import com.jme3.bullet.joints.New6Dof
import com.jme3.bullet.joints.motors.MotorParam
import com.jme3.bullet.joints.motors.RotationMotor
import com.jme3.bullet.joints.HingeJoint
import com.jme3.bullet.joints.PhysicsJoint
import com.jme3.bullet.joints.SixDofJoint
import com.jme3.bullet.joints.SliderJoint
import com.jme3.bullet.collision.PhysicsRayTestResult
import com.jme3.bullet.collision.shapes.BoxCollisionShape
import com.jme3.bullet.objects.PhysicsGhostObject
import com.jme3.bullet.collision.shapes.CapsuleCollisionShape
import com.jme3.bullet.collision.shapes.CollisionShape
import com.jme3.bullet.collision.shapes.CompoundCollisionShape
import com.jme3.bullet.collision.shapes.CylinderCollisionShape
import com.jme3.bullet.collision.shapes.HeightfieldCollisionShape
import com.jme3.bullet.collision.shapes.HullCollisionShape
import com.jme3.bullet.collision.shapes.MeshCollisionShape
import com.jme3.bullet.collision.shapes.infos.IndexedMesh
import com.jme3.bullet.util.DebugShapeFactory
import com.jme3.bullet.objects.PhysicsRigidBody
import com.jme3.math.Matrix3f
import com.jme3.math.Quaternion
import java.util.WeakHashMap
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyDescription
import com.pafoid.skate.engine.physics3d.queryBody
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.ShapePart
import com.pafoid.skate.engine.physics3d.LongSet
import com.pafoid.skate.engine.physics3d.ShapeWireframe
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.ContactImpulse
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.PreparedShape
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.physics3d.constraints.ConeTwistConstraint3D
import com.pafoid.skate.engine.physics3d.constraints.JointMotor
import com.pafoid.skate.engine.physics3d.constraints.JointMotors
import com.pafoid.skate.engine.physics3d.constraints.FixedConstraint3D
import com.pafoid.skate.engine.physics3d.constraints.HingeConstraint3D
import com.pafoid.skate.engine.physics3d.constraints.SixDofConstraint3D
import com.pafoid.skate.engine.physics3d.constraints.SliderConstraint3D
import com.pafoid.skate.engine.physics3d.constraints.IPhysicsConstraint
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.utils.JomlVector3f
import com.pafoid.skate.engine.utils.toRadiansF
import org.joml.Quaternionf

class BulletPhysics3D(
    private val debugRenderer: DebugRenderer
) : IPhysics3D {
    // Bullet's default filter collides when either body's mask accepts the other; layers need both to agree
    private inner class LayeredPhysicsSpace : PhysicsSpace(BroadphaseType.DBVT) {
        override fun needsCollision(a: PhysicsCollisionObject, b: PhysicsCollisionObject): Boolean =
            super.needsCollision(a, b) &&
                (a.collisionGroup and b.collideWithGroups) != 0 && (b.collisionGroup and a.collideWithGroups) != 0

        override fun onContactProcessed(a: PhysicsCollisionObject, b: PhysicsCollisionObject, manifoldPointId: Long) {
            super.onContactProcessed(a, b, manifoldPointId)
            surfaceContact(a, b, manifoldPointId)
        }
    }

    override var contactSurfaces: ContactSurfaces? = null

    private val contactSurface = ContactSurface()
    private val surfacePoint = JmeVector3f()

    /** Highest rolling resistance each dynamic body touched during the step (PHY-46). */
    private val rolling = java.util.IdentityHashMap<PhysicsRigidBody, Float>()

    /** A contact with a surface body takes its friction from [contactSurfaces] at the contact point. */
    private fun surfaceContact(a: PhysicsCollisionObject, b: PhysicsCollisionObject, pointId: Long) {
        val surfaces = contactSurfaces ?: return
        val aIsSurface = a.userObject === BulletSurfaceBody
        if (aIsSurface == (b.userObject === BulletSurfaceBody)) return
        val other = (if (aIsSurface) b else a) as? PhysicsRigidBody ?: return
        if (!other.isDynamic) return
        if (aIsSurface) ManifoldPoints.getPositionWorldOnA(pointId, surfacePoint) else ManifoldPoints.getPositionWorldOnB(pointId, surfacePoint)
        if (!surfaces.lookup(surfacePoint.x, surfacePoint.y, surfacePoint.z, contactSurface)) return
        ManifoldPoints.setCombinedFriction(pointId, other.friction * contactSurface.friction)
        val r = contactSurface.rollingResistance
        if (r > (rolling[other] ?: 0f)) rolling[other] = r
    }

    /** Rolling resistance as a speed drag on the bodies that touched a surface during the step ([RollingDrag]). */
    private fun applyRollingDrag(fixedDt: Float) {
        if (rolling.isEmpty()) return
        for ((body, r) in rolling) {
            val k = RollingDrag.factor(r, fixedDt)
            if (k >= 1f || !body.isInWorld) continue
            body.setLinearVelocity(body.getLinearVelocity(surfacePoint).multLocal(k))
            body.setAngularVelocity(body.getAngularVelocity(surfacePoint).multLocal(k))
        }
        rolling.clear()
    }

    private val physicsSpace: PhysicsSpace = LayeredPhysicsSpace()

    override var debugEnabled = false

    override val rigidBodyCount: Int get() = physicsSpace.countRigidBodies()

    override val activeBodyCount: Int get() = physicsSpace.rigidBodyList.count { it.isActive && !it.isStatic }

    init {
        this.physicsSpace.setGravity(JmeVector3f(0f, -9.81f, 0f))
    }

    /**
     * Gets the current gravity vector of the physics world.
     *
     * @return The gravity vector in m/s².
     */
    override fun getGravity(): JomlVector3f {
        val g = physicsSpace.getGravity(null)
        return JomlVector3f(g.x, g.y, g.z)
    }

    /**
     * Sets the gravity vector for the physics world.
     *
     * @param gravity The new gravity vector in m/s².
     */
    override fun setGravity(gravity: JomlVector3f) {
        physicsSpace.setGravity(JmeVector3f(gravity.x, gravity.y, gravity.z))
        // Protected (scaled) bodies keep their own gravity: rescale them to the new world gravity (PHY-60)
        val g = getGravityJme()
        gravityScaled.keys.toList().forEach { it.applyGravity(g) }
    }

    /** Handles whose gravity scale is not 1 (PHY-60), weakly held: a dropped body leaves on its own. */
    private val gravityScaled = WeakHashMap<BulletRigidBodyHandle, Unit>()

    internal fun trackGravityScale(handle: BulletRigidBodyHandle, scaled: Boolean) {
        if (scaled) gravityScaled[handle] = Unit else gravityScaled.remove(handle)
    }

    internal fun getGravityJme(): JmeVector3f = physicsSpace.getGravity(null)

    override var contactListener: PhysicsContactListener? = null

    /** Bullet's sequential-impulse iterations; Bullet's own default is 10. */
    override var solverIterations: Int
        get() = physicsSpace.solverInfo.numIterations()
        set(value) {
            physicsSpace.solverInfo.setNumIterations(SolverIterations.clamp(value))
        }

    private val rayStart = JmeVector3f()
    private val rayEnd = JmeVector3f()
    private val rayResults = ArrayList<PhysicsRayTestResult>()

    /** Reuses scratch vectors and the result list so per-step ground checks only allocate inside Bullet. */
    override fun raycastClosest(from: JomlVector3f, to: JomlVector3f, excludeBody: IPhysicsBody3D?): Float? {
        if (debugEnabled) {
            debugRenderer.addLine3D(from, to, JomlVector3f(1f, 0f, 1f), 1)
        }
        val excluded = excludedObject(excludeBody)
        rayStart.set(from.x, from.y, from.z)
        rayEnd.set(to.x, to.y, to.z)
        rayResults.clear()
        physicsSpace.rayTest(rayStart, rayEnd, rayResults)

        var closest: Float? = null
        for (i in rayResults.indices) {
            val hit = rayResults[i]
            if (isQueryable(hit.collisionObject, ALL_LAYERS, excluded) && (closest == null || hit.hitFraction < closest)) {
                closest = hit.hitFraction
            }
        }
        return closest
    }

    override fun raycast(from: JomlVector3f, to: JomlVector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): PhysicsHit? =
        raycastAll(from, to, layerMask, excludeBody).firstOrNull()

    override fun raycastAll(
        from: JomlVector3f,
        to: JomlVector3f,
        layerMask: Int,
        excludeBody: IPhysicsBody3D?,
    ): List<PhysicsHit> {
        if (debugEnabled) {
            debugRenderer.addLine3D(from, to, JomlVector3f(1f, 0f, 1f), 1)
        }

        val excluded = excludedObject(excludeBody)
        val delta = JomlVector3f(to).sub(from)
        return physicsSpace.rayTest(from.toJme(), to.toJme())
            .filter { isQueryable(it.collisionObject, layerMask, excluded) }
            .sortedBy { it.hitFraction }
            .map { hit ->
                PhysicsHit(
                    gameObject = hit.collisionObject.userObject as? GameObject,
                    point = JomlVector3f(delta).mul(hit.hitFraction).add(from),
                    normal = hit.getHitNormalLocal(null).toVector3f(),
                    fraction = hit.hitFraction,
                )
            }
    }

    override fun shapeCast(
        shape: ColliderShape,
        from: JomlVector3f,
        to: JomlVector3f,
        layerMask: Int,
        excludeBody: IPhysicsBody3D?,
    ): PhysicsHit? {
        val convex = createShape(shape) as? ConvexShape
            ?: throw IllegalArgumentException("Shape casts need a convex shape")
        val excluded = excludedObject(excludeBody)
        val delta = JomlVector3f(to).sub(from)
        val hit = physicsSpace.sweepTest(convex, translationOnly(from), translationOnly(to), ArrayList(), 0f)
            .filter { isQueryable(it.collisionObject, layerMask, excluded) }
            .minByOrNull { it.hitFraction } ?: return null
        return PhysicsHit(
            gameObject = hit.collisionObject.userObject as? GameObject,
            point = JomlVector3f(delta).mul(hit.hitFraction).add(from),
            normal = hit.getHitNormalLocal(null).toVector3f(),
            fraction = hit.hitFraction,
        )
    }

    override fun overlap(
        shape: ColliderShape,
        position: JomlVector3f,
        rotation: Quaternionf,
        layerMask: Int,
        excludeBody: IPhysicsBody3D?,
    ): List<GameObject> {
        ScenePhysicsQueries.requireQueryShape(shape)
        val excluded = excludedObject(excludeBody)
        val ghost = PhysicsGhostObject(createShape(shape))
        ghost.setPhysicsLocation(position.toJme())
        ghost.setPhysicsRotation(Quaternion(rotation.x, rotation.y, rotation.z, rotation.w))
        val found = LinkedHashMap<GameObject, JomlVector3f>()
        physicsSpace.contactTest(ghost) { event ->
            // Contacts within the contact threshold but still apart are not an overlap
            if (event.distance1 > OVERLAP_TOLERANCE) return@contactTest
            val other = if (event.objectA === ghost) event.objectB else event.objectA
            if (!isQueryable(other, layerMask, excluded)) return@contactTest
            val go = other.userObject as? GameObject ?: return@contactTest
            if (go !in found) found[go] = other.getPhysicsLocation(null).toVector3f()
        }
        return ScenePhysicsQueries.nearestFirst(position, found)
    }

    private fun translationOnly(location: JomlVector3f) =
        com.jme3.math.Transform().also { it.translation.set(location.x, location.y, location.z) }

    private fun excludedObject(body: IPhysicsBody3D?): PhysicsCollisionObject? =
        (body.queryBody() as? BulletRigidBodyHandle)?.body

    private fun isQueryable(obj: PhysicsCollisionObject, layerMask: Int, excluded: PhysicsCollisionObject?): Boolean =
        obj !== excluded && obj.isContactResponse && (obj.collisionGroup and layerMask) != 0

    /**
     * Adds a GameObject to the physics simulation.
     * It inspects the GameObject for [RigidBody3D] and [Collider3D] components,
     * creates the necessary Bullet shapes, and adds them to the [PhysicsSpace].
     *
     * @param go The GameObject to add.
     */
    override fun add(go: GameObject) {
        val rb = go.getComponent<RigidBody3D>() ?: return
        val desc = BodyDescription.of(go) ?: return

        // Rebuild when the mass changed, otherwise just sync properties
        val rawBody = (rb.rawBody as? BulletRigidBodyHandle)?.body
        if (rawBody != null) {
            if (rawBody.mass != desc.mass) {
                physicsSpace.remove(rawBody)
                contactBodies.remove(rawBody)
                rb.rawBody = null
            } else {
                syncBodyProperties(rawBody, rb, go)
                return
            }
        }

        val shape = bodyShape(desc.parts)
        // Scale before creating the body so its inertia matches the scaled shape
        applyScale(shape, desc.scale)
        val body = PhysicsRigidBody(shape, desc.mass)
        val handle = BulletRigidBodyHandle(body, this)
        rb.rawBody = handle
        if (desc.motionType == BodyType.Kinematic) body.isKinematic = true

        handle.restitution = desc.restitution
        handle.collisionLayer = desc.collisionLayer
        handle.collisionMask = desc.collisionMask
        handle.isTrigger = desc.isTrigger
        desc.ccdRadius?.let { handle.setContinuousCollision(it, it) }
        body.userObject = go
        // Pose first: the space computes the broadphase bounds on add, and queries see stale bounds until a step
        syncBodyProperties(body, rb, go)
        physicsSpace.add(body)
        contactBodies.add(body)
    }

    /**
     * Builds one body's shape from its collider [parts]. A lone part without offset keeps its own shape (Bullet only
     * sweeps convex shapes for CCD); otherwise every part becomes a compound child at its offset, with compound hulls
     * flattened into one child per hull since Bullet cannot nest compounds. No part gives a unit box.
     */
    internal fun bodyShape(parts: List<ShapePart>): CollisionShape {
        if (parts.size == 1 && parts[0].offset.lengthSquared() == 0f) return createShape(parts[0].shape)
        val compound = CompoundCollisionShape()
        parts.forEach { (shape, offset) ->
            val jmeOffset = offset.toJme()
            if (shape is ColliderShape.CompoundHull) shape.hulls.forEach { compound.addChildShape(hullShape(it), jmeOffset) }
            else compound.addChildShape(createShape(shape), jmeOffset)
        }
        if (parts.isEmpty()) compound.addChildShape(BoxCollisionShape(1f).also { it.margin = 0.04f }, JmeVector3f(0f, 0f, 0f))
        return compound
    }

    /**
     * Synchronizes properties from our component-based representation ([RigidBody3D], [GameObject] transform)
     * to the underlying Bullet [PhysicsRigidBody].
     *
     * @param body The raw Bullet rigid body to update.
     * @param rb The component containing the desired physics properties (friction, damping).
     * @param go The game object providing the transform (position, rotation, scale).
     */
    private fun syncBodyProperties(body: PhysicsRigidBody, rb: RigidBody3D, go: GameObject) {
        if (go.getComponent<Transform>() == null) return
        // World pose (PHY-49): a child object's body sits where its parents put it
        val pose = WorldPose.of(go)
        val trans = pose.position
        val scale = pose.scale

        body.setPhysicsLocation(JmeVector3f(trans.x, trans.y, trans.z))
        body.friction = rb.friction
        body.restitution = rb.restitution
        body.setDamping(rb.linearDamping, rb.angularDamping)

        val q = pose.rotation
        body.setPhysicsRotation(Quaternion(q.x, q.y, q.z, q.w))

        go.getComponent<BoxCollider3D>()?.let { body.collisionShape.margin = it.margin }
        applyScale(body.collisionShape, scale)
    }

    /** Applies the transform scale to any shape Bullet can scale (e.g. capsules only take uniform scale). */
    private fun applyScale(shape: CollisionShape, scale: JomlVector3f) {
        val s = JmeVector3f(scale.x, scale.y, scale.z)
        if (shape.canScale(s)) shape.setScale(s)
    }

    override fun teleport(go: GameObject) {
        val rb = go.getComponent<RigidBody3D>() ?: return
        val body = (rb.rawBody as? BulletRigidBodyHandle)?.body ?: return add(go)
        syncBodyProperties(body, rb, go)
        body.setLinearVelocity(JmeVector3f.ZERO)
        body.setAngularVelocity(JmeVector3f.ZERO)
        body.clearForces()
        body.activate(true)
        // Re-insert so ray and shape queries see the new pose before the next step recomputes the broadphase bounds.
        // Bodies held by joints keep their entry; the next step refreshes them.
        if (body.isInWorld && body.countJoints() == 0) {
            physicsSpace.remove(body)
            physicsSpace.add(body)
        }
    }

    /**
     * Removes a GameObject from the physics simulation.
     * It destroys the associated Bullet rigid body.
     *
     * @param go The GameObject to remove.
     */
    override fun remove(go: GameObject) {
        forgetContacts(go)
        val rb = go.getComponent<RigidBody3D>()
        rb?.rawBody?.let {
            (it as? BulletRigidBodyHandle)?.let { handle ->
                physicsSpace.remove(handle.body)
                contactBodies.remove(handle.body)
            }
            rb.rawBody = null
        }
    }

    override fun createRigidBody(shape: ColliderShape, mass: Float): IRigidBodyHandle = addStandalone(createShape(shape), shape, mass)

    /** Libbulletjme shapes are plain native objects with no world state, so they can be built on any thread. */
    override fun prepareShape(shape: ColliderShape): PreparedShape = PreparedShape(shape, createShape(shape))

    override fun createRigidBody(prepared: PreparedShape, mass: Float): IRigidBodyHandle {
        check(prepared.consume()) { "PreparedShape already used" }
        val native = prepared.native as? CollisionShape ?: createShape(prepared.shape)
        return addStandalone(native, prepared.shape, mass)
    }

    private fun addStandalone(native: CollisionShape, shape: ColliderShape, mass: Float): IRigidBodyHandle {
        val body = PhysicsRigidBody(native, if (shape is ColliderShape.Heightfield) 0f else mass)
        physicsSpace.add(body)
        return BulletRigidBodyHandle(body, this)
    }

    override fun removeRigidBody(handle: IRigidBodyHandle) {
        (handle as? BulletRigidBodyHandle)?.let {
            physicsSpace.remove(it.body)
            contactBodies.remove(it.body)
        }
    }

    /** PHY-19e: a scene body for [owner] without a RigidBody3D (the fallback character capsule), like [add] builds. */
    override fun addBody(desc: BodyDescription, owner: GameObject): IRigidBodyHandle {
        val shape = bodyShape(desc.parts)
        applyScale(shape, desc.scale)
        val body = PhysicsRigidBody(shape, desc.mass)
        val handle = BulletRigidBodyHandle(body, this)
        if (desc.motionType == BodyType.Kinematic) body.isKinematic = true
        handle.friction = desc.friction
        handle.restitution = desc.restitution
        handle.setDamping(desc.linearDamping, desc.angularDamping)
        handle.collisionLayer = desc.collisionLayer
        handle.collisionMask = desc.collisionMask
        handle.isTrigger = desc.isTrigger
        desc.ccdRadius?.let { handle.setContinuousCollision(it, it) }
        body.userObject = owner
        body.setPhysicsLocation(desc.position.toJme())
        val q = desc.rotation
        body.setPhysicsRotation(Quaternion(q.x, q.y, q.z, q.w))
        physicsSpace.add(body)
        contactBodies.add(body)
        return handle
    }

    override fun createStaticAnchor(location: JomlVector3f): IRigidBodyHandle {
        val body = PhysicsRigidBody(BoxCollisionShape(0.01f), 0f)
        // A pivot, not an obstacle: the jointed body usually overlaps it, and joints let linked bodies collide
        body.isContactResponse = false
        body.setPhysicsLocation(location.toJme())
        physicsSpace.add(body)
        return BulletRigidBodyHandle(body, this)
    }

    private fun createShape(shape: ColliderShape): CollisionShape = when (shape) {
        is ColliderShape.Box -> BoxCollisionShape(shape.halfExtents.toJme()).also { it.margin = shape.margin }
        is ColliderShape.Capsule -> CapsuleCollisionShape(shape.radius, shape.height, shape.axis)
        is ColliderShape.Cylinder ->
            CylinderCollisionShape(shape.radius, shape.height, shape.axis).also { it.margin = shape.margin }
        is ColliderShape.ConvexHull -> hullShape(shape.points)
        is ColliderShape.CompoundHull -> CompoundCollisionShape(shape.hulls.size).also { compound ->
            shape.hulls.forEach { compound.addChildShape(hullShape(it), JmeVector3f(0f, 0f, 0f)) }
        }
        is ColliderShape.TriangleMesh -> MeshCollisionShape(
            true, IndexedMesh(shape.vertices.map { it.toJme() }.toTypedArray(), shape.indices.toIntArray()),
        )
        is ColliderShape.Heightfield -> heightfieldShape(shape)
    }

    /**
     * Libbulletjme centres a heightfield on its middle sample in X/Z and makes its height bounds symmetric around 0, so
     * raw heights are local Y. The compound child moves it so the corner sample sits at the body origin, as
     * [ColliderShape.Heightfield] defines. Quad edges are flipped: Bullet's default diagonal is (x+1, z)–(x, z+1), and
     * flipping gives the (x, z)–(x+1, z+1) split Jolt and SimplePhysics3D use.
     */
    private fun heightfieldShape(shape: ColliderShape.Heightfield): CollisionShape {
        val n = shape.samplesPerSide
        val field = HeightfieldCollisionShape(
            n, n, shape.heights, JmeVector3f(shape.spacing, 1f, shape.spacing), 1, true, false, false, false,
        )
        val half = shape.size / 2f
        return CompoundCollisionShape(1).also { it.addChildShape(field, JmeVector3f(half, 0f, half)) }
    }

    private fun hullShape(points: List<JomlVector3f>) = HullCollisionShape(*points.map { it.toJme() }.toTypedArray())

    override fun addConstraint(constraint: IPhysicsConstraint) {
        val joint = (constraint.rawJoint as? PhysicsJoint) ?: createJoint(constraint)
        physicsSpace.add(joint)
    }

    override fun removeConstraint(constraint: IPhysicsConstraint) {
        (constraint.rawJoint as? PhysicsJoint)?.let {
            physicsSpace.remove(it)
        }
    }

    private fun bodyOf(handle: IRigidBodyHandle): PhysicsRigidBody =
        (handle as? BulletRigidBodyHandle)?.body
            ?: throw IllegalArgumentException("Rigid body was not created by the Bullet backend")

    // Slider joints slide along the frame's X axis, so build a frame that maps X onto the requested axis
    private fun xAxisFrame(axis: org.joml.Vector3f): Matrix3f {
        val dir = org.joml.Vector3f(axis).normalize()
        return org.joml.Quaternionf().rotationTo(org.joml.Vector3f(1f, 0f, 0f), dir)
            .get(org.joml.Matrix3f()).toJme()
    }

    private fun createJoint(constraint: IPhysicsConstraint): PhysicsJoint {
        val joint: PhysicsJoint = when (constraint) {
            is HingeConstraint3D -> HingeJoint(
                bodyOf(constraint.bodyA), bodyOf(constraint.bodyB),
                constraint.pivotA.toJme(), constraint.pivotB.toJme(),
                constraint.axisA.toJme(), constraint.axisB.toJme()
            ).also { it.setLimit(constraint.limitMin, constraint.limitMax) }

            is ConeTwistConstraint3D -> coneTwistJoint(constraint)

            is FixedConstraint3D -> SixDofJoint(
                bodyOf(constraint.bodyA), bodyOf(constraint.bodyB),
                constraint.pivotA.toJme(), constraint.pivotB.toJme(),
                Matrix3f.IDENTITY.clone(), Matrix3f.IDENTITY.clone(), true
            ).also {
                it.setLinearLowerLimit(JmeVector3f.ZERO.clone())
                it.setLinearUpperLimit(JmeVector3f.ZERO.clone())
                it.setAngularLowerLimit(JmeVector3f.ZERO.clone())
                it.setAngularUpperLimit(JmeVector3f.ZERO.clone())
            }

            is SixDofConstraint3D -> SixDofJoint(
                bodyOf(constraint.bodyA), bodyOf(constraint.bodyB),
                constraint.pivotA.toJme(), constraint.pivotB.toJme(),
                Matrix3f.IDENTITY.clone(), Matrix3f.IDENTITY.clone(), true
            ).also {
                it.setLinearLowerLimit(constraint.linearLower.toJme())
                it.setLinearUpperLimit(constraint.linearUpper.toJme())
                it.setAngularLowerLimit(constraint.angularLower.toJme())
                it.setAngularUpperLimit(constraint.angularUpper.toJme())
            }

            is SliderConstraint3D -> SliderJoint(
                bodyOf(constraint.bodyA), bodyOf(constraint.bodyB),
                constraint.pivotA.toJme(), constraint.pivotB.toJme(),
                xAxisFrame(constraint.axisA), xAxisFrame(constraint.axisB), true
            ).also {
                // Bullet measures B's frame relative to A's, the opposite sign of A's displacement: negate and swap
                it.setLowerLinLimit(-constraint.upperLimit)
                it.setUpperLinLimit(-constraint.lowerLimit)
            }

            else -> throw IllegalArgumentException("Unsupported constraint ${constraint::class.simpleName}")
        }
        constraint.rawJoint = joint
        return joint
    }

    /**
     * A cone-twist joint as a [New6Dof] (PHY-19a, decision 3 of 2026-11-10), limp or motorised alike: frames
     * `rotA/rotB` in XYZ order, twist (X) within ±twistSpan, swing Y within ±swingSpan2 and Z within ±swingSpan1,
     * translation locked. A motor's servo and spring turn on with [setJointMotorTarget] and off with [releaseJointMotor].
     */
    private fun coneTwistJoint(c: ConeTwistConstraint3D): New6Dof {
        val a = bodyOf(c.bodyA)
        val b = bodyOf(c.bodyB)
        val joint = New6Dof(a, b, c.pivotA.toJme(), c.pivotB.toJme(), c.rotA.toJme(), c.rotB.toJme(), RotationOrder.XYZ)
        joint.getTranslationMotor().set(MotorParam.LowerLimit, JmeVector3f.ZERO.clone())
        joint.getTranslationMotor().set(MotorParam.UpperLimit, JmeVector3f.ZERO.clone())
        val spans = floatArrayOf(
            c.twistSpan.coerceIn(0f, PI_F),
            c.swingSpan2.coerceIn(0f, HALF_PI_F - 1e-3f),
            c.swingSpan1.coerceIn(0f, PI_F),
        )
        for (axis in 0..2) {
            val motor = joint.getRotationMotor(axis)
            motor.set(MotorParam.LowerLimit, -spans[axis])
            motor.set(MotorParam.UpperLimit, spans[axis])
        }
        return joint
    }

    /**
     * The reduced rotational inertia of the joint's two bodies (largest axis each); 1 when neither has mass. Static
     * bodies don't turn; a kinematic one with mass counts, as it is about to be simulated (a ragdoll's bones).
     */
    private fun effectiveInertia(a: PhysicsRigidBody, b: PhysicsRigidBody): Float {
        fun inverse(body: PhysicsRigidBody): Float =
            if (body.mass > 0f) body.getInverseInertiaLocal(null).let { maxOf(it.x, it.y, it.z) } else 0f
        val sum = inverse(a) + inverse(b)
        return if (sum > 0f) 1f / sum else 1f
    }

    override val supportsJointMotors: Boolean get() = true

    override fun setJointMotorTarget(constraint: IPhysicsConstraint, targetInConstraintSpace: org.joml.Quaternionf): Boolean {
        if (constraint !is ConeTwistConstraint3D || constraint.motor == null) return false
        val joint = constraint.rawJoint as? New6Dof ?: return false
        // New6Dof's angles are those of frame A relative to frame B: the inverse of the target's rotation
        val angles = JointMotors.servoAngles(org.joml.Quaternionf(targetInConstraintSpace).conjugate())
        for (axis in 0..2) {
            val motor = joint.getRotationMotor(axis)
            val lower = motor.get(MotorParam.LowerLimit)
            val upper = motor.get(MotorParam.UpperLimit)
            val angle = angles[axis].coerceIn(lower, upper)
            motor.set(MotorParam.ServoTarget, angle)
            motor.set(MotorParam.Equilibrium, angle)
            enableMotor(motor, true, joint, constraint.motor)
        }
        joint.bodyA?.activate(true)
        joint.bodyB?.activate(true)
        return true
    }

    override fun releaseJointMotor(constraint: IPhysicsConstraint): Boolean {
        if (constraint !is ConeTwistConstraint3D || constraint.motor == null) return false
        val joint = constraint.rawJoint as? New6Dof ?: return false
        for (axis in 0..2) enableMotor(joint.getRotationMotor(axis), false)
        joint.bodyA?.activate(true)
        joint.bodyB?.activate(true)
        return true
    }

    /**
     * Switches [motor] on or off. Turning on sets the gains from [settings] and the joint's effective inertia at that
     * moment (k = I·(2πf)², c = 2ζ·I·2πf; PHY-19 §3.3): bodies built kinematic are dynamic by then.
     */
    private fun enableMotor(motor: RotationMotor, on: Boolean, joint: New6Dof? = null, settings: JointMotor? = null) {
        if (motor.isMotorEnabled == on) return
        if (on && joint != null && settings != null) {
            val inertia = effectiveInertia(joint.bodyA, joint.bodyB)
            motor.set(MotorParam.Stiffness, JointMotors.stiffness(inertia, settings))
            motor.set(MotorParam.Damping, JointMotors.damping(inertia, settings))
            motor.set(MotorParam.MaxMotorForce, JointMotors.torque(settings))
            motor.set(MotorParam.TargetVelocity, 2f * PI_F * settings.frequency)
        }
        motor.setMotorEnabled(on)
        motor.setServoEnabled(on)
        motor.setSpringEnabled(on)
    }

    /** Advances the simulation by one fixed step; the caller owns the time accumulation. */
    override fun step(fixedDt: Float) {
        if (!fixedDt.isFinite() || fixedDt <= 0f) return

        recordPreStepVelocities(fixedDt)
        val startTime = System.nanoTime()
        // The contact-processed callback (per-contact surfaces) costs a JNI call per point: only when a lookup is set
        physicsSpace.update(fixedDt, 0, false, contactSurfaces != null, false)
        applyRollingDrag(fixedDt)
        EngineStats.physicsStepTime.set(System.nanoTime() - startTime)
        dispatchContacts()
    }

    private class PendingContact {
        var kind = 0
        lateinit var a: GameObject
        lateinit var b: GameObject
        val point = JomlVector3f()
        val normal = JomlVector3f()
        var impulse = 0f
    }

    private val contactBodies = ArrayList<PhysicsRigidBody>()

    /** Velocities of the contact bodies before the last step, for the backend-neutral impulse ([ContactImpulse]). */
    private val preStepVelocity = java.util.IdentityHashMap<PhysicsRigidBody, JomlVector3f>()

    /** Kinematic bodies' locations at the previous step: Bullet keeps no velocity for them, so it is derived. */
    private val kinematicLocation = java.util.IdentityHashMap<PhysicsRigidBody, JomlVector3f>()

    private fun recordPreStepVelocities(fixedDt: Float) {
        if (contactListener == null) return
        if (preStepVelocity.size > contactBodies.size * 2) {
            val live = contactBodies.toSet()
            preStepVelocity.keys.retainAll(live)
            kinematicLocation.keys.retainAll(live)
        }
        for (i in contactBodies.indices) {
            val body = contactBodies[i]
            val out = preStepVelocity.getOrPut(body) { JomlVector3f() }
            when {
                body.isKinematic -> {
                    val now = body.getPhysicsLocation(tempContactVec)
                    val last = kinematicLocation.getOrPut(body) { JomlVector3f(now.x, now.y, now.z) }
                    out.set(now.x - last.x, now.y - last.y, now.z - last.z).div(fixedDt)
                    last.set(now.x, now.y, now.z)
                }
                // libbulletjme only gives velocities of dynamic bodies; static ones are at rest
                body.isDynamic -> body.getLinearVelocity(tempContactVec).let { out.set(it.x, it.y, it.z) }
                else -> out.zero()
            }
        }
    }

    /** [obj]'s velocity before the last step (now, for a body that wasn't recorded) and its inverse mass. */
    private fun preStepVelocity(obj: PhysicsCollisionObject, out: JomlVector3f): Float {
        val body = obj as? PhysicsRigidBody ?: return 0f.also { out.zero() }
        val recorded = preStepVelocity[body]
        when {
            recorded != null -> out.set(recorded)
            body.isDynamic -> body.getLinearVelocity(tempContactVec).let { out.set(it.x, it.y, it.z) }
            else -> out.zero()
        }
        return if (body.isDynamic) 1f / body.mass else 0f
    }

    private val selfVelocity = JomlVector3f()
    private val otherVelocity = JomlVector3f()
    private val pending = ArrayList<PendingContact>()
    private var pendingCount = 0
    private var collisionsNow = LongSet()
    private var collisionsPrev = LongSet()
    private var overlapsNow = LongSet()
    private var overlapsPrev = LongSet()
    private val overlapObjects = HashMap<Long, Pair<GameObject, GameObject>>()

    // Updated per contactTest so a single listener instance serves every body
    private var testBody: PhysicsRigidBody? = null
    private var testSelf: GameObject? = null
    private var testIsTrigger = false

    private val contactCollector = PhysicsCollisionListener { event ->
        val body = testBody ?: return@PhysicsCollisionListener
        val self = testSelf ?: return@PhysicsCollisionListener
        val bodyIsA = event.objectA === body
        val other = if (bodyIsA) event.objectB else event.objectA
        val otherGo = other.userObject as? GameObject ?: return@PhysicsCollisionListener
        if (!other.isContactResponse) return@PhysicsCollisionListener

        if (testIsTrigger) {
            val key = (self.uId.toLong() shl 32) or otherGo.uId.toLong()
            overlapsNow.add(key)
            if (!overlapsPrev.contains(key)) {
                overlapObjects[key] = self to otherGo
                queue(PENDING_TRIGGER_ENTER, self, otherGo)
            }
        } else {
            val key = (minOf(self.uId, otherGo.uId).toLong() shl 32) or maxOf(self.uId, otherGo.uId).toLong()
            if (collisionsNow.add(key) && !collisionsPrev.contains(key)) {
                val contact = queue(PENDING_COLLISION, self, otherGo)
                event.getPositionWorldOnB(tempContactVec)
                contact.point.set(tempContactVec.x, tempContactVec.y, tempContactVec.z)
                event.getNormalWorldOnB(tempContactVec)
                contact.normal.set(tempContactVec.x, tempContactVec.y, tempContactVec.z)
                if (!bodyIsA) contact.normal.negate()
                // The normal points from the other body to this one
                val selfInverse = preStepVelocity(body, selfVelocity)
                val otherInverse = preStepVelocity(other, otherVelocity)
                contact.impulse = ContactImpulse.of(selfVelocity.sub(otherVelocity).dot(contact.normal), selfInverse, otherInverse)
            }
        }
    }
    private val tempContactVec = JmeVector3f()

    private fun queue(kind: Int, a: GameObject, b: GameObject): PendingContact {
        if (pendingCount == pending.size) pending.add(PendingContact())
        return pending[pendingCount++].also {
            it.kind = kind
            it.a = a
            it.b = b
        }
    }

    private fun dispatchContacts() {
        val listener = contactListener ?: return
        collisionsPrev = collisionsNow.also { collisionsNow = collisionsPrev }
        collisionsNow.clear()
        overlapsPrev = overlapsNow.also { overlapsNow = overlapsPrev }
        overlapsNow.clear()
        pendingCount = 0

        for (i in contactBodies.indices) {
            val body = contactBodies[i]
            val self = body.userObject as? GameObject ?: continue
            testIsTrigger = !body.isContactResponse
            if (!testIsTrigger && body.isStatic) continue
            testBody = body
            testSelf = self
            physicsSpace.contactTest(body, contactCollector)
        }
        testBody = null
        testSelf = null

        overlapsPrev.forEach { key ->
            if (!overlapsNow.contains(key)) overlapObjects.remove(key)?.let { queue(PENDING_TRIGGER_EXIT, it.first, it.second) }
        }

        // Dispatch last: listeners may add or remove bodies, which touches the sets above
        for (i in 0 until pendingCount) {
            val c = pending[i]
            when (c.kind) {
                PENDING_COLLISION -> listener.onCollisionStarted(c.a, c.b, c.point, c.normal, c.impulse)
                PENDING_TRIGGER_ENTER -> listener.onTriggerEnter(c.a, c.b)
                else -> listener.onTriggerExit(c.a, c.b)
            }
        }
        pendingCount = 0
    }

    /** Drops contact state for a removed object, reporting trigger exits so listeners do not keep stale overlaps. */
    private fun forgetContacts(go: GameObject) {
        val gone = overlapObjects.filterValues { it.first === go || it.second === go }
        gone.forEach { (key, pair) ->
            overlapObjects.remove(key)
            overlapsNow.retainWhere { it != key }
            if (pair.second === go) contactListener?.onTriggerExit(pair.first, go)
        }
        collisionsNow.retainWhere { (it shr 32).toInt() != go.uId && (it and 0xFFFFFFFFL).toInt() != go.uId }
    }

    override fun debugDraw(dt: Float) {
        if (debugEnabled) {
            val debugColor = JomlVector3f(0f, 1f, 0f)
            physicsSpace.rigidBodyList.forEach { body ->
                val location = body.getPhysicsLocation(null)
                val rotation = body.getPhysicsRotation(null)

                val pos = JomlVector3f(location.x, location.y, location.z)
                val rot = Quaternionf(rotation.getX(), rotation.getY(), rotation.getZ(), rotation.getW())

                debugDrawShape(body.collisionShape, pos, rot, debugColor)
            }
        }
    }

    /**
     * Dispatches the correct debug drawing method based on the [CollisionShape]'s type.
     *
     * @param shape The collision shape to draw.
     * @param pos The world position of the shape.
     * @param rot The world rotation of the shape.
     * @param color The color to use for drawing.
     */
    private fun debugDrawShape(shape: CollisionShape, pos: JomlVector3f, rot: Quaternionf, color: JomlVector3f) {
        when (shape) {
            is BoxCollisionShape -> drawBoxCollisionShape(shape, pos, rot, color)
            is CylinderCollisionShape -> drawCylinderCollisionShape(shape, pos, rot, color)
            is CapsuleCollisionShape -> drawCapsuleCollisionShape(shape, pos, rot, color)
            is CompoundCollisionShape -> drawCompoundCollisionShape(shape, pos, rot, color)
            is HullCollisionShape, is MeshCollisionShape -> drawComplexShapes(shape, pos, rot, color)
        }
    }

    /**
     * Draws the feature edges of a hull or triangle mesh (see [ShapeWireframe]), computed once per shape and scale.
     */
    private fun drawComplexShapes(
        shape: CollisionShape,
        pos: JomlVector3f,
        rot: Quaternionf,
        color: JomlVector3f
    ) {
        val scale = shape.getScale(null)
        val cached = wireframes[shape]?.takeIf { it.first == scale }
        val edges = cached?.second ?: wireframe(shape, scale).also { wireframes[shape] = scale to it }
        val from = JomlVector3f()
        val to = JomlVector3f()
        for (i in edges.indices step 6) {
            rot.transform(from.set(edges[i], edges[i + 1], edges[i + 2])).add(pos)
            rot.transform(to.set(edges[i + 3], edges[i + 4], edges[i + 5])).add(pos)
            debugRenderer.addLine3D(from, to, color)
        }
    }

    /** Hulls are outlined from their own points; Bullet's debug triangles for hulls are a margin-rounded approximation. */
    private fun wireframe(shape: CollisionShape, scale: JmeVector3f): FloatArray {
        if (shape is HullCollisionShape && shape.countHullVertices() <= ShapeWireframe.MAX_HULL_POINTS) {
            val points = shape.copyHullVertices()
            for (i in points.indices) points[i] *= when (i % 3) { 0 -> scale.x; 1 -> scale.y; else -> scale.z }
            return ShapeWireframe.hullEdges(points)
        }
        val triangles = DebugShapeFactory.getDebugTriangles(shape, DebugShapeFactory.lowResolution)
        return ShapeWireframe.featureEdges(FloatArray(triangles.limit()).also { triangles.get(0, it) })
    }

    /** Debug wireframes keyed by shape, with the scale they were built at. */
    private val wireframes = WeakHashMap<CollisionShape, Pair<JmeVector3f, FloatArray>>()

    /**
     * Recursively draws the child shapes of a [CompoundCollisionShape].
     *
     * @param shape The compound shape to draw.
     * @param pos The world position of the compound shape's parent.
     * @param rot The world rotation of the compound shape's parent.
     * @param color The drawing color.
     */
    private fun drawCompoundCollisionShape(
        shape: CompoundCollisionShape,
        pos: JomlVector3f,
        rot: Quaternionf,
        color: JomlVector3f
    ) {
        shape.listChildren().forEach { child ->
            val childShape = child.shape
            val childOffset = child.copyOffset(null)
            val childRot = child.copyRotation(null)

            // Child's local to world: WorldPos + WorldRot * (ChildOffset + ChildRot * LocalPoint)
            // We can combine them into a single transform
            val combinedRot =
                Quaternionf(rot).mul(Quaternionf(childRot.getX(), childRot.getY(), childRot.getZ(), childRot.getW()))
            val combinedPos = JomlVector3f(childOffset.x, childOffset.y, childOffset.z)
            rot.transform(combinedPos)
            combinedPos.add(pos)

            debugDrawShape(childShape, combinedPos, combinedRot, color)
        }
    }

    /**
     * Draws a wireframe representation of a [CylinderCollisionShape].
     *
     * @param shape The cylinder shape.
     * @param pos The world position.
     * @param rot The world rotation.
     * @param color The drawing color.
     */
    private fun drawCylinderCollisionShape(shape: CylinderCollisionShape, pos: JomlVector3f, rot: Quaternionf, color: JomlVector3f) {
        val axis = shape.axis
        val radius: Float
        val height: Float
        val halfExtents = shape.getHalfExtents(null)
        val scale = shape.getScale(null)

        // Apply scale to half-extents for correct debug visualization
        val scaledHalfExtents = JmeVector3f(
            halfExtents.x * scale.x,
            halfExtents.y * scale.y,
            halfExtents.z * scale.z
        )

        when (axis) {
            0 -> { // X-axis is height
                radius = scaledHalfExtents.y
                height = scaledHalfExtents.x * 2f
            }

            1 -> { // Y-axis is height
                radius = scaledHalfExtents.x
                height = scaledHalfExtents.y * 2f
            }

            2 -> { // Z-axis is height
                radius = scaledHalfExtents.x
                height = scaledHalfExtents.z * 2f
            }

            else -> {
                radius = scaledHalfExtents.x
                height = scaledHalfExtents.y * 2f
            }
        }
        debugRenderer.addCylinder3D(pos, rot, radius, height, axis, color)
    }

    /**
     * Draws a wireframe representation of a [CapsuleCollisionShape].
     *
     * @param shape The capsule shape.
     * @param pos The world position.
     * @param rot The world rotation.
     * @param color The drawing color.
     */
    private fun drawCapsuleCollisionShape(
        shape: CapsuleCollisionShape,
        pos: JomlVector3f,
        rot: Quaternionf,
        color: JomlVector3f
    ) {
        val axis = shape.axis
        val radius = shape.radius
        val height = shape.height // In Bullet, this is usually the height of the cylinder part

        // For debug drawing, a cylinder provides an approximate visualization of the capsule.
        // Rendering full spheres at the ends is often overkill for wireframe debug view.
        // The total height of capsule in bullet is height + 2 * radius
        debugRenderer.addCylinder3D(pos, rot, radius, height + 2f * radius, axis, color)
    }

    /**
     * Draws a wireframe representation of a [BoxCollisionShape].
     *
     * @param shape The box shape.
     * @param pos The world position.
     * @param rot The world rotation.
     * @param color The drawing color.
     */
    private fun drawBoxCollisionShape(shape: BoxCollisionShape, pos: JomlVector3f, rot: Quaternionf, color: JomlVector3f) {
        val halfExtents = shape.getHalfExtents(null)
        val scale = shape.getScale(null)

        // Apply scale to half-extents for correct debug visualization
        val scaledHalfExtents = JomlVector3f(
            halfExtents.x * scale.x,
            halfExtents.y * scale.y,
            halfExtents.z * scale.z
        )

        debugRenderer.addBox3D(pos, rot, scaledHalfExtents, color)
    }

    override fun destroy() {
        physicsSpace.destroy()
    }
}

private const val PENDING_COLLISION = 0
private const val PENDING_TRIGGER_ENTER = 1
private const val PENDING_TRIGGER_EXIT = 2

/** Contact distance (m) still counted as touching in [BulletPhysics3D.overlap]; Bullet reports points slightly apart too. */
private const val OVERLAP_TOLERANCE = 1e-3f

private const val PI_F = 3.1415927f
private const val HALF_PI_F = 1.5707964f

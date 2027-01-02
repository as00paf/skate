package com.pafoid.skate.engine.physics3d.bullet
import com.jme3.bullet.PhysicsSpace
import com.jme3.bullet.RayTestFlag
import com.jme3.bullet.RotationOrder
import com.jme3.bullet.collision.ManifoldPoints
import com.jme3.bullet.collision.PersistentManifolds
import com.jme3.bullet.collision.PhysicsCollisionListener
import com.jme3.bullet.collision.PhysicsCollisionObject
import com.jme3.bullet.collision.PhysicsRayTestResult
import com.jme3.bullet.collision.PhysicsSweepTestResult
import com.jme3.bullet.collision.shapes.BoxCollisionShape
import com.jme3.bullet.collision.shapes.CapsuleCollisionShape
import com.jme3.bullet.collision.shapes.CollisionShape
import com.jme3.bullet.collision.shapes.CompoundCollisionShape
import com.jme3.bullet.collision.shapes.ConvexShape
import com.jme3.bullet.collision.shapes.CylinderCollisionShape
import com.jme3.bullet.collision.shapes.HeightfieldCollisionShape
import com.jme3.bullet.collision.shapes.HullCollisionShape
import com.jme3.bullet.collision.shapes.MeshCollisionShape
import com.jme3.bullet.collision.shapes.infos.IndexedMesh
import com.jme3.bullet.joints.HingeJoint
import com.jme3.bullet.joints.New6Dof
import com.jme3.bullet.joints.PhysicsJoint
import com.jme3.bullet.joints.SixDofJoint
import com.jme3.bullet.joints.SliderJoint
import com.jme3.bullet.joints.motors.MotorParam
import com.jme3.bullet.joints.motors.RotationMotor
import com.jme3.bullet.objects.PhysicsGhostObject
import com.jme3.bullet.objects.PhysicsRigidBody
import com.jme3.bullet.util.DebugShapeFactory
import com.jme3.bullet.util.NativeLibrary
import com.jme3.math.Matrix3f
import com.jme3.math.Quaternion
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.BodyDescription
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.ContactImpulse
import com.pafoid.skate.engine.physics3d.ContactSurface
import com.pafoid.skate.engine.physics3d.ContactSurfaces
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.LongSet
import com.pafoid.skate.engine.physics3d.PhysicsContactListener
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.physics3d.PreparedShape
import com.pafoid.skate.engine.physics3d.RollingDrag
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.physics3d.ShapePart
import com.pafoid.skate.engine.physics3d.ShapeWireframe
import com.pafoid.skate.engine.physics3d.SolverIterations
import com.pafoid.skate.engine.physics3d.SqueezeLimit
import com.pafoid.skate.engine.physics3d.WorldPose
import com.pafoid.skate.engine.physics3d.constraints.ConeTwistConstraint3D
import com.pafoid.skate.engine.physics3d.constraints.FixedConstraint3D
import com.pafoid.skate.engine.physics3d.constraints.HingeConstraint3D
import com.pafoid.skate.engine.physics3d.constraints.IPhysicsConstraint
import com.pafoid.skate.engine.physics3d.constraints.JointMotor
import com.pafoid.skate.engine.physics3d.constraints.JointMotors
import com.pafoid.skate.engine.physics3d.constraints.SixDofConstraint3D
import com.pafoid.skate.engine.physics3d.constraints.SliderConstraint3D
import com.pafoid.skate.engine.physics3d.isPartOf
import com.pafoid.skate.engine.physics3d.isWalker
import com.pafoid.skate.engine.physics3d.queryBody
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.utils.JomlVector3f
import org.joml.Quaternionf
import java.util.Collections
import java.util.IdentityHashMap
import java.util.WeakHashMap
import java.util.logging.Level

class BulletPhysics3D(
    private val debugRenderer: DebugRenderer?,
) : IPhysics3D {
    init {
        NativeLibrary.setStartupMessageEnabled(false)
        PhysicsRigidBody.logger2.level = Level.WARNING
    }

    private inner class LayeredPhysicsSpace : PhysicsSpace(BroadphaseType.DBVT) {
        override fun needsCollision(a: PhysicsCollisionObject, b: PhysicsCollisionObject): Boolean =
            super.needsCollision(a, b) &&
                (a.collisionGroup and b.collideWithGroups) != 0 && (b.collisionGroup and a.collideWithGroups) != 0 &&
                !isPartOf(ownerOf(a), partOwner(b)) && !isPartOf(ownerOf(b), partOwner(a)) &&
                !passes(a, b) && !passes(b, a)

        override fun onContactProcessed(a: PhysicsCollisionObject, b: PhysicsCollisionObject, manifoldPointId: Long) {
            super.onContactProcessed(a, b, manifoldPointId)
            surfaceContact(a, b, manifoldPointId)
            meshPadding.correct(a, b, manifoldPointId)
        }
    }

    private val meshPadding = BulletMeshPadding()

    override var contactSurfaces: ContactSurfaces? = null

    private val contactSurface = ContactSurface()
    private val surfacePoint = JmeVector3f()

    /** Highest rolling resistance each dynamic body touched during the step. */
    private val rolling = IdentityHashMap<PhysicsRigidBody, Float>()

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
    internal val partBounds = BulletPartBounds(physicsSpace)

    /** Stays false without a debug renderer (headless worlds draw nothing). */
    override var debugEnabled = false
        set(value) {
            field = value && debugRenderer != null
        }

    override val rigidBodyCount: Int get() = physicsSpace.countRigidBodies()

    override val activeBodyCount: Int get() = physicsSpace.rigidBodyList.count { it.isActive && !it.isStatic }

    init {
        this.physicsSpace.setGravity(JmeVector3f(0f, -9.81f, 0f))
    }

    override fun getGravity(): JomlVector3f {
        val g = physicsSpace.getGravity(null)
        return JomlVector3f(g.x, g.y, g.z)
    }

    override fun setGravity(gravity: JomlVector3f) {
        physicsSpace.setGravity(JmeVector3f(gravity.x, gravity.y, gravity.z))
        val g = getGravityJme()
        gravityScaled.keys.toList().forEach { it.applyGravity(g) }
    }

    /** Handles whose gravity scale is not 1, weakly held: a dropped body leaves on its own. */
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
    private val slowRayResults = ArrayList<PhysicsRayTestResult>()

    /** Reuses scratch vectors and the result list so per-step ground checks only allocate inside Bullet. */
    override fun raycastClosest(from: JomlVector3f, to: JomlVector3f, excludeBody: IPhysicsBody3D?): Float? {
        if (debugEnabled) {
            debugRenderer?.addLine3D(from, to, JomlVector3f(1f, 0f, 1f), 1)
        }
        return closestHit(from, to, ALL_LAYERS, excludedObject(excludeBody))?.let { fractionOf(it, from, to) }
    }

    /** Fills [rayResults]; [addMissedBoxes] completes them. */
    private fun castRay(from: JomlVector3f, to: JomlVector3f) {
        rayStart.set(from.x, from.y, from.z)
        rayEnd.set(to.x, to.y, to.z)
        partBounds.refresh()
        physicsSpace.rayTestRaw(rayStart, rayEnd, rayResults)
    }

    /**
     * Bullet's fast ray now and then goes through a wide, flat box, such as a floor. Its slower one looks again, up to
     * [reach] of the way; only a box the ray does enter counts, as that one differs for other shapes.
     */
    private fun addMissedBoxes(from: JomlVector3f, to: JomlVector3f, reach: Float) {
        rayEnd.subtractLocal(rayStart).multLocal(reach).addLocal(rayStart)
        val fast = physicsSpace.rayTestFlags
        physicsSpace.rayTestFlags = RayTestFlag.GjkRaytest
        physicsSpace.rayTestRaw(rayStart, rayEnd, slowRayResults)
        physicsSpace.rayTestFlags = fast
        val found = rayResults.size
        for (i in slowRayResults.indices) {
            val body = slowRayResults[i].collisionObject
            if ((0 until found).any { rayResults[it].collisionObject === body }) continue
            if (boxRay.enter(body, from, to) != null) rayResults += slowRayResults[i]
        }
        slowRayResults.clear()
    }

    /** Ground probes cast several rays per character every step: no sorting, and a second look up to the first hit. */
    private fun closestHit(
        from: JomlVector3f, to: JomlVector3f, layerMask: Int, excluded: PhysicsCollisionObject?,
    ): PhysicsRayTestResult? {
        castRay(from, to)
        val first = closestResult(from, to, layerMask, excluded)
        val reach = first?.let { fractionOf(it, from, to) } ?: 1f
        if (reach <= 0f) return first.also { rayResults.clear() }
        addMissedBoxes(from, to, reach)
        return closestResult(from, to, layerMask, excluded).also { rayResults.clear() }
    }

    private fun closestResult(
        from: JomlVector3f, to: JomlVector3f, layerMask: Int, excluded: PhysicsCollisionObject?,
    ): PhysicsRayTestResult? {
        var closest: PhysicsRayTestResult? = null
        var closestFraction = Float.POSITIVE_INFINITY
        for (i in rayResults.indices) {
            val hit = rayResults[i]
            if (!isQueryable(hit.collisionObject, layerMask, excluded)) continue
            val fraction = fractionOf(hit, from, to)
            if (fraction < closestFraction) {
                closest = hit
                closestFraction = fraction
            }
        }
        return closest
    }

    override fun raycast(from: JomlVector3f, to: JomlVector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): PhysicsHit? {
        if (debugEnabled) {
            debugRenderer?.addLine3D(from, to, JomlVector3f(1f, 0f, 1f), 1)
        }
        return closestHit(from, to, layerMask, excludedObject(excludeBody))?.let { rayHit(it, from, to) }
    }

    private val boxRay = BulletBoxRay()

    private fun fractionOf(hit: PhysicsRayTestResult, from: JomlVector3f, to: JomlVector3f): Float =
        boxRay.enter(hit.collisionObject, from, to) ?: hit.hitFraction

    private fun rayHit(hit: PhysicsRayTestResult, from: JomlVector3f, to: JomlVector3f): PhysicsHit {
        val fraction = boxRay.enter(hit.collisionObject, from, to)
        val normal = hit.getHitNormalLocal(queryNormal)
        if (fraction != null) normal.set(boxRay.normal.x, boxRay.normal.y, boxRay.normal.z)
        return hit(hit.collisionObject, fraction ?: hit.hitFraction, normal, from, to)
    }

    private val queryNormal = JmeVector3f()

    private fun hit(obj: PhysicsCollisionObject, fraction: Float, normal: JmeVector3f, from: JomlVector3f, to: JomlVector3f) =
        PhysicsHit(
            gameObject = ownerOf(obj) ?: partOwner(obj),
            point = JomlVector3f(to).sub(from).mul(fraction).add(from),
            normal = JomlVector3f(normal.x, normal.y, normal.z),
            fraction = fraction,
            part = (obj.userObject as? BulletBodyPart)?.handle,
        )

    override fun raycastAll(
        from: JomlVector3f,
        to: JomlVector3f,
        layerMask: Int,
        excludeBody: IPhysicsBody3D?,
    ): List<PhysicsHit> {
        if (debugEnabled) {
            debugRenderer?.addLine3D(from, to, JomlVector3f(1f, 0f, 1f), 1)
        }

        val excluded = excludedObject(excludeBody)
        castRay(from, to)
        addMissedBoxes(from, to, reach = 1f)
        val hits = ArrayList<PhysicsHit>(rayResults.size)
        for (i in rayResults.indices) {
            val hit = rayResults[i]
            if (isQueryable(hit.collisionObject, layerMask, excluded)) {
                hits += rayHit(hit, from, to)
            }
        }
        rayResults.clear()
        hits.sortBy { it.fraction }
        return hits
    }

    /**
     * Probe shapes are cached by value: a new native shape per cast meant native allocations every step. A shape is
     * keyed by a copy of its description, so a caller that later changes its vectors cannot alias a cached entry.
     */
    private val castShapes = HashMap<ColliderShape, ConvexShape>()
    private val sweepFrom = com.jme3.math.Transform()
    private val sweepTo = com.jme3.math.Transform()
    private val sweepResults = ArrayList<PhysicsSweepTestResult>()

    /** The closest hit; the shape, transforms and result list are reused, as ground probes sweep every step. */
    override fun shapeCast(
        shape: ColliderShape,
        from: JomlVector3f,
        to: JomlVector3f,
        layerMask: Int,
        excludeBody: IPhysicsBody3D?,
    ): PhysicsHit? {
        val excluded = excludedObject(excludeBody)
        sweep(shape, from, to)
        var closest: PhysicsSweepTestResult? = null
        for (i in sweepResults.indices) {
            val hit = sweepResults[i]
            if (isQueryable(hit.collisionObject, layerMask, excluded) && (closest == null || hit.hitFraction < closest.hitFraction)) {
                closest = hit
            }
        }
        sweepResults.clear()
        return closest?.let { hit(it.collisionObject, it.hitFraction, it.getHitNormalLocal(queryNormal), from, to) }
    }

    override fun shapeCastAll(
        shape: ColliderShape,
        from: JomlVector3f,
        to: JomlVector3f,
        layerMask: Int,
        excludeBody: IPhysicsBody3D?,
    ): List<PhysicsHit> {
        val excluded = excludedObject(excludeBody)
        sweep(shape, from, to)
        val hits = sweepResults.filter { isQueryable(it.collisionObject, layerMask, excluded) }
            .map { hit(it.collisionObject, it.hitFraction, it.getHitNormalLocal(queryNormal), from, to) }
        sweepResults.clear()
        return hits.sortedBy { it.fraction }
    }

    private fun sweep(shape: ColliderShape, from: JomlVector3f, to: JomlVector3f) {
        val convex = castShape(shape)
        sweepFrom.translation.set(from.x, from.y, from.z)
        sweepTo.translation.set(to.x, to.y, to.z)
        sweepResults.clear()
        partBounds.refresh()
        meshPadding.sweepUnpadded(sweepResults) { physicsSpace.sweepTest(convex, sweepFrom, sweepTo, sweepResults, 0f) }
    }

    private fun castShape(shape: ColliderShape): ConvexShape {
        castShapes[shape]?.let { return it }
        val convex = createShape(shape) as? ConvexShape
            ?: throw IllegalArgumentException("Shape casts need a convex shape")
        if (castShapes.size >= MAX_CAST_SHAPES) castShapes.clear()
        castShapes[castShapeKey(shape)] = convex
        return convex
    }

    private fun castShapeKey(shape: ColliderShape): ColliderShape = when (shape) {
        is ColliderShape.Box -> shape.copy(halfExtents = JomlVector3f(shape.halfExtents))
        is ColliderShape.ConvexHull -> shape.copy(points = shape.points.map(::JomlVector3f))
        else -> shape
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
        partBounds.refresh()
        physicsSpace.contactTest(ghost) { event ->
            val distance = meshPadding.trueDistance(event.objectA, event.objectB, event.distance1)
            if (distance > OVERLAP_TOLERANCE) return@contactTest
            val other = if (event.objectA === ghost) event.objectB else event.objectA
            if (!isQueryable(other, layerMask, excluded)) return@contactTest
            val go = ownerOf(other) ?: partOwner(other) ?: return@contactTest
            ScenePhysicsQueries.addNearest(found, go, other.getPhysicsLocation(null).toVector3f(), position)
        }
        return ScenePhysicsQueries.nearestFirst(position, found)
    }

    private fun excludedObject(body: IPhysicsBody3D?): PhysicsCollisionObject? =
        (body.queryBody() as? BulletRigidBodyHandle)?.body

    private fun isQueryable(obj: PhysicsCollisionObject, layerMask: Int, excluded: PhysicsCollisionObject?): Boolean =
        obj !== excluded && obj.isContactResponse && (obj.collisionGroup and layerMask) != 0 && obj !in passable &&
            (excluded == null || !isPartOf(ownerOf(excluded), partOwner(obj)))

    private fun ownerOf(obj: PhysicsCollisionObject): GameObject? = obj.userObject as? GameObject

    private fun partOwner(obj: PhysicsCollisionObject): GameObject? = (obj.userObject as? BulletBodyPart)?.owner

    override fun attachPart(handle: IRigidBodyHandle, owner: GameObject?) {
        val part = handle as? BulletRigidBodyHandle ?: return
        val body = part.body
        body.userObject = owner?.let { BulletBodyPart(it, part) }
        refilter(body)
    }

    private val passable: MutableSet<PhysicsCollisionObject> = Collections.newSetFromMap(IdentityHashMap())

    private fun passes(walker: PhysicsCollisionObject, through: PhysicsCollisionObject): Boolean =
        through in passable && isWalker(ownerOf(walker))

    override fun setPassable(handle: IRigidBodyHandle, passable: Boolean) {
        val body = (handle as? BulletRigidBodyHandle)?.body ?: return
        val changed = if (passable) this.passable.add(body) else this.passable.remove(body)
        if (changed) refilter(body)
    }

    /** Re-added to the space: Bullet filters a pair once, when the bodies' bounds start to overlap. */
    internal fun refilter(body: PhysicsRigidBody) {
        if (!body.isInWorld || body.countJoints() > 0) return
        physicsSpace.remove(body)
        physicsSpace.add(body)
    }

    /** A body whose handle was cleared elsewhere stays in the space; the next add or remove of its object drops it. */
    private val ownedBodies = IdentityHashMap<GameObject, PhysicsRigidBody>()

    override fun add(go: GameObject) {
        val rb = go.getComponent<RigidBody3D>() ?: return
        val desc = BodyDescription.of(go) ?: return

        val existing = rb.rawBody as? BulletRigidBodyHandle
        if (existing != null) {
            val rawBody = existing.body
            if (rawBody.mass != desc.mass || existing.centerOfMass != desc.centerOfMass) {
                drop(rawBody)
                rb.rawBody = null
            } else {
                syncBodyProperties(existing, rb, go)
                return
            }
        }

        val shape = if (desc.centerOfMass.lengthSquared() == 0f) bodyShape(desc.parts) else shiftedShape(desc)
        applyScale(shape, desc.scale)
        if (desc.motionType != BodyType.Dynamic) fitHulls(shape)
        val body = PhysicsRigidBody(shape, desc.mass)
        val kinematic = desc.motionType == BodyType.Kinematic
        val handle = BulletRigidBodyHandle(body, this, desc.centerOfMass, driven = kinematic)
        rb.rawBody = handle
        if (kinematic) body.isKinematic = true

        handle.restitution = desc.restitution
        handle.collisionLayer = desc.collisionLayer
        handle.collisionMask = desc.collisionMask
        handle.isTrigger = desc.isTrigger
        desc.ccdRadius?.let { handle.setContinuousCollision(it, it) }
        body.userObject = go
        syncBodyProperties(handle, rb, go)
        ownedBodies.put(go, body)?.let(::drop)
        physicsSpace.add(body)
        contactBodies.add(body)
    }

    /** A lone centred part keeps its shape (Bullet sweeps only convex shapes for CCD); compounds are never nested. */
    internal fun bodyShape(parts: List<ShapePart>): CollisionShape {
        if (parts.size == 1 && parts[0].offset.lengthSquared() == 0f) return createShape(parts[0].shape)
        val meshesOnly = parts.isNotEmpty() && parts.all { it.shape is ColliderShape.TriangleMesh }
        val compound = if (meshesOnly) PaddedMeshCompound() else CompoundCollisionShape()
        parts.forEach { (shape, offset) ->
            val jmeOffset = offset.toJme()
            if (shape is ColliderShape.CompoundHull) shape.hulls.forEach { compound.addChildShape(hullShape(it), jmeOffset) }
            else compound.addChildShape(createShape(shape), jmeOffset)
        }
        if (parts.isEmpty()) compound.addChildShape(BoxCollisionShape(1f).also { it.margin = 0.04f }, JmeVector3f(0f, 0f, 0f))
        return compound
    }

    /** The body's shapes around its centre of mass instead of its origin, before the Transform scale. */
    private fun shiftedShape(desc: BodyDescription): CollisionShape {
        val applied = bodyShape(desc.parts).also { applyScale(it, desc.scale) }.getScale(null)
        fun unscaled(value: Float, scale: Float) = if (scale == 0f) 0f else value / scale
        val shift = JomlVector3f(desc.centerOfMass)
        shift.set(unscaled(shift.x, applied.x), unscaled(shift.y, applied.y), unscaled(shift.z, applied.z))
        val parts = desc.parts.ifEmpty { listOf(ShapePart(ColliderShape.Box(JomlVector3f(1f), 0.04f), JomlVector3f())) }
        return bodyShape(parts.map { ShapePart(it.shape, JomlVector3f(it.offset).sub(shift)) })
    }

    private fun syncBodyProperties(handle: BulletRigidBodyHandle, rb: RigidBody3D, go: GameObject) {
        if (go.getComponent<Transform>() == null) return
        val body = handle.body
        val pose = WorldPose.of(go)
        val center = JomlVector3f(handle.centerOfMass).rotate(pose.rotation).add(pose.position)
        val scale = pose.scale

        body.setPhysicsLocation(center.toJme())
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
        val handle = rb.rawBody as? BulletRigidBodyHandle ?: return add(go)
        val body = handle.body
        syncBodyProperties(handle, rb, go)
        handle.linearVelocity = JomlVector3f()
        handle.angularVelocity = JomlVector3f()
        body.clearForces()
        body.activate(true)
        if (body.isInWorld && body.countJoints() == 0) {
            physicsSpace.remove(body)
            physicsSpace.add(body)
        }
    }

    override fun remove(go: GameObject) {
        forgetContacts(go)
        ownedBodies.remove(go)?.let(::drop)
        val rb = go.getComponent<RigidBody3D>() ?: return
        (rb.rawBody as? BulletRigidBodyHandle)?.let { drop(it.body) }
        rb.rawBody = null
    }

    /** Safe to call twice: an object's body is usually also its handle's body, and Bullet warns on a second removal. */
    private fun drop(body: PhysicsRigidBody) {
        if (body.isInWorld) physicsSpace.remove(body)
        contactBodies.remove(body)
        passable.remove(body)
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
        val bodyMass = if (shape is ColliderShape.Heightfield) 0f else mass
        if (bodyMass == 0f) fitHulls(native)
        val body = PhysicsRigidBody(native, bodyMass)
        physicsSpace.add(body)
        return BulletRigidBodyHandle(body, this)
    }

    override fun removeRigidBody(handle: IRigidBodyHandle) {
        (handle as? BulletRigidBodyHandle)?.let { drop(it.body) }
    }

    /** A scene body for [owner] without a RigidBody3D (the fallback character capsule), like [add] builds. */
    override fun addBody(desc: BodyDescription, owner: GameObject): IRigidBodyHandle {
        val shape = bodyShape(desc.parts)
        applyScale(shape, desc.scale)
        if (desc.motionType != BodyType.Dynamic) fitHulls(shape)
        val body = PhysicsRigidBody(shape, desc.mass)
        val handle = BulletRigidBodyHandle(body, this, driven = desc.motionType == BodyType.Kinematic)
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

    override fun squeezing(capsule: IRigidBodyHandle): List<GameObject> {
        val self = (capsule as? BulletRigidBodyHandle)?.body ?: return emptyList()
        val manifolds = physicsSpace.listManifoldIds().toList()
        val loose = manifolds.filter { PersistentManifolds.countPoints(it) > 0 }
            .mapNotNull { acrossFrom(self, it) }
            .filter { it.isDynamic && !isWalker(ownerOf(it)) }
        return loose.flatMap { body ->
            manifolds.mapNotNull { acrossFrom(body, it) }
                .filter { it !== self && SqueezeLimit.passesPush(body.mass, self.mass, it.mass) }
                .mapNotNull { other -> ownerOf(other)?.takeIf(::isWalker) }
        }
    }

    /** The other body of a manifold, which two share while their bounds overlap; null when [body] is not in it. */
    private fun acrossFrom(body: PhysicsRigidBody, manifoldId: Long): PhysicsRigidBody? {
        val a = PersistentManifolds.getBodyAId(manifoldId)
        val b = PersistentManifolds.getBodyBId(manifoldId)
        val other = when (body.nativeId()) {
            a -> b
            b -> a
            else -> return null
        }
        return PhysicsCollisionObject.findInstance(other) as? PhysicsRigidBody
    }

    override fun createStaticAnchor(location: JomlVector3f): IRigidBodyHandle {
        val body = PhysicsRigidBody(BoxCollisionShape(0.01f), 0f)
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
        is ColliderShape.TriangleMesh -> PaddedMeshShape(
            IndexedMesh(shape.vertices.map { it.toJme() }.toTypedArray(), shape.indices.toIntArray()),
        )
        is ColliderShape.Heightfield -> heightfieldShape(shape)
    }

    /**
     * Libbulletjme centres a heightfield on its middle sample: the child offset moves the corner sample to the origin,
     * and quads are flipped to the (x, z)–(x+1, z+1) diagonal Jolt and Simple use.
     */
    private fun heightfieldShape(shape: ColliderShape.Heightfield): CollisionShape {
        val n = shape.samplesPerSide
        val field = HeightfieldCollisionShape(
            n, n, shape.heights, JmeVector3f(shape.spacing, 1f, shape.spacing), 1, true, false, false, false,
        )
        val half = shape.size / 2f
        return PaddedHeightfield(field, JmeVector3f(half, 0f, half))
    }

    private fun hullShape(points: List<JomlVector3f>) = HullCollisionShape(*points.map { it.toJme() }.toTypedArray())

    /**
     * Bullet pads a hull by its margin, so what stands on one floats above the mesh. Only for hulls that do not fall:
     * dynamic ones need the full margin, or stacks collapse and debris drops through the floor. A mesh keeps its margin
     * ([BulletMeshPadding]) unless it shares its body with other shapes.
     */
    private fun fitHulls(shape: CollisionShape) {
        when (shape) {
            is PaddedMesh -> Unit
            is HullCollisionShape -> shape.margin = BulletMeshPadding.FIXED_MARGIN
            is CompoundCollisionShape -> shape.listChildren().forEach { fitChild(it.shape) }
        }
    }

    private fun fitChild(shape: CollisionShape) {
        if (shape is MeshCollisionShape) shape.margin = BulletMeshPadding.FIXED_MARGIN else fitHulls(shape)
    }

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

    /** Joint pivots are given from the body's origin, Bullet measures them from its centre of mass. */
    private fun pivotOf(handle: IRigidBodyHandle, pivot: JomlVector3f): JmeVector3f =
        JomlVector3f(pivot).sub(handle.centerOfMass).toJme()

    private fun xAxisFrame(axis: org.joml.Vector3f): Matrix3f {
        val dir = org.joml.Vector3f(axis).normalize()
        return org.joml.Quaternionf().rotationTo(org.joml.Vector3f(1f, 0f, 0f), dir)
            .get(org.joml.Matrix3f()).toJme()
    }

    private fun createJoint(constraint: IPhysicsConstraint): PhysicsJoint {
        val joint: PhysicsJoint = when (constraint) {
            is HingeConstraint3D -> HingeJoint(
                bodyOf(constraint.bodyA), bodyOf(constraint.bodyB),
                pivotOf(constraint.bodyA, constraint.pivotA), pivotOf(constraint.bodyB, constraint.pivotB),
                constraint.axisA.toJme(), constraint.axisB.toJme()
            ).also { it.setLimit(constraint.limitMin, constraint.limitMax) }

            is ConeTwistConstraint3D -> coneTwistJoint(constraint)

            is FixedConstraint3D -> SixDofJoint(
                bodyOf(constraint.bodyA), bodyOf(constraint.bodyB),
                pivotOf(constraint.bodyA, constraint.pivotA), pivotOf(constraint.bodyB, constraint.pivotB),
                Matrix3f.IDENTITY.clone(), Matrix3f.IDENTITY.clone(), true
            ).also {
                it.setLinearLowerLimit(JmeVector3f.ZERO.clone())
                it.setLinearUpperLimit(JmeVector3f.ZERO.clone())
                it.setAngularLowerLimit(JmeVector3f.ZERO.clone())
                it.setAngularUpperLimit(JmeVector3f.ZERO.clone())
            }

            is SixDofConstraint3D -> SixDofJoint(
                bodyOf(constraint.bodyA), bodyOf(constraint.bodyB),
                pivotOf(constraint.bodyA, constraint.pivotA), pivotOf(constraint.bodyB, constraint.pivotB),
                Matrix3f.IDENTITY.clone(), Matrix3f.IDENTITY.clone(), true
            ).also {
                it.setLinearLowerLimit(constraint.linearLower.toJme())
                it.setLinearUpperLimit(constraint.linearUpper.toJme())
                it.setAngularLowerLimit(constraint.angularLower.toJme())
                it.setAngularUpperLimit(constraint.angularUpper.toJme())
            }

            is SliderConstraint3D -> SliderJoint(
                bodyOf(constraint.bodyA), bodyOf(constraint.bodyB),
                pivotOf(constraint.bodyA, constraint.pivotA), pivotOf(constraint.bodyB, constraint.pivotB),
                xAxisFrame(constraint.axisA), xAxisFrame(constraint.axisB), true
            ).also {
                it.setLowerLinLimit(-constraint.upperLimit)
                it.setUpperLinLimit(-constraint.lowerLimit)
            }

            else -> throw IllegalArgumentException("Unsupported constraint ${constraint::class.simpleName}")
        }
        constraint.rawJoint = joint
        return joint
    }

    /**
     * Limp or motorised alike: frames in XYZ order, twist about X, swing Y within ±swingSpan2 and Z within ±swingSpan1.
     */
    private fun coneTwistJoint(c: ConeTwistConstraint3D): New6Dof {
        val a = bodyOf(c.bodyA)
        val b = bodyOf(c.bodyB)
        val pivotA = pivotOf(c.bodyA, c.pivotA)
        val pivotB = pivotOf(c.bodyB, c.pivotB)
        val joint = New6Dof(a, b, pivotA, pivotB, c.rotA.toJme(), c.rotB.toJme(), RotationOrder.XYZ)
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
     * Largest-axis reduced inertia; a kinematic body with mass counts, as it is about to be simulated (ragdoll bones).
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

    /** Gains use the inertia at switch-on (k = I·(2πf)², c = 2ζ·I·2πf): kinematic-built bodies are dynamic by then. */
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

    internal var steps = 0L
        private set

    /** The kinematic bodies with a velocity. */
    private val driven = LinkedHashSet<BulletRigidBodyHandle>()

    internal fun trackDriven(handle: BulletRigidBodyHandle, moving: Boolean) {
        if (moving) driven += handle else driven -= handle
    }

    /** Advances the simulation by one fixed step; the caller owns the time accumulation. */
    override fun step(fixedDt: Float) {
        if (!fixedDt.isFinite() || fixedDt <= 0f) return

        driven.removeIf { !it.body.isInWorld }
        driven.forEach { it.driveAhead(fixedDt) }
        recordPreStepVelocities(fixedDt)
        val startTime = System.nanoTime()
        physicsSpace.update(fixedDt, 0, false, true, false)
        steps++
        partBounds.onStep()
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
    private val preStepVelocity = IdentityHashMap<PhysicsRigidBody, JomlVector3f>()

    /** Kinematic bodies' locations at the previous step: Bullet keeps no velocity for them, so it is derived. */
    private val kinematicLocation = IdentityHashMap<PhysicsRigidBody, JomlVector3f>()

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
    private val collisionObjects = HashMap<Long, Pair<GameObject, GameObject>>()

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
                collisionObjects[key] = self to otherGo
                val contact = queue(PENDING_COLLISION, self, otherGo)
                event.getPositionWorldOnB(tempContactVec)
                contact.point.set(tempContactVec.x, tempContactVec.y, tempContactVec.z)
                event.getNormalWorldOnB(tempContactVec)
                contact.normal.set(tempContactVec.x, tempContactVec.y, tempContactVec.z)
                if (!bodyIsA) contact.normal.negate()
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

        overlapsPrev.missingIn(overlapsNow).forEach { key ->
            overlapObjects.remove(key)?.let { queue(PENDING_TRIGGER_EXIT, it.first, it.second) }
        }
        collisionsPrev.missingIn(collisionsNow).forEach { key ->
            collisionObjects.remove(key)?.let { queue(PENDING_COLLISION_END, it.first, it.second) }
        }

        for (i in 0 until pendingCount) {
            val c = pending[i]
            when (c.kind) {
                PENDING_COLLISION -> listener.onCollisionStarted(c.a, c.b, c.point, c.normal, c.impulse)
                PENDING_TRIGGER_ENTER -> listener.onTriggerEnter(c.a, c.b)
                PENDING_COLLISION_END -> listener.onCollisionEnded(c.a, c.b)
                else -> listener.onTriggerExit(c.a, c.b)
            }
        }
        pendingCount = 0
    }

    /**
     * Drops contact state for a removed object, reporting trigger exits so listeners do not keep stale overlaps. Bodies
     * that rested against it wake up.
     */
    private fun forgetContacts(go: GameObject) {
        val gone = overlapObjects.filterValues { it.first === go || it.second === go }
        gone.forEach { (key, pair) ->
            overlapObjects.remove(key)
            overlapsNow.retainWhere { it != key }
            if (pair.second === go) contactListener?.onTriggerExit(pair.first, go)
        }
        collisionsNow.retainWhere { (it shr 32).toInt() != go.uId && (it and 0xFFFFFFFFL).toInt() != go.uId }
        collisionObjects.values.removeAll { (first, second) ->
            if (first !== go && second !== go) return@removeAll false
            ownedBodies[if (first === go) second else first]?.takeIf { !it.isStatic }?.activate(true)
            true
        }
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
            debugRenderer?.addLine3D(from, to, color)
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

    private val wireframes = WeakHashMap<CollisionShape, Pair<JmeVector3f, FloatArray>>()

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

            val combinedRot =
                Quaternionf(rot).mul(Quaternionf(childRot.getX(), childRot.getY(), childRot.getZ(), childRot.getW()))
            val combinedPos = JomlVector3f(childOffset.x, childOffset.y, childOffset.z)
            rot.transform(combinedPos)
            combinedPos.add(pos)

            debugDrawShape(childShape, combinedPos, combinedRot, color)
        }
    }

    private fun drawCylinderCollisionShape(shape: CylinderCollisionShape, pos: JomlVector3f, rot: Quaternionf, color: JomlVector3f) {
        val axis = shape.axis
        val radius: Float
        val height: Float
        val halfExtents = shape.getHalfExtents(null)
        val scale = shape.getScale(null)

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
        debugRenderer?.addCylinder3D(pos, rot, radius, height, axis, color)
    }

    private fun drawCapsuleCollisionShape(
        shape: CapsuleCollisionShape,
        pos: JomlVector3f,
        rot: Quaternionf,
        color: JomlVector3f
    ) {
        val axis = shape.axis
        val radius = shape.radius
        val height = shape.height // In Bullet, this is usually the height of the cylinder part

        debugRenderer?.addCylinder3D(pos, rot, radius, height + 2f * radius, axis, color)
    }

    private fun drawBoxCollisionShape(shape: BoxCollisionShape, pos: JomlVector3f, rot: Quaternionf, color: JomlVector3f) {
        val halfExtents = shape.getHalfExtents(null)
        val scale = shape.getScale(null)

        val scaledHalfExtents = JomlVector3f(
            halfExtents.x * scale.x,
            halfExtents.y * scale.y,
            halfExtents.z * scale.z
        )

        debugRenderer?.addBox3D(pos, rot, scaledHalfExtents, color)
    }

    override fun destroy() {
        castShapes.clear()
        physicsSpace.destroy()
    }
}

private const val PENDING_COLLISION = 0
private const val PENDING_TRIGGER_ENTER = 1
private const val PENDING_TRIGGER_EXIT = 2
private const val PENDING_COLLISION_END = 3

/** Probe shapes kept by [BulletPhysics3D.shapeCast]; gameplay uses a handful, so the cap only bounds misuse. */
private const val MAX_CAST_SHAPES = 64

/** Contact distance (m) still counted as touching in [BulletPhysics3D.overlap]; Bullet reports points slightly apart too. */
private const val OVERLAP_TOLERANCE = 1e-3f

private const val PI_F = 3.1415927f
private const val HALF_PI_F = 1.5707964f

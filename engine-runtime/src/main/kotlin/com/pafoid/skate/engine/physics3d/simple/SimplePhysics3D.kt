package com.pafoid.skate.engine.physics3d.simple

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Collider3D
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
import com.pafoid.skate.engine.physics3d.PhysicsContactListener
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.physics3d.PreparedShape
import com.pafoid.skate.engine.physics3d.RollingDrag
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.physics3d.WorldPose
import com.pafoid.skate.engine.physics3d.constraints.IPhysicsConstraint
import com.pafoid.skate.engine.physics3d.isPartOf
import com.pafoid.skate.engine.physics3d.isWalker
import com.pafoid.skate.engine.physics3d.queryBody
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.IdentityHashMap
import kotlin.math.max
import kotlin.math.sqrt

/**
 * A dependency-free backend: moving bodies are bounding spheres, without joints, rotation dynamics or CCD. Bodies stay
 * frictionless (with no rotation, friction would make round bodies slide like boxes), except on surface bodies such as
 * terrain, which take friction from [contactSurfaces]. A static box keeps its real oriented box, so a city of boxes is
 * walkable.
 */
class SimplePhysics3D : IPhysics3D {
    override var debugEnabled = false
    override var contactListener: PhysicsContactListener? = null
    override var contactSurfaces: ContactSurfaces? = null

    private val contactSurface = ContactSurface()

    /** Highest rolling resistance each moving body touched during the step. */
    private val rolling = IdentityHashMap<SimpleBody, Float>()

    private var gravity = Vector3f(0f, -9.81f, 0f)
    private val bodies = ArrayList<SimpleBody>()
    private val touching = HashSet<Pair<SimpleBody, SimpleBody>>()

    /** True during [step]: a body a listener removes then must not edit [touching] while it is iterated. */
    private var stepping = false
    private val removedInStep = ArrayList<SimpleBody>()
    private val grid = StaticGrid()
    private val movers = ArrayList<SimpleBody>()
    private var layoutDirty = true
    private var nextId = 0
    private val markDirty: () -> Unit = { layoutDirty = true }

    /** Narrow-phase pair tests in the last [step], for broad-phase tests. */
    internal var lastNarrowPhaseTests = 0
        private set

    override val rigidBodyCount: Int get() = bodies.size

    override fun getGravity(): Vector3f = Vector3f(gravity)
    override fun setGravity(gravity: Vector3f) {
        this.gravity = Vector3f(gravity)
    }

    override fun add(go: GameObject) {
        val rb = go.getComponent<RigidBody3D>() ?: return
        (rb.rawBody as? SimpleBody)?.let { existing ->
            if (existing.isStatic || existing.isKinematic || existing.centerOfMass == rb.centerOfMass) return
            existing.centerOfMass.set(rb.centerOfMass)
            return
        }

        val colliders = go.components.filterIsInstance<Collider3D>()
        val transform = go.getComponent<Transform>()
        val pose = WorldPose.of(go)
        val scale = pose.scale
        val available = colliders.mapNotNull { c -> c.toShapeOrNull()?.let { it to c } }
        if (colliders.isNotEmpty() && available.isEmpty()) return
        val radius = if (available.isEmpty()) 1f else available.maxOf { (shape, _) -> boundingRadius(shape) }
        val isStatic = rb.bodyType == BodyType.Static || colliders.any { it.staticOnly } ||
            (rb.bodyType == BodyType.Dynamic && rb.mass <= 0f)
        val box = (available.singleOrNull()?.takeIf { isStatic })?.let { (shape, c) ->
            (shape as? ColliderShape.Box)?.let { OrientedBox(Vector3f(it.halfExtents).mul(scale), Vector3f(c.offset).mul(scale)) }
        }
        val body = SimpleBody(
            mass = if (isStatic) 0f else rb.mass,
            radius = radius * max(scale.x, max(scale.y, scale.z)),
            surface = box,
        )
        body.isKinematic = rb.bodyType == BodyType.Kinematic && colliders.none { it.staticOnly }
        body.restitution = rb.restitution
        body.friction = rb.friction
        body.collisionLayer = rb.collisionLayer
        body.collisionMask = rb.effectiveCollisionMask()
        body.isTrigger = rb.isTrigger
        body.setDamping(rb.linearDamping, rb.angularDamping)
        body.owner = go
        if (transform != null) {
            body.setLocation(pose.position)
            body.setRotation(pose.rotation)
        }
        if (rb.bodyType == BodyType.Dynamic && !isStatic) body.centerOfMass.set(rb.centerOfMass)
        rb.rawBody = body
        register(body)
    }

    /** A scene body for [owner] without a RigidBody3D (the fallback character capsule), as its bounding sphere. */
    override fun addBody(desc: BodyDescription, owner: GameObject): IRigidBodyHandle {
        val radius = if (desc.parts.isEmpty()) 1f else desc.parts.maxOf { boundingRadius(it.shape) + it.offset.length() }
        val body = SimpleBody(
            mass = if (desc.motionType == BodyType.Static) 0f else desc.mass,
            radius = radius * max(desc.scale.x, max(desc.scale.y, desc.scale.z)),
        )
        body.isKinematic = desc.motionType == BodyType.Kinematic
        body.restitution = desc.restitution
        body.friction = desc.friction
        body.collisionLayer = desc.collisionLayer
        body.collisionMask = desc.collisionMask
        body.isTrigger = desc.isTrigger
        body.setDamping(desc.linearDamping, desc.angularDamping)
        body.owner = owner
        body.setLocation(desc.position)
        body.setRotation(desc.rotation)
        register(body)
        return body
    }

    private fun register(body: SimpleBody) {
        body.id = nextId++
        body.onLayoutChange = markDirty
        bodies.add(body)
        layoutDirty = true
    }

    override fun teleport(go: GameObject) {
        val rb = go.getComponent<RigidBody3D>() ?: return
        val body = rb.rawBody as? SimpleBody ?: return add(go)
        if (go.getComponent<Transform>() != null) {
            val pose = WorldPose.of(go)
            body.setLocation(pose.position)
            body.setRotation(pose.rotation)
        }
        body.linearVelocity = Vector3f()
        body.angularVelocity = Vector3f()
    }

    override fun remove(go: GameObject) {
        val rb = go.getComponent<RigidBody3D>() ?: return
        val body = rb.rawBody as? SimpleBody ?: return
        unregister(body)
        rb.rawBody = null
    }

    private fun unregister(body: SimpleBody) {
        if (!bodies.remove(body)) return
        body.onLayoutChange = null
        body.owner = null
        if (stepping) removedInStep += body else forgetPairs(body)
        layoutDirty = true
    }

    override fun createStaticAnchor(location: Vector3f): IRigidBodyHandle =
        SimpleBody(0f, 0.01f).also { it.setLocation(location); register(it) }

    override fun createRigidBody(shape: ColliderShape, mass: Float): IRigidBodyHandle {
        if (shape is ColliderShape.Heightfield) return addHeightfield(shape, HeightGrid(shape))
        val box = (shape as? ColliderShape.Box)?.takeIf { mass <= 0f }?.let { OrientedBox(it.halfExtents) }
        return SimpleBody(max(mass, 0f), boundingRadius(shape), box).also { register(it) }
    }

    /** A heightfield's grid is plain data, so it is built on the calling (worker) thread. */
    override fun prepareShape(shape: ColliderShape): PreparedShape =
        if (shape is ColliderShape.Heightfield) PreparedShape(shape, HeightGrid(shape)) else PreparedShape(shape)

    override fun createRigidBody(prepared: PreparedShape, mass: Float): IRigidBodyHandle {
        check(prepared.consume()) { "PreparedShape already used" }
        val shape = prepared.shape
        val grid = prepared.native as? HeightGrid
        return if (shape is ColliderShape.Heightfield && grid != null) addHeightfield(shape, grid) else createRigidBody(shape, mass)
    }

    private fun addHeightfield(shape: ColliderShape.Heightfield, grid: HeightGrid): IRigidBodyHandle =
        SimpleBody(0f, boundingRadius(shape), grid).also { register(it) }

    override fun removeRigidBody(handle: IRigidBodyHandle) {
        (handle as? SimpleBody)?.let(::unregister)
    }

    override fun attachPart(handle: IRigidBodyHandle, owner: GameObject?) {
        (handle as? SimpleBody)?.partOf = owner
    }

    override fun setPassable(handle: IRigidBodyHandle, passable: Boolean) {
        (handle as? SimpleBody)?.passable = passable
    }

    override fun addConstraint(constraint: IPhysicsConstraint) =
        throw UnsupportedOperationException("SimplePhysics3D does not support joints")

    override fun removeConstraint(constraint: IPhysicsConstraint) {}

    private fun refreshLayout() {
        if (!layoutDirty) return
        layoutDirty = false
        movers.clear()
        bodies.filterTo(movers) { !it.isStatic }
        grid.rebuild(bodies.filter { it.isStatic })
    }

    override fun step(fixedDt: Float) {
        refreshLayout()
        stepping = true
        for (b in movers) b.integrate(gravity, fixedDt)
        val current = HashSet<Pair<SimpleBody, SimpleBody>>()
        var tests = 0
        val lo = Vector3f()
        val hi = Vector3f()
        for (i in movers.indices) {
            val a = movers[i]
            for (j in i + 1 until movers.size) {
                tests++
                collide(a, movers[j], current)
            }
            a.bounds(lo, hi)
            grid.query(lo, hi) { s ->
                tests++
                collide(a, s, current)
            }
        }
        lastNarrowPhaseTests = tests
        for ((body, r) in rolling) {
            val k = RollingDrag.factor(r, fixedDt)
            body.linearVelocity = body.linearVelocity.mul(k)
            body.angularVelocity = body.angularVelocity.mul(k)
        }
        rolling.clear()
        for (pair in touching) {
            if (pair in current) continue
            if (pair.first.isTrigger || pair.second.isTrigger) {
                notifyTrigger(pair.first, pair.second, enter = false)
            } else {
                val ga = pair.first.owner
                val gb = pair.second.owner
                if (ga != null && gb != null) contactListener?.onCollisionEnded(ga, gb)
            }
        }
        touching.clear()
        touching.addAll(current)
        stepping = false
        removedInStep.forEach(::forgetPairs)
        removedInStep.clear()
    }

    private fun forgetPairs(body: SimpleBody) {
        touching.removeAll { it.first === body || it.second === body }
    }

    /** Narrow phase for one pair; [first] and [second] are ordered by id so pair keys are stable across steps. */
    private fun collide(x: SimpleBody, y: SimpleBody, current: MutableSet<Pair<SimpleBody, SimpleBody>>) {
        val a = if (x.id < y.id) x else y
        val b = if (a === x) y else x
        if (!mayTouch(a, b)) return
        val contact = contact(a, b) ?: return
        val pair = a to b
        current.add(pair)
        val isNew = pair !in touching
        if (a.isTrigger || b.isTrigger) {
            if (isNew) notifyTrigger(a, b, enter = true)
            return
        }
        val impulse = ContactImpulse.of(
            Vector3f(a.linearVelocity).sub(b.linearVelocity).dot(Vector3f(contact.normal).negate()), a.inverseMass, b.inverseMass,
        )
        val j = resolve(a, b, contact.normal, contact.depth)
        applyFriction(a, b, contact.normal, contact.point, j)
        val ga = a.owner
        val gb = b.owner
        if (isNew && ga != null && gb != null) contactListener?.onCollisionStarted(ga, gb, contact.point, contact.normal, impulse)
    }

    private fun mayTouch(a: SimpleBody, b: SimpleBody): Boolean =
        !(a.isStatic && b.isStatic) &&
            a.collisionMask and b.collisionLayer != 0 && b.collisionMask and a.collisionLayer != 0 &&
            !isPartOf(a.owner, b.partOf) && !isPartOf(b.owner, a.partOf) &&
            !(a.passable && isWalker(b.owner)) && !(b.passable && isWalker(a.owner))

    /** Contact between [a] and [b] with the normal pointing from a to b, or null when they do not touch. */
    private fun contact(a: SimpleBody, b: SimpleBody): BoxContact? {
        a.staticSurface?.let { surface -> return surface.sphereContact(b.position, b.radius) }
        b.staticSurface?.let { box ->
            val c = box.sphereContact(a.position, a.radius) ?: return null
            return BoxContact(c.normal.negate(), c.depth, c.point)
        }
        val normal = Vector3f(b.position).sub(a.position)
        val dist = normal.length()
        val overlap = a.radius + b.radius - dist
        if (overlap <= 0f) return null
        if (dist > 1e-6f) normal.div(dist) else normal.set(0f, 1f, 0f)
        return BoxContact(normal, overlap, Vector3f(a.position).fma(a.radius, normal))
    }

    /** Coulomb friction (surface contacts only): a tangential impulse up to the friction times the normal impulse [j]. */
    private fun applyFriction(a: SimpleBody, b: SimpleBody, normal: Vector3f, point: Vector3f, j: Float) {
        if (j <= 0f) return
        val mu = contactFriction(a, b, point)
        if (mu <= 0f) return
        val invSum = a.inverseMass + b.inverseMass
        if (invSum == 0f) return
        val tangent = Vector3f(b.linearVelocity).sub(a.linearVelocity)
        tangent.fma(-tangent.dot(normal), normal)
        val speed = tangent.length()
        if (speed < 1e-6f) return
        tangent.div(speed)
        val jt = minOf(speed / invSum, mu * j)
        a.addVelocity(jt * a.inverseMass, tangent)
        b.addVelocity(-jt * b.inverseMass, tangent)
    }

    /** Against a surface body, the moving body's friction times the surface's at [point]; elsewhere none. */
    private fun contactFriction(a: SimpleBody, b: SimpleBody, point: Vector3f): Float {
        val surfaces = contactSurfaces ?: return 0f
        if (a.usesContactSurfaces == b.usesContactSurfaces) return 0f
        val other = if (a.usesContactSurfaces) b else a
        if (other.inverseMass == 0f || !surfaces.lookup(point.x, point.y, point.z, contactSurface)) return 0f
        val r = contactSurface.rollingResistance
        if (r > (rolling[other] ?: 0f)) rolling[other] = r
        return other.friction * contactSurface.friction
    }

    private fun notifyTrigger(a: SimpleBody, b: SimpleBody, enter: Boolean) {
        val trigger = if (a.isTrigger) a else b
        val other = if (trigger === a) b else a
        val gt = trigger.owner ?: return
        val go = other.owner ?: return
        if (enter) contactListener?.onTriggerEnter(gt, go) else contactListener?.onTriggerExit(gt, go)
    }

    /** Separates the pair by inverse-mass share and applies a restitution impulse along [normal] (a to b). */
    private fun resolve(a: SimpleBody, b: SimpleBody, normal: Vector3f, overlap: Float): Float {
        val invA = a.inverseMass
        val invB = b.inverseMass
        val invSum = invA + invB
        if (invSum == 0f) return 0f
        a.position.fma(-overlap * invA / invSum, normal)
        b.position.fma(overlap * invB / invSum, normal)
        val relative = Vector3f(b.linearVelocity).sub(a.linearVelocity).dot(normal)
        if (relative >= 0f) return 0f
        val j = -(1f + minOf(a.restitution, b.restitution)) * relative / invSum
        a.addVelocity(-j * invA, normal)
        b.addVelocity(j * invB, normal)
        return j
    }

    override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): PhysicsHit? =
        sweep(0f, from, to, layerMask, excludeBody).minByOrNull { it.fraction }

    override fun raycastAll(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): List<PhysicsHit> =
        sweep(0f, from, to, layerMask, excludeBody).sortedBy { it.fraction }

    /** Sweeps a bounding sphere of [shape]: against moving bodies' spheres and static boxes (grown by its radius). */
    override fun shapeCast(shape: ColliderShape, from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): PhysicsHit? =
        sweep(boundingRadius(shape), from, to, layerMask, excludeBody).minByOrNull { it.fraction }

    override fun shapeCastAll(
        shape: ColliderShape, from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?,
    ): List<PhysicsHit> = sweep(boundingRadius(shape), from, to, layerMask, excludeBody).sortedBy { it.fraction }

    /** Moving bodies are spheres here, static ones their box or heightfield; only a box query is tested as a box. */
    override fun overlap(
        shape: ColliderShape,
        position: Vector3f,
        rotation: Quaternionf,
        layerMask: Int,
        excludeBody: IPhysicsBody3D?,
    ): List<GameObject> {
        ScenePhysicsQueries.requireQueryShape(shape)
        refreshLayout()
        val excluded = excludeBody.queryBody()
        val radius = boundingRadius(shape)
        val box = (shape as? ColliderShape.Box)?.let { OrientedBox(it.halfExtents).apply { place(position, rotation) } }
        val found = LinkedHashMap<GameObject, Vector3f>()
        fun test(b: SimpleBody) {
            if (b.isSkipped(excluded, layerMask)) return
            val go = b.reportedObject ?: return
            val touches = b.staticSurface?.let { it.sphereContact(position, radius) != null }
                ?: box?.let { it.sphereContact(b.position, b.radius) != null }
                ?: (b.position.distance(position) <= radius + b.radius)
            if (touches) ScenePhysicsQueries.addNearest(found, go, Vector3f(b.position), position)
        }
        movers.forEach(::test)
        grid.query(Vector3f(position).sub(radius, radius, radius), Vector3f(position).add(radius, radius, radius), ::test)
        return ScenePhysicsQueries.nearestFirst(position, found)
    }

    private fun SimpleBody.isSkipped(excluded: IRigidBodyHandle?, layerMask: Int): Boolean =
        this === excluded || isTrigger || passable || collisionLayer and layerMask == 0 ||
            isPartOf((excluded as? SimpleBody)?.owner, partOf)

    private fun sweep(radius: Float, from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): List<PhysicsHit> {
        refreshLayout()
        val excluded = excludeBody.queryBody()
        val dir = Vector3f(to).sub(from)
        val length = dir.length()
        if (length < 1e-9f) return emptyList()
        dir.div(length)
        val hits = ArrayList<PhysicsHit>()
        fun test(b: SimpleBody) {
            if (b.isSkipped(excluded, layerMask)) return
            sweepBody(b, radius, from, dir, length)?.let(hits::add)
        }
        movers.forEach(::test)
        val lo = Vector3f(from).min(to).sub(radius, radius, radius)
        val hi = Vector3f(from).max(to).add(radius, radius, radius)
        grid.query(lo, hi, ::test)
        return hits
    }

    private fun sweepBody(b: SimpleBody, radius: Float, from: Vector3f, dir: Vector3f, length: Float): PhysicsHit? {
        b.staticSurface?.let { box ->
            val hit = box.raycast(from, dir, length, radius) ?: return null
            val point = Vector3f(from).fma(hit.distance, dir)
            return PhysicsHit(b.reportedObject, point, hit.normal, hit.distance / length, b.asPart)
        }
        val oc = Vector3f(from).sub(b.position)
        val r = b.radius + radius
        val half = oc.dot(dir)
        val disc = half * half - (oc.lengthSquared() - r * r)
        if (disc < 0f) return null
        val t = -half - sqrt(disc)
        if (t < 0f || t > length) return null
        val point = Vector3f(from).fma(t, dir)
        return PhysicsHit(b.reportedObject, point, Vector3f(point).sub(b.position).normalize(), t / length, b.asPart)
    }

    override fun debugDraw(dt: Float) {}

    override fun destroy() {
        bodies.forEach { it.onLayoutChange = null }
        bodies.clear()
        touching.clear()
        removedInStep.clear()
        stepping = false
        layoutDirty = true
    }

    private fun boundingRadius(shape: ColliderShape): Float = when (shape) {
        is ColliderShape.Box -> shape.halfExtents.length()
        is ColliderShape.Capsule -> shape.radius + shape.height / 2f
        is ColliderShape.Cylinder -> sqrt(shape.radius * shape.radius + shape.height * shape.height / 4f)
        is ColliderShape.ConvexHull -> shape.points.maxOfOrNull { it.length() } ?: 0.5f
        is ColliderShape.CompoundHull -> shape.hulls.flatten().maxOfOrNull { it.length() } ?: 0.5f
        is ColliderShape.TriangleMesh -> shape.vertices.maxOfOrNull { it.length() } ?: 0.5f
        is ColliderShape.Heightfield -> Vector3f(shape.size, maxOf(-shape.minY, shape.maxY), shape.size).length()
    }
}

/** A sphere of [radius], or, when static with a [surface], that oriented box or heightfield. */
internal class SimpleBody(override val mass: Float, val radius: Float, private val surface: StaticSurface? = null) : IRigidBodyHandle {
    var owner: GameObject? = null
    var partOf: GameObject? = null
    var passable = false
    val reportedObject: GameObject? get() = owner ?: partOf
    val asPart: SimpleBody? get() = takeIf { partOf != null }
    override var gravityScale = 1f
    var id = 0
    var queryStamp = 0
    var onLayoutChange: (() -> Unit)? = null
    val position = Vector3f()
    override val centerOfMass = Vector3f()
    private val rotation = Quaternionf()
    private val force = Vector3f()
    private val linear = Vector3f()
    private val angular = Vector3f()

    override var linearDamping = 0f
        private set
    override var angularDamping = 0f
        private set
    override var friction = 0.5f
    override var restitution = 0f
    override var usesContactSurfaces = false
    override var collisionLayer = 1
    override var collisionMask = ALL_LAYERS
    override var isTrigger = false
    override var isKinematic = false
        set(value) {
            if (field == value) return
            field = value
            onLayoutChange?.invoke()
        }

    val isStatic get() = mass == 0f && !isKinematic
    val inverseMass get() = if (mass == 0f || isKinematic) 0f else 1f / mass

    /** The real geometry used for contacts and queries; only while the body is static. */
    val staticSurface: StaticSurface? get() = surface?.takeIf { isStatic }

    fun bounds(min: Vector3f, max: Vector3f) {
        staticSurface?.let { return it.bounds(min, max) }
        min.set(position).sub(radius, radius, radius)
        max.set(position).add(radius, radius, radius)
    }

    override var linearVelocity: Vector3f
        get() = Vector3f(linear)
        set(value) {
            linear.set(value)
        }
    override var angularVelocity: Vector3f
        get() = Vector3f(angular)
        set(value) {
            angular.set(value)
        }

    fun addVelocity(scale: Float, direction: Vector3f) {
        linear.fma(scale, direction)
    }

    override fun setContinuousCollision(motionThreshold: Float, sweptRadius: Float) {}
    override fun setDamping(linear: Float, angular: Float) {
        linearDamping = linear
        angularDamping = angular
    }

    override fun setAngularFactor(factor: Vector3f) {}
    override fun applyCentralForce(force: Vector3f) {
        this.force.add(force)
    }

    override fun applyImpulse(impulse: Vector3f, relPos: Vector3f) {
        linear.fma(inverseMass, impulse)
    }

    override fun applyTorqueImpulse(torque: Vector3f) {
        angular.fma(inverseMass, torque)
    }

    override fun applyForce(force: Vector3f, relPos: Vector3f) = applyCentralForce(force)

    /** No rotational dynamics: the torque is dropped, as [applyForce] drops the lever arm. */
    override fun applyForceAndTorque(force: Vector3f, torque: Vector3f) = applyCentralForce(force)
    override fun getLocation(out: Vector3f): Vector3f = out.set(position)
    override fun setLocation(location: Vector3f) {
        position.set(location)
        placed()
    }

    override fun getRotation(out: Quaternionf): Quaternionf = out.set(rotation)
    override fun setRotation(rotation: Quaternionf) {
        this.rotation.set(rotation)
        placed()
    }

    /** Static bodies moved by hand (editor, teleport) must be re-filed in the broad phase. */
    private fun placed() {
        surface?.place(position, rotation)
        if (isStatic) onLayoutChange?.invoke()
    }

    fun integrate(gravity: Vector3f, dt: Float) {
        if (inverseMass == 0f) {
            if (isKinematic) position.fma(dt, linear)
            return
        }
        linear.fma(dt * gravityScale, gravity).fma(dt * inverseMass, force)
        linear.mul(max(0f, 1f - linearDamping * dt))
        angular.mul(max(0f, 1f - angularDamping * dt))
        position.fma(dt, linear)
        if (angular.lengthSquared() > 0f) {
            val turnsOffCentre = centerOfMass.lengthSquared() > 0f
            if (turnsOffCentre) position.add(rotation.transform(Vector3f(centerOfMass)))
            rotation.rotateXYZ(angular.x * dt, angular.y * dt, angular.z * dt).normalize()
            if (turnsOffCentre) position.sub(rotation.transform(Vector3f(centerOfMass)))
        }
        force.zero()
    }
}

package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CompoundHullCollider3D
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.DEFAULT_LAYER_BIT
import com.pafoid.skate.engine.physics3d.destruction.DEBRIS_BUDGET_HIGH
import com.pafoid.skate.engine.physics3d.destruction.DEBRIS_CULL_DISTANCE
import com.pafoid.skate.engine.physics3d.destruction.DEBRIS_LAYER
import com.pafoid.skate.engine.physics3d.destruction.DEBRIS_LIFETIME
import com.pafoid.skate.engine.physics3d.destruction.DEBRIS_PIECES_PER_BREAK
import com.pafoid.skate.engine.physics3d.destruction.DEBRIS_PIECES_PER_STEP
import com.pafoid.skate.engine.physics3d.destruction.DEBRIS_REST_TIME
import com.pafoid.skate.engine.physics3d.destruction.DEBRIS_SHRINK_TIME
import com.pafoid.skate.engine.physics3d.destruction.DebrisMath
import com.pafoid.skate.engine.physics3d.destruction.DebrisSpawner
import com.pafoid.skate.engine.physics3d.destruction.ShatterRequest
import com.pafoid.skate.engine.utils.toDegreesF
import org.joml.Vector3f

/**
 * The pieces of shattered props (PHY-29 slice 29c, `docs/design/PHY-29.md` §5.4, §7). [DestructionSystem] hands it a
 * [ShatterRequest]; each piece becomes a runtime-only top-level object at its place in the prop's frame: a dynamic body
 * with the piece's hull on the [DEBRIS_LAYER], and a child that renders the piece's mesh part.
 *
 * - **Spawn caps:** at most [DEBRIS_PIECES_PER_BREAK] pieces of one break and [DEBRIS_PIECES_PER_STEP] in all spawn per
 *   fixed step; the rest spawn on the next steps.
 * - **Budget:** at most [maxActiveDebris] live pieces. Spawning past it evicts settled pieces first (oldest first),
 *   then moving ones (smallest first).
 * - **Lifetime:** a piece lives [DEBRIS_LIFETIME] s, shrinks to nothing over [DEBRIS_SHRINK_TIME] s, then goes back to
 *   its pool. One at rest for [DEBRIS_REST_TIME] s freezes (kinematic, so contacts no longer wake it).
 * - **Distance:** a piece farther than [DEBRIS_CULL_DISTANCE] m from [cameraPosition] goes back at once.
 * - **Pools:** one per `.skfracture` piece; a pool unused for [POOL_IDLE_TIME] s is dropped.
 *
 * Anchored pieces (the remains, §9) are static, go under the prop's parent and stay: no budget, lifetime or pool.
 * Persistent pieces (§7.2) are dynamic top-level objects on the default layer that stay the same way (still runtime-only:
 * saving them waits on per-part visibility, REN-32, and the §9 save records).
 * Debris skips other debris; characters skip it unless the prop sets `debrisCollidesWithCharacters` (§7.3).
 */
class DebrisSystem(
    /** World position of the camera, or null to skip the distance cull (no camera, tests). */
    private val cameraPosition: () -> Vector3f? = { null },
    /** Live piece budget (§7.1): [DEBRIS_BUDGET_HIGH], `MEDIUM` or `LOW` from the graphics quality. */
    var maxActiveDebris: Int = DEBRIS_BUDGET_HIGH,
) : System(priority = ExecutionPriority.EARLY), DebrisSpawner {

    override val phase = SystemPhase.FIXED_UPDATE
    override val runsAfter = listOf(PhysicsSystem::class, DestructionSystem::class)

    /** A spawned piece: its objects, age and state. */
    private class Piece(
        val root: GameObject,
        val visual: GameObject,
        val key: String,
        val center: Vector3f,
        val volume: Float,
    ) {
        val body: RigidBody3D = root.getComponent<RigidBody3D>()!!
        val visualTransform: Transform = visual.getComponent<Transform>()!!
        val linear = Vector3f()
        val angular = Vector3f()
        var velocityPending = false
        var age = 0f
        var rest = 0f
        var frozen = false
        var spawnOrder = 0L
    }

    /** A break whose pieces are still spawning. */
    private class Pending(val request: ShatterRequest) {
        var next = 0
        var spawnedThisStep = 0
    }

    private class Pool {
        val free = ArrayList<Piece>()
        var idle = 0f
    }

    private val live = ArrayList<Piece>()
    /** Persistent pieces (§7.2) waiting for their body to get their velocity; then they are ordinary objects. */
    private val persistentPending = ArrayList<Piece>()
    private val queue = ArrayDeque<Pending>()
    private val pools = HashMap<String, Pool>()
    private var spawnCounter = 0L
    /** Pieces spawned since the last fixed step ended: breaks this step (before this system runs) count too. */
    private var spawnedThisStep = 0
    private val scratch = Vector3f()
    private val euler = Vector3f()
    private val world = Vector3f()

    /** Live (non-anchored) pieces. */
    val activeCount: Int get() = live.size

    /** Pieces of earlier breaks still waiting to spawn. */
    val queuedCount: Int get() = queue.sumOf { it.request.fracture.pieces.size - it.next }

    /** Pooled pieces ready for reuse, for tests and stats. */
    val pooledCount: Int get() = pools.values.sumOf { it.free.size }

    override fun init(scene: Scene) {
        super.init(scene)
        live.clear()
        persistentPending.clear()
        queue.clear()
        pools.clear()
        spawnedThisStep = 0
    }

    override fun shatter(request: ShatterRequest): Int {
        if (request.fracture.pieces.isEmpty()) return 0
        queue.addLast(Pending(request))
        spawnQueued()
        return request.fracture.pieces.size
    }

    override fun fixedUpdate(fixedDt: Float) {
        if (!scene.isRunning) return
        spawnQueued()
        persistentPending.removeAll { piece ->
            val handle = piece.body.rawBody ?: return@removeAll piece.root.parent == null
            handle.linearVelocity = piece.linear
            handle.angularVelocity = piece.angular
            true
        }
        val camera = cameraPosition()
        var i = 0
        while (i < live.size) {
            val piece = live[i]
            if (step(piece, fixedDt, camera)) i++ else release(i)
        }
        trimPools(fixedDt)
        spawnedThisStep = 0
        queue.forEach { it.spawnedThisStep = 0 }
    }

    /** Advances one piece; false when it goes back to its pool. */
    private fun step(piece: Piece, dt: Float, camera: Vector3f?): Boolean {
        val handle = piece.body.rawBody
        if (handle != null && piece.velocityPending) {
            handle.linearVelocity = piece.linear
            handle.angularVelocity = piece.angular
            piece.velocityPending = false
        }
        piece.age += dt
        if (piece.age >= DEBRIS_LIFETIME + DEBRIS_SHRINK_TIME) return false
        if (camera != null && handle != null && handle.getLocation(world).distanceSquared(camera) > CULL_SQUARED) return false
        if (piece.age > DEBRIS_LIFETIME) shrink(piece, 1f - (piece.age - DEBRIS_LIFETIME) / DEBRIS_SHRINK_TIME)
        if (handle != null && !piece.frozen && !piece.velocityPending) {
            val resting = handle.linearVelocity.lengthSquared() < REST_LINEAR * REST_LINEAR &&
                handle.angularVelocity.lengthSquared() < REST_ANGULAR * REST_ANGULAR
            piece.rest = if (resting) piece.rest + dt else 0f
            if (piece.rest >= DEBRIS_REST_TIME) {
                handle.linearVelocity = scratch.zero()
                handle.angularVelocity = scratch
                handle.isKinematic = true
                piece.frozen = true
            }
        }
        return true
    }

    private fun shrink(piece: Piece, factor: Float) {
        val s = factor.coerceIn(0f, 1f)
        piece.visualTransform.scale.set(s)
        piece.visualTransform.translation.set(piece.center).mul(-s)
    }

    private fun spawnQueued() {
        val iterator = queue.iterator()
        while (iterator.hasNext() && spawnedThisStep < DEBRIS_PIECES_PER_STEP) {
            val pending = iterator.next()
            val pieces = pending.request.fracture.pieces
            while (pending.next < pieces.size && pending.spawnedThisStep < DEBRIS_PIECES_PER_BREAK &&
                spawnedThisStep < DEBRIS_PIECES_PER_STEP
            ) {
                spawn(pending.request, pending.next++)
                pending.spawnedThisStep++
                spawnedThisStep++
            }
            if (pending.next >= pieces.size) iterator.remove()
        }
    }

    private fun spawn(request: ShatterRequest, index: Int) {
        val fp = request.fracture.pieces[index]
        // Centre in world space: position + rotation × (centre × scale)
        val center = Vector3f(fp.center).mul(request.scale)
        request.rotation.transform(center).add(request.position)
        request.rotation.getEulerAnglesXYZ(euler)

        if (fp.anchored) {
            val root = build(request, index, "${request.prop.name} (remains)", BodyType.Static, 0f)
            place(root, null, center)
            root.getComponent<RigidBody3D>()!!.apply { collisionLayer = REMAINS_LAYER; collisionMask = ALL_LAYERS }
            request.parent.addChild(root)
            return
        }
        if (fp.persistent) {
            val root = build(request, index, "${request.prop.name} piece $index", BodyType.Dynamic, 0f)
            val piece = Piece(root, root.children.first(), "", Vector3f(fp.center), fp.volume)
            piece.body.mass = DebrisMath.pieceMass(request.fracture, fp, request.mass, request.scale)
            piece.body.collisionLayer = REMAINS_LAYER
            place(root, piece, center)
            launch(request, piece, center)
            scene.addChild(root)
            persistentPending += piece
            return
        }
        if (maxActiveDebris <= 0) return
        while (live.size >= maxActiveDebris) evictOne()

        val key = "${request.fractureRef}#$index"
        val pool = pools.getOrPut(key) { Pool() }
        pool.idle = 0f
        // A returned piece keeps its body until PhysicsSystem notices it left the scene; only reuse released ones
        val reused = pool.free.indexOfFirst { it.body.rawBody == null }
        val piece = if (reused >= 0) {
            pool.free.removeAt(reused)
        } else {
            val root = build(request, index, "${request.prop.name} piece $index", BodyType.Dynamic, 0f)
            Piece(root, root.children.first(), key, Vector3f(fp.center), fp.volume)
        }
        piece.body.mass = DebrisMath.pieceMass(request.fracture, fp, request.mass, request.scale)
        piece.body.collisionLayer = if (request.collidesWithCharacters) REMAINS_LAYER else DEBRIS_LAYER
        piece.body.collisionMask = ALL_LAYERS and DEBRIS_LAYER.inv()
        place(piece.root, piece, center)
        launch(request, piece, center)
        piece.age = 0f
        piece.rest = 0f
        piece.frozen = false
        piece.spawnOrder = spawnCounter++
        scene.addChild(piece.root)
        live += piece
    }

    /** Gives [piece] its break velocity, applied once its body exists. */
    private fun launch(request: ShatterRequest, piece: Piece, center: Vector3f) {
        DebrisMath.pieceVelocity(
            request.linearVelocity, request.angularVelocity, request.position, center, request.point,
            request.breakImpulse, piece.linear,
        )
        piece.angular.set(request.angularVelocity)
        piece.velocityPending = true
    }

    /** Puts [root] at [center] with the prop's rotation and scale; resets a pooled piece's visual. */
    private fun place(root: GameObject, piece: Piece?, center: Vector3f) {
        val transform = root.getComponent<Transform>()!!
        transform.translation.set(center)
        transform.rotation.set(euler.x.toDegreesF(), euler.y.toDegreesF(), euler.z.toDegreesF())
        piece?.let { shrink(it, 1f) }
    }

    /** A new piece object: body and hull at the piece's centre, and a child showing its mesh part. */
    private fun build(request: ShatterRequest, index: Int, name: String, type: BodyType, mass: Float): GameObject {
        val fp = request.fracture.pieces[index]
        val hull = fp.hull.map { Vector3f(it).sub(fp.center) }
        val root = GameObject(name).apply {
            isRuntimeOnly = true
            addComponent(Transform(scale = Vector3f(request.scale)))
            addComponent(RigidBody3D(mass, type))
            addComponent(CompoundHullCollider3D(listOf(hull)))
        }
        val visual = GameObject("$name visual").apply {
            isRuntimeOnly = true
            addComponent(Transform(translation = Vector3f(fp.center).negate()))
        }
        partOf(request.model, fp.meshPart, fp.partIndex)?.let { part ->
            val look = request.render
            visual.addComponent(
                RenderComponent(model = `3dModel`(request.model!!.path, listOf(part))).apply {
                    if (look != null) {
                        material = look.material
                        materialPath = look.materialPath
                        textureScale = look.textureScale
                        castShadow = look.castShadow
                        receiveShadow = look.receiveShadow
                    }
                },
            )
        }
        root.addChild(visual)
        return root
    }

    /** Evicts the first piece in [DebrisMath.evictionOrder]. */
    private fun evictOne() {
        val first = DebrisMath.evictionOrder(live.size, { live[it].frozen }, { live[it].spawnOrder }, { live[it].volume }).first()
        release(first)
    }

    /** Takes live piece [index] out of the scene and back to its pool. */
    private fun release(index: Int) {
        val piece = live.removeAt(index)
        piece.root.parent?.removeChild(piece.root)
        val pool = pools.getOrPut(piece.key) { Pool() }
        pool.idle = 0f
        pool.free += piece
    }

    private fun trimPools(dt: Float) {
        if (pools.isEmpty()) return
        val iterator = pools.values.iterator()
        while (iterator.hasNext()) {
            val pool = iterator.next()
            pool.idle += dt
            // Live pieces outlive no pool: their lifetime is shorter than the idle time, and release makes a new one
            if (pool.idle >= POOL_IDLE_TIME) iterator.remove()
        }
    }

    companion object {
        /** Seconds a pool goes unused before it is dropped (§12). */
        const val POOL_IDLE_TIME = 30f

        /** Below these speeds (m/s, rad/s) a piece counts as at rest. */
        const val REST_LINEAR = 0.15f
        const val REST_ANGULAR = 0.3f

        /** Layer of remains and of debris that characters collide with: the default layer. */
        const val REMAINS_LAYER = DEFAULT_LAYER_BIT

        private const val CULL_SQUARED = DEBRIS_CULL_DISTANCE * DEBRIS_CULL_DISTANCE

        /** The mesh part named [name] (by [index] when unnamed) of [model], or null. */
        fun partOf(model: `3dModel`?, name: String, index: Int) = when {
            model == null -> null
            name.isNotBlank() -> model.mesh.firstOrNull { it.name == name }
            else -> model.mesh.getOrNull(index)
        }
    }
}

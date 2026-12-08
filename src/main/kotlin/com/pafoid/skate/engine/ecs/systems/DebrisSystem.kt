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
import com.pafoid.skate.engine.physics3d.WorldPose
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
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.physics3d.destruction.RuntimeBreakMath
import com.pafoid.skate.engine.physics3d.destruction.SpawnedPiece
import com.pafoid.skate.engine.physics3d.fracture.FractureMesh
import com.pafoid.skate.engine.removeComponent
import com.pafoid.skate.engine.render.RuntimeMeshPool
import com.pafoid.skate.engine.render.rhi.RhiContext
import java.util.IdentityHashMap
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
 * Runtime pieces (slice 29o) carry their own meshes, uploaded per material slot through [PieceMeshUploads] within the
 * frame budget; [pieceOf] and [release] let `DestructionSystem` break a piece again.
 * Persistent pieces (§7.2) are dynamic top-level objects on the default layer that stay the same way (still runtime-only:
 * saving them waits on per-part visibility, REN-32, and the §9 save records).
 * Debris skips other debris; characters skip it unless the prop sets `debrisCollidesWithCharacters` (§7.3).
 */
class DebrisSystem(
    /** World position of the camera, or null to skip the distance cull (no camera, tests). */
    private val cameraPosition: () -> Vector3f? = { null },
    /** Live piece budget (§7.1): [DEBRIS_BUDGET_HIGH], `MEDIUM` or `LOW` from the graphics quality. */
    var maxActiveDebris: Int = DEBRIS_BUDGET_HIGH,
    /** Uploads runtime pieces' meshes (slice 29o); the shared `RuntimeMeshPool` when a GPU device exists. */
    private val uploads: PieceMeshUploads = PieceMeshUploads.POOL,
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
        lateinit var info: SpawnedPiece
        /** The prop whose remains this anchored piece is (PHY-55), else null. */
        var remainsOf: GameObject? = null
        /** Uploaded runtime meshes of its look, released when the object is dropped for good. */
        val parts = ArrayList<MeshPart>()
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

    /** A runtime piece's look still being uploaded, one material slot at a time within the frame budget. */
    private class Look(val piece: Piece, val render: RenderComponent, val slots: List<Pair<Int, FractureMesh>>, val materials: (Int) -> Material?) {
        var next = 0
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
    /** Every piece object out in the scene (live, anchored or persistent), for [pieceOf] and [release]. */
    private val tracked = IdentityHashMap<GameObject, Piece>()
    private val looks = ArrayList<Look>()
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
        tracked.values.forEach(::dropLook)
        pools.values.forEach { pool -> pool.free.forEach(::dropLook) }
        tracked.clear()
        looks.clear()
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
        uploadLooks()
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

        if (request.anchoredOnly && !fp.anchored) return
        if (fp.anchored) {
            val type = if (request.anchoredKinematic) BodyType.Kinematic else BodyType.Static
            val root = build(request, index, "${request.prop.name} (remains)", type, 0f)
            val piece = Piece(root, root.children.first(), "", Vector3f(fp.center), fp.volume)
            piece.remainsOf = request.prop
            place(root, null, center)
            if (request.parent !is Scene) {
                // Under the prop's parent: the pose is relative to it
                val parentPose = WorldPose.of(request.parent)
                val transform = root.getComponent<Transform>()!!
                WorldPose.writeLocal(transform, parentPose, center, request.rotation)
                transform.scale.set(request.scale).div(parentPose.scale)
            }
            piece.body.apply { collisionLayer = REMAINS_LAYER; collisionMask = ALL_LAYERS }
            prepare(request, index, piece)
            request.parent.addChild(root)
            return
        }
        if (fp.persistent) {
            val root = build(request, index, "${request.prop.name} piece $index", BodyType.Dynamic, 0f)
            val piece = Piece(root, root.children.first(), "", Vector3f(fp.center), fp.volume)
            prepare(request, index, piece)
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
            Piece(root, root.children.first(), key, Vector3f(fp.center), fp.volume).also { prepare(request, index, it, look = true) }
        }
        if (reused >= 0) prepare(request, index, piece, look = false)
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

    /**
     * What [piece] knows of itself for breaking again, its destructible (or none), and, for a new object of a runtime
     * break, its look queued for upload ([look]; a pooled object keeps the look it has).
     */
    private fun prepare(request: ShatterRequest, index: Int, piece: Piece, look: Boolean = true) {
        val fp = request.fracture.pieces[index]
        val volumeScale = kotlin.math.abs(request.scale.x * request.scale.y * request.scale.z)
        piece.info = SpawnedPiece(
            mesh = request.meshes?.getOrNull(index), center = Vector3f(fp.center), source = request.fractureRef, index = index,
            family = request.family, familyVolume = request.familyVolume, volume = fp.volume * volumeScale,
            slotMaterials = request.slotMaterials,
        )
        piece.root.removeComponent<DestructibleComponent>()
        request.pieceDestructible?.invoke(index)?.let { piece.root.addComponent(it) }
        tracked[piece.root] = piece
        val mesh = request.meshes?.getOrNull(index)
        if (look && mesh != null && uploads.available) {
            val render = piece.visual.getComponent<RenderComponent>() ?: return
            looks += Look(piece, render, RuntimeBreakMath.splitBySlot(mesh), request.slotMaterials)
            uploadLooks()
        }
    }

    /** Uploads queued looks while the frame's upload budget lasts; the rest go on the next steps. */
    private fun uploadLooks() {
        val iterator = looks.iterator()
        while (iterator.hasNext()) {
            val look = iterator.next()
            while (look.next < look.slots.size) {
                val (slot, mesh) = look.slots[look.next]
                val part = uploads.tryUpload(mesh, look.materials(slot)) ?: return
                look.piece.parts += part
                look.next++
            }
            look.render.model = `3dModel`("", look.piece.parts.toList())
            iterator.remove()
        }
    }

    /** Releases [piece]'s uploaded meshes (its object is gone for good). */
    private fun dropLook(piece: Piece) {
        looks.removeAll { it.piece === piece }
        piece.parts.forEach(uploads::release)
        piece.parts.clear()
    }

    override fun pieceOf(go: GameObject): SpawnedPiece? = tracked[go]?.takeIf { go.parent != null }?.info

    override fun release(go: GameObject): Boolean {
        val piece = tracked[go] ?: return false
        val index = live.indexOf(piece)
        if (index >= 0) {
            release(index)
            return true
        }
        tracked.remove(go)
        persistentPending.remove(piece)
        go.parent?.removeChild(go)
        dropLook(piece)
        return true
    }

    override fun releaseRemainsOf(prop: GameObject): Int {
        queue.removeAll { it.request.prop === prop && it.request.anchoredOnly }
        val remains = tracked.entries.filter { it.value.remainsOf === prop }.map { it.key }
        remains.forEach(::release)
        return remains.size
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
        if (request.meshes != null) {
            // A runtime piece: its look is uploaded from its own mesh (see [prepare])
            val look = request.render
            visual.addComponent(
                RenderComponent(model = `3dModel`("", emptyList())).apply {
                    if (look != null) { castShadow = look.castShadow; receiveShadow = look.receiveShadow; textureScale = look.textureScale }
                },
            )
        } else partsOf(request.model, fp.meshPart, fp.partIndex).takeIf { it.isNotEmpty() }?.let { parts ->
            val look = request.render
            visual.addComponent(
                RenderComponent(model = `3dModel`(request.model!!.path, parts)).apply {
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
        tracked.remove(piece.root)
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
            if (pool.idle >= POOL_IDLE_TIME) {
                pool.free.forEach(::dropLook)
                iterator.remove()
            }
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

        /**
         * Every mesh part that draws a piece: all parts named [name] (an importer splits a piece with several materials,
         * such as a generated piece's cut faces, into one part per material, PHY-53), else the part at [index].
         */
        fun partsOf(model: `3dModel`?, name: String, index: Int): List<MeshPart> = when {
            model == null -> emptyList()
            name.isNotBlank() -> model.mesh.filter { it.name == name }
            else -> listOfNotNull(model.mesh.getOrNull(index))
        }
    }
}

/** Where runtime pieces' meshes go to the GPU (PHY-29 §6.4.3, REN-72), behind an interface so tests need no GPU. */
interface PieceMeshUploads {
    /** False without a GPU (headless runs, servers): pieces then have no look. */
    val available: Boolean

    /** Uploads [mesh] with [material]; null when this frame's upload budget is spent (try again next step). */
    fun tryUpload(mesh: FractureMesh, material: Material?): MeshPart?

    fun release(part: MeshPart)

    companion object {
        /** The shared `RuntimeMeshPool`, when a device exists. */
        val POOL: PieceMeshUploads = object : PieceMeshUploads {
            override val available: Boolean get() = RhiContext.device != null
            override fun tryUpload(mesh: FractureMesh, material: Material?) =
                RuntimeMeshPool.shared.tryUpload(mesh.positions, mesh.normals, mesh.uvs, mesh.indices, material ?: Material())
            override fun release(part: MeshPart) = RuntimeMeshPool.shared.release(part)
        }
    }
}

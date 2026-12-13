package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.terrain.TerrainChunkData
import com.pafoid.skate.engine.terrain.TerrainRuntime
import org.joml.Vector3f
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import java.util.concurrent.ForkJoinPool

/**
 * One static heightfield body per resident chunk, from the full-resolution samples, so bodies touch exactly the LOD-0
 * surface. Rotation is ignored (terrain is axis-aligned); neighbouring chunks share edge samples, so there is no seam.
 * On a streamed terrain only physics-ring chunks get a body.
 */
class HeightfieldCollider3D(
    private val physics: IPhysics3D,
    private val executor: Executor = ForkJoinPool.commonPool(),
) {
    private class ChunkBody(val chunk: TerrainChunkData, val shape: ColliderShape.Heightfield, val handle: IRigidBodyHandle)

    /** A shape being built for [chunk]; [dropped] once no longer wanted, so a late result is freed. */
    private class Pending(val chunk: TerrainChunkData, val shape: ColliderShape.Heightfield) {
        lateinit var future: CompletableFuture<PreparedShape?>
        @Volatile var dropped = false

        fun drop() {
            dropped = true
            if (future.isDone && !future.isCompletedExceptionally) future.getNow(null)?.discard()
        }
    }

    /** By chunk index (`cz * chunksPerSide + cx`). */
    private val bodies = HashMap<Int, ChunkBody>()
    private val pending = HashMap<Int, Pending>()
    private val origin = Vector3f(Float.NaN)
    private var builtVersion = Long.MIN_VALUE
    private var seenVersion = Long.MIN_VALUE
    private var runtime: TerrainRuntime? = null
    private var publishedPresence: BooleanArray? = null
    private var presenceChanged = false

    val bodyCount: Int get() = bodies.size

    val pendingCount: Int get() = pending.size

    var lastRebuilt = 0
        private set

    var lastRemoved = 0
        private set

    fun hasCollider(index: Int): Boolean = index in bodies

    /**
     * With [waitForStableEdits], a version still changing (a brush stroke) applies only once it holds for one call, so
     * colliders are rebuilt at brush release.
     */
    fun sync(
        terrain: TerrainComponent,
        position: Vector3f,
        waitForStableEdits: Boolean = false,
        async: Boolean = false,
        maxChanges: Int = Int.MAX_VALUE,
        urgent: (Int) -> Boolean = { false },
    ) {
        lastRebuilt = 0
        lastRemoved = 0
        if (!terrain.collider || !terrain.enabled) return clear()
        val runtime = terrain.runtime
        if (this.runtime !== runtime) { clear(); this.runtime = runtime }
        val layout = runtime.layout ?: return clear()
        if (origin != position) move(position)

        val version = runtime.version
        val stable = version == seenVersion
        seenVersion = version
        val changed = version != builtVersion
        if (changed && waitForStableEdits && !stable && bodies.isNotEmpty()) return publishPresence(runtime)
        if (changed) builtVersion = version

        // Request shapes for wanted chunks without an up-to-date body
        val n = layout.chunksPerSide
        for (index in 0 until layout.chunkCount) {
            val chunk = runtime.chunk(index % n, index / n) ?: continue
            if (!runtime.isPhysicsChunk(chunk.cx, chunk.cz)) continue
            val body = bodies[index]
            val queued = pending[index]
            // Unchanged version: a body or build for this very chunk is up to date, so heights are only read when needed
            val heights = if (changed || (body?.chunk !== chunk && queued?.chunk !== chunk)) chunk.colliderHeights() else null
            val current = body != null && body.chunk === chunk && (heights == null || body.shape.matches(chunk, heights))
            if (current) {
                if (heights != null && queued != null) { queued.drop(); pending.remove(index) }
                continue
            }
            if (queued != null && queued.chunk === chunk && (heights == null || queued.shape.matches(chunk, heights))) continue
            queued?.drop()
            pending[index] = request(chunk, heights ?: chunk.colliderHeights(), async)
        }
        // Builds for chunks no longer wanted
        pending.entries.removeIf { (index, p) -> (!wanted(runtime, index, p.chunk)).also { if (it) p.drop() } }

        var budget = maxChanges
        budget = addFinished(budget, urgent, onlyUrgent = true)
        budget = addFinished(budget, urgent, onlyUrgent = false)
        removeUnwanted(runtime, budget)
        publishPresence(runtime)
    }

    private fun wanted(runtime: TerrainRuntime, index: Int, chunk: TerrainChunkData): Boolean {
        val n = runtime.layout?.chunksPerSide ?: return false
        return runtime.chunk(index % n, index / n) === chunk && runtime.isPhysicsChunk(chunk.cx, chunk.cz)
    }

    private fun request(chunk: TerrainChunkData, heights: FloatArray, async: Boolean): Pending {
        val p = Pending(chunk, ColliderShape.Heightfield(chunk.chunkQuads + 1, chunk.spacing, heights))
        p.future = if (async) {
            CompletableFuture.supplyAsync({ if (p.dropped) null else physics.prepareShape(p.shape) }, executor)
                .whenComplete { prepared, _ -> if (p.dropped) prepared?.discard() }
        } else {
            CompletableFuture.completedFuture(physics.prepareShape(p.shape))
        }
        return p
    }

    private fun addFinished(budget: Int, urgent: (Int) -> Boolean, onlyUrgent: Boolean): Int {
        var left = budget
        if (left <= 0 || pending.isEmpty()) return left
        val it = pending.entries.iterator()
        while (it.hasNext() && left > 0) {
            val (index, p) = it.next()
            if (!p.future.isDone || (onlyUrgent && !urgent(index))) continue
            it.remove()
            // A failed build is retried by the next sync (the chunk is still wanted and has no current body)
            val prepared = runCatching { p.future.join() }.getOrNull() ?: continue
            bodies.remove(index)?.let { physics.removeRigidBody(it.handle) }
            val handle = physics.createRigidBody(prepared, 0f).apply {
                friction = TERRAIN_FRICTION
                // Per-contact friction and rolling resistance from the splat under the contact
                usesContactSurfaces = true
                setLocation(corner(p.chunk, origin))
                // Terrain is on the Default layer and accepts every layer: the body's own mask (narrowed by the
                // project's layer matrix) decides. Bullet's default would accept the Default layer only.
                collisionLayer = DEFAULT_LAYER_BIT
                collisionMask = ALL_LAYERS
            }
            bodies[index] = ChunkBody(p.chunk, p.shape, handle)
            presenceChanged = true
            lastRebuilt++
            left--
        }
        return left
    }

    private fun removeUnwanted(runtime: TerrainRuntime, budget: Int) {
        if (budget <= 0) return
        var left = budget
        val it = bodies.entries.iterator()
        while (it.hasNext() && left > 0) {
            val (index, body) = it.next()
            val n = runtime.layout?.chunksPerSide ?: 0
            val resident = n > 0 && index < n * n && runtime.chunk(index % n, index / n) != null
            // A replaced or edited chunk keeps its old body until the new one is added (no gap): only unwanted indices go
            if (resident && runtime.isPhysicsChunk(index % n, index / n)) continue
            physics.removeRigidBody(body.handle)
            it.remove()
            presenceChanged = true
            lastRemoved++
            left--
        }
    }

    /** Writes which chunks have a body into [TerrainRuntime.colliderPresent] (a new array after a rebuild). */
    private fun publishPresence(runtime: TerrainRuntime) {
        val count = runtime.layout?.chunkCount ?: 0
        var present = runtime.colliderPresent
        if (!presenceChanged && present === publishedPresence) return
        if (present.size != count) present = BooleanArray(count)
        present.fill(false)
        for (index in bodies.keys) if (index < count) present[index] = true
        runtime.colliderPresent = present
        publishedPresence = present
        presenceChanged = false
    }

    private fun ColliderShape.Heightfield.matches(chunk: TerrainChunkData, heights: FloatArray): Boolean =
        samplesPerSide == chunk.chunkQuads + 1 && spacing == chunk.spacing && this.heights.contentEquals(heights)

    private fun move(position: Vector3f) {
        origin.set(position)
        bodies.values.forEach { it.handle.setLocation(corner(it.chunk, position)) }
    }

    private fun corner(chunk: TerrainChunkData, position: Vector3f) =
        Vector3f(position.x + chunk.cornerX, position.y, position.z + chunk.cornerZ)

    /** Removes every chunk body (collider turned off, terrain removed, scene unloaded). */
    fun clear() {
        bodies.values.forEach { physics.removeRigidBody(it.handle) }
        bodies.clear()
        pending.values.forEach { it.drop() }
        pending.clear()
        runtime?.let { r -> if (r.colliderPresent.any { it }) r.colliderPresent = BooleanArray(r.colliderPresent.size) }
        runtime = null
        publishedPresence = null
        presenceChanged = false
        builtVersion = Long.MIN_VALUE
        seenVersion = Long.MIN_VALUE
        origin.set(Float.NaN)
    }
}

/** Terrain friction when no surface lookup is set (`IPhysics3D.contactSurfaces`), the same on every backend. */
const val TERRAIN_FRICTION = 0.6f

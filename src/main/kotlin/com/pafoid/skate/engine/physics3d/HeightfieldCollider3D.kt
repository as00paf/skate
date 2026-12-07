package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.terrain.TerrainChunkData
import com.pafoid.skate.engine.terrain.TerrainRuntime
import org.joml.Vector3f
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import java.util.concurrent.ForkJoinPool

/**
 * The physics side of one terrain: one static [ColliderShape.Heightfield] body per resident
 * chunk, built from the chunk's full-resolution samples ([TerrainChunkData.colliderHeights]) so bodies touch exactly
 * the LOD-0 surface. Each body sits at the terrain's world position plus the chunk corner; the terrain's rotation is
 * ignored (terrain is axis-aligned). Neighbouring chunks share their edge samples, so there is no seam.
 *
 * Streamed terrains: only chunks in the physics ring ([TerrainRuntime.isPhysicsChunk]) get a
 * body. With `async`, heights are copied on the calling thread and the backend shape is built on [executor]
 * ([IPhysics3D.prepareShape]); `maxChanges` caps the bodies added or removed per [sync], `urgent` chunks (bodies
 * frozen over them) first. Which chunks have a body is published in [TerrainRuntime.colliderPresent].
 *
 * Not a serialized component: `PhysicsSystem` keeps one per terrain entity and calls [sync]. [TerrainComponent.collider]
 * turns it off.
 */
class HeightfieldCollider3D(
    private val physics: IPhysics3D,
    /** Where `async` shape builds run. */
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

    /** Chunk bodies currently in the world. */
    val bodyCount: Int get() = bodies.size

    /** Shapes still being built. */
    val pendingCount: Int get() = pending.size

    /** Chunks (re)built by the last [sync] (tests, stats). */
    var lastRebuilt = 0
        private set

    /** Chunk bodies removed by the last [sync] (tests, stats). */
    var lastRemoved = 0
        private set

    /** True when chunk [index] has a body in the world. */
    fun hasCollider(index: Int): Boolean = index in bodies

    /**
     * Brings the chunk bodies in line with [terrain] at world [position]. New, replaced and edited chunks (collider
     * heights differ) get a new body, chunks that left the grid or the physics ring lose theirs; every body moves when
     * the terrain moved. With [waitForStableEdits] (edit mode), a version that is still changing (a brush stroke in
     * progress) is applied only once it holds for one call, so colliders are rebuilt at brush release.
     *
     * [async] builds shapes on the executor (results are added on a later call), [maxChanges] caps adds plus removes,
     * and [urgent] chunk indices are added first.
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
                // Per-contact friction and rolling resistance from the splat under the contact (PHY-46)
                usesContactSurfaces = true
                setLocation(corner(p.chunk, origin))
                // Terrain is on the Default layer and accepts every layer: the body's own mask (narrowed by the
                // project's layer matrix, PHY-30) decides. Bullet's default would accept the Default layer only.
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

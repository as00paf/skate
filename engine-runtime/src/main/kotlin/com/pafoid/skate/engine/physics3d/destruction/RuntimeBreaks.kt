package com.pafoid.skate.engine.physics3d.destruction

import com.pafoid.skate.engine.physics3d.fracture.FractureMesh
import com.pafoid.skate.engine.physics3d.fracture.RuntimeFracture
import org.joml.Vector3f
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.floor
import kotlin.math.roundToInt

/** Limits of runtime breaks and re-fracture; the project physics settings will carry them. */
data class DestructionSettings(
    /** A prop's pieces are depth 1, theirs depth 2; a piece at this depth can't break again (it turns to dust). */
    val maxFractureDepth: Int = 2,
    /** A piece smaller than this share of its original prop's volume can't break again. */
    val minRefractureVolumeShare: Float = 0.05f,
    /** Nor one smaller than this, in cubic metres. */
    val minRefractureVolume: Float = 0.001f,
    /** Runtime pieces one original prop and all its pieces may make; later breaks in the family turn to dust. */
    val familyPieceBudget: Int = 48,
    /** Fracture jobs running at once; first breaks go before re-fractures. */
    val maxJobsInFlight: Int = 2,
    /** Fixed steps a break waits for its pieces before it falls back to removal (6 steps ≈ 100 ms). */
    val fallbackSteps: Int = 6,
    /** Fracture results kept, so a row of identical crates broken the same way costs one job. */
    val cacheEntries: Int = 32,
)

object RuntimeBreakMath {
    /** Size of the impact cell, in metres: the impact point is snapped to it, so nearby hits share a result. */
    const val IMPACT_CELL = 0.05f

    /** Below this speed (m/s) a dynamic prop with support under it counts as resting, so it keeps a base. */
    const val REST_SPEED = 0.5f

    /** Support must be within this share of the prop's height below its lowest point. */
    const val SUPPORT_GAP_SHARE = 0.05f

    /** The support face is the band within this share of the extent along the support side. */
    const val SUPPORT_BAND_SHARE = 0.1f

    /** The anchor site is raised by this share of the extent, so its cell covers the support face. */
    const val ANCHOR_RAISE_SHARE = 0.2f

    /** First-break piece count: `clamp(4 + 8 × excess / maxIntegrity, 4, maxPieces)`. */
    fun pieceCount(excessDamage: Float, maxIntegrity: Float, maxPieces: Int): Int {
        val ratio = if (maxIntegrity > 0f && excessDamage.isFinite()) excessDamage.coerceAtLeast(0f) / maxIntegrity else 0f
        return (4f + 8f * ratio).toInt().coerceIn(4, maxOf(4, maxPieces))
    }

    /** Re-fracture piece count: `clamp(2 + 4 × excess / maxIntegrity, 2, 6)`. */
    fun refractureCount(excessDamage: Float, maxIntegrity: Float): Int {
        val ratio = if (maxIntegrity > 0f && excessDamage.isFinite()) excessDamage.coerceAtLeast(0f) / maxIntegrity else 0f
        return (2f + 4f * ratio).toInt().coerceIn(2, 6)
    }

    /** [point] snapped to the centre of its [IMPACT_CELL] cell, in place. */
    fun quantize(point: Vector3f): Vector3f = point.set(snap(point.x), snap(point.y), snap(point.z))

    private fun snap(v: Float): Float = (floor(v / IMPACT_CELL) + 0.5f) * IMPACT_CELL

    /** A re-fracture's seed: from its parent's seed, its piece index and the break index, so it replays. */
    fun refractureSeed(parentSeed: Long, pieceIndex: Int, breakIndex: Int): Long =
        mix(mix(parentSeed xor (pieceIndex.toLong() * GOLDEN)) xor breakIndex.toLong())

    /**
     * The piece count rides in the low 6 bits, so the saved `fractureSeed` alone replays the cut (overkill isn't
     * saved).
     */
    fun packSeed(seed: Long, pieces: Int): Long = (seed and COUNT_MASK.inv()) or (pieces.toLong() and COUNT_MASK)

    fun piecesOf(seed: Long): Int = (seed and COUNT_MASK).toInt()

    private const val COUNT_MASK = 0x3FL

    fun seedStream(guid: String, breakIndex: Int): String = "destruction/$guid/$breakIndex"

    /** The point of the support band farthest from [impact], raised by [ANCHOR_RAISE_SHARE]; null for an empty mesh. */
    fun anchor(positions: FloatArray, impact: Vector3f, support: Vector3f): Vector3f? {
        val n = positions.size / 3
        if (n == 0) return null
        var lo = Float.MAX_VALUE
        var hi = -Float.MAX_VALUE
        for (i in 0 until n) {
            val d = positions[i * 3] * support.x + positions[i * 3 + 1] * support.y + positions[i * 3 + 2] * support.z
            if (d < lo) lo = d
            if (d > hi) hi = d
        }
        val extent = hi - lo
        val band = hi - extent * SUPPORT_BAND_SHARE
        var best = -1
        var bestDistance = -1f
        for (i in 0 until n) {
            val x = positions[i * 3]; val y = positions[i * 3 + 1]; val z = positions[i * 3 + 2]
            if (x * support.x + y * support.y + z * support.z < band) continue
            val dx = x - impact.x; val dy = y - impact.y; val dz = z - impact.z
            val distance = dx * dx + dy * dy + dz * dz
            // Ties go to the lowest index, so the anchor doesn't depend on anything but the mesh
            if (distance > bestDistance) { bestDistance = distance; best = i }
        }
        return Vector3f(positions[best * 3], positions[best * 3 + 1], positions[best * 3 + 2])
            .fma(-extent * ANCHOR_RAISE_SHARE, support)
    }

    /** The triangles of [mesh] that use each material slot, as separate meshes with their own vertices, by slot. */
    fun splitBySlot(mesh: FractureMesh): List<Pair<Int, FractureMesh>> {
        val slots = mesh.materials.distinct().sorted()
        return slots.map { slot ->
            val remap = IntArray(mesh.vertexCount) { -1 }
            val indices = ArrayList<Int>()
            var count = 0
            for (t in 0 until mesh.triangleCount) {
                if (mesh.materials[t] != slot) continue
                for (k in 0 until 3) {
                    val v = mesh.indices[t * 3 + k]
                    if (remap[v] < 0) remap[v] = count++
                    indices += remap[v]
                }
            }
            val positions = FloatArray(count * 3)
            val normals = FloatArray(count * 3)
            val uvs = FloatArray(count * 2)
            for (v in 0 until mesh.vertexCount) {
                val r = remap[v]
                if (r < 0) continue
                for (k in 0 until 3) { positions[r * 3 + k] = mesh.positions[v * 3 + k]; normals[r * 3 + k] = mesh.normals[v * 3 + k] }
                uvs[r * 2] = mesh.uvs[v * 2]; uvs[r * 2 + 1] = mesh.uvs[v * 2 + 1]
            }
            slot to FractureMesh(positions, normals, uvs, indices.toIntArray(), IntArray(indices.size / 3) { slot })
        }
    }

    private const val GOLDEN = -0x61c8864680b583ebL

    private fun mix(value: Long): Long {
        var z = value
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }
}

/** The cache key of a runtime fracture: equal keys give identical pieces. */
data class RuntimeFractureKey(
    val source: String,
    val seed: Long,
    val impactMillimetres: Triple<Int, Int, Int>,
    val pieces: Int,
    val anchorMillimetres: Triple<Int, Int, Int>?,
) {
    /** A stable text form, for pool keys and logs. */
    val id: String get() = "$source|$seed|$impactMillimetres|$pieces|$anchorMillimetres"

    companion object {
        fun of(source: String, seed: Long, impact: Vector3f, pieces: Int, anchor: Vector3f?) =
            RuntimeFractureKey(source, seed, millimetres(impact), pieces, anchor?.let(::millimetres))

        private fun millimetres(p: Vector3f) = Triple((p.x * 1000f).roundToInt(), (p.y * 1000f).roundToInt(), (p.z * 1000f).roundToInt())
    }
}

/**
 * At most [DestructionSettings.maxJobsInFlight] jobs at once, first breaks first, results cached in an LRU. [submit]
 * and [pump] are main-thread calls; the work runs on [executor].
 */
class RuntimeFractureService(
    private val settings: () -> DestructionSettings = { DestructionSettings() },
    private val executor: Executor = SHARED_EXECUTOR,
) {
    class Ticket internal constructor(val key: RuntimeFractureKey, internal val depth: Int, internal val work: () -> RuntimeFracture.Result) {
        internal var future: CompletableFuture<RuntimeFracture.Result>? = null

        /** The result, or null while queued or running. A job that threw reports its message. */
        val outcome: Outcome?
            get() {
                val f = future ?: return null
                if (!f.isDone) return null
                return try {
                    when (val r = f.join()) {
                        is RuntimeFracture.Result.Pieces -> Outcome.Pieces(r)
                        is RuntimeFracture.Result.Rejected -> Outcome.Failed(r.reason.name)
                    }
                } catch (e: Exception) {
                    Outcome.Failed((e.cause ?: e).message ?: (e.cause ?: e).javaClass.simpleName)
                }
            }

        val started: Boolean get() = future != null

        /** Blocks up to [millis] for a started job to finish. */
        fun await(millis: Long) {
            try {
                future?.get(millis, TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
                // a timeout or a failed job: outcome reports it
            }
        }
    }

    sealed interface Outcome {
        class Pieces(val result: RuntimeFracture.Result.Pieces) : Outcome
        class Failed(val reason: String) : Outcome
    }

    private val waiting = ArrayList<Ticket>()
    private val running = ArrayList<Ticket>()
    private val cache = LinkedHashMap<RuntimeFractureKey, RuntimeFracture.Result>(16, 0.75f, true)

    val inFlight: Int get() = running.count { it.future?.isDone == false }

    val queued: Int get() = waiting.size

    /** From the cache when cut before, else queued; [mesh] is read on the worker (it may load a model). */
    fun submit(key: RuntimeFractureKey, depth: Int, mesh: () -> FractureMesh?, request: (FractureMesh) -> RuntimeFracture.Request): Ticket {
        val ticket = Ticket(key, depth) {
            val input = mesh() ?: throw IllegalStateException("mesh unavailable")
            RuntimeFracture.fracture(request(input))
        }
        cache[key]?.let {
            ticket.future = CompletableFuture.completedFuture(it)
            return ticket
        }
        // First breaks before re-fractures; otherwise in order
        val at = waiting.indexOfFirst { it.depth > depth }
        if (at < 0) waiting += ticket else waiting.add(at, ticket)
        pump()
        return ticket
    }

    /** Starts waiting jobs while slots are free and caches finished ones. Call once per fixed step. */
    fun pump() {
        val iterator = running.iterator()
        while (iterator.hasNext()) {
            val ticket = iterator.next()
            val f = ticket.future ?: continue
            if (!f.isDone) continue
            iterator.remove()
            if (!f.isCompletedExceptionally) remember(ticket.key, f.join())
        }
        while (running.size < settings().maxJobsInFlight && waiting.isNotEmpty()) {
            val ticket = waiting.removeAt(0)
            val cached = cache[ticket.key]
            if (cached != null) {
                ticket.future = CompletableFuture.completedFuture(cached)
            } else {
                ticket.future = CompletableFuture.supplyAsync({ ticket.work() }, executor)
                running += ticket
            }
        }
    }

    /** Drops a ticket nobody waits for any more (its prop went away); a running job still finishes and is cached. */
    fun cancel(ticket: Ticket) {
        waiting.remove(ticket)
    }

    private fun remember(key: RuntimeFractureKey, result: RuntimeFracture.Result) {
        cache[key] = result
        val limit = settings().cacheEntries
        val it = cache.keys.iterator()
        while (cache.size > limit && it.hasNext()) { it.next(); it.remove() }
    }

    /** Forgets cached results (a model changed). */
    fun clearCache() = cache.clear()

    companion object {
        /** Two daemon workers, shared by every scene: the job limit. */
        val SHARED_EXECUTOR: Executor by lazy {
            Executors.newFixedThreadPool(2) { r -> Thread(r, "skate-fracture").apply { isDaemon = true } }
        }
    }
}

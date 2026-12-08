package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.render.vegetation.FoliageColliderKind
import com.pafoid.skate.engine.render.vegetation.FoliageKind
import com.pafoid.skate.engine.render.vegetation.FoliageType
import com.pafoid.skate.engine.terrain.ScatterInstance
import com.pafoid.skate.engine.terrain.ScatterPlacer
import com.pafoid.skate.engine.terrain.ScatterRule
import com.pafoid.skate.engine.terrain.TerrainChunkData
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.IdentityHashMap

/**
 * Static colliders for a terrain's scatter items: every item of a rule with
 * `collider = true` and a `model` gets one static box body, placed like the rendered instance
 * (`TerrainScatterRenderer.matrixOf`: on the ground, tilted by `alignToNormal`, turned by its yaw, scaled). Prefab rules
 * are skipped: their entities bring their own colliders.
 *
 * A vegetation rule (`foliageType`, REN-38) with `collider = true` takes its shape from the foliage type's collider
 * (PHY-57), never from `model`: `CAPSULE` is an upright capsule of the type's radius and total height standing on the
 * ground, `FROM_MODEL` the box fitted to its first mesh LOD, and `NONE` or grass nothing. Types come from [foliageOf].
 *
 * The box is fitted once per model ([fitScatterBox]): its bounding box, or for a tree-like model (a canopy much wider
 * than its base) the trunk footprint over the full height, so the character walks under branches and stops at the
 * trunk. Boxes work on every backend, `SimplePhysics3D` included.
 *
 * Driven by `PhysicsSystem` next to [HeightfieldCollider3D]; a chunk's bodies are rebuilt when its `scatter` list or the
 * terrain's rule list is replaced, and all of them when the terrain moves. On a streamed terrain only physics-ring
 * chunks have bodies, and `maxChanges` caps the chunks added or removed per [sync].
 */
class ScatterCollider3D(
    private val physics: IPhysics3D,
    /** Triangles of a rule's model; null when unavailable (that rule then has no colliders). */
    private val meshOf: (String) -> ColliderShape.TriangleMesh? = CollisionMeshes::get,
    /** A vegetation rule's foliage type; null when unavailable (that rule then has no colliders). */
    private val foliageOf: (String) -> FoliageType? = FoliageColliders::get,
) {
    /** A box in the model's own frame. */
    class FittedBox(val center: Vector3f, val halfExtents: Vector3f)

    /** The collider of one rule's items, in the item's frame (scaled by the item). */
    private sealed interface ItemShape {
        val center: Vector3f
        fun scaled(scale: Float): ColliderShape

        class Box(val box: FittedBox) : ItemShape {
            override val center get() = box.center
            override fun scaled(scale: Float) = ColliderShape.Box(Vector3f(box.halfExtents).mul(scale))
        }

        /** Upright along the item's Y, [height] tall in all, its base on the ground. */
        class Capsule(val radius: Float, val height: Float) : ItemShape {
            override val center = Vector3f(0f, height * 0.5f, 0f)
            override fun scaled(scale: Float) = ColliderShape.Capsule(radius * scale, ((height - 2f * radius) * scale).coerceAtLeast(0f), Y_AXIS)
        }
    }

    private class ChunkBodies(val scatter: List<ScatterInstance>, val rules: List<ScatterPlacer.Entry>, val handles: List<IRigidBodyHandle>)

    private val chunks = IdentityHashMap<TerrainChunkData, ChunkBodies>()
    private val shapes = HashMap<String, ItemShape?>()
    private val origin = Vector3f(Float.NaN)

    /** Scatter bodies currently in the world. */
    val bodyCount: Int get() = chunks.values.sumOf { it.handles.size }

    /** Chunks whose bodies the last [sync] rebuilt (tests, stats). */
    var lastRebuilt = 0
        private set

    /**
     * Brings the scatter bodies in line with [terrain] at [position]. A terrain move rebuilds every chunk regardless of
     * [maxChanges]; otherwise at most [maxChanges] chunks are built or removed, the rest on later calls.
     */
    fun sync(terrain: TerrainComponent, position: Vector3f, maxChanges: Int = Int.MAX_VALUE) {
        lastRebuilt = 0
        if (!terrain.collider || !terrain.enabled) return clear()
        val runtime = terrain.runtime
        val rules = runtime.generator?.scatterEntries.orEmpty()
        val moved = origin != position
        if (moved) origin.set(position)
        var budget = maxChanges
        val live = java.util.Collections.newSetFromMap(IdentityHashMap<TerrainChunkData, Boolean>())
        for (chunk in runtime.chunks) {
            if (!runtime.isPhysicsChunk(chunk.cx, chunk.cz)) continue
            live += chunk
            val built = chunks[chunk]
            if (!moved && built != null && built.scatter === chunk.scatter && built.rules === rules) continue
            if (!moved && budget <= 0) continue
            built?.handles?.forEach(physics::removeRigidBody)
            chunks[chunk] = ChunkBodies(chunk.scatter, rules, build(chunk.scatter, rules, position))
            lastRebuilt++
            budget--
        }
        val gone = chunks.keys.filter { it !in live }
        for (chunk in gone) {
            if (budget <= 0) break
            chunks.remove(chunk)!!.handles.forEach(physics::removeRigidBody)
            budget--
        }
    }

    private fun build(items: List<ScatterInstance>, rules: List<ScatterPlacer.Entry>, position: Vector3f): List<IRigidBodyHandle> {
        if (items.isEmpty()) return emptyList()
        val out = ArrayList<IRigidBodyHandle>()
        val rotation = Quaternionf()
        val center = Vector3f()
        for (item in items) {
            val rule = rules.getOrNull(item.rule)?.rule ?: continue
            if (!rule.collider) continue
            val shape = shapeOf(rule) ?: continue
            scatterPlacement(item, rule, rotation)
            rotation.transform(center.set(shape.center).mul(item.scale)).add(position.x + item.x, position.y + item.y, position.z + item.z)
            out += physics.createRigidBody(shape.scaled(item.scale), 0f).apply {
                friction = TERRAIN_FRICTION
                setRotation(rotation)
                // Terrain is on the Default layer and accepts every layer: the body's own mask (narrowed by the
                // project's layer matrix, PHY-30) decides. Bullet's default would accept the Default layer only.
                collisionLayer = DEFAULT_LAYER_BIT
                collisionMask = ALL_LAYERS
                setLocation(center)
            }
        }
        return out
    }

    /** The collider of [rule]'s items, worked out once per model or foliage type; null for none. */
    private fun shapeOf(rule: ScatterRule): ItemShape? {
        if (rule.foliageType.isNotBlank()) {
            return shapes.getOrPut("foliage:${rule.foliageType}") { foliageOf(rule.foliageType)?.let(::foliageShape) }
        }
        if (rule.model.isEmpty()) return null
        return shapes.getOrPut(rule.model) { meshOf(rule.model)?.let(::fitScatterBox)?.let { ItemShape.Box(it) } }
    }

    private fun foliageShape(type: FoliageType): ItemShape? {
        if (type.kind == FoliageKind.GRASS) return null
        val c = type.collider
        return when (c.kind) {
            FoliageColliderKind.NONE -> null
            FoliageColliderKind.CAPSULE ->
                if (c.radius.isFinite() && c.radius > 0f && c.height.isFinite() && c.height > 0f) ItemShape.Capsule(c.radius, maxOf(c.height, 2f * c.radius)) else null
            FoliageColliderKind.FROM_MODEL -> type.effectiveLods().firstOrNull()?.let { meshOf(it.model) }?.let(::fitScatterBox)?.let { ItemShape.Box(it) }
        }
    }

    /** Removes every scatter body (collider off, terrain removed, scene unloaded). */
    fun clear() {
        chunks.values.forEach { it.handles.forEach(physics::removeRigidBody) }
        chunks.clear()
        origin.set(Float.NaN)
    }

    /** Forgets fitted shapes so models and foliage types are read again (e.g. after a file changed). */
    fun invalidateModels() {
        shapes.clear()
        chunks.values.forEach { it.handles.forEach(physics::removeRigidBody) }
        chunks.clear()
    }
}

/** Vertices this low (fraction of the model height) form the base footprint. */
private const val BASE_FRACTION = 0.25f
/** A full footprint this many times the base area marks a canopy: only the trunk collides. */
private const val CANOPY_RATIO = 4f

/**
 * Rotation of a scattered item, as `TerrainScatterRenderer.matrixOf`: tilted towards the ground normal by
 * `alignToNormal`, then turned by the item's yaw.
 */
internal fun scatterPlacement(item: ScatterInstance, rule: ScatterRule, out: Quaternionf): Quaternionf {
    val normal = Vector3f(item.nx, item.ny, item.nz)
    return out.identity().rotationTo(WORLD_UP, normal).nlerp(Quaternionf(), 1f - rule.alignToNormal.coerceIn(0f, 1f))
        .rotateY(item.yaw)
}

/** The collision box of a model, see the class notes; null for a model without vertices. */
internal fun fitScatterBox(mesh: ColliderShape.TriangleMesh): ScatterCollider3D.FittedBox? {
    val vertices = mesh.vertices
    if (vertices.isEmpty()) return null
    val min = Vector3f(Float.MAX_VALUE)
    val max = Vector3f(-Float.MAX_VALUE)
    vertices.forEach { min.min(it); max.max(it) }
    val baseTop = min.y + (max.y - min.y) * BASE_FRACTION
    var bx0 = Float.MAX_VALUE; var bx1 = -Float.MAX_VALUE
    var bz0 = Float.MAX_VALUE; var bz1 = -Float.MAX_VALUE
    vertices.forEach {
        if (it.y <= baseTop) {
            bx0 = minOf(bx0, it.x); bx1 = maxOf(bx1, it.x)
            bz0 = minOf(bz0, it.z); bz1 = maxOf(bz1, it.z)
        }
    }
    val fullArea = (max.x - min.x) * (max.z - min.z)
    val baseArea = (bx1 - bx0) * (bz1 - bz0)
    if (baseArea > 0f && fullArea > CANOPY_RATIO * baseArea) {
        min.x = bx0; max.x = bx1; min.z = bz0; max.z = bz1
    }
    val half = Vector3f(max).sub(min).mul(0.5f).max(Vector3f(MIN_HALF_EXTENT))
    return ScatterCollider3D.FittedBox(Vector3f(min).add(max).mul(0.5f), half)
}

private const val MIN_HALF_EXTENT = 0.02f

/** [ColliderShape.Capsule]'s axis index for Y. */
private const val Y_AXIS = 1

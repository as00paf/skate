package com.pafoid.skate.engine.gameplay.navigation

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * A world of axis-aligned boxes and ramps that answers the queries a bake makes: vertical rays down (`raycastAll`) and
 * vertical capsule overlaps. Every solid has its own object; [dynamic] ones are not static for the bake.
 */
class FakeNavWorld : ScenePhysicsQueries {

    sealed class Solid(val go: GameObject) {
        /** Top surface height at ([x], [z]) and its normal, or null outside the footprint. */
        abstract fun top(x: Float, z: Float): Pair<Float, Vector3f>?
        abstract fun overlaps(x: Float, z: Float, radius: Float, low: Float, high: Float): Boolean
    }

    class Box(go: GameObject, val min: Vector3f, val max: Vector3f) : Solid(go) {
        override fun top(x: Float, z: Float) = if (x in min.x..max.x && z in min.z..max.z) max.y to Vector3f(0f, 1f, 0f) else null
        override fun overlaps(x: Float, z: Float, radius: Float, low: Float, high: Float): Boolean {
            val dx = max(max(min.x - x, x - max.x), 0f)
            val dz = max(max(min.z - z, z - max.z), 0f)
            return dx * dx + dz * dz < radius * radius && low < max.y && high > min.y
        }
    }

    /** A wedge over [x0]..[x1] × [z0]..[z1] whose top rises from [y0] at z0 to [y1] at z1, solid down to [y0]. */
    class Ramp(go: GameObject, val x0: Float, val x1: Float, val z0: Float, val z1: Float, val y0: Float, val y1: Float) : Solid(go) {
        private fun height(z: Float) = y0 + (z.coerceIn(z0, z1) - z0) / (z1 - z0) * (y1 - y0)
        private val normal = Vector3f(0f, z1 - z0, -(y1 - y0)).normalize()
        override fun top(x: Float, z: Float) = if (x in x0..x1 && z in z0..z1) height(z) to Vector3f(normal) else null
        override fun overlaps(x: Float, z: Float, radius: Float, low: Float, high: Float): Boolean {
            if (x < x0 - radius || x > x1 + radius || z < z0 - radius || z > z1 + radius) return false
            return low < height(z + radius) && high > y0
        }
    }

    val solids = ArrayList<Solid>()
    val dynamic = HashSet<GameObject>()
    var raysCast = 0

    val isStatic: (GameObject?) -> Boolean = { it != null && it !in dynamic }

    fun box(minX: Float, minY: Float, minZ: Float, maxX: Float, maxY: Float, maxZ: Float, name: String = "Box") =
        Box(GameObject(name), Vector3f(minX, minY, minZ), Vector3f(maxX, maxY, maxZ)).also { solids += it }

    fun ramp(x0: Float, x1: Float, z0: Float, z1: Float, y0: Float, y1: Float) = Ramp(GameObject("Ramp"), x0, x1, z0, z1, y0, y1).also { solids += it }

    /** A 0.2 m thick floor slab with its top at y 0 over [-half, half] on X and Z. */
    fun floor(half: Float) = box(-half, -0.2f, -half, half, 0f, half, "Floor")

    override fun raycastAll(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): List<PhysicsHit> {
        require(from.x == to.x && from.z == to.z && from.y > to.y) { "the fake answers vertical rays down only" }
        raysCast++
        return solids.mapNotNull { s ->
            val (y, n) = s.top(from.x, from.z) ?: return@mapNotNull null
            if (y > from.y || y < to.y) null else PhysicsHit(s.go, Vector3f(from.x, y, from.z), n, (from.y - y) / (from.y - to.y))
        }.sortedBy { it.fraction }
    }

    override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?) = raycastAll(from, to, layerMask, excludeBody).firstOrNull()

    override fun shapeCast(shape: ColliderShape, from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): PhysicsHit? = null

    override fun overlap(shape: ColliderShape, position: Vector3f, rotation: Quaternionf, layerMask: Int, excludeBody: IPhysicsBody3D?): List<GameObject> {
        val capsule = shape as ColliderShape.Capsule
        require(capsule.axis == 1) { "vertical capsules only" }
        val half = capsule.height / 2f + capsule.radius
        return solids.filter { it.overlaps(position.x, position.z, capsule.radius, position.y - half, position.y + half) }.map { it.go }
    }
}

fun settings(half: Float, cell: Float = 0.25f, radius: Float = 0.35f, top: Float = 4f) =
    NavBakeSettings(Vector3f(-half, -1f, -half), Vector3f(half, top, half), cellSize = cell, agentRadius = radius)

/** True when every leg of [path] can be walked straight on [grid]. */
fun walkable(grid: NavGrid, path: NavPath) = path.points.zipWithNext().all { (a, b) -> grid.raycast(a, b) }

fun dist2d(a: Vector3f, b: Vector3f) = sqrt((a.x - b.x) * (a.x - b.x) + (a.z - b.z) * (a.z - b.z))

fun near(a: Float, b: Float, eps: Float) = abs(a - b) <= eps

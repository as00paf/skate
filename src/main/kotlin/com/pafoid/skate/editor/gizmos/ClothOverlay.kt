package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ClothComponent
import com.pafoid.skate.engine.ecs.systems.APPEARANCE_PREFIX
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.cloth.ClothSolver
import com.pafoid.skate.engine.physics3d.cloth.ClothTopology
import org.joml.Vector3f
import java.util.WeakHashMap

class ClothOverlay(private val line: (Vector3f, Vector3f, Vector3f) -> Unit) {
    private val threads = WeakHashMap<ClothTopology, IntArray>()

    fun draw(selected: List<GameObject>, solverOf: (ClothComponent) -> ClothSolver?, view: EditorVisuals.ViewBasis) {
        selected.flatMap(::clothsOf).forEach { cloth -> solverOf(cloth)?.let { draw(cloth.positions, it, view) } }
    }

    private fun draw(positions: FloatArray, solver: ClothSolver, view: EditorVisuals.ViewBasis) {
        val topology = solver.topology
        if (positions.size < topology.particleCount * 3) return
        val points = pointsOf(positions, topology.particleCount)
        threads.getOrPut(topology) { threadsOf(topology) }.toList().chunked(2) { (a, b) ->
            line(points[a], points[b], THREAD_COLOR)
        }
        cut(points, topology)
        val size = points.maxOf { a -> points.maxOf(a::distance) }
        points.forEachIndexed { i, point ->
            mark(point, size * MARK_SIZE, if (topology.pinned[i]) PINNED_COLOR else FREE_COLOR, view)
            val reach = topology.maxDistance[i]
            if (!topology.pinned[i] && reach > 0f && reach < size * MAX_REACH) {
                val center = solver.target(i, Vector3f())
                draw(EditorVisuals.circle(center, view.right, view.up, reach, SEGMENTS), REACH_COLOR)
            }
        }
        capsules(solver)
    }

    private fun cut(points: List<Vector3f>, topology: ClothTopology) {
        val pinned = points.filterIndexed { i, _ -> topology.pinned[i] }
        pinned.zipWithNext { a, b -> line(a, b, PINNED_COLOR) }
        if (topology.around != null && pinned.size > 2) line(pinned.last(), pinned.first(), PINNED_COLOR)
    }

    private fun mark(at: Vector3f, size: Float, color: Vector3f, view: EditorVisuals.ViewBasis) {
        val right = Vector3f(view.right).mul(size)
        val up = Vector3f(view.up).mul(size)
        val corners = listOf(right, up, Vector3f(right).negate(), Vector3f(up).negate()).map { it.add(at) }
        corners.indices.forEach { line(corners[it], corners[(it + 1) % corners.size], color) }
    }

    private fun capsules(solver: ClothSolver) {
        val from = Vector3f()
        val to = Vector3f()
        for (c in 0 until solver.capsules.count) {
            val radius = solver.capsules.get(c, from, to)
            draw(capsule(from, to, radius), BODY_COLOR)
        }
    }

    private fun draw(segments: List<EditorVisuals.Segment>, color: Vector3f) =
        segments.forEach { line(it.a, it.b, color) }

    companion object {
        val PINNED_COLOR = Vector3f(1f, 0.55f, 0.1f)
        val FREE_COLOR = Vector3f(0.2f, 0.9f, 1f)
        val THREAD_COLOR = Vector3f(0.85f, 0.85f, 0.9f)
        val REACH_COLOR = Vector3f(0.35f, 0.6f, 0.4f)
        val BODY_COLOR = Vector3f(0.8f, 0.35f, 0.9f)
        private const val MAX_REACH = 0.25f
        private const val MARK_SIZE = 0.012f
        private const val SEGMENTS = 16
        private const val SIDES = 4

        fun clothsOf(go: GameObject): List<ClothComponent> =
            (listOf(go) + go.children.filter { it.name.startsWith(APPEARANCE_PREFIX) })
                .mapNotNull { it.getComponent<ClothComponent>() }

        private fun pointsOf(positions: FloatArray, count: Int) =
            List(count) { Vector3f(positions[it * 3], positions[it * 3 + 1], positions[it * 3 + 2]) }

        fun threadsOf(topology: ClothTopology): IntArray = topology.triangles.toList().chunked(3)
            .flatMap { (a, b, c) -> listOf(a to b, b to c, c to a) }
            .map { (a, b) -> minOf(a, b) to maxOf(a, b) }
            .distinct()
            .flatMap { it.toList() }
            .toIntArray()

        fun capsule(from: Vector3f, to: Vector3f, radius: Float): List<EditorVisuals.Segment> {
            val axis = Vector3f(to).sub(from)
            if (axis.length() < MIN_LENGTH) return EditorVisuals.rangeSphere(from, radius, SEGMENTS)
            val (u, v) = EditorVisuals.basis(axis.normalize())
            val sides = (0 until SIDES).map { k ->
                val angle = Math.PI / 2 * k
                val offset = Vector3f(u).mul((Math.cos(angle) * radius).toFloat())
                    .add(Vector3f(v).mul((Math.sin(angle) * radius).toFloat()))
                EditorVisuals.Segment(Vector3f(from).add(offset), Vector3f(to).add(offset))
            }
            return sides + EditorVisuals.rangeSphere(from, radius, SEGMENTS) +
                EditorVisuals.rangeSphere(to, radius, SEGMENTS)
        }

        private const val MIN_LENGTH = 1e-4f
    }
}

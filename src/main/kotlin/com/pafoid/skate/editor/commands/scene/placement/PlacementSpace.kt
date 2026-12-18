package com.pafoid.skate.editor.commands.scene.placement

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Collider3D
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ColliderShape
import org.joml.Matrix4f
import org.joml.Vector3f

/** World-space helpers shared by the placement commands (Drop to surface, Align along path). */
object PlacementSpace {
    private val transforms = TransformSystem()

    /** [go]'s world matrix, its ancestors brought up to date first. Identity for an object with no [Transform]. */
    fun world(go: GameObject): Matrix4f {
        val chain = (listOf(go) + go.ancestors()).asReversed()
        chain.forEach { node -> node.getComponent<Transform>()?.let(transforms::updateTransform) }
        return go.getComponent<Transform>()?.worldMatrix?.let(::Matrix4f) ?: Matrix4f()
    }

    /** The world matrix of [go]'s parent: identity at the scene root. */
    fun parentWorld(go: GameObject): Matrix4f =
        go.parent?.takeIf { it.getComponent<Transform>() != null }?.let(::world) ?: Matrix4f()

    fun worldPosition(go: GameObject): Vector3f = world(go).getTranslation(Vector3f())

    /** The local translation that puts [go]'s pivot at the world point [world]. */
    fun localFor(go: GameObject, world: Vector3f): Vector3f =
        parentWorld(go).invert().transformPosition(Vector3f(world))

    /** [worldDirection] in the space of [go]'s parent. */
    fun localDirection(go: GameObject, worldDirection: Vector3f): Vector3f =
        parentWorld(go).invert().transformDirection(Vector3f(worldDirection))

    /**
     * The lowest and highest world Y of [go]'s geometry: the vertices of its renderables and the corners of its box
     * colliders, children included (hidden and disabled ones skipped). Null when it has none.
     */
    fun verticalExtent(go: GameObject): ClosedFloatingPointRange<Float>? {
        val range = YRange()
        fun walk(node: GameObject) {
            if (!node.isEnabled || !node.isVisible) return
            val m = world(node)
            node.getComponent<RenderComponent>()?.takeIf { it.enabled }?.model?.mesh?.forEach { part ->
                val v = part.vertices
                for (i in 0 until v.size / 3) range.take(m, v[i * 3], v[i * 3 + 1], v[i * 3 + 2])
            }
            boxes(node).forEach { (min, max) -> range.takeBox(m, min, max) }
            node.children.forEach(::walk)
        }
        walk(go)
        return range.result()
    }

    /** The lowest and highest world Y of the points it is given. */
    private class YRange {
        private var lo = Float.MAX_VALUE
        private var hi = -Float.MAX_VALUE
        private val p = Vector3f()

        fun take(m: Matrix4f, x: Float, y: Float, z: Float) {
            m.transformPosition(x, y, z, p)
            lo = minOf(lo, p.y)
            hi = maxOf(hi, p.y)
        }

        /** The 8 corners of the box [min]..[max]. */
        fun takeBox(m: Matrix4f, min: Vector3f, max: Vector3f) {
            for (c in 0 until 8) {
                val x = if (c and 1 == 0) min.x else max.x
                val y = if (c and 2 == 0) min.y else max.y
                val z = if (c and 4 == 0) min.z else max.z
                take(m, x, y, z)
            }
        }

        fun result(): ClosedFloatingPointRange<Float>? = if (lo <= hi) lo..hi else null
    }

    /** [go]'s box colliders as local min/max corners (offset applied). */
    internal fun boxes(go: GameObject): List<Pair<Vector3f, Vector3f>> =
        go.components.filterIsInstance<Collider3D>().mapNotNull { collider ->
            (runCatching { collider.toShapeOrNull() }.getOrNull() as? ColliderShape.Box)?.let { box ->
                Vector3f(collider.offset).sub(box.halfExtents) to Vector3f(collider.offset).add(box.halfExtents)
            }
        }
}

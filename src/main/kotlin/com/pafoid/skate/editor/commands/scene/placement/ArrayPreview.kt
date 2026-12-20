package com.pafoid.skate.editor.commands.scene.placement

import com.pafoid.skate.editor.commands.scene.ArrayStep
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.toRadiansF
import org.joml.Matrix4f
import org.joml.Vector3f
import java.util.IdentityHashMap

/** A box outline of one array copy: the local box ([center], [half]) placed by [world]. */
class ArrayOutline(val world: Matrix4f, val center: Vector3f, val half: Vector3f) {
    fun corners(): List<Vector3f> = List(8) { i ->
        val local = Vector3f(
            center.x + if (i and 1 == 0) -half.x else half.x,
            center.y + if (i and 2 == 0) -half.y else half.y,
            center.z + if (i and 4 == 0) -half.z else half.z,
        )
        world.transformPosition(local)
    }
}

/** Where the copies of an Array would land, without creating them. */
class ArrayPreview {
    private val boxes = IdentityHashMap<Any, Pair<Vector3f, Vector3f>>()

    fun outlines(originals: List<GameObject>, step: ArrayStep, limit: Int = MAX_OUTLINES): List<ArrayOutline> {
        val result = ArrayList<ArrayOutline>()
        val tops = originals.filter { o ->
            o.ancestors().none { it in originals } && o.getComponent<Transform>() != null
        }
        val count = step.count.coerceIn(0, ArrayStep.MAX_COUNT)
        for (original in tops) {
            val transform = original.getComponent<Transform>()!!
            val parent = PlacementSpace.parentWorld(original)
            val (center, half) = localBox(original)
            for (i in 1..count) {
                if (result.size >= limit) return result
                val local = step.transformOf(transform, i)
                val world = parent.mul(localMatrix(local), Matrix4f())
                result += ArrayOutline(world, center, half)
            }
        }
        return result
    }

    private fun localBox(go: GameObject): Pair<Vector3f, Vector3f> {
        val model = go.getComponent<RenderComponent>()?.model ?: return Vector3f() to Vector3f(0.5f)
        return boxes.getOrPut(model) {
            val lo = Vector3f(Float.MAX_VALUE)
            val hi = Vector3f(-Float.MAX_VALUE)
            for (mesh in model.mesh) {
                val v = mesh.vertices
                for (i in 0 until v.size / 3) {
                    lo.min(Vector3f(v[i * 3], v[i * 3 + 1], v[i * 3 + 2]))
                    hi.max(Vector3f(v[i * 3], v[i * 3 + 1], v[i * 3 + 2]))
                }
            }
            if (lo.x > hi.x) {
                Vector3f() to Vector3f(0.5f)
            } else {
                Vector3f(lo).add(hi).mul(0.5f) to Vector3f(hi).sub(lo).mul(0.5f)
            }
        }
    }

    private fun localMatrix(t: Transform): Matrix4f = Matrix4f()
        .translate(t.translation)
        .rotate(t.rotation.x.toRadiansF(), 1f, 0f, 0f)
        .rotate(t.rotation.y.toRadiansF(), 0f, 1f, 0f)
        .rotate(t.rotation.z.toRadiansF(), 0f, 0f, 1f)
        .scale(t.scale)

    companion object {
        /** Past this many outlines the preview stops, so a huge count does not stall the frame. */
        const val MAX_OUTLINES = 200
    }
}

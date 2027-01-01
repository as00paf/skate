package com.pafoid.skate.templates

import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f

class CharacterSkin(path: String) {
    enum class Part { HAND, FOREARM, FOOT, SHIN, BODY }

    private class Vertex(val rest: Vector3f, val joints: List<Pair<Int, Float>>, val part: Part)

    private val model = AssimpLoader(mockk(relaxed = true), RepoSkaterAssets.keepingVao()).loadModel(path)
    private val bones = requireNotNull(model.skeleton).getAllBones()
    private val parts = HashMap<Int, Part>().also { out ->
        fun walk(bone: Bone, above: Part) {
            val own = PARTS[HumanoidBone.fromName(bone.name)] ?: above
            out[bone.index] = own
            bone.children.forEach { walk(it, own) }
        }
        walk(requireNotNull(model.skeleton).rootBone, Part.BODY)
    }

    private val vertices = model.mesh.flatMap { mesh ->
        (0 until mesh.vertices.size / 3).map { v ->
            val slots = (4 * v until 4 * v + 4).filter { mesh.weights[it] > 0f }
            val most = slots.maxByOrNull { mesh.weights[it] }?.let { mesh.joints[it] }
            Vertex(
                Vector3f(mesh.vertices[3 * v], mesh.vertices[3 * v + 1], mesh.vertices[3 * v + 2]),
                slots.map { mesh.joints[it] to mesh.weights[it] },
                parts[most] ?: Part.BODY,
            )
        }
    }

    fun deepest(runner: GameObject, depth: (Vector3f) -> Float): Map<Part, Float> {
        val pose = runner.requireComponent<SkeletonComponent>().pose
        val world = runner.requireComponent<Transform>().worldMatrix
        val palette = arrayOfNulls<Matrix4f>(bones.maxOf { it.index } + 1)
        for (bone in bones) {
            val shown = pose.skeleton.getBoneByName(bone.name) ?: continue
            palette[bone.index] = Matrix4f(world).mul(pose.globalTransforms[shown.index]).mul(bone.inverseBindMatrix)
        }
        val at = Vector3f()
        val p = Vector3f()
        val out = HashMap<Part, Float>()
        for (vertex in vertices) {
            p.zero()
            for ((bone, weight) in vertex.joints) {
                p.fma(weight, requireNotNull(palette[bone]).transformPosition(vertex.rest, at))
            }
            out.merge(vertex.part, depth(p), ::maxOf)
        }
        return out
    }

    private companion object {
        val PARTS = mapOf(
            HumanoidBone.LEFT_HAND to Part.HAND, HumanoidBone.RIGHT_HAND to Part.HAND,
            HumanoidBone.LEFT_LOWER_ARM to Part.FOREARM, HumanoidBone.RIGHT_LOWER_ARM to Part.FOREARM,
            HumanoidBone.LEFT_LOWER_LEG to Part.SHIN, HumanoidBone.RIGHT_LOWER_LEG to Part.SHIN,
            HumanoidBone.LEFT_FOOT to Part.FOOT, HumanoidBone.RIGHT_FOOT to Part.FOOT,
        )
    }
}

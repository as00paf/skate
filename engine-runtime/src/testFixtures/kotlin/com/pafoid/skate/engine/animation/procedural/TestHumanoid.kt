package com.pafoid.skate.engine.animation.procedural

import com.pafoid.skate.engine.animation.graph.Pose
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix4f
import org.joml.Vector3f

/** Mixamo-style T-pose in meters, facing +Z with its left side at +X. Leg length 0.9 m. */
object TestHumanoid {
    fun skeleton(): Skeleton {
        var next = 0
        fun bone(name: String, x: Float, y: Float, z: Float, vararg children: Bone) =
            Bone(next++, "mixamorig:$name", Matrix4f().translation(x, y, z)).also { b -> children.forEach { b.addChild(it) } }

        fun arm(side: String, s: Float) = bone("${side}Shoulder", 0.05f * s, 0.1f, 0f,
            bone("${side}Arm", 0.1f * s, 0f, 0f, bone("${side}ForeArm", 0.25f * s, 0f, 0f, bone("${side}Hand", 0.25f * s, 0f, 0f))))

        fun leg(side: String, s: Float) = bone("${side}UpLeg", 0.1f * s, -0.05f, 0f,
            bone("${side}Leg", 0f, -0.45f, 0f, bone("${side}Foot", 0f, -0.45f, 0f, bone("${side}ToeBase", 0f, -0.05f, 0.12f))))

        val root = bone("Hips", 0f, 1f, 0f,
            bone("Spine", 0f, 0.1f, 0f, bone("Spine1", 0f, 0.12f, 0f,
                bone("Spine2", 0f, 0.12f, 0f, bone("Neck", 0f, 0.15f, 0f, bone("Head", 0f, 0.1f, 0f)), arm("Left", 1f), arm("Right", -1f)))),
            leg("Left", 1f), leg("Right", -1f))
        return Skeleton(root, next)
    }

    fun positions(skeleton: Skeleton, pose: Pose): Map<String, Vector3f> {
        val out = mutableMapOf<String, Vector3f>()
        fun walk(bone: Bone, parent: Matrix4f) {
            val g = Matrix4f(parent).mul(pose.toMatrix(bone.index, Matrix4f()))
            out[bone.name.removePrefix("mixamorig:")] = g.getTranslation(Vector3f())
            bone.children.forEach { walk(it, g) }
        }
        walk(skeleton.rootBone, Matrix4f())
        return out
    }
}

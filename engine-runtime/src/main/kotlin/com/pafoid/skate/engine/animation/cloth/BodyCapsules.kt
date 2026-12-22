package com.pafoid.skate.engine.animation.cloth

import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.cloth.ClothCapsules
import com.pafoid.skate.engine.physics3d.ragdoll.RagdollLayout
import com.pafoid.skate.engine.physics3d.ragdoll.RagdollProfile
import com.pafoid.skate.engine.physics3d.ragdoll.boneFinder
import org.joml.Matrix4f
import org.joml.Vector3f

/**
 * The capsules a ragdoll of [wearer] has on [colliderBones], carried by the wearer's final pose. Bones without a
 * ragdoll body get none. Radii are in world space at the scale of [world].
 */
internal class BodyCapsules(private val wearer: SkeletonComponent, colliderBones: List<String>, world: Matrix4f) {
    private class Capsule(val joint: Int, val near: Vector3f, val far: Vector3f, val radius: Float)

    private val capsules: Array<Capsule>
    private val near = Vector3f()
    private val far = Vector3f()

    init {
        val skeleton = wearer.pose.skeleton
        val find = boneFinder(skeleton)
        val bones = colliderBones.mapNotNullTo(HashSet()) { find(it) }
        val profile = wearer.gameObject?.getComponent<RagdollComponent>()?.profile ?: RagdollProfile()
        val placed = world.takeIf { it.determinantAffine() != 0f } ?: Matrix4f()
        val toModel = placed.invertAffine(Matrix4f())
        capsules = RagdollLayout.of(skeleton, profile, placed).capsules.filter { it.bone in bones }.map {
            Capsule(
                joint = it.bone.index,
                near = toModel.transformPosition(it.capCenter(far = false, Vector3f())),
                far = toModel.transformPosition(it.capCenter(far = true, Vector3f())),
                radius = it.radius,
            )
        }.toTypedArray()
    }

    fun pose(world: Matrix4f, out: ClothCapsules) {
        out.resize(capsules.size)
        for (c in capsules.indices) {
            val capsule = capsules[c]
            val bone = wearer.matrixPalette[capsule.joint]
            world.transformPosition(bone.transformPosition(capsule.near, near))
            world.transformPosition(bone.transformPosition(capsule.far, far))
            out.set(c, near, far, capsule.radius)
        }
    }
}

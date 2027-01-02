package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RagdollState
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f

/** Has no bones in the world now. */
internal val RagdollComponent.sleeps: Boolean get() = bonesOnlyWhenLimp && state == RagdollState.ANIMATED

/** The physics takes the bones over, a step further on than they were drawn. */
internal fun RagdollComponent.goLimp(fixedDt: Float) {
    val thrown = launch.also { launch = null }
    boneBodies.values.forEach { bone ->
        if (bone.isKinematic) {
            bone.isKinematic = false
            bone.collisionMask = bone.collisionMask and ignoredLayers.inv()
        }
        thrown?.let {
            val place = bone.getLocation(Vector3f())
            val velocity = it.at(place)
            bone.setLocation(place.fma(fixedDt, velocity))
            bone.linearVelocity = velocity
            bone.angularVelocity = Vector3f(it.spin)
        }
    }
}

/** Where the animation has them now. */
internal fun RagdollComponent.placeBones(pose: SkeletonPose, rootMatrix: Matrix4f) {
    val world = Matrix4f()
    for ((name, body) in boneBodies) {
        val global = pose.skeleton.getBoneByName(name)?.index?.let(pose.globalTransforms::getOrNull) ?: continue
        rootMatrix.mul(global, world)
        val turn = world.getUnnormalizedRotation(Quaternionf()).normalize()
        val placed = Matrix4f().translationRotate(world.getTranslation(Vector3f()), turn)
        bodyOffsets[name]?.let(placed::mul)
        body.setLocation(placed.getTranslation(Vector3f()))
        body.setRotation(placed.getUnnormalizedRotation(Quaternionf()).normalize())
    }
}

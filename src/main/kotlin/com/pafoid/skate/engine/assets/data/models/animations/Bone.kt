package com.pafoid.skate.engine.assets.data.models.animations

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Matrix4f

/**
 * A skeleton joint. Scene files keep only its definition (bind pose, inverse bind matrix, children); the animated
 * [localTransform] and [worldTransform] are runtime state (ANI-35) and start at the bind pose on load.
 */
@Serializable
class Bone(
    val index: Int,
    val name: String,
    /** Current (animated) local transform; starts at [bindLocalTransform]. Not saved. */
    @Transient @Contextual val localTransform: Matrix4f = Matrix4f()
) {
    val children = mutableListOf<Bone>()

    // Original Bind Pose Local Transform (Model's Skeleton)
    @Contextual
    val bindLocalTransform = Matrix4f(localTransform)

    init {
        // On load [localTransform] is not read from the file: start it at the saved bind pose.
        localTransform.set(bindLocalTransform)
    }

    // The matrix that goes from Model Space to Bone Local Space in Bind Pose
    @Contextual
    val inverseBindMatrix = Matrix4f()

    // The matrix that goes from Bone Local Space to Model Space in current pose. Not saved.
    @Transient
    val worldTransform = Matrix4f()

    fun addChild(child: Bone) {
        children.add(child)
    }

    fun calculateWorldTransforms(parentTransform: Matrix4f) {
        parentTransform.mul(localTransform, worldTransform)
        for (child in children) {
            child.calculateWorldTransforms(worldTransform)
        }
    }

    fun copy(): Bone {
        val copy = Bone(index, name, Matrix4f(localTransform))
        copy.bindLocalTransform.set(bindLocalTransform)
        copy.inverseBindMatrix.set(inverseBindMatrix)
        for (child in children) {
            copy.addChild(child.copy())
        }
        return copy
    }
}

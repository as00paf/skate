package com.pafoid.skate.engine.assets.data.models.animations

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Matrix4f

/** Scene files keep only the definition; [localTransform] and [worldTransform] are runtime state, starting at the bind pose. */
@Serializable
class Bone(
    val index: Int,
    val name: String,
    @Transient @Contextual val localTransform: Matrix4f = Matrix4f()
) {
    val children = mutableListOf<Bone>()

    @Contextual
    val bindLocalTransform = Matrix4f(localTransform)

    init {
        // On load [localTransform] is not read from the file: start it at the saved bind pose.
        localTransform.set(bindLocalTransform)
    }

    // Model space to bone local space, in bind pose.
    @Contextual
    val inverseBindMatrix = Matrix4f()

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

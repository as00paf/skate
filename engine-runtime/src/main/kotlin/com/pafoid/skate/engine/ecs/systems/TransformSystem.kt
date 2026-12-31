package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.EcsChanges
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.joml.Matrix4f

class TransformSystem : System() {
    override val runsInEditMode: Boolean get() = true

    override val phase = SystemPhase.LATE_UPDATE
    override val runsWhilePaused get() = true

    private val transforms = query(Transform::class, includeDisabled = true)

    override fun start() {
        update(0f)
    }

    override fun update(dt: Float) {
        transforms.forEach { go ->
            go.getComponent<Transform>()?.let { updateTransform(it) }
        }
    }

    fun updateTransform(transform: Transform) {
        updateLocalMatrix(transform)
        val parentTransform = parentTransformOf(transform)
        if (parentTransform != null) {
            parentTransform.worldMatrix.mul(transform.localMatrix, transform.worldMatrix)
        } else {
            transform.worldMatrix.set(transform.localMatrix)
        }
    }

    /**
     * The first [Transform] of the owner's parent, as `parent.getComponent<Transform>()` returns it, cached on
     * [transform]. The cache is reused only while the parent object and [EcsChanges.version] match, so reparenting,
     * removing or replacing the parent's Transform forces a new lookup.
     */
    internal fun parentTransformOf(transform: Transform): Transform? {
        val parent = transform.gameObject?.parent
        val cached = transform.cachedParentTransform
        if (cached != null &&
            parent === transform.cachedParentObject &&
            transform.cachedParentVersion == EcsChanges.version
        ) {
            return cached
        }
        val found = parent?.getComponent<Transform>()
        transform.cachedParentObject = parent
        transform.cachedParentTransform = found
        transform.cachedParentVersion = EcsChanges.version
        return found
    }

    private fun updateLocalMatrix(transform: Transform): Matrix4f {
        with(transform) {
            return localMatrix.translationRotateScale(translation, orientation, scale)
        }
    }
}

/** For an object moved after [TransformSystem] ran: its world matrix and those of everything under it. */
internal fun GameObject.updateWorldMatrices() {
    getComponent<Transform>()?.let { own ->
        own.localMatrix.translationRotateScale(own.translation, own.orientation, own.scale)
        val above = parent?.getComponent<Transform>()?.worldMatrix
        if (above != null) above.mul(own.localMatrix, own.worldMatrix) else own.worldMatrix.set(own.localMatrix)
    }
    children.forEach { it.updateWorldMatrices() }
}

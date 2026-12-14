package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.EcsChanges
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.UNIT_X
import com.pafoid.skate.engine.utils.UNIT_Z
import com.pafoid.skate.engine.utils.WORLD_UP
import com.pafoid.skate.engine.utils.toRadiansF
import org.joml.Matrix4f

class TransformSystem : System(priority = ExecutionPriority.EARLY) {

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
     * [transform]. The cache is reused only while the parent object, [EcsChanges.version] and the cached
     * Transform's slot in the parent's components all match, so reparenting, removing or replacing the parent's
     * Transform (even by direct `components` edits that skip `EcsChanges.touch()`) forces a new lookup.
     */
    internal fun parentTransformOf(transform: Transform): Transform? {
        val parent = transform.gameObject?.parent
        val cached = transform.cachedParentTransform
        if (parent != null && cached != null &&
            parent === transform.cachedParentObject &&
            transform.cachedParentVersion == EcsChanges.version &&
            parent.components.getOrNull(transform.cachedParentIndex) === cached
        ) {
            return cached
        }
        val components = parent?.components.orEmpty()
        val index = components.indexOfFirst { it is Transform }
        val found = components.getOrNull(index) as? Transform
        transform.cachedParentObject = parent
        transform.cachedParentTransform = found
        transform.cachedParentIndex = index
        transform.cachedParentVersion = EcsChanges.version
        return found
    }

    private fun updateLocalMatrix(transform: Transform): Matrix4f {
        with(transform) {
            localMatrix.identity()
            localMatrix.translate(translation)
            localMatrix.rotate(rotation.x.toRadiansF(), UNIT_X)
            localMatrix.rotate(rotation.y.toRadiansF(), WORLD_UP)
            localMatrix.rotate(rotation.z.toRadiansF(), UNIT_Z)
            localMatrix.scale(scale)
            return localMatrix
        }
    }
}

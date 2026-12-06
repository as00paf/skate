package com.pafoid.skate.engine.ecs.systems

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
        val parentTransform = transform.gameObject?.parent?.getComponent<Transform>()
        if (parentTransform != null) {
            parentTransform.worldMatrix.mul(transform.localMatrix, transform.worldMatrix)
        } else {
            transform.worldMatrix.set(transform.localMatrix)
        }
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

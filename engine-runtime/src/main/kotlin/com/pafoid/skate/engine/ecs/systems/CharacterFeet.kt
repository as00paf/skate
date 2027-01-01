package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.audio.FootContacts
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector3fc

/** Finds the feet of one character, whose model may be a child of it, and reads them in the pose of its clips. */
internal class CharacterFeet {
    private var model: SkeletonComponent? = null
    private var contacts: FootContacts? = null
    private val toModel = Matrix4f()
    private val travel = Vector3f()

    /** As [FootContacts.update]; null also without a model or legs. */
    fun update(character: GameObject, velocity: Vector3fc, dt: Float, clock: Float): Boolean? {
        val shown = modelOf(character)
        val owner = shown?.gameObject
        val world = owner?.getComponent<Transform>()?.worldMatrix ?: return null
        if (shown !== model || contacts?.skeleton !== shown.pose.skeleton) {
            contacts = FootContacts.of(shown.pose.skeleton)
            model = shown
        }
        toModel.set(world).invert().transformDirection(travel.set(velocity.x(), 0f, velocity.z()))
        if (travel.lengthSquared() > 0f) travel.normalize()
        val locals = shown.pose.localTransforms
        val clip = owner.getComponent<Animator>()?.ik?.sourcePose?.takeIf { it.size == locals.size }
        return contacts?.update(clip ?: locals, travel, dt, clock)
    }

    private fun modelOf(go: GameObject): SkeletonComponent? =
        go.getComponent<SkeletonComponent>() ?: go.children.firstNotNullOfOrNull { child ->
            if (child.getComponent<GroundStateComponent>() == null) modelOf(child) else null
        }
}

package com.pafoid.skate.engine.gameplay.gait

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector3fc

/** A foot that came down: under its [heel] and its [toe], in world space. They are one point on a rig without toes. */
class Footfall(val left: Boolean, val heel: Vector3f, val toe: Vector3f)

/**
 * The feet of one character, whose model may be a child of it, read once per frame in the pose of its clips for
 * everyone who wants to know when it steps.
 */
class CharacterFeet internal constructor() {
    private var model: SkeletonComponent? = null
    private var contacts: FootContacts? = null
    private val toModel = Matrix4f()
    private val travel = Vector3f()

    /** In this frame, from where they are drawn. Null when no legs are seen to walk: the steps are not known. */
    var landed: List<Footfall>? = null
        private set

    internal fun lift() {
        landed = null
    }

    internal fun update(character: GameObject, velocity: Vector3fc, dt: Float, clock: Float) {
        landed = read(character, velocity, dt, clock)
    }

    private fun read(character: GameObject, velocity: Vector3fc, dt: Float, clock: Float): List<Footfall>? {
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
        return contacts?.let { feet ->
            feet.update(clip ?: locals, travel, dt, clock)?.let { feet.landed(locals, world) }
        }
    }

    private fun modelOf(go: GameObject): SkeletonComponent? =
        go.getComponent<SkeletonComponent>() ?: go.children.firstNotNullOfOrNull { child ->
            if (child.getComponent<GroundStateComponent>() == null) modelOf(child) else null
        }
}

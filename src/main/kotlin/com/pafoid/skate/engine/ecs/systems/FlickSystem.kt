package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.FlickComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.utils.toDegreesF
import com.pafoid.skate.engine.utils.toRadiansF
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * Plays every [FlickComponent] (GPL-46): starts its flick when its character is in one of its states, starts it again
 * while they last when it repeats, and puts the pose on the object after the systems that place it (mounts, cameras),
 * before world matrices are built. [FlickRestoreSystem] takes the pose off at the start of the next frame.
 */
class FlickSystem : System(priority = ExecutionPriority.LATE) {

    override val runsAfter = listOf(MountFollowSystem::class, FollowCameraSystem::class, CameraCycleSystem::class)
    override val runsBefore = listOf(TransformSystem::class)

    private val flicks = query(FlickComponent::class, Transform::class)

    private val offset = Vector3f()
    private val turn = Quaternionf()
    private val rotation = Quaternionf()

    override fun update(dt: Float) {
        if (!scene.isRunning) return
        flicks.forEach { go ->
            val flick = go.getComponent<FlickComponent>()?.takeIf { it.enabled } ?: return@forEach
            val transform = go.getComponent<Transform>() ?: return@forEach
            if (go.getComponent<RigidBody3D>()?.bodyType == BodyType.Dynamic) return@forEach
            step(flick, characterState(go, flick), dt)
            apply(flick, transform)
        }
    }

    /** The state [flick]'s character requests this frame ("" when it has none). */
    private fun characterState(go: GameObject, flick: FlickComponent): String {
        val character = if (flick.characterName.isBlank()) go else scene.findFirstByName(flick.characterName, exclude = go)
        val animation = character?.getComponent<CharacterAnimationComponent>() ?: return ""
        return animation.requestedState.ifEmpty { animation.state }
    }

    /** Moves [flick] on by [dt] for a character in [state]: starts, repeats or lets the current flick finish. */
    fun step(flick: FlickComponent, state: String, dt: Float) {
        val active = flick.states.any { it.trim().equals(state, ignoreCase = true) }
        val playback = flick.playback
        val ended = playback.advance(dt)
        if (!active) {
            flick.wasActive = false
            return
        }
        // A one-shot plays once per entry into the states; a repeating one starts again as each one ends.
        if (!flick.wasActive || (ended && flick.profile.repeat)) playback.play(flick.profile)
        flick.wasActive = true
    }

    /** Puts [flick]'s pose on [transform] (its own frame), remembering the pose it had. */
    fun apply(flick: FlickComponent, transform: Transform) {
        if (!flick.playback.pose(offset, turn)) return
        flick.baseTranslation.set(transform.translation)
        flick.baseRotation.set(transform.rotation)
        val r = transform.rotation
        rotation.rotationXYZ(r.x.toRadiansF(), r.y.toRadiansF(), r.z.toRadiansF())
        transform.translation.add(rotation.transform(offset))
        rotation.mul(turn)
        val euler = MotionMath.eulerXYZ(rotation, offset)
        transform.rotation.set(euler.x.toDegreesF(), euler.y.toDegreesF(), euler.z.toDegreesF())
        flick.flickedTranslation.set(transform.translation)
        flick.flickedRotation.set(transform.rotation)
        flick.applied = true
    }
}

/**
 * Takes last frame's [FlickComponent] pose off its object before anything reads it (GPL-46), unless another system
 * has placed the object since. Also when the scene stops, so a flick never stays in the saved pose.
 */
class FlickRestoreSystem : System(priority = ExecutionPriority.EARLY) {

    override val runsWhilePaused: Boolean get() = true

    private val flicks = query(FlickComponent::class, Transform::class)

    override fun update(dt: Float) {
        flicks.forEach { go ->
            val flick = go.getComponent<FlickComponent>() ?: return@forEach
            restore(flick, go.getComponent<Transform>() ?: return@forEach)
        }
    }

    companion object {
        fun restore(flick: FlickComponent, transform: Transform) {
            if (!flick.applied) return
            flick.applied = false
            if (transform.translation == flick.flickedTranslation) transform.translation.set(flick.baseTranslation)
            if (transform.rotation == flick.flickedRotation) transform.rotation.set(flick.baseRotation)
        }
    }
}

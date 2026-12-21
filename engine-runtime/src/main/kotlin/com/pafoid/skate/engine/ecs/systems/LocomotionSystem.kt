package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.CombatAnimation
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.MotionIntent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.characterAnimationOf
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.events.NoiseEvent
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.LocomotionState
import com.pafoid.skate.engine.gameplay.LocomotionStep
import com.pafoid.skate.engine.gameplay.STANDARD_GRAVITY
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D

/** A player whose `MotionIntent` a game system already wrote this frame is skipped. */
class LocomotionSystem(
    private val cameraManager: CameraManager,
    private val inputSample: InputSampleSystem? = null,
    private val events: EventSystem? = null,
) : System(priority = ExecutionPriority.DEFAULT) {

    private val step = LocomotionStep()
    private val walkers = query(
        PlayerController::class, LocomotionComponent::class, GroundStateComponent::class, InputStateComponent::class,
        IPhysicsBody3D::class, nesting = Nesting.OUTERMOST,
    )

    override fun update(dt: Float) {
        if (!scene.isRunning) return
        walkers.forEach { go ->
            val controller = go.getComponent<PlayerController>() ?: return@forEach
            if (!controller.enabled) return@forEach
            // A game system already decided this character's motion this frame.
            if (go.getComponent<MotionIntent>()?.pending == true) return@forEach
            // A parkour move places the body itself until it ends.
            if (go.getComponent<TraversalComponent>()?.active == true) return@forEach
            val locomotion = go.getComponent<LocomotionComponent>()?.takeIf { it.enabled } ?: return@forEach
            val ground = go.getComponent<GroundStateComponent>() ?: return@forEach
            val input = go.getComponent<InputStateComponent>() ?: return@forEach
            val body = CharacterBodies.of(go) ?: return@forEach

            val character = CharacterInputs.build(
                input, ground, body, cameraManager.camera, inputSample, faceYaw = controller.aimYaw, gravity = gravityOn(body),
            ).let { surroundings(go, it) }
            val before = locomotion.state
            val motion = step.update(locomotion, character, dt)
            // Standing up waits while something is overhead.
            (body as? CharacterBody3D)?.crouching = motion.crouch
            noise(go, locomotion, before, dt)
            CharacterInputs.intentOf(go).set(motion)
            val animation = characterAnimationOf(go)
            animation.request(motion)
            // After the request, which clears the floats: the combat layer's aim follows the character's aim.
            controller.aimPitch.takeUnless { it.isNaN() }?.let { animation.setFloat(CombatAnimation.AIM_PITCH, it) }
        }
    }

    /** What the traversal probes found over the head and under the feet, for the posture and balance. */
    private fun surroundings(go: GameObject, input: CharacterInput): CharacterInput {
        val around = go.getComponent<TraversalComponent>() ?: return input
        return input.copy(overheadClearance = around.overhead, groundWidth = around.groundWidth)
    }

    /** The scene's gravity strength times [body]'s own gravity scale. */
    private fun gravityOn(body: IPhysicsBody3D): Float {
        val world = scene.getComponent<ScenePhysicsComponent>()?.gravity?.length() ?: STANDARD_GRAVITY
        val scale = when (body) {
            is RigidBody3D -> body.gravityScale
            is CharacterBody3D -> body.gravityScale
            else -> 1f
        }
        return world * scale
    }

    private fun noise(go: GameObject, locomotion: LocomotionComponent, before: LocomotionState, dt: Float) {
        val events = events ?: return
        val now = locomotion.state
        if (before == LocomotionState.AIR && now != LocomotionState.AIR && now != LocomotionState.TAKEOFF && locomotion.landNoise > 0f) {
            events.publish(NoiseEvent(CharacterBodies.positionOf(go), locomotion.landNoise, go))
        }
        if (now != LocomotionState.RUN) {
            locomotion.strideNoiseIn = 0f
            return
        }
        locomotion.strideNoiseIn -= dt
        if (locomotion.strideNoiseIn > 0f) return
        locomotion.strideNoiseIn += STRIDE_SECONDS
        if (locomotion.runNoise > 0f) events.publish(NoiseEvent(CharacterBodies.positionOf(go), locomotion.runNoise, go))
    }
}

private const val STRIDE_SECONDS = 0.4f

package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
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
import com.pafoid.skate.engine.gameplay.LocomotionState
import com.pafoid.skate.engine.gameplay.LocomotionStep
import com.pafoid.skate.engine.gameplay.STANDARD_GRAVITY
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.gameplay.CharacterBodies

/**
 * On-foot movement (GPL-40c): for every player, steps its [LocomotionComponent] from its
 * [InputStateComponent] and ground, writes the result as its `MotionIntent` (applied by [CharacterMotionSystem]) and
 * requests the state's animation clip on its [CharacterAnimationComponent] (applied by [CharacterAnimationSystem]). A player whose
 * `MotionIntent` a game system already wrote this frame (the skater's `SkateStateSystem`, which walks with the same
 * [LocomotionStep] on the same component while off the board) is skipped.
 *
 * With [events], running and landing make [NoiseEvent]s AIs may hear: one per running stride
 * ([STRIDE_SECONDS]) of `runNoise` metres, and one of `landNoise` metres on landing.
 */
class LocomotionSystem(
    private val cameraManager: CameraManager,
    private val inputSample: InputSampleSystem? = null,
    private val events: EventSystem? = null,
) : System(priority = ExecutionPriority.DEFAULT) {

    private val step = LocomotionStep()
    private val walkers = query(
        PlayerController::class, LocomotionComponent::class, GroundStateComponent::class, InputStateComponent::class,
        IPhysicsBody3D::class, topLevelOnly = true,
    )

    override fun update(dt: Float) {
        if (!scene.isRunning) return
        walkers.forEach { go ->
            val controller = go.getComponent<PlayerController>() ?: return@forEach
            if (!controller.enabled) return@forEach
            // A game system already decided this character's motion this frame (the skater, GPL-40e).
            if (go.getComponent<MotionIntent>()?.pending == true) return@forEach
            // A parkour move (GPL-55) places the body itself until it ends.
            if (go.getComponent<TraversalComponent>()?.active == true) return@forEach
            val locomotion = go.getComponent<LocomotionComponent>()?.takeIf { it.enabled } ?: return@forEach
            val ground = go.getComponent<GroundStateComponent>() ?: return@forEach
            val input = go.getComponent<InputStateComponent>() ?: return@forEach
            val body = CharacterBodies.of(go) ?: return@forEach

            val character = CharacterInputs.build(
                input, ground, body, cameraManager.camera, inputSample, faceYaw = controller.aimYaw, gravity = gravityOn(body),
            )
            // GPL-60: the crouch action crouches a character body (standing up waits while something is overhead).
            (body as? CharacterBody3D)?.crouching = character.crouch
            val before = locomotion.state
            val motion = step.update(locomotion, character, dt)
            noise(go, locomotion, before, dt)
            CharacterInputs.intentOf(go).set(motion)
            characterAnimationOf(go).request(motion)
        }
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

/** Seconds between two heard running strides. */
private const val STRIDE_SECONDS = 0.4f

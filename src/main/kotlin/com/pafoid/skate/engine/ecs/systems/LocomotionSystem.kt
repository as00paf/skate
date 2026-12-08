package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.MotionIntent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.characterAnimationOf
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.gameplay.LocomotionStep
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
 */
class LocomotionSystem(
    private val cameraManager: CameraManager,
    private val inputSample: InputSampleSystem? = null,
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

            val character = CharacterInputs.build(input, ground, body, cameraManager.camera, inputSample, faceYaw = controller.aimYaw)
            // GPL-60: the crouch action crouches a character body (standing up waits while something is overhead).
            (body as? CharacterBody3D)?.crouching = character.crouch
            val motion = step.update(locomotion, character, dt)
            CharacterInputs.intentOf(go).set(motion)
            characterAnimationOf(go).request(motion)
        }
    }
}

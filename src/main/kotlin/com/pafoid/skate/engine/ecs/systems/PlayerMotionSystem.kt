package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.gameplay.RidesMount
import com.pafoid.skate.engine.gameplay.WalksWithLocomotion
import com.pafoid.skate.engine.gameplay.ik.FootIkBinder
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D

/**
 * The player driver: foot IK for every player and, for a player with a game behavior (the skater until GPL-40e), the
 * behavior adapter. The adapter hands the behavior the entity's own components (on-foot [LocomotionComponent],
 * [MountRiderComponent]), feeds it the [InputStateComponent] (filled by [InputSampleSystem]) and writes the returned
 * motion as the player's `MotionIntent`, which [CharacterMotionSystem] applies and [MountSystem] completes. Players
 * without a behavior walk through [LocomotionSystem]; water bails and respawns are [RespawnSystem]'s. Behaviors read
 * their actions from the input component; the contexts they ask for are held through [inputSample] (none without it).
 */
class PlayerMotionSystem(
    private val cameraManager: CameraManager,
    private val inputSample: InputSampleSystem? = null,
) : System(priority = ExecutionPriority.DEFAULT) {

    private val footBinders = java.util.WeakHashMap<PlayerController, FootIkBinder>()

    private val players = query(PlayerController::class, GroundStateComponent::class, IPhysicsBody3D::class, topLevelOnly = true)

    override fun update(dt: Float) {
        if (!scene.isRunning) return
        players.forEach { go ->
            val controller = go.getComponent<PlayerController>()?.takeIf { it.enabled } ?: return@forEach
            val body = go.getComponent<RigidBody3D>() ?: return@forEach
            val groundState = go.getComponent<GroundStateComponent>() ?: return@forEach
            val rider = go.getComponent<MountRiderComponent>()?.takeIf { it.enabled }
            val behavior = controller.behavior
            // A behavior uses the entity's own on-foot and mount tuning and state (GPL-40c, GPL-40d).
            val locomotion = go.getComponent<LocomotionComponent>()
            if (behavior is WalksWithLocomotion && locomotion != null && behavior.locomotion !== locomotion) behavior.locomotion = locomotion
            if (behavior is RidesMount && rider != null && behavior.rider !== rider) behavior.rider = rider

            if (behavior != null) {
                val inputState = go.getComponent<InputStateComponent>() ?: return@forEach
                rider?.mountDistance = rider?.let { MountSystem.mountDistance(scene, go, it, body) } ?: Float.NaN
                val input = CharacterInputs.build(inputState, groundState, body, cameraManager.camera, inputSample, rider)
                val motion = behavior.update(input, dt)
                CharacterInputs.intentOf(go).set(motion)
                controller.state = CharacterAnimationDriver.drive(behavior, motion, controller.state, go.getComponent<Animator>())
            }

            go.getComponent<Animator>()?.let { animator ->
                val footIk = footBinders.getOrPut(controller) { FootIkBinder(controller.footIk) }
                val riding = rider?.mounted == true
                footIk.update(animator.ik, controller.footTargets, controller.footIk.enabled && groundState.ground.standing && !riding, dt, go.getComponent<SkeletonComponent>()?.pose?.skeleton)
            }
        }
    }
}

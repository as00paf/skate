package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.graph.AnimParameters
import com.pafoid.skate.engine.animation.graph.ParameterType
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.gameplay.ik.FootIkBinder
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D

/**
 * The player driver: foot IK for every player (until GPL-40g) and, for a player whose `PlayerController` still names
 * a registered behavior (none ships since GPL-40e; the registry goes in GPL-40h), the behavior adapter: it feeds the
 * behavior the [InputStateComponent] (filled by [InputSampleSystem]) and writes the returned motion as the player's
 * `MotionIntent`, which [CharacterMotionSystem] applies and [MountSystem] completes. The skater is driven by its
 * game systems (`SkateIntentSystem`, `SkateStateSystem`); other players walk through [LocomotionSystem]; water bails
 * and respawns are [RespawnSystem]'s.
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

            if (behavior != null) {
                val inputState = go.getComponent<InputStateComponent>() ?: return@forEach
                rider?.mountDistance = rider?.let { MountSystem.mountDistance(scene, go, it, body) } ?: Float.NaN
                val input = CharacterInputs.build(inputState, groundState, body, cameraManager.camera, inputSample, rider)
                val motion = behavior.update(input, dt)
                CharacterInputs.intentOf(go).set(motion)
                // The behavior writes into an AnimParameters; its published floats go to the animation component.
                val animation = CharacterAnimationComponent.of(go).apply { request(motion) }
                val written = AnimParameters().also(behavior::writeAnimationParameters)
                behavior.animationParameters.filter { it.type == ParameterType.FLOAT }.forEach { animation.setFloat(it.name, written.getFloat(it.name)) }
            }

            go.getComponent<Animator>()?.let { animator ->
                val footIk = footBinders.getOrPut(controller) { FootIkBinder(controller.footIk) }
                val riding = rider?.mounted == true
                footIk.update(animator.ik, controller.footTargets, controller.footIk.enabled && groundState.ground.standing && !riding, dt, go.getComponent<SkeletonComponent>()?.pose?.skeleton)
            }
        }
    }
}

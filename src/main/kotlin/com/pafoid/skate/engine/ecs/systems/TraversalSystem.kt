package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.characterAnimationOf
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.traversal.TraversalBody
import com.pafoid.skate.engine.gameplay.traversal.TraversalEvent
import com.pafoid.skate.engine.gameplay.traversal.TraversalInput
import com.pafoid.skate.engine.gameplay.traversal.TraversalStep
import com.pafoid.skate.engine.gameplay.traversal.VaultPlanner
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.reflect.KClass

/**
 * Parkour moves of player characters (GPL-55, ANI-33 §4.4; slice i5: the vault). For each player with a
 * [TraversalComponent], runs [TraversalStep] before on-foot movement: a jump near a vaultable box, or running into one
 * fast enough, starts a vault. While it plays the body is kinematic and placed along the warped path, the controller is
 * asked for the `VAULT` state, the hands reach for the top (IK goals `leftHand` / `rightHand` with an `IkSetup`), and
 * [LocomotionSystem] leaves the character alone. At the end the body is dynamic again with the run-up's speed.
 * Riders on their mount do not vault.
 */
class TraversalSystem(
    private val cameraManager: CameraManager,
    private val inputSample: InputSampleSystem?,
    queries: ScenePhysicsQueries,
) : System(priority = ExecutionPriority.DEFAULT) {

    override val runsAfter: List<KClass<out System>> get() = listOf(RespawnSystem::class, InputSampleSystem::class)
    override val runsBefore: List<KClass<out System>> get() =
        listOf(LocomotionSystem::class, CharacterMotionSystem::class, CharacterAnimationSystem::class, IkSetupSystem::class)

    private val step = TraversalStep(queries)
    private val travellers = query(
        TraversalComponent::class, PlayerController::class, InputStateComponent::class, GroundStateComponent::class,
        RigidBody3D::class, topLevelOnly = true,
    )

    override fun update(dt: Float) {
        if (!scene.isRunning) return
        travellers.forEach { go ->
            if (go.getComponent<PlayerController>()?.enabled != true) return@forEach
            val c = go.getComponent<TraversalComponent>()?.takeIf { it.enabled } ?: return@forEach
            val input = go.getComponent<InputStateComponent>() ?: return@forEach
            val ground = go.getComponent<GroundStateComponent>() ?: return@forEach
            val rigid = go.getComponent<RigidBody3D>() ?: return@forEach
            val rider = go.getComponent<MountRiderComponent>()?.takeIf { it.enabled }
            if (rider?.mounted == true && !c.active) return@forEach

            val character = CharacterInputs.build(input, ground, rigid, cameraManager.camera, inputSample, rider)
            val traversal = TraversalInput(
                forward = MotionMath.directionOfYaw(character.yaw), speed = character.horizontalSpeed,
                grounded = character.grounded, jumpPressed = character.jumpPressed, layerMask = rigid.collisionMask, exclude = rigid,
            )
            val event = step.update(c, RigidBodyTraversal(rigid, ground.footOffset), traversal, dt)
            val ik = go.getComponent<IkSetup>()
            if (c.active) {
                characterAnimationOf(go).request(CharacterMotion(c.state.name, animation = c.animations[c.state.name]))
                c.plan?.let { plan ->
                    val weight = VaultPlanner.handWeight(plan, c.time)
                    ik?.setGoal(LEFT_HAND, plan.leftHand, weight = weight)
                    ik?.setGoal(RIGHT_HAND, plan.rightHand, weight = weight)
                }
            }
            if (event == TraversalEvent.FINISHED) {
                ik?.clearGoal(LEFT_HAND)
                ik?.clearGoal(RIGHT_HAND)
            }
        }
    }

    /** A [RigidBody3D] whose origin is [footOffset] above the feet. */
    private class RigidBodyTraversal(private val body: RigidBody3D, private val footOffset: Float) : TraversalBody {
        override val feet: Vector3f get() = body.getWorldPosition().sub(0f, footOffset, 0f)

        override var kinematic: Boolean
            get() = body.rawBody?.isKinematic == true
            set(value) {
                body.rawBody?.let { if (it.isKinematic != value) it.isKinematic = value }
            }

        override fun place(feet: Vector3f, velocity: Vector3f) {
            body.rawBody?.setLocation(Vector3f(feet).add(0f, footOffset, 0f))
            body.linearVelocity = Vector3f(velocity)
        }

        override fun face(yaw: Float) {
            body.setRotation(Quaternionf().rotateY(yaw))
            body.angularVelocity = Vector3f()
        }
    }

    companion object {
        /** IK goal names the vault sets (an `IkSetup` chain whose goal is one of these reaches for the top). */
        const val LEFT_HAND = "leftHand"
        const val RIGHT_HAND = "rightHand"
    }
}
